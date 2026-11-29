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
    private val cacheFile = File(Prefs.dir, "pclib.json")

    var tracks by mutableStateOf<List<PcTrack>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanInfo by mutableStateOf<String?>(null)
        private set

    val dir: File? get() = Prefs.musicDir?.let { File(it) }?.takeIf { it.isDirectory }

    fun byId(id: Long): PcTrack? = tracks.firstOrNull { it.id == id }
    fun fileOf(t: PcTrack): File? = dir?.let { File(it, t.rel.replace('/', File.separatorChar)) }

    fun start() { if (tracks.isEmpty()) rescan() }

    /** Musikordner neu einlesen (im Hintergrund). */
    fun rescan(done: (() -> Unit)? = null) {
        val root = dir ?: run { tracks = emptyList(); scanInfo = null; done?.invoke(); return }
        if (scanning) return
        scanning = true
        scope.launch {
            val list = withContext(Dispatchers.IO) { scan(root) }
            tracks = list
            scanning = false
            scanInfo = null
            // Klang-IDs für neue/geänderte Lieder (für die sichere Erkennung beim Abgleich)
            PcSoundPrints.start()
            done?.invoke()
        }
    }

    private fun scan(root: File): List<PcTrack> {
        val cache = loadCache()
        val files = ArrayList<File>()
        collect(root, files, 0)
        val out = ArrayList<PcTrack>(files.size)
        for ((i, f) in files.withIndex()) {
            if (i % 25 == 0) scope.launch { scanInfo = "Lese ${i + 1} von ${files.size} …" }
            val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
            val c = cache[rel]
            out += if (c != null && c.size == f.length() && c.modified == f.lastModified()) c else read(f, rel)
        }
        saveCache(out)
        return out.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
    }

    private fun collect(dir: File, out: MutableList<File>, depth: Int) {
        if (depth > 8) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) collect(f, out, depth + 1)
            else if (f.extension.lowercase() in AUDIO && f.length() > 0) out += f
        }
    }

    private fun idOf(rel: String): Long {
        val c = CRC32(); c.update(rel.lowercase().toByteArray(Charsets.UTF_8))
        return c.value + 1 // nie 0
    }

    private fun read(f: File, rel: String): PcTrack {
        var title = ""; var artist = ""; var album = ""; var dur = 0L
        try {
            val g = FFmpegFrameGrabber(f)
            try {
                g.start()
                val md = g.metadata ?: emptyMap()
                fun tag(vararg k: String) = k.firstNotNullOfOrNull { key -> md.entries.firstOrNull { it.key.equals(key, true) }?.value?.trim()?.takeIf { it.isNotEmpty() } }.orEmpty()
                title = tag("title")
                artist = tag("artist", "album_artist")
                album = tag("album")
                dur = (g.lengthInTime / 1000).coerceAtLeast(0)
            } finally { try { g.stop(); g.release() } catch (e: Exception) { } }
        } catch (e: Throwable) { }
        // Fehlende Angaben aus Ordnern und Dateinamen
        val parts = rel.split('/')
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
                rel to PcTrack(idOf(rel), rel, o.optString("t"), o.optString("a"), o.optString("al"), o.optLong("d"), o.optLong("s"), o.optLong("mt"))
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
    fun has(title: String, artist: String, durationMs: Long, fileName: String, size: Long): Boolean {
        val t = norm(title); val a = norm(artist)
        return tracks.any { p ->
            (p.fileName.equals(fileName, true) && (size <= 0 || p.size == size)) ||
                (norm(p.title) == t && (a.isEmpty() || norm(p.artist).isEmpty() || norm(p.artist) == a) &&
                    (durationMs <= 0 || p.durationMs <= 0 || kotlin.math.abs(p.durationMs - durationMs) < 4000))
        }
    }
}
