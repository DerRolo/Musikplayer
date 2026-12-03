package de.musikplayer.desktop

import java.io.File
import java.io.RandomAccessFile

/**
 * Titel, Interpret und Album in MP3-Dateien schreiben (ID3v2). Andere Felder (Cover, Songtext, Genre …) bleiben erhalten.
 * Sicher: erst eine Kopie schreiben und prüfen, dann tauschen – bei Fehlern bleibt das Original unverändert.
 * Unbekannte Fälle (unsynchronisierte Tags, erweiterte Kopfzeilen, ID3v2.2) werden nicht angefasst.
 * (Gleiche Datei in Handy- und PC-App.)
 */
object Id3Tags {
    private class Frame(val id: String, val flags: ByteArray, val data: ByteArray)

    /** null-Werte bleiben unverändert. true = geschrieben. */
    fun writeMp3(f: File, title: String?, artist: String?, album: String?): Boolean {
        if (!f.extension.equals("mp3", true) || !f.isFile) return false
        if (title == null && artist == null && album == null) return true
        return try { write(f, title, artist, album) } catch (e: Exception) { false }
    }

    private fun write(f: File, title: String?, artist: String?, album: String?): Boolean {
        var ver = 3
        var frames = ArrayList<Frame>()
        var audioStart = 0L
        RandomAccessFile(f, "r").use { raf ->
            val h = ByteArray(10)
            if (raf.length() >= 10 && raf.read(h) == 10 && h[0] == 'I'.code.toByte() && h[1] == 'D'.code.toByte() && h[2] == '3'.code.toByte()) {
                ver = h[3].toInt()
                if (ver != 3 && ver != 4) return false
                val flags = h[5].toInt()
                if ((flags and 0x80) != 0 || (flags and 0x40) != 0) return false // unsynchronisiert / erweiterte Kopfzeile
                val size = syncsafe(h, 6)
                val tag = ByteArray(size)
                raf.readFully(tag)
                audioStart = 10L + size + (if ((flags and 0x10) != 0) 10 else 0)
                var p = 0
                while (p + 10 <= tag.size) {
                    if (tag[p].toInt() == 0) break
                    val id = String(tag, p, 4, Charsets.ISO_8859_1)
                    if (!id.all { it.isLetterOrDigit() }) break
                    val len = if (ver == 4) syncsafe(tag, p + 4) else be32(tag, p + 4)
                    if (len < 0 || p + 10 + len > tag.size) break
                    frames += Frame(id, tag.copyOfRange(p + 8, p + 10), tag.copyOfRange(p + 10, p + 10 + len))
                    p += 10 + len
                }
            }
        }
        fun put(id: String, v: String?) {
            if (v == null) return
            frames = ArrayList(frames.filter { it.id != id })
            if (v.isBlank()) return
            frames.add(0, Frame(id, byteArrayOf(0, 0), text(v, ver)))
        }
        put("TIT2", title); put("TPE1", artist); put("TALB", album)

        // neues Tag zusammensetzen (mit etwas Platz für spätere Änderungen)
        val body = java.io.ByteArrayOutputStream()
        for (fr in frames) {
            body.write(fr.id.toByteArray(Charsets.ISO_8859_1))
            body.write(if (ver == 4) syncsafeBytes(fr.data.size) else be32Bytes(fr.data.size))
            body.write(fr.flags)
            body.write(fr.data)
        }
        body.write(ByteArray(1024))
        val tagBytes = body.toByteArray()
        val tmp = File(f.parentFile, f.name + ".tagtmp")
        try {
            tmp.outputStream().buffered(1 shl 16).use { out ->
                out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), ver.toByte(), 0, 0))
                out.write(syncsafeBytes(tagBytes.size))
                out.write(tagBytes)
                f.inputStream().buffered(1 shl 16).use { inp ->
                    var skip = audioStart
                    while (skip > 0) { val s = inp.skip(skip); if (s <= 0) break; skip -= s }
                    inp.copyTo(out)
                }
            }
            // Prüfen: Audioteil gleich lang?
            if (tmp.length() - (10 + tagBytes.size) != f.length() - audioStart) { tmp.delete(); return false }
            val bak = File(f.parentFile, f.name + ".tagbak")
            if (!f.renameTo(bak)) { tmp.delete(); return false }
            if (!tmp.renameTo(f)) { bak.renameTo(f); tmp.delete(); return false }
            bak.delete()
            return true
        } catch (e: Exception) { tmp.delete(); return false }
    }

    /**
     * Titel/Interpret/Album direkt aus den Bytes lesen (TIT2, TPE1/TPE2, TALB). Grund: FFmpeg liest Rahmen mit
     * Kodierung „ISO-8859-1“ als Latin-1, obwohl viele Programme dort UTF-8 hineinschreiben → chinesische/japanische
     * Zeichen werden zu „å›žå®¶“. Hier: ist der Inhalt gültiges UTF-8, wird er als UTF-8 gelesen.
     * Leere Map = nichts gefunden / nicht lesbar.
     */
    fun readMp3(f: File): Map<String, String> {
        if (!f.extension.equals("mp3", true) || !f.isFile) return emptyMap()
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val h = ByteArray(10)
                if (raf.length() < 10 || raf.read(h) != 10 || h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return emptyMap()
                val ver = h[3].toInt()
                if (ver != 3 && ver != 4) return emptyMap()
                val flags = h[5].toInt()
                if ((flags and 0x80) != 0) return emptyMap()
                val size = syncsafe(h, 6)
                if (size <= 0 || size > 16_000_000) return emptyMap()
                val tag = ByteArray(size); raf.readFully(tag)
                var p = 0
                if ((flags and 0x40) != 0 && tag.size >= 4) p = if (ver == 4) syncsafe(tag, 0) else be32(tag, 0) + 4
                val out = HashMap<String, String>()
                while (p + 10 <= tag.size) {
                    if (tag[p].toInt() == 0) break
                    val id = String(tag, p, 4, Charsets.ISO_8859_1)
                    val len = if (ver == 4) syncsafe(tag, p + 4) else be32(tag, p + 4)
                    if (len < 0 || p + 10 + len > tag.size) break
                    val key = when (id) { "TIT2" -> "title"; "TPE1" -> "artist"; "TPE2" -> "album_artist"; "TALB" -> "album"; else -> null }
                    if (key != null && len >= 2) out[key] = decode(tag, p + 10, len)
                    p += 10 + len
                }
                out.filterValues { it.isNotBlank() }
            }
        } catch (e: Exception) { emptyMap() }
    }

    private fun decode(b: ByteArray, o: Int, len: Int): String {
        val enc = b[o].toInt()
        val d = b.copyOfRange(o + 1, o + len)
        val s = when (enc) {
            1 -> if (d.size >= 2 && d[0] == 0xFE.toByte() && d[1] == 0xFF.toByte()) String(d, 2, d.size - 2, Charsets.UTF_16BE)
                 else if (d.size >= 2 && d[0] == 0xFF.toByte() && d[1] == 0xFE.toByte()) String(d, 2, d.size - 2, Charsets.UTF_16LE)
                 else String(d, Charsets.UTF_16LE)
            2 -> String(d, Charsets.UTF_16BE)
            3 -> String(d, Charsets.UTF_8)
            else -> {
                // „ISO-8859-1“ – in der Praxis oft UTF-8: gültiges UTF-8 mit Nicht-ASCII-Zeichen gewinnt
                val dec = Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                try { dec.decode(java.nio.ByteBuffer.wrap(d.copyOf(d.indexOfFirst { it.toInt() == 0 }.let { if (it < 0) d.size else it }))).toString() }
                catch (e: Exception) { String(d, charset("windows-1252")) }
            }
        }
        return s.trimEnd('\u0000').substringBefore('\u0000').trim()
    }

    private fun text(v: String, ver: Int): ByteArray =
        if (ver == 4) byteArrayOf(3) + v.toByteArray(Charsets.UTF_8)
        else byteArrayOf(1) + byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + v.toByteArray(Charsets.UTF_16LE)

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)
    private fun be32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
    private fun syncsafeBytes(n: Int) = byteArrayOf(((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(), ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte())
    private fun be32Bytes(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
}
