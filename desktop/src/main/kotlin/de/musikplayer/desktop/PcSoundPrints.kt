package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Klang-IDs der Lieder im Musikordner (siehe [SoundId], gleiche Berechnung wie am Handy). Einmal im Hintergrund berechnet
 * und in %APPDATA%\Musikplayer\soundprints.bin gemerkt. Das Handy holt sie sich beim Abgleich ([write]) und erkennt
 * damit gleiche Lieder am Ton – egal, wie sie hier oder dort heißen.
 */
object PcSoundPrints {
    class Entry(val size: Long, val modified: Long, val key: String?, val fp: IntArray)

    private val map = ConcurrentHashMap<String, Entry>()
    private val file = File(Prefs.dir, "soundprints.bin")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var loaded = false

    var info by mutableStateOf<String?>(null)
        private set
    /** Für die Anzeige im Abgleich: alle Lieder, davon mit Klang-ID (auch fehlgeschlagene), davon ohne. */
    var total by mutableStateOf(-1)
        private set
    var done by mutableStateOf(0)
    /** Nur das, was in diesem Durchgang noch zu berechnen war (nicht die ganze Bibliothek). */
    var batchTotal by mutableStateOf(0)
    var batchDone by mutableStateOf(0)
        private set
    var failed by mutableStateOf(0)
        private set
    /** In diesem Durchgang selbst berechnet bzw. vom Smartphone übernommen (für die gemeinsame Anzeige). */
    var computedRun by mutableStateOf(0)
        private set
    var adoptedRun by mutableStateOf(0)
        private set
    var running by mutableStateOf(false)
        private set

    /** Stand neu zählen. */
    fun count() {
        load()
        val all = PcLibrary.tracks
        var ok = 0; var bad = 0
        for (t in all) { val e = of(t) ?: continue; if (e.fp.isEmpty()) bad++ else ok++ }
        total = all.size; done = ok + bad; failed = bad
    }

    /** Lieder, bei denen die Klang-ID nicht möglich war (Datei nicht lesbar) – zum Anzeigen. */
    fun failedTracks(): List<PcTrack> { load(); return PcLibrary.tracks.filter { of(it)?.fp?.isEmpty() == true } }

    /** Lieder ohne Klang-ID nochmal versuchen. */
    fun retryFailed() {
        map.entries.removeAll { it.value.fp.isEmpty() }
        start()
    }

    fun of(t: PcTrack): Entry? = map[t.rel]?.takeIf { it.size == t.size && it.modified == t.modified }

    fun remap(from: String, to: String) { map.remove(from)?.let { map[to] = it }; PcSoundFeels.remap(from, to) }

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        if (!file.isFile) return
        try {
            DataInputStream(file.inputStream().buffered(1 shl 16)).use { inp ->
                if (inp.readInt() != SoundId.VERSION) return
                repeat(inp.readInt()) {
                    val rel = inp.readUTF(); val size = inp.readLong(); val mod = inp.readLong()
                    val key = inp.readUTF().ifEmpty { null }
                    val fp = IntArray(inp.readInt()) { inp.readInt() }
                    map[rel] = Entry(size, mod, key, fp)
                }
            }
        } catch (e: Exception) { }
    }

    @Synchronized
    private fun save() {
        val tmp = File(file.path + ".tmp")
        try {
            DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { out ->
                out.writeInt(SoundId.VERSION)
                val list = map.entries.toList()
                out.writeInt(list.size)
                for ((rel, e) in list) {
                    out.writeUTF(rel); out.writeLong(e.size); out.writeLong(e.modified); out.writeUTF(e.key ?: "")
                    out.writeInt(e.fp.size); for (v in e.fp) out.writeInt(v)
                }
            }
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (e: Exception) { tmp.delete() }
    }

    /** Fehlende Klang-IDs im Hintergrund berechnen (nach jedem Einlesen des Musikordners). */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            load()
            val tracks = PcLibrary.tracks
            // Klang-IDs nach Ton-Schlüssel merken: umbenannte, verschobene oder neu getaggte Dateien haben denselben Ton – übernehmen statt neu berechnen
            val byKey = HashMap<String, Pair<String, Entry>>()
            for ((r, e) in map) { val k = e.key; if (k != null && e.fp.isNotEmpty()) byKey[k] = r to e }
            reuseByKey(tracks.filter { of(it) == null }, byKey)
            val todo = tracks.filter { of(it) == null }.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
            total = tracks.size
            failed = tracks.count { of(it)?.fp?.isEmpty() == true }
            done = tracks.size - todo.size
            running = todo.isNotEmpty()
            batchTotal = todo.size; batchDone = 0; computedRun = 0; adoptedRun = 0
            var dirty = 0
            adoptShared(todo)
            for ((i, t) in todo.withIndex()) {
                if (!isActive) break
                // Laufend teilen: alle 50 Lieder Eigenes in den Sync-Ordner legen und übernehmen, was das Smartphone inzwischen hat
                // (der PC arbeitet von vorn, das Smartphone von hinten – so treffen sie sich in der Mitte)
                if (i > 0 && i % 50 == 0) { flushShared(); adoptShared(todo.drop(i)) }
                if (of(t) != null) { done++; batchDone++; continue }   // inzwischen vom anderen Gerät geliefert
                PcTasks.gate()
                if (!isActive) break
                if (i % 5 == 0) info = "Klang-IDs ${tracks.size - todo.size + i} von ${tracks.size}"
                val f = PcLibrary.fileOf(t) ?: continue
                val key = SoundId.audioKey(f)
                val x = try { samples(f, t.durationMs) } catch (e: Throwable) { null }
                val fp = x?.let { SoundId.compute(it) } ?: IntArray(0)
                // gleich mit: das Klangprofil für die Vorschläge (aus demselben Ausschnitt)
                if (x != null) try { PcSoundFeels.put(t.rel, t.size, SoundFeel.compute(x)) } catch (e: Throwable) { }
                val entry = Entry(t.size, t.modified, key, fp)
                map[t.rel] = entry
                computedRun++
                done++; batchDone++
                if (fp.isEmpty()) failed++
                if (++dirty >= 40) { save(); dirty = 0 }
            }
            save()
            PcSoundFeels.flush()
            flushShared()
            info = null
            running = false
            // neue Klang-IDs: Duplikate neu suchen (für die Glocke)
            if (computedRun + adoptedRun > 0) PcDupes.scan()
        }
    }

    private fun reuseByKey(todo: List<PcTrack>, byKey: Map<String, Pair<String, Entry>>) {
        if (todo.isEmpty() || byKey.isEmpty()) return
        var n = 0
        for (t in todo) {
            val f = PcLibrary.fileOf(t) ?: continue
            val k = SoundId.audioKey(f) ?: continue
            val (oldRel, e) = byKey[k] ?: continue
            map[t.rel] = Entry(t.size, t.modified, k, e.fp); n++
            try { PcSoundFeels.carry(oldRel, t.rel, t.size) } catch (ex: Exception) { }
        }
        if (n > 0) { adoptedRun += n; save(); PcSoundFeels.flush() }
    }

    /**
     * Klang-ID einer Datei übernehmen, die gleich unter [rel] in die Bibliothek kommt (im Eingang schon berechnet) –
     * so hat sie ihre ID, bevor Syncthing sie ans Handy gibt, und niemand rechnet sie nochmal.
     */
    fun adopt(rel: String, size: Long, modified: Long, key: String?, fp: IntArray) {
        if (fp.isEmpty()) return
        load()
        val e = Entry(size, modified, key, fp)
        map[rel] = e
    }

    /**
     * Neue Klang-IDs in den Sync-Ordner schreiben („.musikplayer/ids/<PC>-<Zeit>.bin“) – das Handy übernimmt sie von dort und
     * muss sie nicht selbst berechnen. Immer nur die neuen (eine kleine Datei je Schub), alte Schübe werden nach 60 Tagen gelöscht.
     */
    fun flushShared() {
        load()
        val d = PcShared.dir()?.let { File(it, "ids") } ?: return
        try {
            d.mkdirs()
            // Alles, was noch in keiner Datei steht – auch wiedererkannte, übernommene oder vor einem App-Ende berechnete
            val have = published(d)
            val list = map.entries.filter { (rel, e) -> !rel.startsWith("@") && e.fp.isNotEmpty() && "${rel.lowercase()}|${e.size}" !in have }
            if (list.isEmpty()) return
            val f = File(d, "${Prefs.pcId}-${System.currentTimeMillis()}.bin")
            val tmp = File(d, f.name + ".tmp")
            DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { o ->
                o.writeInt(SoundId.VERSION)
                o.writeInt(list.size)
                for ((rel, e) in list) { o.writeUTF(rel); o.writeLong(e.size); o.writeUTF(e.key ?: ""); o.writeInt(e.fp.size); for (v in e.fp) o.writeInt(v) }
            }
            if (!tmp.renameTo(f)) { tmp.delete(); return }
            TransferLog.add("Klang-IDs fürs Smartphone bereitgestellt", list.size)
            val old = System.currentTimeMillis() - 60L * 86_400_000L
            d.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
        } catch (e: Exception) { }
    }

    /** „Pfad|Größe“ aller Klang-IDs, die schon im Sync-Ordner liegen. */
    private fun published(d: File): HashSet<String> {
        val out = HashSet<String>()
        for (f in d.listFiles { f -> f.name.endsWith(".bin") }.orEmpty()) try {
            DataInputStream(f.inputStream().buffered(1 shl 16)).use { inp ->
                if (inp.readInt() != SoundId.VERSION) return@use
                repeat(inp.readInt()) {
                    val rel = inp.readUTF(); val size = inp.readLong(); inp.readUTF()
                    repeat(inp.readInt()) { inp.readInt() }
                    out += "${rel.lowercase()}|$size"
                }
            }
        } catch (e: Exception) { }
        return out
    }

    /**
     * Klang-IDs, die das Smartphone berechnet und in den Sync-Ordner gelegt hat („.musikplayer/ids/<Gerät>-<Zeit>.bin“):
     * übernehmen, wenn Pfad und Größe passen – dann rechnet der PC diese Lieder nicht selbst. Jede Datei wird nur einmal gelesen.
     */
    private fun adoptShared(todo: List<PcTrack>) {
        val want = todo.filter { of(it) == null }.associateBy { it.rel.lowercase() }
        if (want.isEmpty()) return
        val d = PcShared.dir()?.let { File(it, "ids") } ?: return
        val files = d.listFiles { f -> f.isFile && f.name.endsWith(".bin") && !f.name.startsWith(Prefs.pcId + "-") } ?: return
        var n = 0
        for (f in files.sortedBy { it.name }) try {
            DataInputStream(f.inputStream().buffered(1 shl 16)).use { inp ->
                if (inp.readInt() != SoundId.VERSION) return@use
                repeat(inp.readInt()) {
                    val rel = inp.readUTF(); val size = inp.readLong(); val key = inp.readUTF().ifEmpty { null }
                    val fp = IntArray(inp.readInt()) { inp.readInt() }
                    val t = want[rel.lowercase()]
                    if (t != null && t.size == size && fp.isNotEmpty() && of(t) == null) { map[t.rel] = Entry(t.size, t.modified, key, fp); n++ }
                }
            }
        } catch (e: Exception) { }
        if (n > 0) { adoptedRun += n; save(); TransferLog.add("Klang-IDs vom Smartphone", n) }
    }

    /** Fingerabdruck einer beliebigen Datei (z. B. im Eingang); leer = ging nicht. */
    internal fun fingerprint(f: File, durationMs: Long): IntArray = try { decode(f, durationMs) } catch (e: Throwable) { null } ?: IntArray(0)

    /** Alle Lieder der Bibliothek mit fertiger Klang-ID. */
    internal fun known(): List<Pair<PcTrack, Entry>> { load(); return PcLibrary.tracks.mapNotNull { t -> of(t)?.let { t to it } } }

    /** 45 s Ton ab [SoundId.startMs] über FFmpeg dekodieren und den Fingerabdruck bilden. */
    private fun decode(f: File, durationMs: Long): IntArray? = samples(f, durationMs)?.let { SoundId.compute(it) }

    /** 45 s Ton ab [SoundId.startMs] über FFmpeg (als Mono, Fließkomma) in [SoundId.RATE] – für Klang-ID und Klangprofil. */
    internal fun samples(f: File, durationMs: Long): FloatArray? {
        val g = FFmpegFrameGrabber(f)
        try {
            g.sampleMode = FrameGrabber.SampleMode.FLOAT
            g.audioChannels = 1
            g.start()
            val start = SoundId.startMs(durationMs)
            if (start > 0) g.setTimestamp(start * 1000L)
            val b = SoundId.Builder(g.sampleRate.coerceAtLeast(8000))
            var buf = FloatArray(0)
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                val fr = g.grabSamples() ?: break
                val planes = fr.samples ?: continue
                if (planes.isEmpty()) continue
                val ch = fr.audioChannels.coerceAtLeast(1)
                val p0 = planes[0]
                val n: Int
                when (p0) {
                    is FloatBuffer -> {
                        n = if (planes.size > 1) p0.remaining() else p0.remaining() / ch
                        if (buf.size < n) buf = FloatArray(n)
                        for (i in 0 until n) {
                            var s = 0f
                            if (planes.size > 1) { for (c in planes.indices) s += (planes[c] as FloatBuffer).get((planes[c] as FloatBuffer).position() + i); s /= planes.size }
                            else { for (c in 0 until ch) s += p0.get(p0.position() + i * ch + c); s /= ch }
                            buf[i] = s
                        }
                    }
                    is ShortBuffer -> {
                        n = if (planes.size > 1) p0.remaining() else p0.remaining() / ch
                        if (buf.size < n) buf = FloatArray(n)
                        for (i in 0 until n) {
                            var s = 0f
                            if (planes.size > 1) { for (c in planes.indices) s += (planes[c] as ShortBuffer).get((planes[c] as ShortBuffer).position() + i); s /= planes.size }
                            else { for (c in 0 until ch) s += p0.get(p0.position() + i * ch + c); s /= ch }
                            buf[i] = s / 32768f
                        }
                    }
                    else -> continue
                }
                if (!b.feed(buf, n)) break
            }
            return b.samples()
        } finally { try { g.stop(); g.release() } catch (e: Exception) { } }
    }

    /** Für das Handy: alle vorhandenen Klang-IDs als Binärdaten (Version, Anzahl, je Lied: Id, Schlüssel, Fingerabdruck). */
    fun write(out: OutputStream) {
        load()
        val list = PcLibrary.tracks.mapNotNull { t -> of(t)?.let { t.id to it } }
        DataOutputStream(out.buffered(1 shl 16)).use { o ->
            o.writeInt(SoundId.VERSION)
            o.writeInt(list.size)
            for ((id, e) in list) { o.writeLong(id); o.writeUTF(e.key ?: ""); o.writeInt(e.fp.size); for (v in e.fp) o.writeInt(v) }
        }
    }
}
