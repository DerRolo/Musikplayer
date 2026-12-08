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
    class Row(val t: PcTrack, val headMs: Long, val tailMs: Long, val gainDb: Double?, val lufs: Double, val manual: AdjShared.Rec? = null, val auto: Boolean = true,
              val state: Int = OPEN, val score: Int = 100)
    /** Zustand eines Vorschlags: offen, übernommen („passt so“ oder von Hand), abgelehnt (dieses Lied nie anpassen). */
    const val OPEN = 0
    const val TAKEN = 1
    const val REJECTED = 2
    /** Ab dieser Sicherheit gilt ein Vorschlag als sicher. */
    const val SURE = 90

    /** Wie sicher ist ein Stille-Schnitt? Kurze Schnitte sind fast immer richtig; lange (verstecktes Lied, leises Intro) anhören. */
    fun cutScore(cutMs: Long, durMs: Long): Int {
        if (cutMs <= 0) return 100
        var s = when { cutMs <= 2_000 -> 98; cutMs <= 5_000 -> 93; cutMs <= 10_000 -> 85; cutMs <= 20_000 -> 70; else -> 50 }
        if (durMs > 0 && cutMs > durMs * 0.15) s = minOf(s, 45)
        return s
    }

    /** Wie sicher ist eine Lautstärke-Änderung? Kleine sicher; große oder sehr leise Lieder (vielleicht gewollt) prüfen. */
    fun gainScore(gainDb: Double, lufs: Double?): Int {
        val a = abs(gainDb)
        var s = when { a <= 3 -> 98; a <= 6 -> 92; a <= 9 -> 80; a <= 12 -> 65; else -> 50 }
        if (lufs != null && lufs != 0.0 && lufs < -30) s = minOf(s, 55)
        return s
    }

    /** Datei umbenannt/verschoben: Messwerte mitnehmen. */
    @Synchronized
    fun remap(from: String, to: String) {
        map.remove(from.lowercase())?.let { map[to.lowercase()] = it }
        tick++
    }

    private val file = File(Prefs.dir, "audio_adjust.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val map = HashMap<String, Info>()
    private val offTrim = HashSet<String>()
    private val offNorm = HashSet<String>()

    var skipSilence by mutableStateOf(true)
    var thr by mutableStateOf(33)            // Amplitude (0–32767), darunter gilt etwas als Stille – wie am Handy
    /** Gespeicherte Kennung der Messung: Schwelle + Verfahren (2 = Einblenden/leises Intro/Ausklingen bleiben). Ältere Messungen gelten als veraltet. */
    private val thrKey get() = thr + 200_000
    var keepMs by mutableStateOf(300)        // so viel Stille bleibt vorn stehen
    var tailMs by mutableStateOf(1000)       // so viel Stille bleibt nach dem letzten Ton
    var normalize by mutableStateOf(false)
    var target by mutableStateOf(-14.0)      // Ziel-Lautheit in LUFS
    var autoRun by mutableStateOf(false)
    /** Gesperrte Lieder werden weder gemessen noch angepasst. */
    var ignoreBlocked by mutableStateOf(true)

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
                normalize = o.optBoolean("norm", false); target = o.optDouble("target", -14.0); autoRun = o.optBoolean("auto", false); ignoreBlocked = o.optBoolean("ignBlocked", true)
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
                .put("norm", normalize).put("target", target).put("auto", autoRun).put("ignBlocked", ignoreBlocked)
                .put("offTrim", org.json.JSONArray(offTrim.toList())).put("offNorm", org.json.JSONArray(offNorm.toList()))
            o.put("tracks", JSONObject().also { t -> for ((k, v) in map) t.put(k, org.json.JSONArray(listOf(v.size, v.thr, v.first, v.last, v.lufs, v.peak))) })
            file.writeText(o.toString())
        } catch (e: Exception) { }
    }

    private fun key(t: PcTrack) = t.rel.lowercase()
    @Synchronized private fun info(t: PcTrack): Info? = map[key(t)]?.takeIf { it.size == t.size }
    /** Messung gelungen (nicht „nicht lesbar“)? */
    private fun good(t: PcTrack): Info? = info(t)?.takeIf { it.lufs > -69.0 }
    /**
     * Austausch mit dem Smartphone ([PcMeasShare]): eigene Messungen mit dem aktuellen Verfahren,
     * rel → [Größe, erster Ton ms, letzter Ton ms, LUFS, Spitze].
     */
    fun exportMeas(): Map<String, DoubleArray> {
        val out = HashMap<String, DoubleArray>()
        for (t in PcLibrary.tracks) {
            val i = synchronized(this) { info(t) } ?: continue
            if (i.thr != thrKey) continue
            out[t.rel] = doubleArrayOf(t.size.toDouble(), i.first.toDouble(), i.last.toDouble(), i.lufs, i.peak)
        }
        return out
    }

    /** Messwerte des anderen Geräts übernehmen, wo hier noch keine (aktuelle) Messung ist – gleiche Datei (Pfad + Größe). */
    fun adoptMeas(get: (String) -> DoubleArray?): Int {
        var n = 0
        for (t in PcLibrary.tracks) {
            if (!needs(t)) continue
            val v = get(t.rel.lowercase()) ?: continue
            if (v.size < 5 || v[0].toLong() != t.size || v[1] < -1.5 || v[3] <= -69.0) continue
            synchronized(this) { map[key(t)] = Info(t.size, thrKey, v[1].toLong(), v[2].toLong(), v[3], v[4]) }
            n++
        }
        if (n > 0) { save(); tick++ }
        return n
    }

    @Synchronized private fun silenceInfo(t: PcTrack): Info? = good(t)?.takeIf { it.thr == thrKey && it.first >= 0 }

    private var migrated = false
    /** Alte lokale „nie“-Listen einmal in die gemeinsamen Daten übernehmen (damit sie auch aufs Handy gehen). */
    private fun migrate() {
        if (migrated || PcLibrary.dir == null) return
        migrated = true
        val ot = synchronized(this) { offTrim.toList() }; val on = synchronized(this) { offNorm.toList() }
        if (ot.isEmpty() && on.isEmpty()) return
        val byKey = PcLibrary.tracks.associateBy { key(it) }
        AdjShared.set(ot.mapNotNull { byKey[it]?.rel }.filter { AdjShared.of(it) == null }) { it.copy(offTrim = true) }
        AdjShared.set(on.mapNotNull { byKey[it]?.rel }.filter { AdjShared.of(it)?.offNorm != true }) { it.copy(offNorm = true) }
        synchronized(this) { offTrim.clear(); offNorm.clear() }; save()
    }

    fun isBlocked(t: PcTrack): Boolean = ignoreBlocked && (PcShared.of(t.rel)?.blocked ?: 0) != 0

    /** Beim Abspielen: (Start, Ende) in ms; Ende 0 = bis zum Schluss; null = nichts schneiden. */
    fun clip(t: PcTrack): Pair<Long, Long>? {
        migrate()
        if (isBlocked(t)) return null
        val m = AdjShared.of(t.rel)
        if (m != null && m.offTrim) return null
        if (m != null && (m.s >= 0 || m.e >= 0)) return manualClip(m, t.durationMs)
        if (!skipSilence || key(t) in synchronized(this) { offTrim }) return null
        val i = silenceInfo(t) ?: return null
        return computeClip(i, t.durationMs)
    }

    private fun manualClip(m: AdjShared.Rec, dur: Long): Pair<Long, Long>? {
        val start = m.s.coerceAtLeast(0L)
        val end = if (m.e > 0 && (dur <= 0 || m.e < dur - 100)) m.e else 0L
        return if (start < 50 && end == 0L) null else start to end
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
        migrate()
        if (isBlocked(t)) return 1f
        val m = AdjShared.of(t.rel)
        if (m != null && m.offNorm) return 1f
        if (m?.g != null) return Math.pow(10.0, m.g / 20.0).toFloat().coerceIn(0.05f, 8f)
        if (!normalize || key(t) in synchronized(this) { offNorm }) return 1f
        val i = good(t) ?: return 1f
        return Math.pow(10.0, gainFor(i) / 20.0).toFloat().coerceIn(0.05f, 8f)
    }

    // ---------- Anzeige: was würde angepasst? ----------

    fun analyzedCount(): Int = PcLibrary.tracks.count { info(it) != null }
    /** Mit dem aktuellen Verfahren gemessen (für „Stand der Bibliothek“ – ältere Messungen zählen nicht als fertig). */
    fun currentCount(): Int = PcLibrary.tracks.count { info(it)?.thr == thrKey }
    fun staleSilenceCount(): Int = PcLibrary.tracks.count { val i = info(it); i != null && i.thr != thrKey }

    /** Zeile für die Stille-Liste: was am Anfang/Ende wegfällt (von Hand gesetzt oder gemessen). null = Lied nicht gemessen. */
    fun silenceRow(t: PcTrack): Row? {
        val m = AdjShared.of(t.rel)
        val st = when { m?.offTrim == true -> REJECTED; m != null && (m.okS || m.s >= 0 || m.e >= 0) -> TAKEN; else -> OPEN }
        if (m != null && (m.s >= 0 || m.e >= 0)) {
            val c = manualClip(m, t.durationMs)
            val head = c?.first ?: 0L
            val tail = if (c != null && c.second > 0 && t.durationMs > 0) t.durationMs - c.second else 0L
            return Row(t, head, tail, null, good(t)?.lufs ?: 0.0, m, false, st, 100)
        }
        val i = silenceInfo(t) ?: return if (st != OPEN) Row(t, 0L, 0L, null, good(t)?.lufs ?: 0.0, m, false, st, 100) else null
        val c = computeClip(i, t.durationMs)
        val head = c?.first ?: 0L; val tail = if (c != null && c.second > 0) t.durationMs - c.second else 0L
        return Row(t, head, tail, null, i.lufs, m, true, st, minOf(cutScore(head, t.durationMs), cutScore(tail, t.durationMs)))
    }

    /** Zeile für die Lautstärke-Liste (Änderung in dB, von Hand oder aus der Messung). null = nicht gemessen. */
    fun loudRow(t: PcTrack): Row? {
        val i = good(t)
        val m = AdjShared.of(t.rel)
        val st = when { m?.offNorm == true -> REJECTED; m != null && (m.okG || m.g != null) -> TAKEN; else -> OPEN }
        if (m?.g != null) return Row(t, 0, 0, m.g, i?.lufs ?: 0.0, m, false, st, 100)
        if (i == null) return if (st != OPEN) Row(t, 0, 0, 0.0, 0.0, m, false, st, 100) else null
        val g = gainFor(i)
        return Row(t, 0, 0, g, i.lufs, m, true, st, gainScore(g, i.lufs))
    }

    private fun usable(t: PcTrack) = !isBlocked(t)

    /** Lieder, bei denen Stille übersprungen würde (oder die von Hand geschnitten sind); [all] = auch unveränderte gemessene. */
    fun silenceRows(all: Boolean = false): List<Row> = PcLibrary.tracks.filter { usable(it) }.mapNotNull { t ->
        val r = silenceRow(t) ?: return@mapNotNull null
        if (!all && r.state == OPEN && r.headMs <= 0 && r.tailMs <= 0) null else r
    }.sortedByDescending { it.headMs + it.tailMs }

    /** Lieder, die lauter/leiser würden (Änderung ≥ 0,5 dB) oder von Hand eingestellt sind. */
    fun loudRows(all: Boolean = false): List<Row> = PcLibrary.tracks.filter { usable(it) }.mapNotNull { t ->
        val r = loudRow(t) ?: return@mapNotNull null
        if (!all && r.state == OPEN && abs(r.gainDb ?: 0.0) < 0.5) null else r
    }.sortedByDescending { abs(it.gainDb ?: 0.0) }

    /** Was die Messung für dieses Lied vorschlägt (Start, Ende; −1 = nichts) – Grundlage für „Übernehmen“ und den Feinschnitt. */
    fun suggestion(t: PcTrack): Triple<Long, Long, Double?> {
        val i = good(t) ?: return Triple(-1L, -1L, null)
        val c = silenceInfo(t)?.let { computeClip(it, t.durationMs) }
        return Triple(c?.first ?: -1L, c?.second?.takeIf { it > 0 } ?: -1L, gainFor(i))
    }

    /** Ansicht neu aufbauen lassen (z. B. nach „Gesperrte ignorieren“). */
    fun tick2() { tick++ }

    fun measuredLufs(t: PcTrack): Double? = good(t)?.lufs

    /**
     * Nur für Vergleiche (Hörproben): Änderung in dB, damit alle Fassungen gleich laut sind (−20 LUFS),
     * Spitze unter 0 dB, höchstens +12 dB. Gespeichert wird nichts.
     */
    fun compareGain(lufs: Double, peak: Double): Double {
        var g = -20.0 - lufs
        if (peak > 0) g = minOf(g, 20.0 * log10(0.98 / peak))
        return g.coerceIn(-24.0, 12.0)
    }
    fun compareGain(t: PcTrack): Double? = good(t)?.let { compareGain(it.lufs, it.peak) }

    /** Lautheit einer beliebigen Datei/Adresse messen (blockiert, Hintergrund): (LUFS, Spitze) oder null. */
    fun measureSource(src: String): Pair<Double, Double>? = try { analyze(src, thr)?.let { it[2] to it[3] }?.takeIf { it.first > -69.0 } } catch (e: Throwable) { null }

    fun trimOn(t: PcTrack): Boolean { migrate(); return AdjShared.of(t.rel)?.offTrim != true }
    fun normOn(t: PcTrack): Boolean { migrate(); return AdjShared.of(t.rel)?.offNorm != true }
    fun setTrim(ts: Collection<PcTrack>, on: Boolean) { migrate(); AdjShared.set(ts.map { it.rel }) { it.copy(offTrim = !on) }; tick++ }
    fun setNorm(ts: Collection<PcTrack>, on: Boolean) { migrate(); AdjShared.set(ts.map { it.rel }) { it.copy(offNorm = !on) }; tick++ }

    /** Vorschlag übernehmen („passt so“): Schnitt bzw. Lautstärke festlegen und als geprüft merken (gemeinsam, geht aufs Smartphone). */
    fun acceptRows(rows: Collection<Row>, silence: Boolean) {
        val by = rows.associateBy { it.t.rel }
        AdjShared.update(by.keys) { rel, cur ->
            val r = by[rel]!!
            val dur = r.t.durationMs
            if (silence) cur.copy(s = if (r.headMs > 0) r.headMs else -1L, e = if (r.tailMs > 0 && dur > 0) dur - r.tailMs else -1L, offTrim = false, okS = true)
            else cur.copy(g = r.gainDb, offNorm = false, okG = true)
        }
        tick++
    }

    fun commitSilence(rows: Collection<Row>) = acceptRows(rows, true)
    fun commitGain(rows: Collection<Row>) = acceptRows(rows, false)

    /** Ablehnen: dieses Lied nie kürzen bzw. nie angleichen (gilt auf allen Geräten). */
    fun reject(ts: Collection<PcTrack>, silence: Boolean) {
        migrate()
        AdjShared.set(ts.map { it.rel }) { if (silence) it.copy(offTrim = true, okS = false) else it.copy(offNorm = true, okG = false) }
        tick++
    }

    /** Entscheidung zurücknehmen: wieder offen (automatisch). */
    fun reopen(ts: Collection<PcTrack>, silence: Boolean) {
        AdjShared.set(ts.map { it.rel }) { if (silence) it.copy(s = -1L, e = -1L, offTrim = false, okS = false) else it.copy(g = null, offNorm = false, okG = false) }
        tick++
    }

    fun resetManual(rows: Collection<Row>, silence: Boolean) = reopen(rows.map { it.t }, silence)

    /** Ein Lied genau einstellen (Feinschnitt). s/e = −1: automatisch; g = null: automatisch. [ok] = gilt als übernommen. */
    fun setManual(t: PcTrack, s: Long, e: Long, g: Double?, ok: Boolean = s >= 0 || e >= 0 || g != null) {
        AdjShared.set(listOf(t.rel)) { it.copy(s = s, e = e, g = g, offTrim = false, offNorm = false, okS = ok, okG = ok) }
        tick++
    }

    /** Anfang und Ende genau so festlegen, wie sie gezeigt wurden (−1 = nichts schneiden bzw. bis zum Ende); gilt als übernommen. */
    fun setCuts(t: PcTrack, s: Long, e: Long) {
        AdjShared.set(listOf(t.rel)) { it.copy(s = s, e = e, offTrim = false, okS = true) }
        tick++
    }

    /** Nur eine Schnittstelle setzen (Anfang oder Ende), die andere bleibt; gilt als übernommen. [ms] −1 = automatisch. */
    fun setCut(t: PcTrack, start: Boolean, ms: Long) {
        val sug = suggestion(t)
        AdjShared.set(listOf(t.rel)) { cur ->
            val otherS = if (cur.s >= 0) cur.s else sug.first.takeIf { it > 0 } ?: -1L
            val otherE = if (cur.e >= 0) cur.e else sug.second
            if (start) cur.copy(s = ms, e = otherE, offTrim = false, okS = true) else cur.copy(s = otherS, e = ms, offTrim = false, okS = true)
        }
        tick++
    }

    // ---------- Messen ----------

    fun countNew(): Int = PcLibrary.tracks.count { usable(it) && needs(it) }
    /** Noch nicht oder mit älterem Verfahren/anderer Schwelle gemessen. */
    private fun needs(t: PcTrack): Boolean = info(t).let { it == null || it.thr != thrKey }

    /** Nach dem Einlesen des Musikordners: neue Lieder messen, wenn der Schalter an ist. */
    fun autoStart() { if (autoRun && countNew() > 0) start(false) }

    /** all = alles neu messen (auch nach geänderter Schwelle), sonst nur Lieder ohne Messung. */
    fun start(all: Boolean) {
        if (job?.isActive == true) return
        job = scope.launch {
            val todo = PcLibrary.tracks.filter { usable(it) && (all || needs(it)) }
            running = true; result = null; batchTotal = todo.size; batchDone = 0
            var bad = 0
            for (t in todo) {
                if (!isActive) break
                PcTasks.gate()
                val f = PcLibrary.fileOf(t)
                val r = if (f != null) withContext(Dispatchers.IO) { try { analyze(f.absolutePath, thr) } catch (e: Throwable) { null } } else null
                synchronized(this@PcAdjust) {
                    if (r != null) map[key(t)] = Info(t.size, thrKey, r[0].toLong(), r[1].toLong(), r[2], r[3]) else { bad++; map[key(t)] = Info(t.size, thrKey, -1, -1, -70.0, 0.0) }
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

    private const val GAP_MS = 1000L

    /** [erster Ton ms, Ende des letzten Tons ms, LUFS, Spitze] oder null. */
    private fun analyze(src: String, thr: Int): DoubleArray? {
        val rate = 44100
        val g = FFmpegFrameGrabber(src).apply { sampleMode = FrameGrabber.SampleMode.SHORT; sampleRate = rate; audioChannels = 2 }
        val sub = ArrayList<Double>()               // Energie je 100-ms-Block (beide Kanäle)
        try {
            g.start()
            val (l1, l2) = kFilter(rate.toDouble()); val (r1, r2) = kFilter(rate.toDouble())
            val blk10 = rate / 100; val blk100 = rate / 10
            var n10 = 0; var s10 = 0.0
            var n100 = 0; var eL = 0.0; var eR = 0.0
            var frames = 0L
            var first = -1L; var last = -1L
            // Leise Töne (über thr/3 ≈ −70 dB), die ohne Pause > 1 s an die Musik anschließen, gehören dazu:
            // Einblenden, leises Intro, Hall/Ausklingen werden so nicht mehr abgeschnitten.
            val floor = thr / 3.0
            var runStart = -1L; var lastQuiet = -1L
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
                        val t = (frames + 1) * 1000L / rate; val tb = (frames + 1 - blk10) * 1000L / rate
                        if (rms > floor) {
                            if (runStart < 0 || tb - lastQuiet > GAP_MS) runStart = tb
                            lastQuiet = t
                            if (last >= 0 && tb - last <= GAP_MS) last = t
                        }
                        if (rms > thr) { if (first < 0) first = runStart.coerceAtLeast(0L); last = t }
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

    /** Verlauf der Lautstärke über das Lied für den Feinschnitt: [buckets] Werte 0…1 (aus dem Effektivpegel, −80…0 dB). */
    fun waveform(f: File, durationMs: Long, buckets: Int = 700): FloatArray? {
        val rate = 22050
        val g = FFmpegFrameGrabber(f).apply { sampleMode = FrameGrabber.SampleMode.SHORT; sampleRate = rate; audioChannels = 1 }
        try {
            g.start()
            val dur = (g.lengthInTime / 1000L).takeIf { it > 0 } ?: durationMs
            if (dur <= 0) return null
            val total = dur * rate / 1000.0
            val sum = DoubleArray(buckets); val cnt = IntArray(buckets)
            var frames = 0L
            while (true) {
                val fr = g.grabSamples() ?: break
                val b = (fr.samples?.firstOrNull() as? ShortBuffer) ?: continue
                val n = b.remaining()
                for (i in 0 until n) {
                    val x = b.get(b.position() + i) / 32768.0
                    val k = ((frames * buckets) / total).toInt().coerceIn(0, buckets - 1)
                    sum[k] += x * x; cnt[k]++
                    frames++
                }
            }
            return FloatArray(buckets) { k ->
                if (cnt[k] == 0) 0f else ((20.0 * log10(sqrt(sum[k] / cnt[k]).coerceAtLeast(1e-5)) + 80.0) / 80.0).coerceIn(0.0, 1.0).toFloat()
            }
        } catch (e: Throwable) { return null } finally { try { g.stop(); g.release() } catch (e: Throwable) { } }
    }
}
