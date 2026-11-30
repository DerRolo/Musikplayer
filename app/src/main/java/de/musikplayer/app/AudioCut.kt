package de.musikplayer.app

import java.io.File

/**
 * Verlustfreies Zuschneiden von MP3-Dateien (ohne neu zu kodieren): Es werden nur ganze MP3-Rahmen (je ~26 ms)
 * übernommen. Tags (ID3v2 vorn, ID3v1/APE hinten, Cover) bleiben erhalten; ein Xing/Info-Kopf (für VBR-Länge und
 * Spulen) wird auf die neue Länge umgerechnet. Andere Formate kann die App nicht verlustfrei schneiden.
 */
object AudioCut {
    fun canCut(path: String): Boolean = path.substringAfterLast('.', "").equals("mp3", true)

    private class Frame(val off: Int, val len: Int)

    private val BR1 = intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
    private val BR2 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
    private val BR3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val BRV2L1 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
    private val BRV2L23 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    private val SR = arrayOf(intArrayOf(11025, 12000, 8000), intArrayOf(0, 0, 0), intArrayOf(22050, 24000, 16000), intArrayOf(44100, 48000, 32000))

    /** Rahmenlänge in Bytes (0 = kein gültiger Kopf), Abtastrate und Abtastwerte je Rahmen. */
    private fun header(b: ByteArray, p: Int): Triple<Int, Int, Int>? {
        if (p + 4 > b.size) return null
        val b0 = b[p].toInt() and 255; val b1 = b[p + 1].toInt() and 255; val b2 = b[p + 2].toInt() and 255
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val ver = (b1 shr 3) and 3   // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5
        val layer = (b1 shr 1) and 3 // 1 = III, 2 = II, 3 = I
        if (ver == 1 || layer == 0) return null
        val bri = (b2 shr 4) and 15; val sri = (b2 shr 2) and 3; val pad = (b2 shr 1) and 1
        if (bri == 0 || bri == 15 || sri == 3) return null
        val br = 1000 * when {
            ver == 3 && layer == 3 -> BR1[bri]
            ver == 3 && layer == 2 -> BR2[bri]
            ver == 3 -> BR3[bri]
            layer == 3 -> BRV2L1[bri]
            else -> BRV2L23[bri]
        }
        val sr = SR[ver][sri]
        if (sr == 0) return null
        val samples = when { layer == 3 -> 384; layer == 2 -> 1152; ver == 3 -> 1152; else -> 576 }
        val len = when {
            layer == 3 -> (12 * br / sr + pad) * 4
            layer == 1 && ver != 3 -> 72 * br / sr + pad
            else -> 144 * br / sr + pad
        }
        return if (len < 21) null else Triple(len, sr, samples)
    }

    /**
     * [src] zuschneiden: behalten wird [startMs] bis [endMs] (endMs ≤ 0 = bis zum Ende). Ergebnis nach [out].
     * Gibt false zurück, wenn die Datei nicht als MP3 lesbar ist.
     */
    fun cutMp3(src: File, out: File, startMs: Long, endMs: Long): Boolean {
        val b = src.readBytes()
        var s = 0
        if (b.size > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) {
            val size = ((b[6].toInt() and 0x7F) shl 21) or ((b[7].toInt() and 0x7F) shl 14) or ((b[8].toInt() and 0x7F) shl 7) or (b[9].toInt() and 0x7F)
            s = 10 + size + (if (b[5].toInt() and 0x10 != 0) 10 else 0)
        }
        var e = b.size
        if (e - 128 > s && String(b, e - 128, 3, Charsets.ISO_8859_1) == "TAG") e -= 128
        if (e - 32 > s && String(b, e - 32, 8, Charsets.ISO_8859_1) == "APETAGEX") {
            val size = (b[e - 20].toInt() and 255) or ((b[e - 19].toInt() and 255) shl 8) or ((b[e - 18].toInt() and 255) shl 16) or ((b[e - 17].toInt() and 255) shl 24)
            val hasHeader = (b[e - 9].toInt() and 0x80) != 0
            e -= size + (if (hasHeader) 32 else 0)
        }
        if (e <= s) return false
        // ersten gültigen Rahmen suchen (zwei Rahmen hintereinander = sicher)
        var p = s
        while (p < e - 4) {
            val h = header(b, p)
            if (h != null && header(b, p + h.first) != null) break
            p++
        }
        val frames = ArrayList<Frame>()
        var sr = 0; var spf = 0
        while (p < e) {
            val h = header(b, p) ?: break
            if (p + h.first > e) break
            frames += Frame(p, h.first)
            sr = h.second; spf = h.third
            p += h.first
        }
        if (frames.size < 10 || sr == 0) return false
        // Xing/Info-Kopf im ersten Rahmen?
        val f0 = frames[0]
        val ver = (b[f0.off + 1].toInt() shr 3) and 3
        val mono = ((b[f0.off + 3].toInt() and 255) shr 6) == 3
        val side = if (ver == 3) (if (mono) 17 else 32) else (if (mono) 9 else 17)
        val tagAt = f0.off + 4 + side
        val xing = tagAt + 8 < e && String(b, tagAt, 4, Charsets.ISO_8859_1).let { it == "Xing" || it == "Info" }
        val vbri = !xing && f0.off + 40 < e && String(b, f0.off + 36, 4, Charsets.ISO_8859_1) == "VBRI"
        val audio = if (xing || vbri) frames.subList(1, frames.size) else frames
        val frameMs = spf * 1000.0 / sr
        // einen Rahmen früher anfangen (Bit-Reservoir), einen später aufhören
        val i0 = ((startMs / frameMs).toInt() - 1).coerceIn(0, audio.size - 1)
        val i1 = (if (endMs <= 0) audio.size else (Math.ceil(endMs / frameMs).toInt() + 1)).coerceIn(i0 + 1, audio.size)
        val keep = audio.subList(i0, i1)
        val audioBytes = keep.sumOf { it.len.toLong() }
        out.outputStream().buffered(1 shl 16).use { o ->
            o.write(b, 0, s)
            if (xing) {
                val x = b.copyOfRange(f0.off, f0.off + f0.len)
                val t = tagAt - f0.off
                val flags = ((x[t + 4].toInt() and 255) shl 24) or ((x[t + 5].toInt() and 255) shl 16) or ((x[t + 6].toInt() and 255) shl 8) or (x[t + 7].toInt() and 255)
                var q = t + 8
                fun put32(v: Long) { x[q] = (v ushr 24).toByte(); x[q + 1] = (v ushr 16).toByte(); x[q + 2] = (v ushr 8).toByte(); x[q + 3] = v.toByte(); q += 4 }
                if (flags and 1 != 0 && q + 4 <= x.size) put32(keep.size.toLong())
                if (flags and 2 != 0 && q + 4 <= x.size) put32(audioBytes + f0.len)
                if (flags and 4 != 0 && q + 100 <= x.size) {
                    // Sprungtabelle neu: Position (in 1/256 der Datei) bei 0 %, 1 %, … 99 % der Zeit
                    var acc = 0L
                    val starts = LongArray(keep.size)
                    for ((k, f) in keep.withIndex()) { starts[k] = acc; acc += f.len }
                    for (i in 0 until 100) {
                        val idx = (i * keep.size / 100).coerceIn(0, keep.size - 1)
                        x[q + i] = ((starts[idx] * 256 / maxOf(1L, audioBytes)).coerceIn(0, 255)).toByte()
                    }
                }
                o.write(x)
            }
            for (f in keep) o.write(b, f.off, f.len)
            o.write(b, e, b.size - e)
        }
        return true
    }
}
