package de.musikplayer.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Eine Zeile Songtext; [ms] = Stelle im ganzen Lied, -1 = ohne Zeit. */
class LyricLine(val ms: Long, val text: String)

/** Songtext (wie am Handy). */
class LyricsData(val lines: List<LyricLine>, val synced: Boolean, val source: String) {
    fun indexAt(ms: Long): Int {
        if (!synced) return -1
        var lo = 0; var hi = lines.size - 1; var r = -1
        while (lo <= hi) { val m = (lo + hi) ushr 1; if (lines[m].ms <= ms) { r = m; lo = m + 1 } else hi = m - 1 }
        return r
    }
}

sealed class LyricsState {
    object Loading : LyricsState()
    object None : LyricsState()
    class Found(val data: LyricsData) : LyricsState()
}

/**
 * Songtexte am PC: vom Handy (gleiche Quellen und gleicher Speicher – .lrc, Datei, LRCLIB).
 * Kennt die Handy-App das noch nicht (ältere Version), fragt der PC LRCLIB selbst.
 */
object Lyrics {
    private const val UA = "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )"
    private val mem = HashMap<Long, LyricsData?>()
    private val TIME = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val OFFSET = Regex("^\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    private val META = Regex("^\\[(ar|ti|al|by|au|length|re|ve|tool|#):.*]$", RegexOption.IGNORE_CASE)

    fun peek(id: Long): LyricsData? = synchronized(mem) { mem[id] }

    suspend fun load(t: RTrack, retry: Boolean): LyricsData? = withContext(Dispatchers.IO) {
        if (!retry) synchronized(mem) { if (mem.containsKey(t.id)) return@withContext mem[t.id] }
        val res = find(t, retry)
        synchronized(mem) { mem[t.id] = res }
        res
    }

    private fun find(t: RTrack, retry: Boolean): LyricsData? {
        // Lied am PC: .lrc neben der Datei; dann – wenn verbunden – der Speicher des Handys; sonst LRCLIB
        val pc = PcLibrary.byId(t.id)
        if (pc != null) {
            val f = PcLibrary.fileOf(pc)
            val lrc = f?.let { java.io.File(it.parentFile, it.nameWithoutExtension + ".lrc") }?.takeIf { it.isFile }
            if (lrc != null) return parse(try { lrc.readText() } catch (e: Exception) { null }, "Datei")
        }
        val phoneId = if (pc == null) t.id else Local.phoneIdOf(t.id)
        if (phoneId == null || !PhoneLink.connected) return parse(fetchLrclib(t), "LRCLIB")
        val j = PhoneLink.lyricsJson(phoneId, retry)
        if (j != null && j != "OLD") {
            val o = try { JSONObject(j) } catch (e: Exception) { return null }
            if (o.optBoolean("none")) return null
            return parse(o.optString("lrc"), o.optString("src", "Smartphone"))
        }
        if (j == null) return null
        return parse(fetchLrclib(t), "LRCLIB")
    }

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
        val out = ArrayList<LyricLine>()
        for (l in plain) if (l.text.isNotEmpty() || (out.isNotEmpty() && out.last().text.isNotEmpty())) out += l
        while (out.isNotEmpty() && out.last().text.isEmpty()) out.removeAt(out.size - 1)
        return if (out.count { it.text.isNotEmpty() } >= 2) LyricsData(out, false, source) else null
    }

    private fun cleanTitle(s: String): String = s
        .replace(Regex("\\s*[\\(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE), "")
        .trim()

    private fun fetchLrclib(t: RTrack): String? {
        val sec = t.durationMs / 1000
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        var plain: String? = null
        var netError = false
        for (title in titleVariants(cleanTitle(t.title))) {
            val exact = get("https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(t.artist)}&duration=$sec")
            if (exact == null) netError = true
            else if (exact.isNotEmpty()) {
                val o = try { JSONObject(exact) } catch (e: Exception) { JSONObject() }
                if (!o.optBoolean("instrumental")) {
                    o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
                    if (plain == null) plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                }
            }
            val list = get("https://lrclib.net/api/search?track_name=${enc(title)}&artist_name=${enc(t.artist)}")
            if (list == null) { netError = true; continue }
            val arr = try { JSONArray(list) } catch (e: Exception) { continue }
            val (synced, pl) = chooseHit(arr, sec)
            if (synced != null) return synced
            if (plain == null) plain = pl
        }
        val free = get("https://lrclib.net/api/search?q=" + enc((t.artist + " " + cleanTitle(t.title)).trim()))
        if (free == null) netError = true
        else try {
            val (synced, pl) = chooseHit(JSONArray(free), sec)
            if (synced != null) return synced
            if (plain == null) plain = pl
        } catch (e: Exception) { }
        // Interpret falsch oder unbekannt (z. B. Kanal-Name): nur nach dem Titel suchen – Treffer nur bei gleichem Titel
        // und Länge auf 3 s genau (wie am Smartphone)
        if (sec > 0) for (title in titleVariants(cleanTitle(t.title))) {
            val list = get("https://lrclib.net/api/search?track_name=" + enc(title))
            if (list == null) { netError = true; continue }
            val arr = try { JSONArray(list) } catch (e: Exception) { continue }
            val want = Identity.compact(title)
            var best = Double.MAX_VALUE
            var synced: String? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optBoolean("instrumental")) continue
                if (want !in titleVariants(cleanTitle(o.optString("trackName"))).map { Identity.compact(it) }) continue
                val diff = kotlin.math.abs(o.optDouble("duration", -100.0) - sec)
                if (diff > 3 || diff >= best) continue
                best = diff
                o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { synced = it }
                if (plain == null) plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            }
            synced?.let { return it }
        }
        return plain ?: if (netError) null else ""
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

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 8000; c.readTimeout = 12000
        try {
            when (c.responseCode) { 200 -> c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }; 404 -> ""; else -> null }
        } finally { c.disconnect() }
    } catch (e: Exception) { null }
}

@Composable
fun rememberLyrics(t: RTrack?, retry: Int): LyricsState {
    val st by produceState<LyricsState>(LyricsState.Loading, t?.id, retry) {
        if (t == null) { value = LyricsState.None; return@produceState }
        value = Lyrics.peek(t.id)?.let { LyricsState.Found(it) } ?: LyricsState.Loading
        val d = Lyrics.load(t, retry > 0)
        value = if (d != null) LyricsState.Found(d) else LyricsState.None
    }
    return st
}

@Composable
private fun rememberLivePos(active: Boolean): Long {
    var now by remember { mutableLongStateOf(PhoneLink.displayPos()) }
    LaunchedEffect(active) { now = PhoneLink.displayPos(); while (active) { delay(80); now = PhoneLink.displayPos() } }
    return now
}

/** Songtext zum Mitlesen (wie am Handy): aktuelle Zeile orange, Klick auf eine Zeile springt dorthin. */
@Composable
fun LyricsView(state: LyricsState, playing: Boolean, modifier: Modifier = Modifier, big: Boolean = false, onRetry: (() -> Unit)? = null) {
    when (state) {
        LyricsState.Loading -> Box(modifier, contentAlignment = Alignment.Center) { Text("Songtext wird gesucht …", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LyricsState.None -> Box(modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Kein Songtext gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onRetry != null) TextButton(onClick = onRetry) { Text("Nochmal suchen", color = ORANGE) }
            }
        }
        is LyricsState.Found -> {
            val d = state.data
            val now = rememberLivePos(playing && d.synced)
            val cur = d.indexAt(now)
            val list = rememberLazyListState()
            var touchedAt by remember { mutableLongStateOf(0L) }
            LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) touchedAt = System.currentTimeMillis() }
            LaunchedEffect(cur, d) {
                if (!d.synced || cur < 0 || System.currentTimeMillis() - touchedAt < 4000) return@LaunchedEffect
                list.animateScrollToItem(cur, -(list.layoutInfo.viewportSize.height / 3))
            }
            val size = if (big) 30.sp else 22.sp
            ScrollColumn(modifier, state = list, contentPadding = PaddingValues(vertical = 24.dp, horizontal = 20.dp)) {
                itemsIndexed(d.lines) { i, l ->
                    val isCur = d.synced && i == cur
                    val past = d.synced && i < cur
                    val col by animateColorAsState(when { isCur -> ORANGE; past -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f); else -> MaterialTheme.colorScheme.onSurface })
                    Text(
                        l.text.ifEmpty { "♪" }, color = col, fontSize = size, lineHeight = size * 1.3f,
                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                            .then(if (d.synced && l.ms >= 0) Modifier.clickable { touchedAt = 0L; PhoneLink.seek(l.ms) } else Modifier)
                    )
                }
                item {
                    Text("Quelle: ${d.source}" + if (!d.synced) " · ohne Zeiten" else "", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                }
            }
        }
    }
}

/** Karte unter dem Player: vorige, aktuelle, nächste Zeile – Klick öffnet den ganzen Text. */
@Composable
fun LyricsCard(state: LyricsState, playing: Boolean, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val dark = Color(0xFF2A1600)
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(ORANGE).clickable(onClick = onExpand).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Songtext", Modifier.weight(1f), color = dark, fontWeight = FontWeight.Bold)
            Icon(Icons.Filled.OpenInFull, "Ganzer Songtext", tint = dark, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        when (state) {
            LyricsState.Loading -> Text("Wird gesucht …", color = dark.copy(alpha = 0.7f))
            LyricsState.None -> Text("Kein Songtext gefunden", color = dark.copy(alpha = 0.7f))
            is LyricsState.Found -> {
                val d = state.data
                val cur = d.indexAt(rememberLivePos(playing && d.synced))
                val lines = if (d.synced) listOf(cur - 1, cur, cur + 1).map { d.lines.getOrNull(it)?.text }
                    else d.lines.filter { it.text.isNotEmpty() }.take(4).map { it.text }
                lines.forEachIndexed { i, s ->
                    val main = d.synced && i == 1
                    Text(s?.ifEmpty { "♪" } ?: "", color = if (main || !d.synced) dark else dark.copy(alpha = 0.6f),
                        fontSize = if (main) 22.sp else 16.sp, fontWeight = if (main) FontWeight.Bold else FontWeight.Medium, maxLines = 2,
                        modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}

/** Ganzer Songtext über dem großen Player. */
@Composable
fun LyricsFullScreen(state: LyricsState, t: RTrack?, playing: Boolean, onClose: () -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(t?.title ?: "", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text(t?.artist ?: "", style = MaterialTheme.typography.titleSmall, color = ORANGE, maxLines = 1)
            }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Schließen") }
        }
        LyricsView(state, playing, Modifier.fillMaxSize(), big = true, onRetry = onRetry)
    }
}

val LYRICS_MODES = listOf("Aus", "Cover anklicken", "Karte unter dem Player", "Beides")

/** Vorschau für die Optionen (wie am Handy). */
@Composable
fun LyricsModePreview(mode: Int, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Column(
        modifier.width(120.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            if (mode == 1 || mode == 3) Column(Modifier.padding(6.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(4.dp).background(dim)); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(ORANGE)); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.9f).height(4.dp).background(ink.copy(alpha = 0.6f))); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(ink.copy(alpha = 0.6f)))
            } else Text("♫", color = dim, fontSize = 28.sp)
        }
        Box(Modifier.fillMaxWidth(0.7f).height(5.dp).background(ink.copy(alpha = 0.7f)))
        Box(Modifier.fillMaxWidth().height(3.dp).background(dim))
        Text("⇄  ⏮  ⏯  ⏭  ↻", fontSize = 10.sp, color = ink, textAlign = TextAlign.Center)
        if (mode == 2 || mode == 3) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(ORANGE).padding(5.dp)) {
            Box(Modifier.fillMaxWidth(0.7f).height(3.dp).background(Color(0x992A1600))); Spacer(Modifier.height(3.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0xFF2A1600))); Spacer(Modifier.height(3.dp))
            Box(Modifier.fillMaxWidth(0.8f).height(3.dp).background(Color(0x992A1600)))
        }
    }
}

/** Optionen › Songtext im Player: vier Kacheln mit Vorschau. */
@Composable
fun LyricsSection() {
    Text("Songtext im Player", style = MaterialTheme.typography.titleMedium, color = ORANGE)
    var mode by remember { mutableIntStateOf(Prefs.lyricsMode) }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (m in LYRICS_MODES.indices) {
            Column(
                Modifier.clip(RoundedCornerShape(16.dp))
                    .border(2.dp, if (m == mode) ORANGE else Color.Transparent, RoundedCornerShape(16.dp))
                    .clickable { mode = m; Prefs.lyricsMode = m; Prefs.save() }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LyricsModePreview(m)
                Text(LYRICS_MODES[m], style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                    color = if (m == mode) ORANGE else MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(120.dp).padding(top = 6.dp))
            }
        }
    }
    Text(
        "Quellen: .lrc-Datei neben dem Lied, Songtext in der Datei oder online von LRCLIB. Klick auf eine Zeile springt dorthin.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
