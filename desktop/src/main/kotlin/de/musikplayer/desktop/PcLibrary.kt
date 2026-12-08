package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.CRC32

/** Ein Lied im Musikordner des PCs. [rel] = Pfad relativ zum Musikordner (mit „/“). */
data class PcTrack(
    val id: Long, val rel: String, val title: String, val artist: String, val album: String,
    val durationMs: Long, val size: Long, val modified: Long
) {
    val fileName: String get() = rel.substringAfterLast('/')

    /** Gleiches Format wie RemoteTrack der Handy-App (damit das Handy es direkt versteht). */
    fun toRemoteJson(): JSONObject = JSONObject()
        .put("id", id).put("t", title).also { if (artist.isNotBlank()) it.put("a", artist) }
        .put("al", album).put("d", durationMs).put("s", size).put("f", fileName)
        .put("m", false).put("c", false).put("p", 0).put("ad", modified)
        // Ordner relativ zum Musikordner (ohne Kennung weiterer Ordner) – für „Ordnung“ im Abgleich
        .put("dir", (if (rel.startsWith("@")) rel.substringAfter('/') else rel).substringBeforeLast('/', ""))

    fun toCacheJson(): JSONObject = JSONObject().put("r", rel).put("t", title).put("a", artist).put("al", album)
        .put("d", durationMs).put("s", size).put("mt", modified)
}

/**
 * Der Musikordner am PC (frei wählbar, z. B. auf einer anderen Festplatte). Liest Titel, Interpret und Album aus den Tags
 * (über FFmpeg); fehlen sie, gelten die Ordner: „Interpret\Album\Lied.mp3“ bzw. „Interpret\Lied.mp3“ oder „Interpret - Titel.mp3“.
 * Ergebnisse werden zwischengespeichert, damit das Einlesen beim nächsten Mal schnell geht.
 */
object PcLibrary {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "mka", "aiff", "aif")
    private val cacheFile = File(Prefs.dir, "pclib2.json")

    var tracks by mutableStateOf<List<PcTrack>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanInfo by mutableStateOf<String?>(null)
        private set

    /** Gewählte Musikordner (für die Anzeige; ändern über [setFolders]). Der erste ist das Ziel für neue Lieder vom Handy. */
    var folders by mutableStateOf(Prefs.musicDirs)
        private set

    /** Mit Syncthing ist der geteilte Ordner der erste (Ziel, Playlists); weitere Musikordner kommen dazu. */
    fun effectiveFolders(): List<String> =
        if (Prefs.syncMode == 1 && Prefs.syncthingDir.isNotBlank()) (listOf(Prefs.syncthingDir) + folders).distinctBy { it.lowercase().trimEnd('\\', '/') } else folders

    /** Ziel-Ordner (der erste vorhandene). */
    val dir: File? get() = effectiveFolders().firstOrNull()?.let { File(it) }?.takeIf { it.isDirectory }

    fun changeFolders(list: List<String>) {
        // „D:\“ bleibt so (ohne Schrägstrich wäre es unter Windows der aktuelle Ordner auf D:)
        val clean = list.map { it.trim().let { t -> if (t.length > 3) t.trimEnd('\\', '/') else t } }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        Prefs.musicDirs = clean; Prefs.save()
        folders = clean
        rescan()
    }

    /**
     * Alle Ordner mit Kennung: der erste ohne (Pfade wie bisher „Interpret/Album/Lied.mp3“), weitere mit „@xxxxxxxx/“ davor,
     * damit gleiche Unterpfade in verschiedenen Ordnern unterscheidbar bleiben.
     */
    private fun roots(): List<Pair<String, File>> = effectiveFolders().mapIndexedNotNull { i, p ->
        File(p).takeIf { it.isDirectory }?.let { f -> (if (i == 0) "" else "@" + tagOf(f)) to f }
    }

    private fun tagOf(f: File): String {
        val c = CRC32(); c.update(f.absolutePath.lowercase().toByteArray(Charsets.UTF_8))
        return "%08x".format(c.value)
    }

    fun byId(id: Long): PcTrack? = tracks.firstOrNull { it.id == id }

    fun fileOf(t: PcTrack): File? {
        val rs = roots()
        return if (t.rel.startsWith("@")) {
            val tag = t.rel.substringBefore('/')
            rs.firstOrNull { it.first == tag }?.let { File(it.second, t.rel.substringAfter('/').replace('/', File.separatorChar)) }
        } else rs.firstOrNull { it.first.isEmpty() }?.let { File(it.second, t.rel.replace('/', File.separatorChar)) }
    }

    /** Der Musikordner, in dem das Lied liegt. */
    fun rootOf(t: PcTrack): File? {
        val rs = roots()
        return if (t.rel.startsWith("@")) rs.firstOrNull { it.first == t.rel.substringBefore('/') }?.second
        else rs.firstOrNull { it.first.isEmpty() }?.second
    }

    /** Pfad-Kennung einer Datei in einem der Ordner (oder null). */
    fun relOf(f: File): String? {
        val abs = f.absoluteFile
        for ((tag, root) in roots()) {
            val r = root.absoluteFile
            if (abs.path.startsWith(r.path + File.separator, ignoreCase = true)) {
                val sub = abs.relativeTo(r).path.replace(File.separatorChar, '/')
                return if (tag.isEmpty()) sub else "$tag/$sub"
            }
        }
        return null
    }

    fun start() { if (tracks.isEmpty()) rescan() }

    /** Während eines Einlesens angefragt: danach gleich noch einmal einlesen und erst dann melden (sonst fehlten frische Änderungen). */
    private var again = false
    private val waiting = ArrayList<() -> Unit>()

    /** Neu einlesen und warten, bis die Liste wirklich neu ist (für Fortschrittsanzeigen: erst dann ist „fertig“ wahr). */
    suspend fun rescanAwait() = kotlinx.coroutines.suspendCancellableCoroutine<Unit> { c ->
        scope.launch { rescan { if (c.isActive) c.resumeWith(Result.success(Unit)) } }
    }

    /** Musikordner neu einlesen (im Hintergrund). */
    fun rescan(done: (() -> Unit)? = null) {
        val rs = roots()
        if (rs.isEmpty()) { tracks = emptyList(); scanInfo = null; done?.invoke(); return }
        if (scanning) { synchronized(waiting) { again = true; done?.let { waiting += it } }; return }
        scanning = true
        scope.launch {
            val t0 = System.currentTimeMillis()
            val list = withContext(Dispatchers.IO) { try { scan(rs) } catch (e: Exception) { AppLog.e("Bibliothek", "Einlesen fehlgeschlagen", e); tracks } }
            AppLog.i("Bibliothek", "Musikordner eingelesen: ${list.size} Lieder in ${System.currentTimeMillis() - t0} ms")
            tracks = list
            scanning = false
            scanInfo = null
            // Klang-IDs für neue/geänderte Lieder (für die sichere Erkennung beim Abgleich)
            PcSoundPrints.start()
            PcSoundFeels.start()
            if (PcDupes.groups == null) PcDupes.scan()
            PcGenres.autoStart()
            PcTags.autoStart()
            PcAdjust.autoStart()
            PcIdentityCheck.autoStart()
            done?.invoke()
            // währenddessen angefragt: noch einmal einlesen, dann die Wartenden benachrichtigen
            val next = synchronized(waiting) { if (again) { again = false; waiting.toList().also { waiting.clear() } } else null }
            if (next != null) rescan { next.forEach { it() } }
        }
    }

    private fun scan(rs: List<Pair<String, File>>): List<PcTrack> {
        val cache = loadCache()
        // (Kennung, Unterpfad, Datei); liegt ein Ordner in einem anderen, zählt jede Datei nur einmal
        val files = ArrayList<Triple<String, String, File>>()
        val seen = HashSet<String>()
        for ((tag, root) in rs) {
            val l = ArrayList<File>()
            collect(root, l, 0)
            for (f in l) if (seen.add(f.absolutePath.lowercase())) files += Triple(tag, f.relativeTo(root).path.replace(File.separatorChar, '/'), f)
        }
        val out = ArrayList<PcTrack>(files.size)
        for ((i, x) in files.withIndex()) {
            val (tag, sub, f) = x
            if (i % 25 == 0) scope.launch { scanInfo = "Lese ${i + 1} von ${files.size} …" }
            val rel = if (tag.isEmpty()) sub else "$tag/$sub"
            val c = cache[rel]
            out += if (c != null && c.size == f.length() && c.modified == f.lastModified()) c else read(f, rel, sub)
        }
        saveCache(out)
        return out.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
    }

    private fun collect(dir: File, out: MutableList<File>, depth: Int) {
        if (depth > 8) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            if (f.name.startsWith(".")) continue
            // „Eingang“: neue Musik, noch nicht geprüft – gehört (noch) nicht zur Bibliothek
            if (depth == 0 && f.isDirectory && f.name.equals(Inbox.NAME, true)) continue
            if (f.isDirectory) collect(f, out, depth + 1)
            else if (f.extension.lowercase() in AUDIO && f.length() > 0) out += f
        }
    }

    /** Nummer, die ein Lied unter diesem Pfad bekommt (z. B. nach dem Umbenennen). */
    fun idFor(rel: String): Long = idOf(rel)

    private fun idOf(rel: String): Long {
        val c = CRC32(); c.update(rel.lowercase().toByteArray(Charsets.UTF_8))
        return c.value + 1 // nie 0
    }

    /** Tags einer beliebigen Datei lesen (z. B. im Eingang). */
    internal fun readFile(f: File): PcTrack = read(f, f.name)

    /** Genre-Tag einer Datei (leer = keins) – für den Vergleich im Eingang. */
    internal fun genreOf(f: File): String = try {
        val g = FFmpegFrameGrabber(f)
        try {
            g.start()
            (g.metadata ?: emptyMap()).entries.firstOrNull { it.key.equals("genre", true) }?.value?.trim().orEmpty()
        } finally { try { g.stop(); g.release() } catch (e: Exception) { } }
    } catch (e: Throwable) { "" }

    internal fun isAudio(f: File) = f.isFile && f.extension.lowercase() in AUDIO && f.length() > 0

    /**
     * „BÃ¶hse Onkelz“ → „Böhse Onkelz“: Tags in UTF-8, die unterwegs als Windows-1252 gelesen wurden, zurückholen.
     * Nur wenn das Ergebnis sauber ist (kein Ersatzzeichen) – echte Ã/Â bleiben stehen.
     */
    internal fun fixText(s: String): String {
        if (s.none { it == 'Ã' || it == 'Â' || it == 'â' }) return s
        return try {
            val b = s.toByteArray(charset("windows-1252"))
            val r = String(b, Charsets.UTF_8)
            if ('\uFFFD' in r || r.length >= s.length) s else r
        } catch (e: Exception) { s }
    }

    private fun read(f: File, rel: String, sub: String = rel): PcTrack {
        var title = ""; var artist = ""; var album = ""; var dur = 0L
        try {
            val g = FFmpegFrameGrabber(f)
            try {
                g.start()
                val md = g.metadata ?: emptyMap()
                fun tag(vararg k: String) = k.firstNotNullOfOrNull { key -> md.entries.firstOrNull { it.key.equals(key, true) }?.value?.trim()?.takeIf { it.isNotEmpty() } }.orEmpty()
                // MP3: Tags direkt aus den Bytes (richtig auch bei chinesischen/japanischen Zeichen), sonst FFmpeg
                val raw = Id3Tags.readMp3(f)
                title = raw["title"] ?: fixText(tag("title"))
                artist = raw["artist"] ?: raw["album_artist"] ?: fixText(tag("artist", "album_artist"))
                album = raw["album"] ?: fixText(tag("album"))
                dur = (g.lengthInTime / 1000).coerceAtLeast(0)
            } finally { try { g.stop(); g.release() } catch (e: Exception) { } }
        } catch (e: Throwable) { }
        // Fehlende Angaben aus Ordnern und Dateinamen
        val parts = sub.split('/')
        val base = f.nameWithoutExtension
        if (artist.isBlank()) artist = when {
            parts.size >= 2 -> parts[0]
            " - " in base -> base.substringBefore(" - ").trim()
            else -> ""
        }
        if (album.isBlank() && parts.size >= 3) album = parts[parts.size - 2]
        if (title.isBlank()) title = if (" - " in base && parts.size < 2) base.substringAfter(" - ").trim() else base
        return PcTrack(idOf(rel), rel, title, artist, album, dur, f.length(), f.lastModified())
    }

    private fun loadCache(): Map<String, PcTrack> = try {
        if (!cacheFile.isFile) emptyMap() else {
            val a = JSONArray(cacheFile.readText())
            (0 until a.length()).associate { i ->
                val o = a.getJSONObject(i); val rel = o.optString("r")
                rel to PcTrack(idOf(rel), rel, fixText(o.optString("t")), fixText(o.optString("a")), fixText(o.optString("al")), o.optLong("d"), o.optLong("s"), o.optLong("mt"))
            }
        }
    } catch (e: Exception) { emptyMap() }

    private fun saveCache(list: List<PcTrack>) {
        try { cacheFile.writeText(JSONArray().also { a -> list.forEach { a.put(it.toCacheJson()) } }.toString()) } catch (e: Exception) { }
    }

    // ---------- Vergleich (welche Lieder fehlen hier?) ----------

    private fun norm(s: String): String = s.lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** Liegt ein Lied (vom Handy) schon im Musikordner? Gleicher Interpret+Titel bei ähnlicher Länge, oder gleicher Dateiname+Größe. */
    /** Das passende Lied im PC-Musikordner (gleiche Regeln wie [has]). */
    fun find(title: String, artist: String, durationMs: Long, fileName: String, size: Long): PcTrack? {
        val t = norm(title); val a = norm(artist)
        return tracks.firstOrNull { p -> p.fileName.equals(fileName, true) && (size <= 0 || p.size == size) }
            ?: tracks.firstOrNull { p ->
                norm(p.title) == t && (a.isEmpty() || norm(p.artist).isEmpty() || norm(p.artist) == a) &&
                    (durationMs <= 0 || p.durationMs <= 0 || kotlin.math.abs(p.durationMs - durationMs) < 4000)
            }
    }

    fun has(title: String, artist: String, durationMs: Long, fileName: String, size: Long): Boolean {
        val t = norm(title); val a = norm(artist)
        return tracks.any { p ->
            (p.fileName.equals(fileName, true) && (size <= 0 || p.size == size)) ||
                (norm(p.title) == t && (a.isEmpty() || norm(p.artist).isEmpty() || norm(p.artist) == a) &&
                    (durationMs <= 0 || p.durationMs <= 0 || kotlin.math.abs(p.durationMs - durationMs) < 4000))
        }
    }
}
