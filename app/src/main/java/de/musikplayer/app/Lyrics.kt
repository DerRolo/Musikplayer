package de.musikplayer.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Eine Zeile Songtext; [ms] = Stelle im ganzen Lied (ohne Stille-Schnitt), -1 = ohne Zeit. */
class LyricLine(val ms: Long, val text: String)

/** Songtext eines Liedes. [synced] = mit Zeiten (Karaoke), sonst nur Text. [source] = woher (Datei, .lrc, LRCLIB). */
class LyricsData(val lines: List<LyricLine>, val synced: Boolean, val source: String) {
    /** Index der Zeile, die an [ms] gesungen wird (-1 = vor der ersten). */
    fun indexAt(ms: Long): Int {
        if (!synced) return -1
        var lo = 0; var hi = lines.size - 1; var r = -1
        while (lo <= hi) { val m = (lo + hi) ushr 1; if (lines[m].ms <= ms) { r = m; lo = m + 1 } else hi = m - 1 }
        return r
    }

    /** Als LRC; [shift] = Zeitversatz in ms (+ = später), z. B. für den PC. */
    fun toLrc(shift: Long = 0L): String = lines.joinToString("\n") { l ->
        val ms = (l.ms + shift).coerceAtLeast(0)
        if (l.ms < 0) l.text else "[%02d:%02d.%02d]%s".format(ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10, l.text)
    }
}

/**
 * Songtexte für den großen Player (Handy und – über das Handy – PC). Reihenfolge:
 * 1. **.lrc-Datei** neben dem Lied (gleicher Name), 2. **in der Datei** (MP3, ID3-Feld USLT),
 * 3. **online bei LRCLIB** (frei, ohne Konto; meist mit Zeiten für Karaoke).
 * Gefundenes wird gespeichert (auch „nichts gefunden“, dann nach 3 Tagen nochmal online versuchen).
 */
object Lyrics {
    private const val UA = "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )"
    private const val RETRY_MS = 3L * 24 * 3600 * 1000
    private val mem = HashMap<String, LyricsData?>()

    private val TIME = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val OFFSET = Regex("^\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    private val META = Regex("^\\[(ar|ti|al|by|au|length|re|ve|tool|#):.*]$", RegexOption.IGNORE_CASE)

    /** LRC oder reinen Text lesen. */
    fun parse(text: String?, source: String): LyricsData? {
        if (text.isNullOrBlank()) return null
        var offset = 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()
        for (raw in text.replace("\r", "").split('\n')) {
            val line = raw.trim()
            val off = OFFSET.find(line)
            if (off != null) { offset = off.groupValues[1].toLong(); continue }
            if (META.matches(line)) continue
            val times = TIME.findAll(line).toList()
            if (times.isNotEmpty() && line.startsWith("[")) {
                val words = line.substring(times.last().range.last + 1).trim()
                for (m in times) {
                    val frac = m.groupValues[3]
                    val ms = m.groupValues[1].toLong() * 60000 + m.groupValues[2].toLong() * 1000 +
                        (if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toLong())
                    timed += LyricLine((ms - offset).coerceAtLeast(0), words)
                }
            } else plain += LyricLine(-1, line)
        }
        if (timed.size >= 3) return LyricsData(timed.sortedBy { it.ms }, true, source)
        // Text ohne Zeiten: leere Zeilen am Anfang/Ende weg, doppelte Leerzeilen zusammenfassen
        val out = ArrayList<LyricLine>()
        for (l in plain) if (l.text.isNotEmpty() || (out.isNotEmpty() && out.last().text.isNotEmpty())) out += l
        while (out.isNotEmpty() && out.last().text.isEmpty()) out.removeAt(out.size - 1)
        return if (out.count { it.text.isNotEmpty() } >= 2) LyricsData(out, false, source) else null
    }

    fun keyOf(t: Track): String = key(t)

    private fun key(t: Track): String {
        val k = Names.fold(t.artist) + "|" + Names.fold(MusicBrainzGenres.cleanTitle(t.title)) + "|" + (t.durationMs / 3000)
        val d = MessageDigest.getInstance("SHA-1").digest(k.toByteArray())
        return d.take(10).joinToString("") { "%02x".format(it) }
    }

    /** Nur aus dem Speicher (für die erste Anzeige ohne Warten). */
    fun peek(t: Track): LyricsData? = synchronized(mem) { mem[key(t)] }

    suspend fun load(ctx: Context, t: Track): LyricsData? = withContext(Dispatchers.IO) { loadBlocking(ctx, t) }

    /** Songtext suchen (blockiert: Datei lesen, ggf. online). null = keiner gefunden. */
    fun loadBlocking(ctx: Context, t: Track): LyricsData? {
        val k = key(t)
        synchronized(mem) { if (mem.containsKey(k)) return mem[k] }
        val res = find(ctx, t, k)
        synchronized(mem) { mem[k] = res }
        return res
    }

    private fun find(ctx: Context, t: Track, k: String): LyricsData? {
        // 1. .lrc daneben (geht immer vor – die hast du selbst hingelegt)
        val f = File(t.path)
        val lrc = File(f.parentFile, f.nameWithoutExtension + ".lrc")
        if (lrc.isFile) parse(lrc.readText(), "Datei (.lrc)")?.let { return it }
        // 2. In der Datei
        if (f.extension.equals("mp3", true)) parse(readUslt(f), "Datei")?.let { return it }
        // 3. Gespeichert oder online
        val dir = File(ctx.filesDir, "lyrics").apply { mkdirs() }
        val cache = File(dir, "$k.lrc")
        val none = File(dir, "$k.none")
        if (cache.isFile) parse(cache.readText(), "LRCLIB")?.let { return it }
        if (none.isFile && System.currentTimeMillis() - none.lastModified() < RETRY_MS) return null
        val online = fetchLrclib(t) ?: return null // Netzfehler: nichts merken, später nochmal
        if (online.isEmpty()) { none.writeText(""); return null }
        val d = parse(online, "LRCLIB")
        if (d == null) { none.writeText(""); return null }
        cache.writeText(online); none.delete()
        return d
    }

    /** Alles vergessen, was zu [t] gemerkt ist (z. B. nach „Erneut suchen“). */
    fun forget(ctx: Context, t: Track) {
        val k = key(t)
        synchronized(mem) { mem.remove(k) }
        File(File(ctx.filesDir, "lyrics"), "$k.none").delete()
    }

    // ---------- LRCLIB ----------

    /** LRC-Text, "" = nichts gefunden, null = Netzfehler. Reihenfolge: genau → Suche → ohne Zusätze → freie Suche; zuletzt reiner Text ohne Zeiten. */
    private fun fetchLrclib(t: Track): String? {
        val sec = t.durationMs / 1000
        var plain: String? = null
        var netError = false
        for (title in titleVariants(MusicBrainzGenres.cleanTitle(t.title))) {
            val q = "track_name=" + enc(title) + "&artist_name=" + enc(t.artist) +
                (if (t.album.isNotBlank()) "&album_name=" + enc(t.album) else "") + "&duration=$sec"
            val exact = get("https://lrclib.net/api/get?$q")
            if (exact == null) netError = true
            else if (exact.isNotEmpty()) {
                val o = try { JSONObject(exact) } catch (e: Exception) { JSONObject() }
                if (!o.optBoolean("instrumental")) {
                    o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
                    if (plain == null) plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                }
            }
            val list = get("https://lrclib.net/api/search?track_name=" + enc(title) + "&artist_name=" + enc(t.artist))
            if (list == null) { netError = true; continue }
            val arr = try { JSONArray(list) } catch (e: Exception) { continue }
            val (synced, pl) = chooseHit(arr, sec)
            if (synced != null) return synced
            if (plain == null) plain = pl
        }
        // freie Suche über Interpret + Titel
        val free = get("https://lrclib.net/api/search?q=" + enc((t.artist + " " + MusicBrainzGenres.cleanTitle(t.title)).trim()))
        if (free == null) netError = true
        else try {
            val (synced, pl) = chooseHit(JSONArray(free), sec)
            if (synced != null) return synced
            if (plain == null) plain = pl
        } catch (e: Exception) { }
        // Interpret falsch oder unbekannt (z. B. Kanal-Name): nur nach dem Titel suchen – Treffer nur bei gleichem Titel
        // und Länge auf 3 s genau (das ist bei Liedern sehr eindeutig)
        if (sec > 0) for (title in titleVariants(MusicBrainzGenres.cleanTitle(t.title))) {
            val list = get("https://lrclib.net/api/search?track_name=" + enc(title)) ?: run { netError = true; null } ?: continue
            val arr = try { JSONArray(list) } catch (e: Exception) { continue }
            val (synced, pl) = chooseStrict(arr, sec, title)
            if (synced != null) return synced
            if (plain == null) plain = pl
        }
        return plain ?: if (netError) null else ""
    }

    /** Nur Titel gesucht: Treffer mit gleichem Titel (ohne Zusätze, Groß/Klein egal) und Länge ±3 s. */
    private fun chooseStrict(arr: JSONArray, sec: Long, title: String): Pair<String?, String?> {
        val want = Identity.compact(title)
        var synced: String? = null; var plain: String? = null; var best = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("instrumental")) continue
            val names = titleVariants(MusicBrainzGenres.cleanTitle(o.optString("trackName"))).map { Identity.compact(it) }
            if (want !in names) continue
            val diff = kotlin.math.abs(o.optDouble("duration", -100.0) - sec)
            if (diff > 3 || diff >= best) continue
            best = diff
            o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { synced = it }
            o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { plain = it }
        }
        return synced to plain
    }


    /** Titel ohne Zusätze wie „(Remastered 2011)“, „- Live“, „[feat. X]“ – LRCLIB kennt oft nur die schlichte Fassung. */
    private fun titleVariants(title: String): List<String> {
        val plain = title.replace(Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]"), " ")
            .replace(Regex("\\s+[-–]\\s+(remaster|live|version|edit|mix|mono|stereo|radio|single|album|bonus|deluxe|\\d{4}).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\d{1,3}\\s*[-_. ]+\\s*"), "")
            .replace(Regex("\\s+"), " ").trim()
        return listOf(title.trim(), plain).filter { it.isNotBlank() }.distinct()
    }

    /** Beste Treffer aus einer LRCLIB-Suche: mit Zeiten und passender Länge, sonst reiner Text (Länge großzügiger). */
    private fun chooseHit(arr: JSONArray, sec: Long): Pair<String?, String?> {
        var best: String? = null; var bestDiff = Double.MAX_VALUE
        var plain: String? = null; var plainDiff = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("instrumental")) continue
            val diff = if (sec > 0) kotlin.math.abs(o.optDouble("duration", sec.toDouble()) - sec) else 0.0
            val s = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            if (s != null && diff <= 6 && diff < bestDiff) { best = s; bestDiff = diff }
            val p = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            if (p != null && diff <= 25 && diff < plainDiff) { plain = p; plainDiff = diff }
        }
        return best to plain
    }

    private fun pick(o: JSONObject): String? {
        if (o.optBoolean("instrumental")) return null
        o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
        return o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Antwort als Text; "" = nicht gefunden (404), null = Netzfehler. */
    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 8000; c.readTimeout = 12000
        try {
            when (c.responseCode) {
                200 -> c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
                404 -> ""
                else -> null
            }
        } finally { c.disconnect() }
    } catch (e: Exception) { null }

    // ---------- ID3 (USLT) ----------

    /** Ungesynchten Songtext aus dem ID3v2-Tag (v2.3/v2.4) lesen. */
    fun readUslt(f: File): String? = try {
        RandomAccessFile(f, "r").use { raf ->
            val h = ByteArray(10)
            if (raf.read(h) != 10 || h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return null
            val ver = h[3].toInt()
            if (ver != 3 && ver != 4) return null
            val size = syncsafe(h, 6)
            if (size <= 0 || size > 8_000_000) return null
            val tag = ByteArray(size)
            raf.readFully(tag)
            var p = 0
            if ((h[5].toInt() and 0x40) != 0) { // erweiterter Header
                val ext = if (ver == 4) syncsafe(tag, 0) else (be32(tag, 0) + 4)
                p = ext
            }
            while (p + 10 <= tag.size) {
                val id = String(tag, p, 4, Charsets.ISO_8859_1)
                if (id[0] == '\u0000') break
                val len = if (ver == 4) syncsafe(tag, p + 4) else be32(tag, p + 4)
                if (len <= 0 || p + 10 + len > tag.size) break
                if (id == "USLT") return decodeUslt(tag, p + 10, len)
                p += 10 + len
            }
            null
        }
    } catch (e: Exception) { null }

    private fun decodeUslt(b: ByteArray, start: Int, len: Int): String? {
        val enc = b[start].toInt()
        var i = start + 4 // Kodierung + Sprache (3)
        val end = start + len
        val wide = enc == 1 || enc == 2
        // Beschreibung überspringen (bis 0 bzw. 00 00)
        if (wide) { while (i + 1 < end && !(b[i].toInt() == 0 && b[i + 1].toInt() == 0)) i += 2; i += 2 }
        else { while (i < end && b[i].toInt() != 0) i++; i++ }
        if (i >= end) return null
        val cs = when (enc) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        return String(b, i, end - i, cs).trim('\u0000', ' ', '\n')
    }

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun be32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
}
