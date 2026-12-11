package de.musikplayer.app

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Eine Zusammenstellung für „Für heute empfohlen“ (vom Musikplayer erzeugt, wechselt täglich). */
class DayMix(val id: String, val name: String, val about: String, val tracks: List<Track>)

/** Alles für die Startseite – im Hintergrund gerechnet (einmal je Tag und Stand von Bibliothek/Verlauf). */
private class StartData(
    val dayMixes: List<DayMix>,
    val moreLike: Pair<String, List<Pair<String, List<Track>>>>?,   // Interpret → ähnliche Interpreten
    val topArtists: List<Pair<String, List<Track>>>,
    val newSongs: List<Track>,
    val again: List<Triple<String, String, List<Track>>>              // Interpret, Album, Lieder
)

private fun dayKey(): Long = System.currentTimeMillis() / 86_400_000L

/**
 * Startseite und Wochenmixe neu rechnen: nur beim App-Start und beim Runterziehen zum Aktualisieren –
 * nicht beim Reiterwechsel, nicht beim Sync, nicht nach jedem Lied (spart Akku, nichts springt beim Hinsehen).
 */
object StartRefresh {
    var tick by androidx.compose.runtime.mutableIntStateOf(0)
}

private object RecentOrder {
    private var key: Int? = null
    private var order: List<String> = emptyList()
    fun apply(fresh: List<History.Ctx>, tick: Int): List<History.Ctx> {
        if (key != tick || order.isEmpty()) { if (fresh.isNotEmpty()) { order = fresh.take(8).map { it.ctx }; key = tick } }
        val by = fresh.associateBy { it.ctx }
        return order.mapNotNull { by[it] }
    }
}

private object StartCache {
    @Volatile var key: Int? = null
    @Volatile var data: StartData? = null
}

/**
 * Startseite merken: der zuletzt gerechnete Stand liegt auf der Platte (nur die Pfade der Lieder). Beim App-Start steht die Seite
 * damit sofort da und wird erst beim Runterziehen oder am nächsten Tag neu gerechnet – wie bei Spotify.
 */
private object StartSnapshot {
    private const val MAX_AGE_MS = 12L * 3_600_000L
    private fun file(ctx: android.content.Context) = java.io.File(ctx.applicationContext.filesDir, "start_snapshot.json")
    private fun paths(l: List<Track>) = org.json.JSONArray().also { a -> l.forEach { a.put(it.path) } }

    fun save(ctx: android.content.Context, d: StartData) {
        try {
            val o = org.json.JSONObject()
            o.put("day", dayKey()); o.put("at", System.currentTimeMillis())
            o.put("mixes", org.json.JSONArray().also { a -> d.dayMixes.forEach { m -> a.put(org.json.JSONObject().put("id", m.id).put("name", m.name).put("about", m.about).put("p", paths(m.tracks))) } })
            d.moreLike?.let { ml -> o.put("more", org.json.JSONObject().put("a", ml.first).put("o", org.json.JSONArray().also { a -> ml.second.forEach { (n, l) -> a.put(org.json.JSONObject().put("n", n).put("p", paths(l))) } })) }
            o.put("top", org.json.JSONArray().also { a -> d.topArtists.forEach { (n, l) -> a.put(org.json.JSONObject().put("n", n).put("p", paths(l))) } })
            o.put("new", paths(d.newSongs))
            o.put("again", org.json.JSONArray().also { a -> d.again.forEach { (x, y, l) -> a.put(org.json.JSONObject().put("a", x).put("b", y).put("p", paths(l))) } })
            val f = file(ctx); val tmp = java.io.File(f.path + ".tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        } catch (e: Exception) { AppLog.w("Start", "Startseite nicht gemerkt", e) }
    }

    /** Gemerkte Seite, nur wenn von heute und nicht älter als 12 h; Lieder, die es nicht mehr gibt, fallen heraus. */
    fun load(ctx: android.content.Context, all: List<Track>): StartData? = try {
        val f = file(ctx)
        if (!f.isFile) null else {
            val o = org.json.JSONObject(f.readText())
            if (o.optLong("day") != dayKey() || System.currentTimeMillis() - o.optLong("at") > MAX_AGE_MS) null else {
                val by = HashMap<String, Track>(all.size * 2).also { m -> all.forEach { m[it.path] = it } }
                fun tr(a: org.json.JSONArray?): List<Track> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { by[a.optString(it)] }
                val mixes = o.optJSONArray("mixes").let { a -> if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
                    val m = a.getJSONObject(i); val l = tr(m.optJSONArray("p")); if (l.size < 8) null else DayMix(m.optString("id"), m.optString("name"), m.optString("about"), l)
                } }
                val more = o.optJSONObject("more")?.let { m ->
                    val oa = m.optJSONArray("o"); val others = if (oa == null) emptyList() else (0 until oa.length()).mapNotNull { i -> val x = oa.getJSONObject(i); val l = tr(x.optJSONArray("p")); if (l.isEmpty()) null else x.optString("n") to l }
                    if (others.isEmpty()) null else m.optString("a") to others
                }
                val top = o.optJSONArray("top").let { a -> if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> val x = a.getJSONObject(i); val l = tr(x.optJSONArray("p")); if (l.isEmpty()) null else x.optString("n") to l } }
                val again = o.optJSONArray("again").let { a -> if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> val x = a.getJSONObject(i); val l = tr(x.optJSONArray("p")); if (l.isEmpty()) null else Triple(x.optString("a"), x.optString("b"), l) } }
                val data = StartData(mixes, more, top, tr(o.optJSONArray("new")), again)
                if (mixes.isEmpty() && top.isEmpty()) null else data
            }
        }
    } catch (e: Exception) { null }
}

private fun computeStart(all0: List<Track>): StartData {
    val all = all0.toList()
    val byPath = all.associateBy { it.path }
    val recent = History.recentTracks(60).mapNotNull { byPath[it.first] }
    val rnd = java.util.Random(dayKey())
    val mixes = ArrayList<DayMix>()
    // 1) Mix des Tages: aus dem, was du zuletzt gehört hast
    if (recent.size >= 3) {
        val seeds = recent.take(15)
        val l = try { Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 40, source = "day:mix") } catch (e: Exception) { AppLog.e("Start", "Mix des Tages", e); emptyList() }
        if (l.size >= 8) mixes += DayMix("day:mix", "Mix des Tages", "Passend zu dem, was du zuletzt gehört hast", seeds.take(5) + l)
    }
    // 2) Aus deinen Lieblingssongs: Herzen als Startlieder
    val fav = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.mapNotNull { byPath[it] }.orEmpty()
    if (fav.size >= 3) {
        val seeds = fav.shuffled(rnd).take(12)
        val l = try { Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 35, source = "day:fav") } catch (e: Exception) { AppLog.e("Start", "Lieblingsmix", e); emptyList() }
        if (l.size >= 8) mixes += DayMix("day:fav", "Mehr wie deine Lieblingssongs", "Ähnliches zu deinen Herzen", seeds.take(5) + l)
    }
    // 3) Wiederentdecken: oft gehört, aber lange nicht mehr
    val heard = History.playedSince(45L * 86_400_000L)
    val old = all.filter { (Store.playCounts[it.path] ?: 0) >= 2 && it.path !in heard }
        .map { it to (Store.playCounts[it.path] ?: 0) * (0.5 + rnd.nextDouble()) }.sortedByDescending { it.second }.map { it.first }.take(40)
    if (old.size >= 8) mixes += DayMix("day:again", "Wiederentdecken", "Oft gehört – aber länger nicht mehr", old)
    // 4) Unbekanntes aus deiner Bibliothek: nie gehört
    val never = all.filter { (Store.playCounts[it.path] ?: 0) == 0 }.shuffled(rnd).take(40)
    if (never.size >= 8) mixes += DayMix("day:new", "Noch nie gehört", "Lieder aus deiner Bibliothek, die noch nie liefen", never)

    // Mehr wie …: der Interpret, den du zuletzt am meisten gehört hast → ähnliche Interpreten
    val topRecent = recent.map { it.artist }.filter { it.isNotBlank() && it != UNKNOWN_ARTIST }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val moreLike = try { topRecent?.let { a ->
        val seeds = all.filter { it.artist == a }.sortedByDescending { Store.playCounts[it.path] ?: 0 }.take(10)
        val l = if (seeds.isEmpty()) emptyList() else Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 60, source = "start:like")
        val others = l.filter { it.artist != a && it.artist.isNotBlank() && it.artist != UNKNOWN_ARTIST }.groupBy { it.artist }
            .entries.sortedByDescending { it.value.size }.take(8).map { e -> e.key to all.filter { it.artist == e.key } }
        if (others.isEmpty()) null else a to others
    } } catch (e: Exception) { AppLog.e("Start", "Mehr wie", e); null }
    // Deine Lieblings-Interpreten (nach Höranzahl)
    val top = all.filter { it.artist.isNotBlank() && it.artist != UNKNOWN_ARTIST }.groupBy { it.artist }
        .entries.sortedByDescending { e -> e.value.sumOf { Store.playCounts[it.path] ?: 0 } }.take(10)
        .filter { e -> e.value.sumOf { Store.playCounts[it.path] ?: 0 } > 0 }.map { it.key to it.value }
    // Neu in deiner Bibliothek
    val newest = all.sortedByDescending { it.modified }.take(12)
    // Wieder reinhören: Alben, die du oft gehört hast, aber länger nicht
    val again = all.filter { it.albumName.isNotBlank() }.groupBy { it.artist to it.albumName }
        .filter { e -> e.value.none { it.path in heard } && e.value.sumOf { Store.playCounts[it.path] ?: 0 } >= 3 }
        .entries.sortedByDescending { e -> e.value.sumOf { Store.playCounts[it.path] ?: 0 } }.take(10)
        .map { Triple(it.key.first, it.key.second, it.value.sortedBy { t -> t.sortKey }) }
    return StartData(mixes, moreLike, top, newest, again)
}

/**
 * Startseite (wie bei Spotify): oben deine zuletzt gehörten Listen als 2er-Kacheln zum schnellen Weiterhören, darunter Empfehlungen –
 * Rolo-AI-Wochenmixe, Mixe für heute, „Mehr wie …“, Lieblings-Interpreten, Neues und Wiederentdecktes. Alles aus deiner eigenen Musik.
 */
@Composable
fun StartTab(vm: MusicViewModel, onOpenPlaylist: (String) -> Unit, onOpenArtist: (String) -> Unit, reset: Int = 0) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Nochmal auf „Start“ tippen: nach oben
    androidx.compose.runtime.LaunchedEffect(reset) { if (reset > 0) listState.animateScrollToItem(0) }
    val hTick = History.tick
    // Reihenfolge der Kacheln wird beim App-Start (und beim Runterziehen) festgelegt – nicht live, sobald man etwas hört.
    // Gelöschte/umbenannte Listen werden trotzdem sofort richtig angezeigt, neu Gehörtes rückt erst beim nächsten Start nach oben.
    val recentLists = remember(hTick, vm.playlists, StartRefresh.tick) { RecentOrder.apply(History.recent(), StartRefresh.tick) }
    val src = vm.searchableTracks
    // nach Stand von Bibliothek, Tag und Verlauf (in 10er-Schritten, damit nicht jedes Lied alles neu rechnet)
    // erst rechnen, wenn die Bibliothek da ist – sonst bliebe eine leere Startseite stehen
    val key = if (src.isEmpty()) -1 else StartRefresh.tick
    var failed by remember { androidx.compose.runtime.mutableStateOf(false) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val data by produceState(StartCache.data, key) {
        // App-Start (noch nicht runtergezogen): gemerkte Startseite von heute sofort zeigen und nicht neu rechnen
        if (key == 0 && StartCache.data == null) {
            val snap = withContext(Dispatchers.IO) { StartSnapshot.load(appCtx, src) }
            if (snap != null) { StartCache.data = snap; StartCache.key = key; AppLog.i("Start", "Startseite aus dem Gedächtnis (${snap.dayMixes.size} Mixe)") }
        }
        if (StartCache.key == key && StartCache.data != null) { value = StartCache.data; StartCache.data?.dayMixes?.forEach { m -> GenLists.put(GenList(m.id, "Für heute", m.name, m.about) { m.tracks }) }; return@produceState }
        val t0 = System.currentTimeMillis()
        failed = false
        // NonCancellable: Reiterwechsel während des Rechnens verwirft das Ergebnis nicht mehr; bei Fehler bis zu 5 Versuche im Abstand von 3 s
        var d: StartData? = null
        for (attempt in 1..5) {
            d = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                val r = try { computeStart(src) } catch (e: Exception) { AppLog.e("Start", "Startseite (Versuch $attempt)", e); null }
                AppLog.i("Start", "Startseite gerechnet in ${System.currentTimeMillis() - t0} ms (${src.size} Lieder, ${r?.dayMixes?.size ?: 0} Mixe, Versuch $attempt)")
                if (r != null && key >= 0) { StartCache.data = r; StartCache.key = key; StartSnapshot.save(appCtx, r) }
                r
            }
            if (d != null) break
            kotlinx.coroutines.delay(3000)
        }
        failed = d == null && StartCache.data == null
        (d ?: StartCache.data)?.dayMixes?.forEach { m -> GenLists.put(GenList(m.id, "Für heute", m.name, m.about) { m.tracks }) }
        value = d ?: StartCache.data
    }
    fun openCtx(c: History.Ctx) {
        when {
            c.ctx.startsWith("p:") -> onOpenPlaylist(c.ctx.substring(2))
            c.ctx.startsWith("a:") -> onOpenArtist(c.ctx.substring(2))
            c.ctx.startsWith("album:") -> { val r = c.ctx.removePrefix("album:"); onOpenArtist(Names.artistParts(r.substringBefore(':')).first() + "\u0000album:" + r.substringAfter(':')) }
            c.ctx.startsWith("g:") -> onOpenArtist(GENRE_REQ + c.ctx.substring(2))
            // Rolo-AI-Mix / Mix für heute: als Seite wie eine Playlist; Songradio, Interpreten-Radio: als Liste im Verlauf
            GenLists.get(c.ctx) != null -> vm.openGen = c.ctx
            else -> vm.openHistory = c.ctx
        }
    }
    ScrollColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        // 1) Zuletzt gehört als 2er-Kacheln (wie Spotify oben)
        if (recentLists.isNotEmpty()) item(key = "quick") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in recentLists.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in row) {
                        val tracks = remember(c.ctx, c.last, vm.tracks) { tracksOfHistory(c).take(4) }
                        val now = vm.playingContext == c.ctx
                        Row(
                            Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)).clickable { openCtx(c) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HistoryCover(c, tracks, Modifier.size(56.dp))
                            Text(c.label, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurface)
                            if (now && vm.isPlaying) MiniEq(ORANGE, Modifier.padding(end = 10.dp).size(16.dp))
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        // 2) Rolo-AI-Wochenmixe
        item(key = "rolo") { RoloStrip(vm, "") }
        val d = data
        if (d == null && failed) item(key = "failed") { androidx.compose.material3.TextButton(onClick = { StartRefresh.tick++ }, modifier = Modifier.padding(16.dp)) { Text("Startseite konnte nicht geladen werden – nochmal versuchen", color = ORANGE) } }
        else if (d == null) item(key = "loading") { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = ORANGE) }
        else {
            // 3) Für heute empfohlen
            if (d.dayMixes.isNotEmpty()) {
                item(key = "h_day") { StartHeader("Für heute empfohlen") }
                item(key = "day") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
                        items(d.dayMixes, key = { it.id }) { m -> MixCard(vm, m) }
                    }
                }
            }
            // 4) Mehr wie …
            d.moreLike?.let { (a, others) ->
                item(key = "h_like") { StartHeader("Mehr wie $a") }
                item(key = "like") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
                        item(key = "radio") {
                            val rNow = vm.playingContext == "aradio:$a"
                            Column(Modifier.width(120.dp).clickable { if (rNow) vm.togglePlay() else vm.startArtistRadio(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(ORANGE, Color(0xFF7A2E00)))), contentAlignment = Alignment.Center) {
                                    if (rNow && vm.isPlaying) MiniEq(Color.Black, Modifier.size(40.dp)) else Icon(Icons.Filled.Radio, null, Modifier.size(48.dp), tint = Color.Black)
                                }
                                Text("Radio · $a", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (rNow) ORANGE else Color.Unspecified)
                            }
                        }
                        items(others, key = { it.first }) { (n, l) -> ArtistCircle(vm, n, l) { onOpenArtist(Names.artistParts(n).firstOrNull() ?: n) } }
                    }
                }
            }
            // 5) Deine Lieblings-Interpreten
            if (d.topArtists.isNotEmpty()) {
                item(key = "h_top") { StartHeader("Deine Lieblings-Interpreten") }
                item(key = "top") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
                        items(d.topArtists, key = { it.first }) { (n, l) -> ArtistCircle(vm, n, l) { onOpenArtist(Names.artistParts(n).firstOrNull() ?: n) } }
                    }
                }
            }
            // 6) Neu in deiner Bibliothek
            if (d.newSongs.isNotEmpty()) {
                item(key = "h_new") { StartHeader("Neu in deiner Bibliothek") }
                item(key = "new") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
                        itemsIndexed(d.newSongs, key = { _, t -> t.id }) { i, t ->
                            val tNow = vm.playingTrackId == t.id
                            Column(Modifier.width(130.dp).clickable { if (tNow) vm.togglePlay() else vm.play(d.newSongs, i, "new") }) {
                                Box(Modifier.size(130.dp)) {
                                    Cover(listOf(t), t.title, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), 300)
                                    if (tNow) PlayOverlay(vm.isPlaying, Modifier.align(Alignment.BottomEnd).padding(8.dp), 34.dp) { vm.togglePlay() }
                                }
                                Text(t.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (tNow) ORANGE else Color.Unspecified)
                                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            // 7) Wieder reinhören
            if (d.again.isNotEmpty()) {
                item(key = "h_again") { StartHeader("Wieder reinhören") }
                item(key = "again") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
                        items(d.again, key = { it.first + "\u0000" + it.second }) { (ar, al, l) ->
                            val actx = "album:$ar:$al"
                            val aNow = vm.playingContext == actx || l.firstOrNull()?.let { f -> vm.playingContext == "album:${f.artist}:${f.albumName}" } == true
                            Column(Modifier.width(130.dp).clickable { onOpenArtist(Names.artistParts(ar).first() + "\u0000album:" + al) }) {
                                Box(Modifier.size(130.dp)) {
                                    Cover(l.take(1), al, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), 300)
                                    ListPlayButton(vm, if (aNow) vm.playingContext.orEmpty() else "album:${l.firstOrNull()?.artist ?: ar}:$al", 34.dp, Modifier.align(Alignment.BottomEnd).padding(8.dp)) { vm.playContext(l, "album:${l.firstOrNull()?.artist ?: ar}:$al") }
                                }
                                Text(al, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (aNow) ORANGE else Color.Unspecified)
                                Text("Album · $ar", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (recentLists.isEmpty() && d.dayMixes.isEmpty() && d.topArtists.isEmpty()) item(key = "empty") {
                Text("Hör ein paar Lieder – dann erscheinen hier deine zuletzt gehörten Listen und Empfehlungen.", Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StartHeader(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun ArtistCircle(vm: MusicViewModel, name: String, tracks: List<Track>, onClick: () -> Unit) {
    val ctx = "a:" + (Names.artistParts(name).firstOrNull() ?: name)
    val now = vm.playingContext == ctx
    Column(Modifier.width(110.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(110.dp)) {
            Cover(tracks.take(4), name, Modifier.fillMaxSize().clip(CircleShape), 256)
            ListPlayButton(vm, ctx, 34.dp, Modifier.align(Alignment.BottomEnd)) { vm.playContext(tracks, ctx) }
        }
        Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
        Text("Interpret", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Karte für einen Mix für heute: gleiches Bild wie die Rolo-Mixe, ▶ mit Equalizer, solange er läuft. */
@Composable
private fun MixCard(vm: MusicViewModel, m: DayMix) {
    val now = vm.playingContext == m.id
    Column(Modifier.width(160.dp).clickable { vm.openGen = m.id }) {
        Box(Modifier.size(160.dp).clip(RoundedCornerShape(12.dp))) {
            MixCover(m.id, m.name, m.tracks, Modifier.fillMaxSize())
            ListPlayButton(vm, m.id, 36.dp, Modifier.align(Alignment.BottomEnd).padding(10.dp)) { vm.playContext(m.tracks, m.id) }
        }
        Text(m.about, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
