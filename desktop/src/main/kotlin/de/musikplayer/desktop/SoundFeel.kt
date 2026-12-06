package de.musikplayer.desktop

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Klangprofil eines Liedes – wie es sich anhört, nicht wie es heißt: Tempo, Energie, Helligkeit und wie deutlich der Takt ist.
 * Berechnet aus demselben Tonausschnitt wie die Klang-ID ([SoundId], 45 s, Mono, 5512 Hz), auf Smartphone und PC gleich.
 * Dient den Vorschlägen: passt der Klang zu dem, was gerade lief, und passt der Übergang von Lied zu Lied?
 */
object SoundFeel {
    /** Version des Verfahrens: ändert sie sich, werden alte Profile neu berechnet. */
    const val VERSION = 1

    /**
     * [bpm] Tempo (Schläge je Minute), [energy] 0..1 (leise/ruhig … laut/kräftig), [bright] 0..1 (dumpf/warm … hell/scharf),
     * [pulse] 0..1 (kaum Takt … deutlicher, tanzbarer Takt).
     */
    class Feel(val bpm: Float, val energy: Float, val bright: Float, val pulse: Float) {
        fun encode(): String = String.format(Locale.ROOT, "%.1f;%.3f;%.3f;%.3f", bpm, energy, bright, pulse)
    }

    fun decode(s: String): Feel? = try {
        val p = s.split(';')
        if (p.size < 4) null else Feel(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat())
    } catch (e: Exception) { null }

    /** Profil aus Mono-Ton in [rate] (normalerweise [SoundId.RATE]); null bei zu kurzem oder stummem Ausschnitt. */
    fun compute(x: FloatArray, rate: Int = SoundId.RATE): Feel? {
        val hop = max(1, rate / 100)                   // ~100 Rahmen je Sekunde
        val frames = x.size / hop - 1
        if (frames < 1000) return null                 // unter ~10 s: zu wenig für ein Tempo
        val fps = rate.toDouble() / hop

        // Tiefen (Bass, Bassdrum) über einen einfachen Tiefpass (~150 Hz); dazu Gesamt- und Änderungsenergie
        val a = exp(-2 * PI * 150.0 / rate)
        val low = FloatArray(x.size)
        var lp = 0.0; var prev = 0.0; var sumSq = 0.0; var sumDiff = 0.0
        for (i in x.indices) {
            val v = x[i].toDouble()
            lp = (1 - a) * v + a * lp; low[i] = lp.toFloat()
            val d = v - prev; prev = v
            sumDiff += d * d; sumSq += v * v
        }
        val rmsAll = DoubleArray(frames); val rmsLow = DoubleArray(frames)
        for (f in 0 until frames) {
            var e = 0.0; var el = 0.0
            val from = f * hop
            for (i in from until from + 2 * hop) { val v = x[i].toDouble(); val w = low[i].toDouble(); e += v * v; el += w * w }
            rmsAll[f] = sqrt(e / (2 * hop)); rmsLow[f] = sqrt(el / (2 * hop))
        }
        if (sumSq < 1e-6) return null

        // Energie: mittlere Lautheit (−35 dB … −6 dB) → 0..1
        val meanRms = rmsAll.average()
        val db = 20 * log10(meanRms.coerceAtLeast(1e-6))
        val loud = ((db + 35) / 29).coerceIn(0.0, 1.0)

        // Helligkeit: Schwerpunkt des Spektrums, geschätzt aus dem Verhältnis Änderungs- zu Gesamtenergie
        val centroid = rate / (2 * PI) * sqrt(sumDiff / sumSq)
        val bright = ((ln(centroid.coerceAtLeast(1.0)) - ln(200.0)) / (ln(2500.0) - ln(200.0))).coerceIn(0.0, 1.0)

        // Einsätze: Anstieg der (logarithmischen) Lautheit, gesamt und in den Tiefen
        val onset = DoubleArray(frames)
        for (f in 1 until frames) {
            val d1 = ln(1e-4 + rmsAll[f]) - ln(1e-4 + rmsAll[f - 1])
            val d2 = ln(1e-4 + rmsLow[f]) - ln(1e-4 + rmsLow[f - 1])
            onset[f] = max(0.0, d1) + max(0.0, d2)
        }
        val mean = onset.average()
        for (f in onset.indices) onset[f] -= mean

        // Tempo: Selbstähnlichkeit der Einsätze für 60–190 Schläge je Minute; leichte Vorliebe für ~120 (gegen halbe/doppelte Werte)
        val lagMin = (60 * fps / 190).toInt(); val lagMax = min(frames / 3, (60 * fps / 60).toInt() + 1)
        var acf0 = 0.0
        for (f in onset.indices) acf0 += onset[f] * onset[f]
        if (acf0 <= 0) return null
        fun acf(l: Int): Double { var s = 0.0; for (f in 0 until frames - l) s += onset[f] * onset[f + l]; return s / acf0 }
        val ac = DoubleArray(2 * lagMax + 2)
        for (l in lagMin..min(2 * lagMax, frames - 1)) ac[l] = acf(l)
        var best = -1; var bestV = Double.NEGATIVE_INFINITY
        for (l in lagMin..lagMax) {
            val bpm = 60 * fps / l
            val prior = exp(-0.5 * (ln(bpm / 120.0) / ln(2.0) / 0.9).let { it * it })
            val v = (ac[l] + 0.5 * (if (2 * l < ac.size) ac[2 * l] else 0.0)) * prior
            if (v > bestV) { bestV = v; best = l }
        }
        if (best < 0) return null
        // genauer zwischen zwei Rahmen (Parabel durch die Nachbarn)
        var lag = best.toDouble()
        if (best in (lagMin + 1) until lagMax) {
            val y0 = ac[best - 1]; val y1 = ac[best]; val y2 = ac[best + 1]
            val den = y0 - 2 * y1 + y2
            if (den < 0) lag += (0.5 * (y0 - y2) / den).coerceIn(-0.5, 0.5)
        }
        val bpm = 60 * fps / lag
        val pulse = (ac[best] / 0.45).coerceIn(0.0, 1.0)
        // Energie: vor allem Lautheit, dazu Takt und Helligkeit (kräftige Musik ist meist laut, treibend, hell)
        val energy = (0.65 * loud + 0.2 * pulse + 0.15 * bright).coerceIn(0.0, 1.0)
        return Feel(bpm.toFloat(), energy.toFloat(), bright.toFloat(), pulse.toFloat())
    }

    /**
     * Wie ähnlich klingen zwei Lieder (0..1)? Energie zählt am meisten, dann Helligkeit, Tempo (halbes/doppeltes zählt als gleich,
     * bei undeutlichem Takt weniger) und Takt.
     */
    fun similarity(a: Feel, b: Feel): Double {
        val t = listOf(0.5, 1.0, 2.0).minOf { k -> abs(ln(a.bpm * k / b.bpm) / ln(2.0)) }
        val simT = exp(-(t / 0.15) * (t / 0.15))
        val wT = 0.3 + 0.7 * min(a.pulse, b.pulse)
        val simE = (1 - abs(a.energy - b.energy) * 1.6).coerceIn(0.0, 1.0)
        val simB = (1 - abs(a.bright - b.bright) * 1.6).coerceIn(0.0, 1.0)
        val simP = (1 - abs(a.pulse - b.pulse) * 1.2).coerceIn(0.0, 1.0)
        return (2.0 * simE + 1.2 * simB + wT * simT + 0.8 * simP) / (2.0 + 1.2 + wT + 0.8)
    }
}
