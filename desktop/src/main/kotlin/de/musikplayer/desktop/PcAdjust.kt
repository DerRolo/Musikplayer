package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import org.json.JSONObject
import java.io.File
import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Stille überspringen und Lautstärke angleichen am PC – wie am Handy, aber nur beim Abspielen (Dateien bleiben unverändert).
 * Je Lied wird einmal gemessen: erster/letzter Ton (Stille) und Lautheit nach EBU R128 (LUFS) mit Spitzenwert.
 * Der Stand steht in audio_adjust.json; einzelne Lieder lassen sich ausnehmen.
 */
object PcAdjust {
    class Info(val size: Long, val thr: Int, val first: Long, val last: Long, val lufs: Double, val peak: Double)
    class Row(val t: PcTrack, val headMs: Long, val tailMs: Long, val gainDb: Double?, val lufs: Double)

    private val file = File(Prefs.dir, "audio_adjust.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val map = HashMap<String, Info>()
    private val offTrim = HashSet<String>()
    private val offNorm = HashSet<String>()

    var skipSilence by mutableStateOf(true)
    var thr by mutableStateOf(33)            // Amplitude (0–32767), darunter gilt etwas als Stille – wie am Handy
    var keepMs by mutableStateOf(300)        // so viel Stille bleibt vorn stehen
    var tailMs by mutableStateOf(1000)       // so viel Stille bleibt nach dem letzten Ton
    var normalize by mutableStateOf(false)
    var target by mutableStateOf(-14.0)      // Ziel-Lautheit in LUFS
    var autoRun by mutableStateOf(false)

    var running by mutableStateOf(false)
        private set
    var batchTotal by mutableStateOf(0)
        private set
    var batchDone by mutableStateOf(0)
        private set
    var result by mutableStateOf<String?>(null)
    var tick by mutableStateOf(0)
        private set

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                skipSilence = o.optBoolean("skip", true); thr = o.optInt("thr", 33); keepMs = o.optInt("keep", 300); tailMs = o.optInt("tail", 1000)
                normalize = o.optBoolean("norm", false); target = o.optDouble("target", -14.0); autoRun = o.optBoolean("auto", false)
                o.optJSONArray("offTrim")?.let { a -> for (i in 0 until a.length()) offTrim += a.optString(i) }
                o.optJSONArray("offNorm")?.let { a -> for (i in 0 until a.length()) offNorm += a.optString(i) }
                o.optJSONObject("tracks")?.let { t -> for (k in t.keys()) t.optJSONArray(k)?.let { a ->
                    map[k] = Info(a.optLong(0), a.optInt(1), a.optLong(2), a.optLong(3), a.optDouble(4), a.optDouble(5))
                } }
            }
        } catch (e: Exception) { }
    }

    @Synchronized
    fun save() {
        try {
            val o = JSONObject().put("skip", skipSilence).put("thr", thr).put("keep", keepMs).put("tail", tailMs)
                .put("norm", normalize).put("target", target).put("auto", autoRun)
                .put("offTrim", org.json.JSONArray(offTrim.toList())).put("offNorm", org.json.JSONArray(offNorm.toList()))
            o.put("tracks", JSONObject().also { t -> for ((k, v) in map) t.put(k, org.json.JSONArray(listOf(v.size, v.thr, v.first, v.last, v.lufs, v.peak))) })
            file.writeText(o.toString())
        } catch (e: Exception) { }
    }

    private fun key(t: PcTrack) = t.rel.lowercase()
    @Synchronized private fun info(t: PcTrack): Info? = map[key(t)]?.takeIf { it.size == t.size }
    /** Messung gelungen (nicht „nicht lesbar“)? */
    private fun good(t: PcTrack): Info? = info(t)?.takeIf { it.lufs > -69.0 }
    @Synchronized private fun silenceInfo(t: PcTrack): Info? = good(t)?.takeIf { it.thr == thr && it.first >= 0 }

    /** Beim Abspielen: (Start, Ende) in ms; Ende 0 = bis zum Schluss; null = nichts schneiden. */
    fun clip(t: PcTrack): Pair<Long, Long>? {
        if (!skipSilence || key(t) in synchronized(this) { offTrim }) return null
        val i = silenceInfo(t) ?: return null
        return computeClip(i, t.durationMs)
    }

    private fun computeClip(i: Info, dur: Long): Pair<Long, Long>? {
        val start = (i.first - keepMs).coerceAtLeast(0L)
        val end = i.last + tailMs
        val cutEnd = dur > 0 && end < dur - 300 && end > start + 1000
        if (start < 150 && !cutEnd) return null
        return start to (if (cutEnd) end else 0L)
    }

    /** Änderung der Lautstärke in dB (null = keine). Spitze darf nach dem Anheben höchstens −1 dBFS erreichen. */
    private fun gainFor(i: Info): Double {
        var g = target - i.lufs
        if (i.peak > 0) g = minOf(g, 20.0 * log10(0.891 / i.peak))
        return g
    }

    /** Faktor für den Player (1 = unverändert). */
    fun gainOf(t: PcTrack): Float {
        if (!normalize || key(t) in synchronized(this) { offNorm }) return 1f
        val i = good(t) ?: return 1f
        return Math.pow(10.0, gainFor(i) / 20.0).toFloat().coerceIn(0.05f, 8f)
    }

    // ---------- Anzeige: was würde angepasst? ----------

    fun analyzedCount(): Int = PcLibrary.tracks.count { info(it) != null }
    fun staleSilenceCount(): Int = PcLibrary.tracks.count { val i = info(it); i != null && i.thr != thr }

    /** Lieder, bei denen Stille übersprungen würde (unabhängig vom Ausnehmen) – mit Vorlauf/Nachlauf. */
    fun silenceRows(): List<Row> = PcLibrary.tracks.mapNotNull { t ->
        val i = silenceInfo(t) ?: return@mapNotNull null
        val c = computeClip(i, t.durationMs) ?: return@mapNotNull null
        Row(t, c.first, if (c.second > 0) t.durationMs - c.second else 0L, null, i.lufs)
    }.sortedByDescending { it.headMs + it.tailMs }

    /** Lieder, die lauter/leiser würden (Änderung ≥ 0,5 dB). */
    fun loudRows(): List<Row> = PcLibrary.tracks.mapNotNull { t ->
        val i = good(t) ?: return@mapNotNull null
        val g = gainFor(i)
        if (abs(g) < 0.5) null else Row(t, 0, 0, g, i.lufs)
    }.sortedByDescending { abs(it.gainDb ?: 0.0) }

    @Synchronized fun trimOn(t: PcTrack) = key(t) !in offTrim
    @Synchronized fun normOn(t: PcTrack) = key(t) !in offNorm
    fun setTrim(ts: Collection<PcTrack>, on: Boolean) { synchronized(this) { ts.forEach { if (on) offTrim -= key(it) else offTrim += key(it) } }; save(); tick++ }
    fun setNorm(ts: Collection<PcTrack>, on: Boolean) { synchronized(this) { ts.forEach { if (on) offNorm -= key(it) else offNorm += key(it) } }; save(); tick++ }

    // ---------- Messen ----------

    fun countNew(): Int = PcLibrary.tracks.count { info(it) == null }

    /** Nach dem Einlesen des Musikordners: neue Lieder messen, wenn der Schalter an ist. */
    fun autoStart() { if (autoRun && countNew() > 0) start(false) }

    /** all = alles neu messen (auch nach geänderter Schwelle), sonst nur Lieder ohne Messung. */
    fun start(all: Boolean) {
        if (job?.isActive == true) return
        job = scope.launch {
            val todo = PcLibrary.tracks.filter { all || info(it) == null }
            running = true; result = null; batchTotal = todo.size; batchDone = 0
            var bad = 0
            for (t in todo) {
                if (!isActive) break
                val f = PcLibrary.fileOf(t)
                val r = if (f != null) withContext(Dispatchers.IO) { try { analyze(f, thr) } catch (e: Throwable) { null } } else null
                synchronized(this@PcAdjust) {
                    if (r != null) map[key(t)] = Info(t.size, thr, r[0].toLong(), r[1].toLong(), r[2], r[3]) else { bad++; map[key(t)] = Info(t.size, thr, -1, -1, -70.0, 0.0) }
                }
                batchDone++
                if (batchDone % 25 == 0) { save(); tick++ }
            }
            save(); tick++
            result = "Fertig · $batchDone Lieder gemessen" + if (bad > 0) ", $bad nicht lesbar" else ""
            running = false
        }
    }

    fun stop() { job?.cancel(); running = false }

    // ---------- Messung (ein Durchgang: Stille + Lautheit) ----------

    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun run(x: Double): Double { val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y }
    }

    private fun kFilter(fs: Double): Pair<Biquad, Biquad> {
        var f0 = 1681.974450955533; val g = 3.999843853973347; var q = 0.7071752369554196
        var k = tan(Math.PI * f0 / fs)
        val vh = Math.pow(10.0, g / 20.0); val vb = Math.pow(vh, 0.4996667741545416)
        var a0 = 1.0 + k / q + k * k
        val s1 = Biquad((vh + vb * k / q + k * k) / a0, 2.0 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2.0 * (k * k - 1.0) / a0, (1.0 - k / q + k * k) / a0)
        f0 = 38.13547087602444; q = 0.5003270373238773
        k = tan(Math.PI * f0 / fs); a0 = 1.0 + k / q + k * k
        val s2 = Biquad(1.0, -2.0, 1.0, 2.0 * (k * k - 1.0) / a0, (1.0 - k / q + k * k) / a0)
        return s1 to s2
    }

    /** [erster Ton ms, Ende des letzten Tons ms, LUFS, Spitze] oder null. */
    private fun analyze(f: File, thr: Int): DoubleArray? {
        val rate = 44100
        val g = FFmpegFrameGrabber(f).apply { sampleMode = FrameGrabber.SampleMode.SHORT; sampleRate = rate; audioChannels = 2 }
        val sub = ArrayList<Double>()               // Energie je 100-ms-Block (beide Kanäle)
        try {
            g.start()
            val (l1, l2) = kFilter(rate.toDouble()); val (r1, r2) = kFilter(rate.toDouble())
            val blk10 = rate / 100; val blk100 = rate / 10
            var n10 = 0; var s10 = 0.0
            var n100 = 0; var eL = 0.0; var eR = 0.0
            var frames = 0L
            var first = -1L; var last = -1L
            var peak = 0.0
            while (true) {
                val fr = g.grabSamples() ?: break
                val planes = fr.samples ?: continue
                if (planes.isEmpty()) continue
                val ch = fr.audioChannels.coerceAtLeast(1)
                val left = planes[0] as? ShortBuffer ?: continue
                val right = if (planes.size > 1) planes[1] as? ShortBuffer else null
                val n = if (right != null) left.remaining() else left.remaining() / ch
                for (i in 0 until n) {
                    val l: Int; val r: Int
                    if (right != null) { l = left.get(left.position() + i).toInt(); r = right.get(right.position() + i).toInt() }
                    else { val b = left.position() + i * ch; l = left.get(b).toInt(); r = if (ch > 1) left.get(b + 1).toInt() else l }
                    val lx = l / 32768.0; val rx = r / 32768.0
                    peak = maxOf(peak, abs(lx), abs(rx))
                    s10 += l.toDouble() * l + r.toDouble() * r
                    if (++n10 == blk10) {
                        val rms = sqrt(s10 / (blk10 * 2.0))
                        if (rms > thr) { val t = (frames + 1) * 1000L / rate; if (first < 0) first = (frames + 1 - blk10) * 1000L / rate; last = t }
                        n10 = 0; s10 = 0.0
                    }
                    val yl = l2.run(l1.run(lx)); val yr = r2.run(r1.run(rx))
                    eL += yl * yl; eR += yr * yr
                    if (++n100 == blk100) { sub += (eL + eR) / blk100; n100 = 0; eL = 0.0; eR = 0.0 }
                    frames++
                }
            }
            if (frames == 0L) return null
            // Lautheit: 400-ms-Blöcke (4 × 100 ms, 75 % Überlappung), Gates −70 LUFS und −10 LU
            val z = ArrayList<Double>()
            for (i in 0..(sub.size - 4)) z += (sub[i] + sub[i + 1] + sub[i + 2] + sub[i + 3]) / 4.0
            fun lu(e: Double) = -0.691 + 10.0 * log10(maxOf(e, 1e-12))
            val g1 = z.filter { lu(it) > -70.0 }
            val lufs = if (g1.isEmpty()) -70.0 else {
                val rel = lu(g1.average()) - 10.0
                val g2 = g1.filter { lu(it) > rel }
                lu((if (g2.isEmpty()) g1 else g2).average())
            }
            return doubleArrayOf(first.toDouble(), last.toDouble(), lufs, peak)
        } finally { try { g.stop(); g.release() } catch (e: Throwable) { } }
    }
}
