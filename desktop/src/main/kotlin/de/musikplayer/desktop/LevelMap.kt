package de.musikplayer.desktop

import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import java.nio.ShortBuffer

/**
 * Echter Equalizer am PC, auch wenn das Handy spielt: Der PC liest das Lied einmal still vom Handy,
 * berechnet daraus die Pegel (tief/hoch, alle 50 ms) und zeigt sie passend zur Position an.
 * Gleiche Rechnung wie beim Abspielen auf dem PC ([AudioEngine]), damit beide Wellen gleich aussehen.
 * Bis die Auswertung fertig ist (meist 1–3 s), bewegt sich die Welle wie bisher als Zier.
 */
object LevelMap {
    private const val STEP_MS = 50
    private const val RATE = 22050
    // Tiefpass wie in AudioEngine (0,04 bei 44,1 kHz ≈ 280 Hz) – auf 22,05 kHz umgerechnet
    private const val LP = 0.078f

    private val cache = object : LinkedHashMap<Long, FloatArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FloatArray>?) = size > 40
    }
    private val busy = HashSet<Long>()
    /** Fehlgeschlagen (z. B. Handy kurz weg): nach 30 s nochmal versuchen. */
    private val failed = HashMap<Long, Long>()

    /** Pegel (tief, hoch) des Liedes [id] an [posMs]; null = noch nicht ausgewertet (Auswertung startet dann). */
    fun at(id: Long?, posMs: Long): Pair<Float, Float>? {
        if (id == null) return null
        val a = synchronized(this) { cache[id] } ?: run { request(id); return null }
        val i = (posMs / STEP_MS).toInt() * 2
        if (i < 0 || i + 1 >= a.size) return 0f to 0f
        return a[i] to a[i + 1]
    }

    /** Auswertung im Hintergrund anstoßen (auch schon für das nächste Lied). */
    fun request(id: Long) {
        synchronized(this) { if (id in cache || id in busy || busy.size >= 2) return
            if ((failed[id] ?: 0L) > System.currentTimeMillis() - 30_000) return
            busy += id }
        val t = Thread({
            val r = try { analyze(id) } catch (e: Throwable) { null }
            synchronized(this) { busy -= id; if (r != null) cache[id] = r else failed[id] = System.currentTimeMillis() }
        }, "LevelMap")
        t.isDaemon = true
        t.priority = Thread.MIN_PRIORITY
        t.start()
    }

    private fun analyze(id: Long): FloatArray? {
        // Lied am PC: direkt aus der Datei; sonst einmal still vom Handy
        val url = PcLibrary.byId(id)?.let { PcLibrary.fileOf(it) }?.takeIf { it.isFile }?.absolutePath ?: PhoneLink.fileUrl(id) ?: return null
        val g = FFmpegFrameGrabber(url).apply {
            sampleMode = FrameGrabber.SampleMode.SHORT
            sampleRate = RATE
            audioChannels = 1
            setOption("rw_timeout", "15000000")
        }
        val out = ArrayList<Float>(20000)
        try {
            g.start()
            val rate = if (g.sampleRate > 0) g.sampleRate else RATE
            val win = rate * STEP_MS / 1000
            var lp = 0f
            var sumLow = 0.0; var sumHigh = 0.0; var cnt = 0
            while (true) {
                val f = g.grabSamples() ?: break
                val buf = f.samples?.firstOrNull() as? ShortBuffer ?: continue
                val ch = f.audioChannels.coerceAtLeast(1)
                val n = buf.remaining() / ch
                for (i in 0 until n) {
                    val x = buf.get(buf.position() + i * ch).toFloat()
                    lp += (x - lp) * LP
                    sumLow += (lp * lp).toDouble(); val hp = x - lp; sumHigh += (hp * hp).toDouble()
                    if (++cnt >= win) {
                        out += (Math.sqrt(sumLow / cnt) / 9000.0).toFloat().coerceIn(0f, 1f)
                        out += (Math.sqrt(sumHigh / cnt) / 5000.0).toFloat().coerceIn(0f, 1f)
                        sumLow = 0.0; sumHigh = 0.0; cnt = 0
                    }
                }
            }
        } finally {
            try { g.stop(); g.release() } catch (e: Throwable) { }
        }
        return if (out.isEmpty()) null else out.toFloatArray()
    }
}
