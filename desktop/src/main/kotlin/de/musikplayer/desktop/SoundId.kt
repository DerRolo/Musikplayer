package de.musikplayer.desktop

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Klang-Erkennung („Klang-ID“) – GLEICHE DATEI auf Handy (app/…/SoundId.kt) und PC (desktop/…/SoundId.kt),
 * nur die package-Zeile unterscheidet sich. Bei Änderungen beide Dateien gleich halten und [VERSION] erhöhen.
 *
 * 1. [audioKey]: Schlüssel aus den reinen Musikdaten einer Datei (ohne Name, Tags und Cover). Gleich = dieselbe Datei,
 *    auch wenn sie umbenannt oder neu getaggt wurde. Sofort, ohne Abspielen.
 * 2. [Builder]/[compute]: Klang-Fingerabdruck (Prinzip wie AcoustID/Shazam, aber offline und eigen): aus 45 s Ton
 *    entstehen ~960 Zahlen (je 32 Bit). Erkennt dasselbe Lied auch in anderer Qualität, anderem Format, anderer Lautstärke.
 * 3. [Index]: schnelle Suche eines Fingerabdrucks in vielen anderen; [ber] = Anteil abweichender Bits (0 = gleich, ~0,5 = fremd).
 */
object SoundId {
    /** Version des Verfahrens: ändert sie sich, werden alte Fingerabdrücke neu berechnet. */
    const val VERSION = 1
    const val RATE = 5512
    private const val N = 2048
    private const val HOP = 256
    /** Ausschnitt: ab 20 s, 45 s lang (kurze Lieder: von vorn). */
    const val START_MS = 20_000L
    const val LEN_MS = 45_000L

    /** Ab wo der Decoder liefern soll – beide Seiten wählen gleich (Abweichungen gleicht die Suche über den Versatz aus). */
    fun startMs(durationMs: Long): Long = if (durationMs >= START_MS + LEN_MS + 5_000) START_MS else 0L

    // ---------- Fingerabdruck ----------

    /** Nimmt Mono-Ton in beliebiger Abtastrate entgegen (Stück für Stück) und rechnet auf [RATE] herunter. */
    class Builder(private val srcRate: Int) {
        private val out = FloatArray((LEN_MS * RATE / 1000).toInt())
        private var n = 0
        private var acc = 0.0
        private var cnt = 0
        private var bin = 0L
        private var pos = 0L
        val full: Boolean get() = n >= out.size

        /** Weitere Abtastwerte (−1..1). Gibt false zurück, sobald genug da ist. */
        fun feed(samples: FloatArray, count: Int = samples.size): Boolean {
            for (i in 0 until count) {
                val b = pos * RATE / srcRate
                if (b != bin) {
                    if (cnt > 0 && n < out.size) out[n++] = (acc / cnt).toFloat()
                    acc = 0.0; cnt = 0; bin = b
                }
                acc += samples[i]; cnt++; pos++
                if (n >= out.size) return false
            }
            return true
        }

        fun finish(): IntArray = compute(samples())

        /** Der heruntergerechnete Ton (Mono, [RATE]) – auch für das Klangprofil ([SoundFeel]), ohne nochmal zu dekodieren. */
        fun samples(): FloatArray {
            if (cnt > 0 && n < out.size) { out[n++] = (acc / cnt).toFloat(); cnt = 0; acc = 0.0 }
            return out.copyOf(n)
        }
    }

    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val edges: IntArray = IntArray(34) { i ->
        val f = 300.0 * Math.pow(2000.0 / 300.0, i / 33.0)
        (f * N / RATE).toInt()
    }

    /** Fingerabdruck aus Ton in [RATE]: je Rahmen 32 Bit (Energie-Unterschiede zwischen 33 Frequenzbändern über die Zeit). */
    fun compute(x: FloatArray): IntArray {
        if (x.size < N + HOP) return IntArray(0)
        val frames = (x.size - N) / HOP + 1
        val re = DoubleArray(N); val im = DoubleArray(N)
        var prev = DoubleArray(33)
        val out = IntArray(frames - 1)
        for (f in 0 until frames) {
            val o = f * HOP
            for (i in 0 until N) { re[i] = (x[o + i] * window[i]).toDouble(); im[i] = 0.0 }
            fft(re, im)
            val e = DoubleArray(33)
            for (b in 0 until 33) {
                var s = 0.0
                for (k in edges[b] until maxOf(edges[b] + 1, edges[b + 1])) s += re[k] * re[k] + im[k] * im[k]
                e[b] = s
            }
            if (f > 0) {
                var w = 0
                for (m in 0 until 32) {
                    val d = (e[m] - e[m + 1]) - (prev[m] - prev[m + 1])
                    if (d > 0) w = w or (1 shl m)
                }
                out[f - 1] = w
            }
            prev = e
        }
        return out
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr; im[b] = im[a] - ti
                    re[a] += tr; im[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Anteil abweichender Bits bei Versatz [off] (b gegenüber a), nur wo beide überlappen. */
    fun ber(a: IntArray, b: IntArray, off: Int): Pair<Float, Int> {
        var diff = 0L; var cnt = 0
        for (i in a.indices) {
            val j = i + off
            if (j < 0 || j >= b.size) continue
            diff += Integer.bitCount(a[i] xor b[j]); cnt++
        }
        return (if (cnt == 0) 1f else diff.toFloat() / (cnt * 32)) to cnt
    }

    data class Match(val item: Int, val ber: Float, val overlap: Int) {
        /** Sicher dasselbe Lied (anderes Format/Qualität/Lautstärke eingeschlossen). */
        val sure: Boolean get() = overlap >= MIN_OVERLAP && ber <= SURE_BER
        /** Wahrscheinlich dasselbe – nur mit Nachfrage. */
        val likely: Boolean get() = overlap >= MIN_OVERLAP && ber <= LIKELY_BER
    }

    const val MIN_OVERLAP = 120
    const val SURE_BER = 0.30f
    const val LIKELY_BER = 0.37f

    /**
     * Suchindex über viele Fingerabdrücke. Abwechselnd die obere bzw. untere Hälfte jedes Rahmens als Schlüssel
     * (spart Speicher); gesucht wird mit beiden Hälften aller Rahmen, Treffer stimmen über den Versatz ab.
     */
    class Index(private val fps: List<IntArray>) {
        private val keys: LongArray

        init {
            // Erst zählen, dann genau passend anlegen: kein zweites riesiges Feld (copyOf) mehr – das war der Speicher-Absturz
            var n = 0
            for (fp in fps) for (f in fp.indices) {
                val v = if (f and 1 == 0) fp[f] ushr 16 else fp[f] and 0xFFFF
                if (v != 0 && v != 0xFFFF) n++
            }
            val arr = LongArray(n)
            var k = 0
            for ((item, fp) in fps.withIndex()) for (f in fp.indices) {
                val half = f and 1
                val v = if (half == 0) fp[f] ushr 16 else fp[f] and 0xFFFF
                if (v == 0 || v == 0xFFFF) continue // Stille/Rauschen ohne Aussage
                val key = (half.toLong() shl 16) or v.toLong()
                arr[k++] = (key shl 40) or (item.toLong() shl 16) or f.toLong()
            }
            arr.sort()
            keys = arr
        }

        /** Bestes passendes Element für [q] (oder null). [skip]: Elemente, die nicht in Frage kommen. */
        fun best(q: IntArray, skip: (Int) -> Boolean = { false }): Match? {
            if (q.isEmpty() || keys.isEmpty()) return null
            val votes = HashMap<Long, Int>()
            for (i in q.indices) for (half in 0..1) {
                val v = if (half == 0) q[i] ushr 16 else q[i] and 0xFFFF
                if (v == 0 || v == 0xFFFF) continue
                val key = (half.toLong() shl 16) or v.toLong()
                var p = lower(key shl 40)
                while (p < keys.size && (keys[p] ushr 40) == key) {
                    val item = ((keys[p] ushr 16) and 0xFFFFFF).toInt()
                    val f = (keys[p] and 0xFFFF).toInt()
                    if (!skip(item)) {
                        val k = (item.toLong() shl 20) or ((f - i + 0x7FFFF).toLong() and 0xFFFFF)
                        votes[k] = (votes[k] ?: 0) + 1
                    }
                    p++
                }
            }
            var best: Match? = null
            for ((k, c) in votes.entries.sortedByDescending { it.value }.take(8)) {
                if (c < 2) break
                val item = (k ushr 20).toInt()
                val off = ((k and 0xFFFFF) - 0x7FFFF).toInt()
                for (d in -1..1) {
                    val (b, ov) = ber(q, fps[item], off + d)
                    if (ov >= MIN_OVERLAP / 2 && (best == null || b < best.ber)) best = Match(item, b, ov)
                }
            }
            return best
        }

        private fun lower(x: Long): Int {
            var lo = 0; var hi = keys.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (keys[m] < x) lo = m + 1 else hi = m }
            return lo
        }
    }

    fun encode(fp: IntArray): String {
        val b = ByteArray(fp.size * 4)
        for ((i, v) in fp.withIndex()) { b[i * 4] = (v ushr 24).toByte(); b[i * 4 + 1] = (v ushr 16).toByte(); b[i * 4 + 2] = (v ushr 8).toByte(); b[i * 4 + 3] = v.toByte() }
        return java.util.Base64.getEncoder().encodeToString(b)
    }

    fun decode(s: String): IntArray = try {
        val b = java.util.Base64.getDecoder().decode(s)
        IntArray(b.size / 4) { i -> ((b[i * 4].toInt() and 255) shl 24) or ((b[i * 4 + 1].toInt() and 255) shl 16) or ((b[i * 4 + 2].toInt() and 255) shl 8) or (b[i * 4 + 3].toInt() and 255) }
    } catch (e: Exception) { IntArray(0) }

    // ---------- Ton-Schlüssel (reine Musikdaten) ----------

    /**
     * Schlüssel aus den Musikdaten ohne Tags: MP3 ohne ID3v2/ID3v1/APE, FLAC ohne Metadaten-Blöcke; andere Formate
     * über die ganze Datei. Gleich bei umbenannter oder neu getaggter Datei. Liest nur 3 × 32 KB.
     */
    fun audioKey(file: File): String? = try {
        RandomAccessFile(file, "r").use { f ->
            val len = f.length()
            if (len < 4096) return null
            var s = 0L; var e = len
            val head = ByteArray(10); f.seek(0); f.readFully(head)
            val ext = file.extension.lowercase()
            if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                val size = ((head[6].toInt() and 0x7F) shl 21) or ((head[7].toInt() and 0x7F) shl 14) or ((head[8].toInt() and 0x7F) shl 7) or (head[9].toInt() and 0x7F)
                s = 10L + size + (if (head[5].toInt() and 0x10 != 0) 10 else 0)
            }
            run {
                // FLAC: „fLaC“ + Metadaten-Blöcke (Tags, Bilder) überspringen
                f.seek(s); val m = ByteArray(4); f.readFully(m)
                if (ext == "flac" && String(m, Charsets.ISO_8859_1) == "fLaC") {
                    var p = s + 4
                    while (p + 4 < len) {
                        f.seek(p); val h = ByteArray(4); f.readFully(h)
                        val last = h[0].toInt() and 0x80 != 0
                        val bl = ((h[1].toInt() and 255) shl 16) or ((h[2].toInt() and 255) shl 8) or (h[3].toInt() and 255)
                        p += 4 + bl
                        if (last) break
                    }
                    s = p
                }
            }
            if (len >= 128) { val t = ByteArray(3); f.seek(len - 128); f.readFully(t); if (String(t, Charsets.ISO_8859_1) == "TAG") e = len - 128 }
            if (e - 32 > s) {
                val a = ByteArray(32); f.seek(e - 32); f.readFully(a)
                if (String(a, 0, 8, Charsets.ISO_8859_1) == "APETAGEX") {
                    val size = (a[12].toLong() and 255) or ((a[13].toLong() and 255) shl 8) or ((a[14].toLong() and 255) shl 16) or ((a[15].toLong() and 255) shl 24)
                    val hasHeader = (a[23].toInt() and 0x80) != 0
                    e -= size + (if (hasHeader) 32 else 0)
                }
            }
            val n = e - s
            if (n < 4096) return null
            val md = MessageDigest.getInstance("SHA-1")
            md.update(n.toString().toByteArray())
            val chunk = minOf(32 * 1024L, n / 4).toInt()
            val buf = ByteArray(chunk)
            for (q in 1..3) { f.seek(s + n * q / 4 - chunk / 2); f.readFully(buf); md.update(buf) }
            md.digest().joinToString("") { "%02x".format(it) }.take(24)
        }
    } catch (e: Exception) { null }

    // ---------- Beste Angaben ----------

    private val JUNK = Regex(
        "(official|offizielle?s?|video|audio|lyrics?|lyric video|hd|hq|4k|remaster(ed)?\\s*\\d*|320\\s*kbps|kbps|www\\.|\\.com|free download|" +
            "visuali[sz]er|music video|clip officiel|\\[.*?]|_)", RegexOption.IGNORE_CASE
    )

    /**
     * Wie „sauber“ sind die Angaben eines Liedes? Höher = besser. Interpret gesetzt (und nicht im Titel), Titel ohne
     * Zusätze wie „(Official Video)“, „[HD]“, „320kbps“, Unterstriche oder Titelnummern, Album und Genre vorhanden.
     */
    fun metaScore(title: String, artist: String, album: String, genre: String, unknownArtist: String): Int {
        var s = 0
        val a = artist.trim()
        val hasArtist = a.isNotEmpty() && a != unknownArtist
        if (hasArtist) s += 4
        if (hasArtist && !title.contains(a, ignoreCase = true)) s += 2
        if (!hasArtist && title.contains(" - ")) s -= 1
        if (!JUNK.containsMatchIn(title)) s += 3 else s -= JUNK.findAll(title).count()
        if (Regex("^\\d{1,3}[ ._-]").containsMatchIn(title.trim())) s -= 1
        if (title.isNotBlank() && title.trim().length >= 2) s += 1
        if (album.isNotBlank()) s += 1
        if (genre.isNotBlank()) s += 1
        return s
    }
}
