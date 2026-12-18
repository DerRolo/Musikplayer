package de.musikplayer.app

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

const val UNKNOWN_ARTIST = "Unbekannt"

fun Track.uri(): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

/** Die Mediathek: liest Musik wie der Dateimanager-Reiter „Musik“ (Medien-Datenbank ohne Aufnahmen/Töne). */
object Library {

    @Volatile
    var tracks: List<Track> = emptyList()
        private set
    @Volatile
    var allTracks: List<Track> = emptyList()
        private set

    private val GENERIC_FOLDERS = setOf(
        "music", "musik", "download", "downloads", "audio", "sounds", "songs", "media", "documents",
        "dokumente", "dcim", "podcasts", "audiobooks", "hörbücher", "0", "sdcard", "storage", "emulated", "neu", "new"
    )

    private val RECORDING_KEYS = listOf(
        "whatsapp", "telegram", "/recordings/", "/recorder", "/voice recorder", "/voice_recorder", "/voicerecorder",
        "/voice memos", "/voicememos", "/voice notes", "/sprach", "/aufnahme", "/call recordings", "/callrecord",
        "/sound_recorder", "/soundrecorder", "/ringtones/", "/notifications/", "/alarms/"
    )

    /** Sprachnachrichten, Aufnahmen und Töne – gehören nicht zur Musik (gleiche Regeln wie im Dateimanager). */
    fun isRecordingPath(p: String): Boolean {
        val low = p.lowercase()
        for (k in RECORDING_KEYS) if (low.contains(k)) return true
        val n = low.substringAfterLast('/')
        return n.startsWith("ptt-") || n.startsWith("aud-") || n.startsWith("voice ") || n.startsWith("recording") ||
            n.startsWith("aufnahme") || n.startsWith("sprachnachricht")
    }

    fun isGenericFolder(name: String) = name.trim().lowercase() in GENERIC_FOLDERS

    private fun knownArtist(a: String?): String? {
        val t = a?.trim().orEmpty()
        return if (t.isEmpty() || t == "<unknown>" || t.equals("unknown", true) || t.equals("unbekannt", true)) null else t
    }

    // ---------- Laden ----------

    /** Gesperrte Lieder (Sperrliste): tauchen nirgends in der App auf, bleiben aber auf dem Handy. */
    @Volatile
    var blocked: List<Track> = emptyList()
        private set

    /** App-Kontext der letzten Ladung (für Dienste ohne eigene Oberfläche, z. B. „Meine Geräte“). */
    @Volatile var appContext: Context? = null
        private set

    /**
     * Gleicher Interpret, andere Schreibweise („2Pac“/„2PAC“): überall die häufigste Schreibweise nehmen.
     * Sonst gab es zwei Interpreten, und in der Interpreten-Liste überschrieb der kleine den großen
     * (Liste: „1 Lied“, geöffnet: 240).
     */
    private fun unifyArtistCase(list: List<Track>): List<Track> {
        val byLower = list.groupBy { it.artist.trim().lowercase() }
        val canon = HashMap<String, String>()
        for ((k, l) in byLower) {
            val spellings = l.groupingBy { it.artist }.eachCount()
            if (spellings.size > 1) canon[k] = spellings.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { e -> e.key.count { it.isUpperCase() } }).first().key
        }
        if (canon.isEmpty()) return list
        return list.map { t -> canon[t.artist.trim().lowercase()]?.takeIf { it != t.artist }?.let { t.copy(artist = it) } ?: t }
    }

    /** Zählt jedes Neueinlesen (für den PC: Bibliothek neu holen). */
    @Volatile var version = 0L

    // ---------- Schnellstart: letzte Bibliothek von der Platte ----------

    private const val CACHE_VERSION = 2
    private fun cacheFile(ctx: Context) = File(ctx.applicationContext.filesDir, "library_cache.bin")

    /** Gespeicherter Stand: Lieder plus Signaturen (woran man erkennt, dass sich seither nichts geändert hat). */
    private class Cached(val tracks: List<Track>, val rawSig: Long, val stateSig: Long, val rule: Long, val statAt: Long)

    private fun writeTrack(o: java.io.DataOutputStream, t: Track) {
        o.writeLong(t.id); o.writeUTF(t.path); o.writeUTF(t.title); o.writeUTF(t.artist); o.writeUTF(t.tagArtist); o.writeUTF(t.album)
        o.writeLong(t.albumId); o.writeLong(t.durationMs); o.writeLong(t.size); o.writeLong(t.modified); o.writeBoolean(t.manual); o.writeUTF(t.albumName)
        o.writeInt(t.idScore); o.writeUTF(t.idNote)
        o.writeBoolean(t.artistProposal != null); if (t.artistProposal != null) o.writeUTF(t.artistProposal)
        o.writeBoolean(t.proposalTitle != null); if (t.proposalTitle != null) o.writeUTF(t.proposalTitle)
    }

    private fun readTrack(i: java.io.DataInputStream, full: Boolean): Track {
        val id = i.readLong(); val path = i.readUTF(); val title = i.readUTF(); val artist = i.readUTF(); val tag = i.readUTF(); val album = i.readUTF()
        val albumId = i.readLong(); val dur = i.readLong(); val size = i.readLong(); val mod = i.readLong(); val manual = i.readBoolean(); val albumName = i.readUTF()
        if (!full) return Track(id, path, title, artist, tag, album, albumId, dur, size, mod, manual, albumName = albumName)
        val score = i.readInt(); val note = i.readUTF()
        val prop = if (i.readBoolean()) i.readUTF() else null
        val propTitle = if (i.readBoolean()) i.readUTF() else null
        return Track(id, path, title, artist, tag, album, albumId, dur, size, mod, manual, albumName = albumName,
            idScore = score, idNote = note, artistProposal = prop, proposalTitle = propTitle)
    }

    /** Fertige Liste sichern (im Hintergrund), damit die App beim nächsten Start sofort Lieder zeigt statt erst die Medien-Datenbank zu lesen. */
    private fun saveCache(ctx: Context, all: List<Track>, rawSig: Long, stateSig: Long, rule: Long, statAt: Long) {
        val app = ctx.applicationContext
        Thread {
            try {
                val tmp = File(app.filesDir, "library_cache.tmp")
                java.io.DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { o ->
                    o.writeInt(CACHE_VERSION); o.writeLong(rawSig); o.writeLong(stateSig); o.writeLong(rule); o.writeLong(statAt)
                    o.writeInt(all.size)
                    for (t in all) writeTrack(o, t)
                }
                tmp.renameTo(cacheFile(app)).let { if (!it) { cacheFile(app).delete(); tmp.renameTo(cacheFile(app)) } }
            } catch (e: Exception) { }
        }.start()
    }

    /** Gespeicherten Stand lesen (ohne ihn zu übernehmen). Version 1 (ohne Signaturen) wird weiter für den Schnellstart gelesen. */
    private fun readCacheFull(ctx: Context): Cached? = try {
        val f = cacheFile(ctx)
        if (!f.isFile) null else java.io.DataInputStream(f.inputStream().buffered(1 shl 16)).use { i ->
            when (i.readInt()) {
                1 -> Cached(List(i.readInt()) { readTrack(i, false) }, 0L, 0L, 0L, 0L)
                2 -> {
                    val raw = i.readLong(); val st = i.readLong(); val rule = i.readLong(); val statAt = i.readLong()
                    Cached(List(i.readInt()) { readTrack(i, true) }, raw, st, rule, statAt)
                }
                else -> null
            }
        }
    } catch (e: Exception) { null }

    /** Zuletzt gespeicherte Liste lesen (ohne sie zu übernehmen) – zum Erkennen umbenannter Dateien. */
    private fun readCache(ctx: Context): List<Track> = readCacheFull(ctx)?.tracks.orEmpty()

    // Eigene Sperre: der Schnellstart darf nicht hinter einem laufenden Einlesen warten (das hielt die Anzeige beim Start bis zu 99 s zurück)
    private val cacheLock = Any()

    /**
     * Beim Start: die zuletzt gespeicherte Bibliothek sofort bereitstellen (die echte Ladung läuft danach und korrigiert Abweichungen).
     * Gibt false zurück, wenn es keinen Stand gibt oder schon geladen ist.
     */
    fun loadCached(ctx: Context): Boolean = synchronized(cacheLock) {
        if (allTracks.isNotEmpty()) return true
        return try {
            appContext = ctx.applicationContext
            Store.load(ctx)
            val list = readCacheFull(ctx)?.tracks ?: return false
            if (list.isEmpty()) return false
            if (allTracks.isNotEmpty()) return true   // inzwischen hat ein echtes Einlesen schon geliefert
            allTracks = list
            tracks = list.filter { !Store.isBlocked(it) && !Store.isSoftBlocked(it) && !Store.isBook(it) }
            blocked = list.filter { Store.isBlocked(it) || Store.isSoftBlocked(it) }
            true
        } catch (e: Exception) { false }
    }

    // ---------- Inkrementelles Einlesen ----------
    // Die Ableitung (Namen, Interpreten, Alben) braucht die ganze Bibliothek als Zusammenhang – ein Lied allein reicht nicht.
    // Deshalb: Hat sich weder der Medien-Bestand noch einer der Eingänge der Ableitung (deine Zuordnungen, Prüfergebnisse,
    // App-Version) geändert, ist das Ergebnis dasselbe und wird übernommen. Sonst wird neu abgeleitet.

    @Volatile private var lastResult: List<Track>? = null
    @Volatile private var lastRawSig = 0L
    @Volatile private var lastStateSig = 0L
    @Volatile private var lastRule = 0L
    @Volatile private var lastStatAt = 0L
    @Volatile private var seeded = false
    @Volatile private var loadsDone = 0
    private const val TRUST_STAT_MS = 24L * 3_600_000L

    private fun mix(h: Long, x: Long): Long = (h xor x) * 0x100000001b3L

    private fun statKey(id: Long, size: Long, modSec: Long): Long = mix(mix(mix(1125899906842597L, id), size), modSec)

    @Suppress("DEPRECATION")
    private fun ruleSig(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (e: Exception) { System.nanoTime() }

    private fun stateSig(): Long = try {
        var h = 1125899906842597L
        h = mix(h, Store.userNamed.hashCode().toLong())
        h = mix(h, Store.trackAlbums.hashCode().toLong())
        h = mix(h, Store.trackArtists.hashCode().toLong())
        h = mix(h, Store.folderArtists.hashCode().toLong())
        mix(h, IdentityCheck.contentHash())
    } catch (e: Exception) { System.nanoTime() }   // z. B. gleichzeitige Änderung: dann nichts wiederverwenden

    private fun rawSigOf(raws: List<Raw>): Long {
        var h = 1125899906842597L
        for (r in raws) {
            h = mix(h, r.path.hashCode().toLong()); h = mix(h, r.id); h = mix(h, r.size); h = mix(h, r.modified); h = mix(h, r.durationMs)
            h = mix(h, r.title.hashCode().toLong()); h = mix(h, (r.tag?.hashCode() ?: 0).toLong()); h = mix(h, r.album.hashCode().toLong()); h = mix(h, r.albumId)
        }
        return mix(h, raws.size.toLong())
    }

    private fun memoFile(ctx: Context) = File(ctx.applicationContext.filesDir, "library_memo.bin")

    /** Zwischenergebnisse je Lied sichern (im Hintergrund), damit auch nach einem Neustart nur Geändertes neu abgeleitet wird. */
    private fun saveMemo(ctx: Context, fixes: Map<String, FixMemo>, builds: Map<String, BuildMemo>, rule: Long) {
        val app = ctx.applicationContext
        Thread {
            try {
                val tmp = File(app.filesDir, "library_memo.tmp")
                java.io.DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { o ->
                    o.writeInt(1); o.writeLong(rule); o.writeInt(fixes.size)
                    for ((path, m) in fixes) {
                        o.writeUTF(path); o.writeLong(m.inSig)
                        val f = m.fix
                        o.writeBoolean(f != null)
                        if (f != null) {
                            o.writeBoolean(f.tag != null); if (f.tag != null) o.writeUTF(f.tag)
                            o.writeInt(f.score); o.writeUTF(f.note)
                            o.writeBoolean(f.proposal != null); if (f.proposal != null) o.writeUTF(f.proposal)
                            o.writeBoolean(f.proposalTitle != null); if (f.proposalTitle != null) o.writeUTF(f.proposalTitle)
                        }
                        o.writeInt(m.deps.size)
                        for (d in m.deps) { o.writeUTF(d.key); o.writeByte(d.kind.toInt()); o.writeUTF(d.value) }
                    }
                    o.writeInt(builds.size)
                    for ((path, b) in builds) { o.writeUTF(path); o.writeLong(b.sig); writeTrack(o, b.track) }
                }
                tmp.renameTo(memoFile(app)).let { if (!it) { memoFile(app).delete(); tmp.renameTo(memoFile(app)) } }
            } catch (e: Exception) { }
        }.start()
    }

    private fun readMemo(ctx: Context, rule: Long) {
        try {
            val f = memoFile(ctx)
            if (!f.isFile) return
            java.io.DataInputStream(f.inputStream().buffered(1 shl 16)).use { i ->
                if (i.readInt() != 1 || i.readLong() != rule) return
                val fx = HashMap<String, FixMemo>()
                repeat(i.readInt()) {
                    val path = i.readUTF(); val sig = i.readLong()
                    val fix = if (i.readBoolean()) {
                        val tag = if (i.readBoolean()) i.readUTF() else null
                        val score = i.readInt(); val note = i.readUTF()
                        val prop = if (i.readBoolean()) i.readUTF() else null
                        val pt = if (i.readBoolean()) i.readUTF() else null
                        Fix(tag, score, note, prop, pt)
                    } else null
                    val deps = List(i.readInt()) { Identity.Dep(i.readUTF(), i.readByte(), i.readUTF()) }
                    fx[path] = FixMemo(sig, fix, deps)
                }
                val bd = HashMap<String, BuildMemo>()
                repeat(i.readInt()) { val path = i.readUTF(); val sig = i.readLong(); bd[path] = BuildMemo(sig, readTrack(i, true)) }
                memoFix = fx; memoBuild = bd; memoRule = rule
            }
        } catch (e: Exception) { }
    }

    /** Beim ersten Einlesen nach dem Start: den gespeicherten Stand als „letztes Ergebnis“ übernehmen. */
    private fun seedFromDisk(ctx: Context) {
        if (seeded) return
        seeded = true
        readMemo(ctx, ruleSig(ctx))
        val c = readCacheFull(ctx) ?: return
        if (c.rawSig == 0L || c.tracks.isEmpty()) return
        lastResult = c.tracks; lastRawSig = c.rawSig; lastStateSig = c.stateSig; lastRule = c.rule; lastStatAt = c.statAt
    }

    private val loadLock = Any()
    private val loadRequests = java.util.concurrent.atomic.AtomicLong(0)
    @Volatile private var loadCovered = 0L

    /**
     * Bibliothek neu einlesen. Mehrere Aufrufer gleichzeitig (Dienste beim Start, Sync, Aufräumen …) lösen nicht mehr jeder ein volles Einlesen aus:
     * Wer wartet, übernimmt das Ergebnis eines Einlesens, das nach seinem Aufruf begonnen hat (es sieht ja auch seine Änderungen).
     */
    /** Ein Einlesen wartet auf eine vollständige Dateiprüfung (siehe [load], verify = true). */
    private val verifyPending = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * [verify] = true (Standard, nach Änderungen an Dateien: Löschen, Verschieben, Abgleich …): jede Datei wird auf Vorhandensein geprüft,
     * Gelöschtes fällt sofort heraus. [verify] = false (nur Start, Dienste im Hintergrund): unveränderte Dateien nicht einzeln prüfen,
     * solange die letzte volle Prüfung unter 24 h her ist – das Dateisystem ist beim Start kalt und die Prüfung dauerte bis zu 24 s.
     */
    fun load(ctx: Context, verify: Boolean = true): List<Track> {
        if (verify) verifyPending.set(true)
        val mine = loadRequests.incrementAndGet()
        synchronized(loadLock) {
            if (loadCovered >= mine) return tracks
            val startedWith = loadRequests.get()
            val r = loadNow(ctx)
            loadCovered = startedWith
            return r
        }
    }

    private fun loadNow(ctx: Context): List<Track> {
        appContext = ctx.applicationContext
        Store.load(ctx)
        val t0 = System.currentTimeMillis()
        var all = unifyArtistCase(scan(ctx))
        // Umbenannt/verschoben (z. B. vom PC per Sync): gleiche Datei (Größe + Länge) unter neuem Pfad → alle Daten mitnehmen
        // (Klang-ID, Interpret-Prüfung, Genres, Playlists, Höranzahl …) statt „gelöscht + neu“ und alles neu zu rechnen
        val renamed = detectRenames(allTracks.ifEmpty { readCache(ctx) }, all)
        if (renamed.isNotEmpty()) {
            Store.remapPaths(ctx, renamed, record = false)
            AppLog.i("Bibliothek", "${renamed.size} umbenannte/verschobene Dateien erkannt – ihre Daten wurden mitgenommen")
            all = unifyArtistCase(scan(ctx))
        }
        AppLog.i("Bibliothek", "Eingelesen: ${all.size} Lieder in ${System.currentTimeMillis() - t0} ms (Abfrage ${scanQueryMs} ms, Dateiprüfung ${scanStatMs} ms, Namen/Interpreten ${scanNamesMs} ms; Prüfung wiederverwendet ${scanFixReused}, Lieder wiederverwendet ${scanBuildReused})")
        // umbenannte Dateien: alte Kennung → neue merken (für die laufende Warteschlange)
        if (pendingAlias.isNotEmpty()) {
            val byPath = all.associateBy { it.path }
            for ((p, old) in pendingAlias.entries.toList()) byPath[p]?.let { if (it.id != old) idAlias[old] = it.id; pendingAlias.remove(p) }
        }
        val unchanged = scanReused || (allTracks.size == all.size && scanStateSig == lastStateSig && scanRule == lastRule && allTracks == all)
        lastResult = all; lastRawSig = scanRawSig; lastStateSig = scanStateSig; lastRule = scanRule; lastStatAt = scanStatAt
        loadsDone++
        saveCache(ctx, all, scanRawSig, scanStateSig, scanRule, scanStatAt)
        if (!scanReused) saveMemo(ctx, memoFix, memoBuild, memoRule)
        allTracks = all
        // Nichts anders als vorher: Version bleibt, damit Such-Index, Aufräum-Prüfungen und Vorschläge nicht jedes Mal neu rechnen
        if (!unchanged || version == 0L) version++
        tracks = all.filter { !Store.isBlocked(it) && !Store.isSoftBlocked(it) && !Store.isBook(it) }
        blocked = all.filter { Store.isBlocked(it) || Store.isSoftBlocked(it) }
        return tracks
    }

    /**
     * Alte → neue Pfade für Dateien, die nur umbenannt/verschoben wurden: verschwundener Pfad und neuer Pfad mit genau gleicher
     * Dateigröße und Länge (±1 s), und das eindeutig (gibt es zwei gleiche, wird nichts geraten).
     */
    private fun detectRenames(before: List<Track>, after: List<Track>): Map<String, String> {
        if (before.isEmpty() || after.isEmpty()) return emptyMap()
        val nowPaths = after.mapTo(HashSet()) { it.path }
        val oldPaths = before.mapTo(HashSet()) { it.path }
        val gone = before.filter { it.path !in nowPaths && it.size > 0 }
        val fresh = after.filter { it.path !in oldPaths && it.size > 0 }
        if (gone.isEmpty() || fresh.isEmpty()) return emptyMap()
        val freshBySize = fresh.groupBy { it.size }
        val goneBySize = gone.groupBy { it.size }
        val out = HashMap<String, String>()
        for (g in gone) {
            val c = freshBySize[g.size].orEmpty().filter { kotlin.math.abs(it.durationMs - g.durationMs) <= 1000 }
            if (c.size != 1 || goneBySize[g.size].orEmpty().size != 1) continue
            out[g.path] = c[0].path
        }
        return out
    }

    /** Nach Sperren/Hörbuch-Markierung oder geänderten Hörbüchern: Bibliothek neu filtern (ohne neu einzulesen). */
    // Eigene Sperre statt der von load(): sonst wartet der Hauptfaden, solange im Hintergrund eingelesen wird (ANR bis 20 s)
    private val filterLock = Any()
    fun refilter() {
        synchronized(filterLock) {
            val all = allTracks
            val t = all.filter { !Store.isBlocked(it) && !Store.isSoftBlocked(it) && !Store.isBook(it) }
            val b = all.filter { Store.isBlocked(it) || Store.isSoftBlocked(it) }
            if (allTracks !== all) return   // währenddessen neu eingelesen: load() setzt die Listen selbst
            tracks = t
            blocked = b
            version++
        }
    }

    fun ensureLoaded(ctx: Context): List<Track> = if (tracks.isEmpty()) load(ctx, verify = false) else tracks

    @Volatile private var scanQueryMs = 0L
    @Volatile private var scanStatMs = 0L
    @Volatile private var scanNamesMs = 0L
    private class BuildMemo(val sig: Long, val track: Track)
    @Volatile private var memoFix: HashMap<String, FixMemo> = HashMap()
    @Volatile private var memoBuild: HashMap<String, BuildMemo> = HashMap()
    @Volatile private var memoRule = 0L
    @Volatile private var scanReused = false
    @Volatile private var scanFixReused = 0
    @Volatile private var scanBuildReused = 0
    @Volatile private var scanRawSig = 0L
    @Volatile private var scanStateSig = 0L
    @Volatile private var scanRule = 0L
    @Volatile private var scanStatAt = 0L

    /**
     * Gibt es die Datei? Statt 5.000 Einzelabfragen (auf dem Handy je einige ms, kalt bis zu 24 s) wird jeder Ordner nur einmal gelesen.
     * Ist ein Ordner nicht lesbar, wird die Datei einzeln geprüft.
     */
    private fun isFileIn(cache: HashMap<String, Set<String>?>, f: File): Boolean {
        val dir = f.parentFile ?: return f.isFile
        val names = if (cache.containsKey(dir.path)) cache[dir.path] else dir.list()?.toHashSet().also { cache[dir.path] = it }
        return if (names == null) f.isFile else f.name in names
    }

    private fun scan(ctx: Context): List<Track> {
        val s0 = System.currentTimeMillis()
        var statNs = 0L
        val out = ArrayList<Track>()
        val raws = ArrayList<Raw>()
        val seen = HashSet<String>()
        seedFromDisk(ctx)
        scanReused = false
        // Erstes Einlesen nach dem Start, Stand jünger als 24 h: unveränderte Dateien (gleiche Kennung, Größe, Änderungszeit) nicht einzeln
        // prüfen – das Dateisystem ist dann kalt und die Prüfung dauerte bis zu 7 s. Spätere Einlesen prüfen wieder alles (warm: ~0,1 s),
        // so fallen Dateien, die du löschst, sofort heraus.
        val prevList = lastResult
        val verify = verifyPending.getAndSet(false)
        // Das erste Einlesen eines Starts vertraut immer dem gespeicherten Stand (jünger als 24 h) – auch wenn früh ein anderer Aufrufer volle Prüfung
        // verlangt hat (der Abgleich tat das beim Start jedes Mal: 11–13 s Dateiprüfung bei kaltem Dateisystem, im Log gemessen).
        val trust = (loadsDone == 0 || !verify) && prevList != null && System.currentTimeMillis() - lastStatAt in 0..TRUST_STAT_MS
        val trusted: HashMap<String, Long>? = if (trust) HashMap<String, Long>(prevList!!.size * 2).also { m ->
            for (t in prevList) m[t.path] = statKey(t.id, t.size, t.modified / 1000)
        } else null
        var skipped = 0
        val dirNames = HashMap<String, Set<String>?>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_MODIFIED
        )
        val cursor = try {
            ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, null, null, null)
        } catch (e: Exception) {
            null
        }
        cursor?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val iMod = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            while (c.moveToNext()) {
                val p = c.getString(iData) ?: continue
                // versteckte Ordner (auch Syncthings „.stversions“), App-Daten und Syncthing-Konfliktkopien nicht als Lieder
                if (p.contains("/.") || p.contains("/Android/data/") || p.contains(".sync-conflict-")) continue
                if (isRecordingPath(p)) continue
                if (!seen.add(p)) continue
                val f = File(p)
                val st0 = System.nanoTime()
                val isFile = if (trusted != null && trusted[p] == statKey(c.getLong(iId), c.getLong(iSize), c.getLong(iMod))) { skipped++; true } else isFileIn(dirNames, f)
                statNs += System.nanoTime() - st0
                if (!isFile) continue
                val dur = c.getLong(iDur)
                if (dur <= 0L) continue
                val tag = knownArtist(c.getString(iArtist))?.let { Names.cleanArtist(it) }
                val title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: f.nameWithoutExtension
                raws += Raw(
                    c.getLong(iId), p, title, tag, c.getString(iAlbum).orEmpty(),
                    c.getLong(iAlbumId), dur, c.getLong(iSize), c.getLong(iMod) * 1000
                )
            }
        }
        val s1 = System.currentTimeMillis()
        scanStatMs = statNs / 1_000_000; scanQueryMs = s1 - s0 - scanStatMs
        scanStatAt = if (trusted == null) System.currentTimeMillis() else lastStatAt
        // Nichts geändert seit dem letzten Einlesen? Dann dasselbe Ergebnis (keine neue Ableitung der Namen und Interpreten).
        IdentityCheck.load(ctx)
        scanRawSig = rawSigOf(raws); scanStateSig = stateSig(); scanRule = ruleSig(ctx)
        val prev = lastResult
        if (prev != null && prev.size == raws.size && scanRawSig == lastRawSig && scanStateSig == lastStateSig && scanRule == lastRule) {
            scanNamesMs = 0; scanReused = true
            AppLog.i("Bibliothek", "Unverändert seit dem letzten Einlesen – Ergebnis übernommen (Dateiprüfung übersprungen für $skipped)")
            return prev
        }
        // Zweiter Durchgang: Namen bereinigen (Tracknummern, Unterstriche); Ordner-Mehrheit für „1 Song“-Muster
        val numbered = raws.groupBy { File(it.path).parent.orEmpty() }
            .mapValues { (_, l) -> Names.folderIsNumbered(l.map { File(it.path).nameWithoutExtension }) }
        // Interpret sicherer bestimmen (siehe Identity / IdentityCheck): Kanal-Namen, „Interpret - Titel“, Schreibweisen,
        // Gegenprüfung bei MusicBrainz. Gilt nur in der App – die Datei bleibt, bis du in Aufräumen übernimmst.
        if (memoRule != scanRule) { memoFix = HashMap(); memoBuild = HashMap() }   // andere App-Version: Regeln könnten sich geändert haben
        val newFixMemo = HashMap<String, FixMemo>(raws.size * 2)
        val fixes = identityFixes(ctx, raws, memoFix, newFixMemo)
        val newBuildMemo = HashMap<String, BuildMemo>(raws.size * 2)
        var builtReused = 0
        fun tagOf(r: Raw): String? = fixes[r.path]?.tag ?: r.tag
        val artistsPerFolder = HashMap<String, MutableSet<String>>()
        for (r in raws) artistsPerFolder.getOrPut(File(r.path).parent.orEmpty()) { HashSet() }.add(effectiveArtist(r.path, tagOf(r)).first)
        for (r in raws) {
            val fx = fixes[r.path]
            val (artist, manual) = effectiveArtist(r.path, tagOf(r))
            val folder = File(r.path).parent.orEmpty()
            val apf = artistsPerFolder[folder]?.size ?: 1
            val numberedHere = numbered[folder] == true
            var bsig = mix(rawSigOf(listOf(r)), artist.hashCode().toLong())
            bsig = mix(bsig, if (manual) 1L else 0L); bsig = mix(bsig, if (numberedHere) 1L else 0L); bsig = mix(bsig, apf.toLong())
            bsig = mix(bsig, if (r.path in Store.userNamed) 1L else 0L); bsig = mix(bsig, (Store.trackAlbums[r.path]?.hashCode() ?: 0).toLong())
            if (fx != null) { bsig = mix(bsig, fx.score.toLong()); bsig = mix(bsig, fx.note.hashCode().toLong()); bsig = mix(bsig, (fx.proposal?.hashCode() ?: 0).toLong()); bsig = mix(bsig, (fx.proposalTitle?.hashCode() ?: 0).toLong()) }
            val bm = memoBuild[r.path]
            if (bm != null && bm.sig == bsig) { out += bm.track; newBuildMemo[r.path] = bm; builtReused++; continue }
            val artistForCheck = tagOf(r) ?: artist.takeIf { it != UNKNOWN_ARTIST }
            val fromName = albumPattern(r.path, artist)
            val title = if (r.path in Store.userNamed) Names.light(File(r.path).nameWithoutExtension).ifEmpty { r.title }
            else if (fromName != null) Names.clean(fromName.second, artistForCheck, false)
            else Names.clean(File(r.path).nameWithoutExtension, artistForCheck, numberedHere)
                .ifBlank { Names.clean(r.title, artistForCheck, false) }
            val t = Track(
                r.id, r.path, title, artist, r.tag ?: "", r.album,
                r.albumId, r.durationMs, r.size, r.modified, manual,
                albumName = Store.trackAlbums[r.path] ?: albumOf(r.path, r.album, artist, apf),
                idScore = fx?.score ?: 100, idNote = fx?.note.orEmpty(), artistProposal = fx?.proposal, proposalTitle = fx?.proposalTitle
            )
            out += t
            newBuildMemo[r.path] = BuildMemo(bsig, t)
        }
        memoFix = newFixMemo; memoBuild = newBuildMemo; memoRule = scanRule
        scanBuildReused = builtReused
        scanNamesMs = System.currentTimeMillis() - s1
        return out
    }

    /** Verbesserter Interpret je Lied: [tag] = Interpret, wie er in der App gelten soll (null = keiner), mit Sicherheit und Grund. */
    private class Fix(val tag: String?, val score: Int, val note: String, val proposal: String?, val proposalTitle: String? = null)

    /** Ergebnis der Interpreten-Prüfung eines Liedes samt dem, wovon es abhing (Eingaben + Abfragen an die Interpreten-Liste). */
    private class FixMemo(val inSig: Long, val fix: Fix?, val deps: List<Identity.Dep>)

    private fun identityFixes(ctx: Context, raws: List<Raw>, old: Map<String, FixMemo>, memoOut: HashMap<String, FixMemo>): Map<String, Fix> {
        IdentityCheck.load(ctx)
        val known = Identity.Known(
            raws.mapNotNull { r -> r.tag?.takeIf { Identity.stripChannel(it) == null } } + Store.trackArtists.values + Store.folderArtists.values
        )
        val out = HashMap<String, Fix>()
        var reused = 0
        for (r in raws) {
            val folderSet = Store.folderArtists[File(r.path).parent.orEmpty()] != null
            val mb0 = IdentityCheck.of(r.path)
            var h = mix(1125899906842597L, r.path.hashCode().toLong())
            h = mix(h, r.title.hashCode().toLong()); h = mix(h, (r.tag?.hashCode() ?: 0).toLong())
            h = mix(h, (Store.trackArtists[r.path]?.hashCode() ?: 0).toLong()); h = mix(h, if (folderSet) 1L else 0L)
            if (mb0 != null) { h = mix(h, mb0.artist.hashCode().toLong()); h = mix(h, mb0.title.hashCode().toLong()); h = mix(h, mb0.score.toLong()); h = mix(h, mb0.key.hashCode().toLong()) }
            val o = old[r.path]
            val fm = if (o != null && o.inSig == h && known.holds(o.deps)) { reused++; o } else {
                val rec = ArrayList<Identity.Dep>()
                known.rec = rec
                val f = try { fixOf(r, known, folderSet) } finally { known.rec = null }
                FixMemo(h, f, rec)
            }
            memoOut[r.path] = fm
            fm.fix?.let { out[r.path] = it }
        }
        scanFixReused = reused
        return out
    }

    private fun fixOf(r: Raw, known: Identity.Known, folderSet: Boolean): Fix? {
        val fixed = Store.trackArtists[r.path]
        if (fixed != null) {
            // von dir gesetzt: bleibt – außer er stammt aus dem eigenen Namen und ist nach heutigen Regeln falsch
            // („God's promise“ aus „God's promise - Speed Up“, „Guitar Cover“, „Fallout 4 Soundtrack“): dann ein Vorschlag zum Prüfen
            return Identity.recheckFixed(fixed, r.tag, r.title, known)?.let { rc -> Fix(r.tag, rc.score, rc.reason, rc.artist, rc.title) }
        }
        if (r.tag == null && folderSet) return null          // Ordner-Zuordnung: bleibt
        val res = Identity.resolve(r.tag, r.title, File(r.path).nameWithoutExtension, known)
        var tag = if (res != null && res.score >= Identity.SURE) res.artist else r.tag
        var score = res?.score ?: 100
        var note = res?.reason.orEmpty()
        var proposal: String? = if (res != null && res.score < Identity.SURE) res.artist else null
        val weak = tag == null || (res != null && res.score < Identity.SURE)
        // nur Ergebnisse der neuen Prüfung („v2“: alle Mitwirkenden, Ordner-Hinweis) – alte werden neu geprüft
        val mb = IdentityCheck.of(r.path)?.takeIf { it.artist.isNotEmpty() && it.key.startsWith("v2|") }
        if (mb != null) {
            val same = Identity.compact(mb.artist).let { m -> val c = Identity.compact(tag.orEmpty()); m == c || (c.length >= 4 && (m.contains(c) || c.contains(m))) }
            when {
                same -> { score = maxOf(score, 99); note = listOf(note, "MusicBrainz bestätigt").filter { it.isNotEmpty() }.joinToString(" · "); proposal = null }
                weak && mb.score >= Identity.SURE -> {
                    tag = known[Identity.compact(mb.artist)] ?: mb.artist
                    score = mb.score; note = "MusicBrainz: ${mb.artist} (Titel und Länge passen)"; proposal = null
                }
                // anderer Interpret gefunden, aber der bisherige ist nicht schwach: nur Vorschlag zum Prüfen
                mb.score >= 80 -> { proposal = mb.artist; score = minOf(score, 100 - mb.score / 2); note = "MusicBrainz meint: ${mb.artist}" }
            }
        }
        if (res == null && mb == null) return null
        return Fix(tag, score, note, proposal)
    }

    private val ARTIST_DASH = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.{2,40}?)\\s+-\\s+\\S.*$")

    /** „Colin Hay - Overkill“ → „Colin Hay“ (nur ein Vorschlag, wenn kein Interpret bekannt ist). */
    fun guessArtistFromName(t: Track): String? {
        val base = Names.tidy(File(t.path).nameWithoutExtension).replace('_', ' ')
        val a = ARTIST_DASH.find(base)?.groupValues?.get(1)?.trim() ?: return null
        return a.takeIf { it.any { c -> c.isLetter() } }
    }

    private val ALBUM_IN_NAME = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.+?)\\s*\\((\\d{4})\\)\\s*-\\s*(.+?)\\s*-\\s*(.+)$")
    private val ALBUM_GENERIC = setOf("musik", "music", "download", "downloads", "unknown", "<unknown>", "audio", "songs", "lieder", "sdcard", "hiphop", "hip hop")

    /** Album eines Liedes: Dateiname „Interpret (Jahr) - Album - Titel“, sonst Tag/Ordner (wenn er nicht nur der Interpretenordner ist). */
    private val ALBUM_NUMBERED = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.+?)\\s+-\\s+(.+?)\\s+-\\s+\\d{1,2}\\s*[.\\-]?\\s*-?\\s*(.+)$")

    /** „Interpret (1993) - Album - Titel“ oder „Interpret - Album - 01 - Titel“ → (Album, Titel); nur wenn der Interpret stimmt. */
    fun albumPattern(path: String, artist: String): Pair<String, String>? {
        // „ - “ in Klammern trennt nie („Titel (featuring I - 20 and Young Buck)“ ist kein Album)
        val base = Names.maskBrackets(Names.tidy(File(path).nameWithoutExtension).replace('_', ' '))
        val ar = Names.fold(artist).filter { it.isLetterOrDigit() }
        if (ar.isEmpty()) return null
        fun same(x: String): Boolean {
            val a = Names.fold(x).filter { it.isLetterOrDigit() }
            return a.isNotEmpty() && (a == ar || a.contains(ar) || ar.contains(a))
        }
        ALBUM_IN_NAME.find(base)?.let { m ->
            if (same(m.groupValues[1])) return Names.unmask(m.groupValues[3].trim() + " (" + m.groupValues[2] + ")") to Names.unmask(m.groupValues[4].trim())
        }
        ALBUM_NUMBERED.find(base)?.let { m ->
            if (same(m.groupValues[1])) return Names.unmask(m.groupValues[2].trim()) to Names.unmask(m.groupValues[3].trim())
        }
        return null
    }

    fun albumOf(path: String, tagAlbum: String, artist: String, artistsInFolder: Int): String {
        val f = File(path)
        albumPattern(path, artist)?.let { return it.first }
        val a = tagAlbum.trim()
        if (a.isEmpty()) return ""
        val fa = Names.fold(a)
        if (fa in ALBUM_GENERIC || fa == Names.fold(artist)) return ""
        val folderName = Names.fold(f.parentFile?.name.orEmpty())
        // Album = bloß der Ordnername und im Ordner liegen viele verschiedene Interpreten → kein Album, nur eine Sammelablage
        if (fa == folderName && artistsInFolder >= 4) return ""
        return a
    }

    private class Raw(
        val id: Long, val path: String, val title: String, val tag: String?, val album: String,
        val albumId: Long, val durationMs: Long, val size: Long, val modified: Long
    )

    /** Titel-Zuordnung > Interpret im Tag > Ordner-Zuordnung > „Unbekannt“. */
    private fun effectiveArtist(path: String, tag: String?): Pair<String, Boolean> {
        Store.trackArtists[path]?.let { return it to true }
        if (tag != null) return tag to false
        val folder = File(path).parent.orEmpty()
        Store.folderArtists[folder]?.let { return it to true }
        return UNKNOWN_ARTIST to false
    }

    // ---------- Ansichten ----------

    fun byArtist(): Map<String, List<Track>> =
        Names.groupByArtist(tracks)

    fun byAlbum(): Map<String, List<Track>> =
        tracks.filter { it.album.isNotBlank() }.groupBy { it.album }.toSortedMap(String.CASE_INSENSITIVE_ORDER)

    /** [level]: 0 = Standardrichtung, 1 = umgekehrt, 2 = keine Sortierung. */
    fun sorted(list: List<Track>, by: SortBy, level: Int = 0): List<Track> {
        if (level >= 2) return list
        val asc = when (by) {
            SortBy.Title -> list.sortedBy { it.sortKey }
            SortBy.Artist -> list.sortedWith(compareBy({ it.artistKey }, { it.sortKey }))
            SortBy.Added -> list.sortedByDescending { it.modified }
            SortBy.Duration -> list.sortedByDescending { it.durationMs }
            SortBy.Plays -> list.sortedByDescending { Store.playCounts[it.path] ?: 0 }
        }
        return if (level == 1) asc.asReversed() else asc
    }

    /** Ordner mit Liedern ohne Interpret im Tag (oder mit deiner Zuordnung) – für die Einstellungen. */
    fun folders(): List<FolderInfo> {
        val out = ArrayList<FolderInfo>()
        for ((folder, list) in tracks.groupBy { it.folder }) {
            val unknown = list.count { it.tagArtist.isEmpty() && Store.trackArtists[it.path] == null }
            val assigned = Store.folderArtists[folder]
            if (unknown == 0 && assigned == null) continue
            val name = File(folder).name
            val suggestion = if (!isGenericFolder(name) && name.isNotBlank()) Names.cleanArtist(name) else null
            out += FolderInfo(folder, name, list.size, unknown, suggestion, assigned)
        }
        return out.sortedWith(compareByDescending<FolderInfo> { it.assigned == null }.thenByDescending { it.unknownCount })
    }

    // ---------- MediaItems (App und Android Auto) ----------

    fun mediaItem(t: Track, ctx: String): MediaItem {
        val b = MediaItem.Builder()
            .setMediaId("t:$ctx:${t.id}")
            .setUri(t.uri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title)
                    .setArtist(t.artist)
                    .setAlbumTitle(t.album)
                    .setArtworkUri(Uri.parse("content://de.musikplayer.app.art/${t.id}?c=" + (Store.trackCovers[t.path] ?: "0")))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
        clipConfig(t)?.let { b.setClippingConfiguration(it) }
        return b.build()
    }

    private fun clipConfig(t: Track): MediaItem.ClippingConfiguration? =
        Trim.clip(t)?.let { (s, e) -> MediaItem.ClippingConfiguration.Builder().setStartPositionMs(s).setEndPositionMs(e).build() }

    /**
     * Umbenannte Dateien bekommen vom Medienspeicher oft eine neue Kennung. Die laufende Warteschlange hat noch die alte –
     * hier steht, welche alte Kennung jetzt welche neue ist (sonst zeigt der Player das Lied mit dem alten Namen, bis man wechselt).
     */
    private val idAlias = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    /** Nach dem Umbenennen: neuer Pfad → alte Kennung (wird beim nächsten Einlesen in [idAlias] übertragen). */
    private val pendingAlias = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Verschoben/umbenannt (alter → neuer Pfad): alte Kennungen für die Warteschlange vormerken. */
    private fun noteAlias(moved: Map<String, String>) {
        if (moved.isEmpty()) return
        val byPath = allTracks.associateBy { it.path }
        for ((o, nw) in moved) {
            // schon einmal verschoben, aber noch nicht neu eingelesen (z. B. umbenennen, dann in den Interpreten-Ordner)
            val prev = pendingAlias.remove(o)
            if (prev != null) pendingAlias[nw] = prev else byPath[o]?.let { pendingAlias[nw] = resolveId(it.id) }
        }
    }

    /** Aktuelle Kennung zu einer (evtl. alten) Kennung aus der Warteschlange. */
    fun resolveId(id: Long): Long {
        var cur = id; var n = 0
        while (n++ < 5) cur = idAlias[cur] ?: return cur
        return cur
    }

    fun trackOf(item: MediaItem): Track? {
        val id = item.mediaId.substringAfterLast(':').toLongOrNull()?.let { resolveId(it) } ?: return null
        // auch gesperrte Lieder (z. B. aus einer Playlist gespielt) – sonst fehlen Menü, Cover-Angaben usw.
        return tracks.firstOrNull { it.id == id } ?: allTracks.firstOrNull { it.id == id }
    }

    /** Gleiches Lied, aber mit dem aktuellen Schnitt (Anfang/Ende ohne Stille). */
    fun reclip(item: MediaItem): MediaItem {
        val t = trackOf(item) ?: return item
        return item.buildUpon().setUri(t.uri()).setClippingConfiguration(clipConfig(t) ?: MediaItem.ClippingConfiguration.UNSET).build()
    }

    /** Liste für einen Kontext: "all", "a:<Interpret>", "g:<Genre>", "p:<Playlist-ID>". */
    fun tracksFor(context: String): List<Track> = when {
        context == "all" -> sorted(tracks, SortBy.Title)
        context.startsWith("a:") -> tracks.filter { it.artist == context.substring(2) }.sortedBy { it.sortKey }
        context.startsWith("g:") -> Genres.tracksOf(tracks, context.substring(2)).sortedBy { it.sortKey }
        context.startsWith("p:") -> {
            val byPath = allTracks.filterNot { Store.isBlocked(it) }.associateBy { it.path }
            Store.playlists.firstOrNull { it.id == context.substring(2) }?.trackPaths?.mapNotNull { byPath[it] }.orEmpty()
        }
        else -> emptyList()
    }

    /** Einträge einer Playlist mit ihrer Position in der gespeicherten Liste (fehlende Dateien entfallen). */
    fun playlistEntries(id: String): List<Pair<Int, Track>> {
        val byPath = allTracks.filterNot { Store.isBlocked(it) }.associateBy { it.path }
        val p = Store.playlists.firstOrNull { it.id == id } ?: return emptyList()
        return p.trackPaths.mapIndexedNotNull { i, path -> byPath[path]?.let { i to it } }
    }

    // ---------- Dateien ----------

    private fun safeName(s: String): String {
        val t = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.')
        return if (t.isEmpty()) "_" else t
    }

    private fun roots(ctx: Context): List<File> {
        val primary = Environment.getExternalStorageDirectory()
        val list = mutableListOf(primary)
        ctx.getExternalFilesDirs(null).filterNotNull().forEach { f ->
            val p = f.absolutePath
            val idx = p.indexOf("/Android/")
            if (idx > 0) {
                val base = File(p.substring(0, idx))
                if (list.none { it.absolutePath == base.absolutePath }) list += base
            }
        }
        return list
    }

    /** Wurzel des Speichers (intern oder SD-Karte), auf dem die Datei liegt. */
    /** Ordner des Liedes relativ zu „<Speicher>/Music/“ („2Pac/Album“; außerhalb von Music relativ zum Speicher). */
    fun musicDir(ctx: Context, path: String): String {
        val root = volumeRoot(ctx, path).path + "/"
        val parent = File(path).parent ?: return ""
        val rel = if ((parent + "/").startsWith(root)) (parent + "/").removePrefix(root).trimEnd('/') else File(parent).name
        return if (rel == "Music") "" else rel.removePrefix("Music/")
    }

    /** Eine Änderung aus „Ordnung“ (Abgleich): Lied dorthin legen, so benennen und diese Angaben setzen. */
    data class OrderMove(val t: Track, val dir: String, val name: String, val artist: String, val album: String, val title: String)
    data class OrderResult(val done: Int, val taken: Int, val failed: Int)

    /**
     * „Ordnung“ übernehmen: Datei nach „<Speicher>/Music/<dir>/<name>“ verschieben (gleicher Speicher), Titel/Interpret/Album
     * in die Datei schreiben (MP3) und in der App setzen. Belegte Namen bleiben, wo sie sind. Leere alte Ordner werden entfernt.
     */
    fun applyOrder(ctx: Context, items: List<OrderMove>): OrderResult {
        val map = LinkedHashMap<String, String>()
        var taken = 0; var failed = 0; var done = 0
        val oldDirs = HashSet<File>()
        val applied = ArrayList<Pair<String, OrderMove>>()
        for (m in items) {
            val src = File(m.t.path)
            if (!src.isFile) { failed++; continue }
            val dirRel = m.dir.split('/').filter { it.isNotBlank() }.joinToString("/") { safeName(it) }
            val dir = File(File(volumeRoot(ctx, m.t.path), "Music"), dirRel)
            val ext = src.extension
            val base = safeName(Names.fileBaseName(m.name.ifBlank { src.nameWithoutExtension }))
            val target = File(dir, if (ext.isEmpty()) base else "$base.$ext")
            var path = src.path
            if (target.path != src.path) {
                if (target.exists() && !target.path.equals(src.path, ignoreCase = true)) { taken++; continue }
                dir.mkdirs()
                val ok = src.renameTo(target) || try { src.copyTo(target); src.delete() } catch (e: Exception) { target.delete(); false }
                if (!ok) { failed++; continue }
                map[src.path] = target.path; path = target.path
                src.parentFile?.let { oldDirs += it }
            }
            Id3Tags.writeMp3(File(path), m.title.ifBlank { null }, m.artist.ifBlank { null }, m.album)
            applied += path to m
            done++
        }
        if (map.isNotEmpty()) Store.remapPaths(ctx, map)
        for ((path, m) in applied) {
            if (m.artist.isNotBlank() && m.artist != m.t.artist) Store.setTrackArtist(ctx, path, m.artist)
            if (m.album.isNotBlank()) { Store.setNoAlbum(ctx, listOf(path), false); Store.setAlbum(ctx, listOf(path), m.album) }
            else if (m.t.albumName.isNotBlank()) Store.setNoAlbum(ctx, listOf(path), true)
        }
        for (d in oldDirs) if (d.listFiles()?.isEmpty() == true) d.delete()
        noteAlias(map)
        rescan(ctx, map.keys.toList() + map.values.toList() + applied.map { it.first })
        return OrderResult(done, taken, failed)
    }

    fun volumeRoot(ctx: Context, path: String): File =
        roots(ctx).firstOrNull { path.startsWith(it.path + "/") } ?: Environment.getExternalStorageDirectory()

    private fun uniqueTarget(dir: File, name: String): File {
        var t = File(dir, name)
        if (!t.exists()) return t
        val dot = name.lastIndexOf('.')
        val base = if (dot <= 0) name else name.substring(0, dot)
        val ext = if (dot <= 0) "" else name.substring(dot)
        var n = 1
        while (t.exists()) {
            t = File(dir, "$base ($n)$ext")
            n++
        }
        return t
    }

    /**
     * Was Syncthing in den gemeinsamen Ordner gelegt (oder daraus gelöscht) hat, kennt Androids Medien-Datenbank oft nicht –
     * dann fehlen die Lieder in der App. Hier den Ordner durchgehen und Neues/Fehlendes nachmelden. Ergebnis: (neu, weg).
     */
    /** Dateien, die die Medien-Datenbank nicht aufnimmt (kaputt, kein Musiktyp …): einmal gemerkt, danach nie wieder als „neu“ gemeldet. Schlüssel: Pfad|Größe|Änderung. */
    private val unindexable: MutableSet<String> by lazy {
        val f = File(appContext?.filesDir, "unindexable.txt")
        (try { if (f.isFile) f.readLines().toHashSet() else HashSet() } catch (e: Exception) { HashSet<String>() })
    }
    private fun fileKey(p: String): String { val f = File(p); return "$p|${f.length()}|${f.lastModified()}" }
    /** Pfade, die der letzte [indexFolder]-Lauf als neu gefunden hat. */
    @Volatile var lastFresh: List<String> = emptyList()
    /** Nach dem Neuladen: welche der gefundenen Dateien sind trotzdem nicht in der Bibliothek? Die werden verworfen (gemerkt). Gibt die Zahl zurück. */
    fun dropUnindexable(): Int {
        val have = allTracks.map { it.path }.toHashSet()
        val bad = lastFresh.filter { it !in have }
        lastFresh = emptyList()
        if (bad.isEmpty()) return 0
        synchronized(unindexable) {
            bad.forEach { unindexable += fileKey(it) }
            try { File(appContext?.filesDir, "unindexable.txt").writeText(unindexable.joinToString("\n")) } catch (e: Exception) { }
        }
        return bad.size
    }

    fun indexFolder(ctx: Context, root: File, progress: (Int, Int) -> Unit = { _, _ -> }): Pair<Int, Int> {
        if (!root.isDirectory) return 0 to 0
        val audio = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "mka")
        val known = allTracks.map { it.path }.toHashSet()
        val fresh = root.walkTopDown()
            .onEnter { d -> d == root || !d.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in audio && it.path !in known }
            .map { it.path }.filter { synchronized(unindexable) { fileKey(it) !in unindexable } }.toList()
        lastFresh = fresh
        val gone = allTracks.filter { it.path.startsWith(root.path + "/") && !File(it.path).exists() }.map { it.path }
        // in Häppchen, damit die Medien-Datenbank nicht überläuft
        val all = fresh + gone
        var done = 0
        all.chunked(200).forEach { rescan(ctx, it); done += it.size; progress(done, all.size) }
        return fresh.size to gone.size
    }

    /** Medien-Datenbank für die Pfade aktualisieren (auch gelöschte/verschobene) und kurz warten. */
    fun rescan(ctx: Context, paths: List<String>, progress: ((String, Int, Int) -> Unit)? = null) {
        if (paths.isEmpty()) return
        // in Blöcken, damit große Mengen (z. B. 1800 Umbenennungen) nicht an einer festen Wartezeit hängen
        val chunks = paths.chunked(200)
        var done = 0
        for (c in chunks) {
            val latch = CountDownLatch(c.size)
            MediaScannerConnection.scanFile(ctx, c.toTypedArray(), null) { _, _ -> latch.countDown() }
            latch.await(20, TimeUnit.SECONDS)
            done += c.size
            progress?.invoke("Medienspeicher wird aktualisiert …", done, paths.size)
        }
    }

    /** Titel, die per Zuordnung einen Interpreten haben, aber noch nicht in „<Speicher>/Music/<Interpret>“ liegen. */
    fun sortCandidates(): List<Track> = tracks.filter {
        it.manual && it.artist != UNKNOWN_ARTIST &&
            !inArtistTree(it)
    }

    /** Liegt die Datei schon im Interpreten-Ordner (oder einem Unterordner, z. B. Album)? Dann wird sie nie verschoben. */
    fun inArtistTree(t: Track): Boolean {
        if (t.artist == UNKNOWN_ARTIST) return false
        // mehrere Interpreten: die Datei liegt einmal, im Ordner eines von ihnen (normal des ersten) – keine Kombi-Ordner, keine Kopien
        val parts = Names.artistParts(t.artist).map { safeName(it) }   // ein Kombi-Ordner „A; B“ zählt nicht als einsortiert
        return File(t.path).parent.orEmpty().split('/').any { seg -> parts.any { it.equals(seg, ignoreCase = true) } }
    }

    /** Ordnername für das Einsortieren: bei mehreren Interpreten der erste („A; B“ → „A“). */
    fun artistFolderName(artist: String): String = safeName(Names.artistParts(artist).first())

    data class MoveResult(val moved: Int, val failed: Int, val map: Map<String, String>)

    /**
     * Verschiebt Dateien in „<Speicher>/Music/<Interpret>/“ – auf demselben Speicher (SD-Karte bleibt SD-Karte).
     * Danach werden Playlists und Zuordnungen auf die neuen Pfade umgestellt.
     */
    fun sortIntoArtistFolders(ctx: Context, list: List<Track>): MoveResult {
        val map = LinkedHashMap<String, String>()
        var failed = 0
        for (t in list) {
            if (t.artist == UNKNOWN_ARTIST || inArtistTree(t)) continue
            val src = File(t.path)
            if (!src.isFile) continue
            val dir = File(File(volumeRoot(ctx, t.path), "Music"), artistFolderName(t.artist))
            if (src.parentFile?.absolutePath == dir.absolutePath) continue
            dir.mkdirs()
            val target = uniqueTarget(dir, src.name)
            val ok = src.renameTo(target) || try {
                src.copyTo(target)
                src.delete()
            } catch (e: Exception) {
                target.delete()
                false
            }
            if (ok) map[t.path] = target.path else failed++
        }
        Store.remapPaths(ctx, map)
        noteAlias(map)
        rescan(ctx, map.keys.toList() + map.values.toList())
        return MoveResult(map.size, failed, map)
    }

    /** Ein Kombi-Ordner im Musikordner („A; B“, „A feat. B“ …) und wohin seine Lieder sollen (Ordner des ersten Interpreten). */
    class Combo(val dir: File, val target: File, val tracks: List<Track>)

    /** Kombi-Ordner finden: Interpreten-Ordner direkt unter „Music“, deren Name mehrere Interpreten enthält. */
    fun comboFolders(ctx: Context): List<Combo> {
        Names.groupByArtist(allTracks)   // Einzelinterpreten bekannt machen (für „&“, „,“ …)
        val out = LinkedHashMap<String, Triple<File, File, MutableList<Track>>>()
        for (t in allTracks) {
            val music = File(volumeRoot(ctx, t.path), "Music")
            val rel = t.path.removePrefix(music.path + "/").takeIf { it != t.path } ?: continue
            val seg = rel.substringBefore('/', "").takeIf { it.isNotEmpty() && rel.contains('/') } ?: continue
            val parts = Names.artistParts(seg)
            if (parts.size < 2) continue
            val target = File(music, safeName(parts.first()))
            out.getOrPut(File(music, seg).path) { Triple(File(music, seg), target, ArrayList()) }.third += t
        }
        return out.values.map { Combo(it.first, it.second, it.third) }.sortedByDescending { it.tracks.size }
    }

    /**
     * Kombi-Ordner auflösen: Dateien samt Unterordnern (Alben) in den Ordner des ersten Interpreten verschieben. Playlists, Höranzahl,
     * Messwerte, Schnitte … ziehen mit (remapPaths, auch für den PC). Belegte Namen bekommen einen freien Namen. Leere Ordner werden entfernt.
     */
    fun mergeComboFolders(ctx: Context, list: List<Combo>): MoveResult {
        val map = LinkedHashMap<String, String>()
        var failed = 0
        for (c in list) for (t in c.tracks) {
            val src = File(t.path)
            if (!src.isFile) continue
            val sub = src.parentFile!!.path.removePrefix(c.dir.path).trimStart('/')
            val dir = if (sub.isEmpty()) c.target else File(c.target, sub)
            dir.mkdirs()
            val target = uniqueTarget(dir, src.name)
            val ok = src.renameTo(target) || try { src.copyTo(target); src.delete() } catch (e: Exception) { target.delete(); false }
            if (ok) map[t.path] = target.path else failed++
        }
        for (c in list) deleteEmptyDirs(c.dir)
        Store.remapPaths(ctx, map)
        noteAlias(map)
        rescan(ctx, map.keys.toList() + map.values.toList())
        return MoveResult(map.size, failed, map)
    }

    /** Rückgängig: Dateien an ihren alten Ort zurück (Ordner werden wieder angelegt). */
    fun moveBack(ctx: Context, map: Map<String, String>): Int {
        val back = LinkedHashMap<String, String>()
        for ((from, to) in map) {
            val src = File(to); val dst = File(from)
            if (!src.isFile || dst.exists()) continue
            dst.parentFile?.mkdirs()
            if (src.renameTo(dst) || try { src.copyTo(dst); src.delete() } catch (e: Exception) { false }) back[to] = from
        }
        for (to in map.values) File(to).parentFile?.let { deleteEmptyDirs(it) }
        Store.remapPaths(ctx, back)
        noteAlias(back)
        rescan(ctx, back.keys.toList() + back.values.toList())
        return back.size
    }

    private fun deleteEmptyDirs(d: File) {
        if (!d.isDirectory) return
        d.listFiles()?.filter { it.isDirectory }?.forEach { deleteEmptyDirs(it) }
        if (d.listFiles()?.isEmpty() == true) d.delete()
    }

    /**
     * Album aufheben: Lieder aus „…/Interpret/Album/“ eine Ebene hoch nach „…/Interpret/“ schieben (nur wenn sie in einem
     * Unterordner des Interpreten-Ordners liegen) und das Album entfernen – auch das aus dem Tag. Belegte Namen bleiben,
     * wo sie sind („Name schon vergeben“). Leere Album-Ordner werden gelöscht.
     */
    fun dissolveAlbum(ctx: Context, list: List<Track>): MoveResult {
        val map = LinkedHashMap<String, String>()
        var failed = 0
        val dirs = HashSet<File>()
        for (t in list) {
            val src = File(t.path)
            val albumDir = src.parentFile ?: continue
            val artistDir = albumDir.parentFile ?: continue
            // nur echte Album-Unterordner eines Interpreten-Ordners
            val ar = Names.fold(t.artist).filter { it.isLetterOrDigit() }
            val dn = Names.fold(artistDir.name).filter { it.isLetterOrDigit() }
            if (ar.isEmpty() || dn != ar) continue
            val target = File(artistDir, src.name)
            if (target.exists()) { failed++; continue }
            if (src.renameTo(target)) { map[t.path] = target.path; dirs += albumDir } else failed++
        }
        if (map.isNotEmpty()) Store.remapPaths(ctx, map)
        // leere Album-Ordner wegräumen (nur wenn wirklich nichts mehr drin ist)
        for (d in dirs) if (d.listFiles()?.isEmpty() == true) d.delete()
        val paths = list.map { map[it.path] ?: it.path }
        Store.setNoAlbum(ctx, paths, true)
        noteAlias(map)
        rescan(ctx, map.keys.toList() + map.values.toList())
        return MoveResult(map.size, failed, map)
    }

    /** „Album aufheben“ rückgängig: Dateien zurück in den Album-Ordner, Album wieder wie vorher. */
    fun undoDissolve(ctx: Context, map: Map<String, String>, paths: List<String>) {
        val back = LinkedHashMap<String, String>()
        for ((from, to) in map) {
            val cur = File(to); val dst = File(from)
            dst.parentFile?.mkdirs()
            if (!dst.exists() && cur.renameTo(dst)) back[to] = from
        }
        if (back.isNotEmpty()) Store.remapPaths(ctx, back)
        Store.setNoAlbum(ctx, paths.map { back[it] ?: it }, false)
        noteAlias(back)
        rescan(ctx, back.keys.toList() + back.values.toList())
    }

    // ---------- Dateinamen übernehmen ----------

    /** Dateiname so, wie das Lied in der App heißt (bereinigter Titel + alte Endung). */
    fun proposedFileName(t: Track): String {
        val ext = File(t.path).extension
        return Names.fileBaseName(t.title) + if (ext.isEmpty()) "" else ".$ext"
    }

    /** Lieder, deren Dateiname vom Namen in der App abweicht. */
    /** Vorschlag sieht ungewöhnlich aus (offene Klammer, Strich am Anfang, viel Text weg) → „⚠ Prüfen“, nicht bei „Alle übernehmen“. */
    fun proposalUnsure(t: Track): Boolean =
        Names.unsure(t.fileName.substringBeforeLast('.'), proposedFileName(t).substringBeforeLast('.'))

    fun renameCandidates(): List<Track> = tracks.filter {
        val f = File(it.path)
        // Syncthing-Konfliktkopien nicht umbenennen – die gehören unter „Duplikate“ aufgeräumt
        if (f.name.contains(".sync-conflict-", ignoreCase = true)) return@filter false
        val plain = Names.unstamp(f.name)
        // Hausstempel „~2“ zählt nicht als Unterschied – außer der Name ohne Stempel ist inzwischen frei
        plain != proposedFileName(it) || (plain != f.name && !File(f.parentFile, plain).exists())
    }

    data class RenameResult(val renamed: Int, val failed: Int, val skipped: Int, val map: Map<String, String> = emptyMap(), val taken: Int = 0)

    /**
     * Gibt es im Ordner des Liedes schon eine andere Datei mit diesem Namen? Dann bekommt die Datei den Hausstempel
     * („Titel ~2“), der in der App überall ausgeblendet ist. Die Oberfläche zeigt das nur als Hinweis.
     */
    fun nameTaken(t: Track, base: String): Boolean {
        val src = File(t.path)
        val dir = src.parentFile ?: return false
        val ext = src.extension
        val name = Names.fileBaseName(base) + if (ext.isEmpty()) "" else ".$ext"
        if (name.equals(src.name, ignoreCase = true)) return false
        return File(dir, name).exists()
    }

    /** Benennt Dateien um (Titel, neuer Name ohne Endung). Playlists und Zuordnungen ziehen mit. */
    fun renameFiles(ctx: Context, items: List<Pair<Track, String>>, progress: ((String, Int, Int) -> Unit)? = null): RenameResult {
        val map = LinkedHashMap<String, String>()
        var failed = 0
        var skipped = 0
        val taken = 0
        for ((i, pair) in items.withIndex()) {
            val (t, base) = pair
            if (progress != null && (i % 10 == 0 || i == items.size - 1)) progress("Dateien werden umbenannt …", i + 1, items.size)
            val src = File(t.path)
            val dir = src.parentFile
            if (!src.isFile || dir == null) { failed++; continue }
            val ext = src.extension
            var name = Names.fileBaseName(base) + if (ext.isEmpty()) "" else ".$ext"
            if (name == src.name) { skipped++; continue }
            // Name schon vergeben (z. B. „Interstellar“ von einem anderen Interpreten): Hausstempel „~2“, „~3“ …
            if (!name.equals(src.name, ignoreCase = true) && File(dir, name).exists()) {
                val plainBase = name.substringBeforeLast('.').takeIf { ext.isNotEmpty() } ?: name
                var n = 2
                while (n < 1000) {
                    val c = Names.stamped(plainBase, ext, n)
                    if (c.equals(src.name, ignoreCase = true) || !File(dir, c).exists()) { name = c; break }
                    n++
                }
                if (name == src.name) { skipped++; continue }
            }
            var target: File
            val ok: Boolean
            if (name.equals(src.name, ignoreCase = true)) {
                // nur Groß-/Kleinschreibung: auf FAT/exFAT (SD-Karte) über einen Zwischennamen
                target = File(dir, name)
                val tmp = File(dir, "." + System.nanoTime() + ".tmp")
                ok = src.renameTo(tmp) && (tmp.renameTo(target) || run { tmp.renameTo(src); false })
            } else {
                target = File(dir, name)
                if (target.exists()) { failed++; continue }
                ok = src.renameTo(target)
            }
            if (ok) map[t.path] = target.path else failed++
        }
        progress?.invoke("Playlists und Zuordnungen werden angepasst …", items.size, items.size)
        Store.remapPaths(ctx, map)
        noteAlias(map)
        rescan(ctx, map.keys.toList() + map.values.toList(), progress)
        return RenameResult(map.size, failed, skipped, map, taken)
    }

    /**
     * „Löschen“ in der App: Dateien kommen in den Papierkorb (30 Tage wiederherstellbar, siehe [Trash]).
     * Gibt die Anzahl der verschobenen Dateien zurück.
     */
    fun deleteFiles(ctx: Context, list: List<Track>): Int = Trash.moveToTrash(ctx, list).size
}


/** Erklärung zum roten ⚠ „Prüfen“ bei Namensvorschlägen – Tippen auf das ⚠ öffnet sie. */
@androidx.compose.runtime.Composable
fun UnsureDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text("⚠ Vorschlag prüfen") },
        text = {
            androidx.compose.material3.Text(
                "Der Namensvorschlag sieht ungewöhnlich aus: z. B. eine offene Klammer, ein Strich am Anfang oder viel Text, der weggefallen wäre. " +
                    "Vielleicht stimmt der Titel in der App nicht – oder der Dateiname war besser. Bitte erst ansehen, bevor du übernimmst. " +
                    "Bei „Alle übernehmen“ werden solche Vorschläge nicht mit angewendet."
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { androidx.compose.material3.Text("OK") } }
    )
}
