package de.musikplayer.app

import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Echter Equalizer: Der Android-[Visualizer] hängt an der Audio-Sitzung des eigenen Players und liefert
 * das Frequenzspektrum dessen, was die App selbst abspielt. Das Mikrofon wird NICHT abgehört und es wird
 * nichts aufgenommen oder gespeichert. Android verlangt dafür trotzdem die Berechtigung „Audio aufnehmen“.
 */
object Spectrum {

    const val BANDS = 28
    private const val MIN_HZ = 40f
    private const val MAX_HZ = 14_000f

    /** Wird vom Wiedergabe-Dienst gesetzt: liefert die Audio-Sitzungs-ID des Players (0 = noch keine). */
    @Volatile
    var sessionIdProvider: (() -> Int)? = null

    private val _bands = MutableStateFlow(FloatArray(BANDS))
    /** Pegel je Band, 0..1, tiefe Töne links. */
    val bands: StateFlow<FloatArray> = _bands

    private var visualizer: Visualizer? = null
    /** Audio-Sitzung, an der die Analyse gerade hängt. */
    private var session = 0
    /** Wann zuletzt Musik (nicht nur Stille) ankam – bleibt das aus, wird die Analyse neu angehängt. */
    @Volatile var lastDataAt = 0L
        private set
    private var lastRestart = 0L

    /** Startet die Analyse. Gibt false zurück, wenn das Gerät sie nicht liefert (dann zeigt die App eine Animation). */
    @Synchronized
    fun start(): Boolean {
        stop()
        val sid = sessionIdProvider?.invoke() ?: return false
        if (sid == 0) return false
        return try {
            val v = Visualizer(sid)
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) process(fft, samplingRate / 1000)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.enabled = true
            visualizer = v
            session = sid
            lastDataAt = System.currentTimeMillis() // Schonfrist bis zu den ersten Daten
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Nutzer zählen: großer Player und Mini-Player können die Analyse gleichzeitig wollen. */
    private var users = 0

    /** Analyse für einen Nutzer anfordern; läuft sie schon (an der aktuellen Audio-Sitzung), wird sie mitbenutzt. */
    @Synchronized
    fun acquire(): Boolean {
        val ok = (visualizer != null && session == (sessionIdProvider?.invoke() ?: 0)) || start()
        if (ok) users++
        return ok
    }

    /**
     * Kommt seit einer Weile nichts an (Audio-Sitzung gewechselt, Wiedergabe neu aufgebaut – manche Geräte liefern dann
     * nur noch Nullen), die Analyse neu anhängen. Höchstens alle 2 s. Wird von der Anzeige bei laufender Musik aufgerufen.
     */
    @Synchronized
    fun keepAlive() {
        if (users == 0) return
        val now = System.currentTimeMillis()
        val stale = now - lastDataAt > 1500 || session != (sessionIdProvider?.invoke() ?: session)
        if (!stale || now - lastRestart < 2000) return
        lastRestart = now
        start()
    }

    /** Neues Lied: Analyse frisch anhängen (manche Geräte verlieren sie beim Neuaufbau der Wiedergabe). */
    @Synchronized
    fun onTrackChanged() {
        if (users > 0 && visualizer != null) start()
    }

    /** Nutzer fertig; der letzte beendet die Analyse. */
    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) stop()
    }

    @Synchronized
    fun stop() {
        visualizer?.let {
            try {
                it.enabled = false
                it.release()
            } catch (e: Exception) {
                // schon freigegeben
            }
        }
        visualizer = null
        _bands.value = FloatArray(BANDS)
    }

    /** Aussteuerung: zuletzt gesehener Spitzenwert (fällt langsam ab). */
    private var agc = 0.5f
    private val LOG_MAX = ln(1f + 128f * 2.4f)

    /** FFT-Bytes (Re/Im-Paare) in [BANDS] logarithmisch verteilte Bänder umrechnen. */
    private fun process(fft: ByteArray, sampleRateHz: Int) {
        val n = fft.size
        if (n < 16 || sampleRateHz <= 0) return
        val hi = minOf(MAX_HZ, sampleRateHz / 2f)
        val ratio = hi / MIN_HZ
        val out = FloatArray(BANDS)
        for (i in 0 until BANDS) {
            val f0 = MIN_HZ * ratio.pow(i.toFloat() / BANDS)
            val f1 = MIN_HZ * ratio.pow((i + 1).toFloat() / BANDS)
            val k0 = max(1, (f0 * n / sampleRateHz).roundToInt())
            val k1 = max(k0, (f1 * n / sampleRateHz).roundToInt()).coerceAtMost(n / 2 - 1)
            var peak = 0f
            for (k in k0..k1) {
                val re = fft[2 * k].toInt()
                val im = fft[2 * k + 1].toInt()
                peak = max(peak, sqrt((re * re + im * im).toFloat()))
            }
            // Höhen sind von Natur aus leiser: sanft anheben; logarithmisch wie das Ohr (laute Stellen sprengen die Skala nicht)
            val tilt = 1f + 1.4f * i / BANDS
            out[i] = (ln(1f + peak * tilt) / LOG_MAX).coerceIn(0f, 1f)
        }
        // Automatische Aussteuerung gegen Sättigung: Spitzen folgen schnell, fallen langsam; dazu Grundrauschen abziehen.
        // So bleibt die Welle bei lauter wie leiser Musik in Bewegung und stößt nie flach oben an (max. 90 %).
        val frameMax = out.max()
        if (frameMax > 0.05f) lastDataAt = System.currentTimeMillis()
        agc = maxOf(frameMax, agc * 0.97f, 0.2f)
        val floor = agc * 0.38f
        for (i in out.indices) out[i] = (((out[i] - floor) / (agc - floor)).coerceIn(0f, 1f)).pow(1.3f) * 0.9f
        _bands.value = out
    }
}
