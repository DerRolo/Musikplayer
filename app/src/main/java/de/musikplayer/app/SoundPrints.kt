package de.musikplayer.app

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/**
 * Klang-IDs aller Lieder auf dem Handy (siehe [SoundId]): Ton-Schlüssel + Klang-Fingerabdruck. Werden einmal im
 * Hintergrund berechnet (je Lied ca. 0,5 s) und in filesDir/soundprints.bin gemerkt; neu nur, wenn sich die Datei ändert.
 * Genutzt vom Abgleich mit dem PC und beim Übernehmen im Jam: gleiche Lieder werden am Ton erkannt, egal wie sie heißen.
 */
object SoundPrints {
    class Entry(val size: Long, val modified: Long, val key: String?, val fp: IntArray)

    private val map = ConcurrentHashMap<String, Entry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var loaded = false
    @Volatile private var dirty = 0

    /** Fortschritt für die Anzeige (null = nichts zu tun). */
    var info by mutableStateOf<String?>(null)
        private set
    var tick by mutableIntStateOf(0)
        private set

    /** Für die Anzeige in Optionen › Meine Geräte: alle Lieder, davon mit Klang-ID, davon ohne (Berechnung fehlgeschlagen). */
    var total by mutableIntStateOf(-1)
        private set
    var done by mutableIntStateOf(0)
        private set
    /** Nur der aktuelle Durchgang (was noch fehlte) – für Benachrichtigung und Anzeige „noch N von M“. */
    var batchTotal by mutableIntStateOf(0)
        private set
    var batchDone by mutableIntStateOf(0)
        private set
    val remaining: Int get() = (batchTotal - batchDone).coerceAtLeast(0)
    var failed by mutableIntStateOf(0)
        private set
    var running by mutableStateOf(false)
        private set

    /** Stand neu zählen (ohne etwas zu berechnen). */
    fun count(ctx: Context) {
        load(ctx)
        Library.ensureLoaded(ctx)
        val all = Library.allTracks.toList()
        var ok = 0; var bad = 0
        for (t in all) { val e = of(t) ?: continue; if (e.fp.isEmpty()) bad++ else ok++ }
        total = all.size; done = ok + bad; failed = bad
    }

    /** Lieder, bei denen die Klang-ID nicht möglich war (Datei nicht lesbar) – zum Anzeigen. */
    fun failedTracks(): List<Track> = Library.allTracks.filter { of(it)?.fp?.isEmpty() == true }

    /** Lieder ohne Klang-ID nochmal versuchen. */
    fun retryFailed(ctx: Context) {
        map.entries.removeAll { it.value.fp.isEmpty() }
        dirty++
        start(ctx)
    }

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "soundprints.bin")

    /** Gültige Klang-ID eines Liedes (null = noch nicht berechnet oder Datei geändert). */
    fun of(t: Track): Entry? = map[t.path]?.takeIf { it.size == t.size }

    /** Nach einem Durchgang mit neuen Klang-IDs (z. B. Duplikate neu suchen). */
    @Volatile var onFinished: (() -> Unit)? = null

    /** In diesem Durchgang selbst berechnet bzw. vom anderen Gerät übernommen (für die gemeinsame Anzeige). */
    var computedRun by mutableIntStateOf(0)
        private set
    var adoptedRun by mutableIntStateOf(0)
        private set

    /** Wie viele der Lieder haben schon eine Klang-ID? */
    fun ready(tracks: List<Track>): Int = tracks.count { of(it) != null }

    fun remap(changes: Map<String, String>) {
        for ((a, b) in changes) map.remove(a)?.let { map[b] = it; dirty++ }
    }

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = file(ctx)
        if (!f.isFile) return
        try {
            DataInputStream(f.inputStream().buffered(1 shl 16)).use { inp ->
                if (inp.readInt() != SoundId.VERSION) return
                val n = inp.readInt()
                repeat(n) {
                    val path = inp.readUTF(); val size = inp.readLong(); val mod = inp.readLong()
                    val key = inp.readUTF().ifEmpty { null }
                    val len = inp.readInt()
                    val fp = IntArray(len) { inp.readInt() }
                    map[path] = Entry(size, mod, key, fp)
                }
            }
        } catch (e: Exception) { }
    }

    @Synchronized
    fun save(ctx: Context) {
        val f = file(ctx)
        val tmp = File(f.path + ".tmp")
        try {
            DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { out ->
                out.writeInt(SoundId.VERSION)
                val list = map.entries.toList()
                out.writeInt(list.size)
                for ((p, e) in list) {
                    out.writeUTF(p); out.writeLong(e.size); out.writeLong(e.modified); out.writeUTF(e.key ?: "")
                    out.writeInt(e.fp.size); for (v in e.fp) out.writeInt(v)
                }
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            dirty = 0
        } catch (e: Exception) { tmp.delete() }
    }

    /** Im Hintergrund alle fehlenden Klang-IDs berechnen (startet einmal; läuft weiter, bis alles fertig ist). */
    fun start(ctx: Context, delayMs: Long = 0L) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch {
            if (delayMs > 0) delay(delayMs)
            load(app)
            SoundFeels.load(app)
            Library.ensureLoaded(app)
            val all = Library.allTracks.toList()
            // Klang-IDs nach Ton-Schlüssel merken, bevor Verschwundenes vergessen wird: Wurde eine Datei umbenannt, verschoben oder neu getaggt,
            // hat sie denselben Ton – ihre Klang-ID wird übernommen statt neu berechnet
            val byKey = HashMap<String, Pair<String, Entry>>()
            for ((p, e) in map) { val k = e.key; if (k != null && e.fp.isNotEmpty()) byKey[k] = p to e }
            // verschwundene Dateien vergessen
            val paths = all.map { it.path }.toHashSet()
            map.keys.filter { it !in paths }.forEach { map.remove(it); dirty++ }
            // Vom PC mitgelieferte Klang-IDs übernehmen (spart die Berechnung hier)
            adoptShared(all.filter { of(it) == null })
            reuseByKey(all.filter { of(it) == null }, byKey)
            // gleiche Reihenfolge wie am PC (Interpret, Album, Titel); dieses Gerät arbeitet von hinten, der PC von vorn – so treffen sie sich in der Mitte
            val todo = all.filter { of(it) == null }.sortedWith(compareBy({ it.artist.lowercase() }, { it.albumName.lowercase() }, { it.title.lowercase() })).asReversed()
            total = all.size
            failed = all.count { of(it)?.fp?.isEmpty() == true }
            done = all.size - todo.size
            running = todo.isNotEmpty()
            batchTotal = todo.size; batchDone = 0; computedRun = 0; adoptedRun = 0
            for ((i, t) in todo.withIndex()) {
                if (!isActive) break
                // Laufend teilen: alle 50 Lieder Eigenes in den Sync-Ordner legen und übernehmen, was der PC inzwischen hat
                // (der PC arbeitet von vorn, dieses Gerät von hinten – so treffen sie sich wirklich in der Mitte)
                if (i > 0 && i % 50 == 0) { exportShared(); adoptShared(todo.drop(i).filter { of(it) == null }) }
                if (of(t) != null) { done++; batchDone++; continue }
                // rechenintensiv: pausiert, solange die App bedient wird, angehalten ist oder (geschlossen) nicht laufen soll
                Analysis.gate(heavy = true)
                if (!isActive) break
                if (i % 5 == 0) info = "Klang-IDs: noch ${todo.size - i} von ${todo.size}"
                val t0 = System.currentTimeMillis()
                compute(t)?.let { map[t.path] = it; dirty++; computedRun++; if (it.fp.isEmpty()) failed++ }
                done++; batchDone++
                Analysis.pace(System.currentTimeMillis() - t0)
                if (dirty >= 40) { save(app); SoundFeels.flush(); tick++ }
            }
            if (dirty > 0) save(app)
            exportShared()
            SoundFeels.flush()
            info = null
            running = false
            tick++
            if (computedRun + adoptedRun > 0) try { onFinished?.invoke() } catch (e: Exception) { }
        }
    }

    /** Dateien ohne Klang-ID, deren Ton (ohne Tags) schon bekannt ist: Klang-ID und Klangprofil übernehmen – nichts wird neu berechnet. */
    private fun reuseByKey(todo: List<Track>, byKey: Map<String, Pair<String, Entry>>) {
        if (todo.isEmpty() || byKey.isEmpty()) return
        var n = 0
        for (t in todo) {
            val f = File(t.path); if (!f.isFile) continue
            val k = SoundId.audioKey(f) ?: continue
            val (oldPath, e) = byKey[k] ?: continue
            map[t.path] = Entry(f.length(), f.lastModified(), k, e.fp); dirty++; n++
            try { SoundFeels.carry(oldPath, t) } catch (ex: Exception) { }
        }
        if (n > 0) { adoptedRun += n; AppLog.i("Klang-ID", "$n Lieder nach Umbenennen/Verschieben/Taggen wiedererkannt – nicht neu berechnet") }
    }

    /**
     * Klang-IDs, die der PC schon berechnet und in den Sync-Ordner gelegt hat (Ordner „.musikplayer/ids“, Dateien mit Endung .bin): übernehmen, wenn Pfad
     * (relativ zum Musikordner) und Größe passen – dann muss das Handy diese Lieder nicht selbst berechnen.
     */
    private fun adoptShared(todo: List<Track>) {
        if (todo.isEmpty()) return
        var adoptedN = 0
        try {
            val rootFile = PlaylistFiles.root()
            // nur Dateien der anderen Geräte, und jede nur einmal (bzw. wenn sie gewachsen ist)
            val files = File(rootFile, ".musikplayer/ids").listFiles { f ->
                f.isFile && f.name.endsWith(".bin") && !f.name.startsWith(Store.deviceId + "-")
            } ?: return
            val root = rootFile.path.replace('\\', '/').trimEnd('/') + "/"
            val want = HashMap<String, Track>()
            for (t in todo) { val p = t.path.replace('\\', '/'); if (p.startsWith(root, true)) want[p.substring(root.length).lowercase()] = t }
            if (want.isEmpty()) return
            for (f in files.sortedBy { it.name }) try {
                DataInputStream(f.inputStream().buffered(1 shl 16)).use { inp ->
                    if (inp.readInt() != SoundId.VERSION) return@use
                    repeat(inp.readInt()) {
                        val rel = inp.readUTF(); val size = inp.readLong(); val key = inp.readUTF().ifEmpty { null }
                        val fp = IntArray(inp.readInt()) { inp.readInt() }
                        val t = want[rel.lowercase()]
                        if (t != null && t.size == size && fp.isNotEmpty() && of(t) == null) { map[t.path] = Entry(size, File(t.path).lastModified(), key, fp); dirty++; adoptedN++ }
                    }
                }
            } catch (e: Exception) { }
            adoptedRun += adoptedN
        } catch (e: Exception) { }
        TransferLog.add("Klang-IDs vom PC", adoptedN)
    }

    /**
     * Neu berechnete Klang-IDs für den PC in den Sync-Ordner legen („.musikplayer/ids/<Gerät>-<Zeit>.bin“, gleiches Format wie beim PC):
     * so muss der PC diese Lieder nicht selbst berechnen. Nur Lieder im gemeinsamen Ordner; alte Schübe nach 60 Tagen weg.
     */
    fun exportShared() {
        if (Store.syncMode != 1) return
        try {
            val rootFile = PlaylistFiles.root()
            val pre = rootFile.path + "/"
            val d = File(rootFile, ".musikplayer/ids").apply { mkdirs() }
            // Alles, was noch in keiner Datei steht – auch wiedererkannte, übernommene oder vor einem App-Ende berechnete
            val have = published(d)
            val list = map.entries.filter { (p, e) -> p.startsWith(pre) && e.fp.isNotEmpty() && "${p.substring(pre.length).lowercase()}|${e.size}" !in have }
            if (list.isEmpty()) return
            val f = File(d, "${Store.deviceId}-${System.currentTimeMillis()}.bin")
            val tmp = File(d, f.name + ".tmp")
            DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { o ->
                o.writeInt(SoundId.VERSION)
                o.writeInt(list.size)
                for ((p, e) in list) { o.writeUTF(p.substring(pre.length)); o.writeLong(e.size); o.writeUTF(e.key ?: ""); o.writeInt(e.fp.size); for (v in e.fp) o.writeInt(v) }
            }
            if (!tmp.renameTo(f)) { tmp.delete(); return }
            val old = System.currentTimeMillis() - 60L * 86_400_000L
            d.listFiles()?.filter { it.name.startsWith(Store.deviceId + "-") && it.lastModified() < old }?.forEach { it.delete() }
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

    /** Sofort berechnen (z. B. für ein einzelnes Lied beim Übernehmen im Jam). */
    suspend fun ensure(ctx: Context, t: Track): Entry? = of(t) ?: withContext(Dispatchers.Default) {
        load(ctx)
        compute(t)?.also { map[t.path] = it; dirty++ }
    }

    private fun compute(t: Track): Entry? {
        val f = File(t.path)
        if (!f.isFile) return null
        val key = SoundId.audioKey(f)
        val x = try { decodeSamples(t.path, t.durationMs) } catch (e: Throwable) { null }
        val fp = x?.let { SoundId.compute(it) } ?: IntArray(0)
        // gleich mit: das Klangprofil (aus demselben Ausschnitt, ohne nochmal zu dekodieren)
        if (x != null) try { SoundFeels.put(t, SoundFeel.compute(x)) } catch (e: Throwable) { }
        return Entry(f.length(), f.lastModified(), key, fp)
    }

    /** 45 s Ton ab [SoundId.startMs] dekodieren (Android-Decoder) und daraus den Fingerabdruck bilden. */
    fun decode(path: String, durationMs: Long): IntArray? = decodeSamples(path, durationMs)?.let { SoundId.compute(it) }

    /** 45 s Ton ab [SoundId.startMs] als Mono in [SoundId.RATE] (für Klang-ID und Klangprofil). */
    fun decodeSamples(path: String, durationMs: Long): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(path)
            val ti = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(ti)
            val fmt = ex.getTrackFormat(ti)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var floatPcm = false
            val startUs = SoundId.startMs(durationMs) * 1000
            if (startUs > 0) ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(mime).also { codec = it }
            c.configure(fmt, null, null, 0)
            c.start()
            var builder: SoundId.Builder? = null
            val bi = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var mono = FloatArray(0)
            val deadline = System.currentTimeMillis() + 30_000
            while (!outDone && System.currentTimeMillis() < deadline) {
                if (!inDone) {
                    val i = c.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i) ?: break
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(bi, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    floatPcm = Build.VERSION.SDK_INT >= 24 && of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    // Vorlauf vor dem Startpunkt (Seek landet auf dem vorigen Sync-Punkt) überspringen
                    if (bi.size > 0 && bi.presentationTimeUs >= startUs - 30_000) {
                        val b = c.getOutputBuffer(o)
                        if (b != null) {
                            b.position(bi.offset); b.limit(bi.offset + bi.size)
                            b.order(ByteOrder.nativeOrder())
                            val frames = if (floatPcm) bi.size / 4 / ch else bi.size / 2 / ch
                            if (mono.size < frames) mono = FloatArray(frames)
                            if (floatPcm) {
                                val fb = b.asFloatBuffer()
                                for (k in 0 until frames) { var s = 0f; for (q in 0 until ch) s += fb.get(k * ch + q); mono[k] = s / ch }
                            } else {
                                val sb = b.asShortBuffer()
                                for (k in 0 until frames) { var s = 0f; for (q in 0 until ch) s += sb.get(k * ch + q); mono[k] = s / ch / 32768f }
                            }
                            val bl = builder ?: SoundId.Builder(rate).also { builder = it }
                            if (!bl.feed(mono, frames)) outDone = true
                        }
                    }
                    c.releaseOutputBuffer(o, false)
                    if (bi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            return builder?.samples()
        } finally {
            try { codec?.stop() } catch (e: Exception) { }
            try { codec?.release() } catch (e: Exception) { }
            ex.release()
        }
    }
}
