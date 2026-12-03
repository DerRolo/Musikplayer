package de.musikplayer.desktop

import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FrameGrabber
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * Spielt ein Lied als Stream (HTTP vom Handy) über FFmpeg ab – MP3, M4A/AAC, FLAC, OGG, OPUS, WAV …
 * Ausgabe über die Windows-Standardausgabe (Java Sound). Ein Lied zur Zeit; [load] ersetzt das laufende.
 */
class AudioEngine {
    @Volatile var volume: Float = 0.8f
    /** Ausblenden (Sleep-Timer/Ausklingen am Handy): 1 = normal. */
    @Volatile var fade: Float = 1f
    /** Lautstärke-Angleichung je Lied (1 = unverändert, auch > 1 möglich). */
    @Volatile var gain: Float = 1f
    /** Position im ganzen Lied (ms). */
    @Volatile var positionMs: Long = 0L
        private set
    @Volatile var paused: Boolean = false
        private set
    /** Läuft gerade ein Lied (geladen, nicht zu Ende)? */
    @Volatile var active: Boolean = false
        private set
    @Volatile var error: String? = null
        private set
    /** Pegel der gerade gespielten Musik für den Equalizer, 0..1: tiefe und hohe Anteile (grob, ohne FFT). */
    @Volatile var lowLevel: Float = 0f
        private set
    @Volatile var highLevel: Float = 0f
        private set

    /** Wird (im Abspiel-Thread) aufgerufen, wenn das Lied zu Ende ist. [token] = Wert von [load]. */
    var onEnded: ((token: Long) -> Unit)? = null

    private var thread: Thread? = null
    @Volatile private var stopFlag = false
    @Volatile private var seekTo = -1L
    @Volatile private var token = 0L

    init {
        // FFmpeg soll nicht in die Konsole plaudern
        try { avutil.av_log_set_level(avutil.AV_LOG_ERROR) } catch (e: Throwable) { }
    }

    /** Lied laden. [startMs]/[endMs] = Bereich im Lied (Stille-Schnitt vom Handy, 0 = bis zum Ende). */
    @Synchronized
    fun load(url: String, startMs: Long, endMs: Long, play: Boolean, tok: Long) {
        stopInternal()
        token = tok
        paused = !play
        positionMs = startMs
        error = null
        stopFlag = false
        seekTo = -1L
        active = true
        val t = Thread({ run(url, startMs, endMs, tok) }, "AudioEngine")
        t.isDaemon = true
        thread = t
        t.start()
    }

    fun seek(ms: Long) { seekTo = ms.coerceAtLeast(0); positionMs = seekTo }
    fun setPaused(p: Boolean) { paused = p }

    @Synchronized
    fun stop() { stopInternal() }

    /** Anhalten und warten, bis die Datei wirklich freigegeben ist – Windows sperrt sie, solange sie gelesen wird (vor Verschieben/Löschen nötig). */
    @Synchronized
    fun stopAndWait() {
        stopFlag = true
        thread?.let { if (it !== Thread.currentThread()) it.join(4000) }
        thread = null
        active = false
        lowLevel = 0f; highLevel = 0f
    }

    private fun stopInternal() {
        stopFlag = true
        thread?.let { if (it !== Thread.currentThread()) it.join(300) } // ein alter Thread beendet sich über das Token selbst
        thread = null
        active = false
        lowLevel = 0f; highLevel = 0f
    }

    private fun run(url: String, startMs: Long, endMs: Long, tok: Long) {
        var g: FFmpegFrameGrabber? = null
        var line: SourceDataLine? = null
        var natural = false
        try {
            g = FFmpegFrameGrabber(url).apply {
                sampleMode = FrameGrabber.SampleMode.SHORT
                sampleRate = 44100
                audioChannels = 2
                setOption("reconnect", "1")
                setOption("reconnect_streamed", "1")
                setOption("rw_timeout", "15000000")
            }
            g.start()
            val rate = if (g.sampleRate > 0) g.sampleRate else 44100
            if (startMs > 0) g.setTimestamp(startMs * 1000L)
            val fmt = AudioFormat(rate.toFloat(), 16, 2, true, false)
            line = AudioSystem.getSourceDataLine(fmt)
            line.open(fmt, rate * 4 / 4) // etwa 250 ms Puffer: kurze Reaktionszeit bei Pause/Spulen
            line.start()
            var base = startMs
            var frames = 0L
            var lineRunning = true
            var bytes = ByteArray(0)
            var lp = 0f
            // token: Ein neues load() beendet auch einen alten Thread, der noch im Netz hängt
            while (!stopFlag && token == tok) {
                val s = seekTo
                if (s >= 0) {
                    seekTo = -1L
                    g.setTimestamp(s * 1000L)
                    line.flush()
                    base = s; frames = 0L
                }
                if (paused) {
                    lowLevel = 0f; highLevel = 0f
                    if (lineRunning) { line.stop(); lineRunning = false }
                    Thread.sleep(20)
                    continue
                }
                if (!lineRunning) { line.start(); lineRunning = true }
                val f = g.grabSamples() ?: run { natural = true; null } ?: break
                val planes = f.samples ?: continue
                if (planes.isEmpty()) continue
                val ch = f.audioChannels.coerceAtLeast(1)
                val vol = (volume * fade).coerceIn(0f, 1f)
                // in 16-Bit-Stereo umwandeln (verschachtelt oder pro Kanal eine Ebene)
                val left: ShortBuffer = planes[0] as? ShortBuffer ?: continue
                val right: ShortBuffer? = if (planes.size > 1) planes[1] as? ShortBuffer else null
                val n = if (right != null) left.remaining() else left.remaining() / ch
                if (bytes.size < n * 4) bytes = ByteArray(n * 4)
                var o = 0
                var sumLow = 0.0; var sumHigh = 0.0
                for (i in 0 until n) {
                    val l: Int; val r: Int
                    if (right != null) { l = left.get(left.position() + i).toInt(); r = right.get(right.position() + i).toInt() }
                    else {
                        val b = left.position() + i * ch
                        l = left.get(b).toInt(); r = if (ch > 1) left.get(b + 1).toInt() else l
                    }
                    // Equalizer: einfacher Tiefpass trennt Bass von Höhen
                    val x = (l + r) * 0.5f
                    lp += (x - lp) * 0.04f
                    sumLow += (lp * lp).toDouble(); val hp = x - lp; sumHigh += (hp * hp).toDouble()
                    val gn = gain
                    val lv = (l * vol * gn).toInt().coerceIn(-32768, 32767); val rv = (r * vol * gn).toInt().coerceIn(-32768, 32767)
                    bytes[o++] = lv.toByte(); bytes[o++] = (lv shr 8).toByte()
                    bytes[o++] = rv.toByte(); bytes[o++] = (rv shr 8).toByte()
                }
                line.write(bytes, 0, o)
                if (n > 0) {
                    lowLevel = (Math.sqrt(sumLow / n) / 9000.0).toFloat().coerceIn(0f, 1f)
                    highLevel = (Math.sqrt(sumHigh / n) / 5000.0).toFloat().coerceIn(0f, 1f)
                }
                frames += n
                val buffered = (line.bufferSize - line.available()) / 4
                positionMs = base + ((frames - buffered).coerceAtLeast(0) * 1000L / rate)
                if (endMs > 0 && positionMs >= endMs) { natural = true; break }
            }
            if (natural && !stopFlag && token == tok) line.drain()
        } catch (e: Throwable) {
            if (!stopFlag) error = e.message ?: e.javaClass.simpleName
            natural = !stopFlag
        } finally {
            try { line?.stop(); line?.close() } catch (e: Throwable) { }
            try { g?.stop(); g?.release() } catch (e: Throwable) { }
            if (token == tok) active = false
        }
        if (natural && !stopFlag && token == tok) onEnded?.invoke(tok)
    }
}
