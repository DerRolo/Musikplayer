package de.musikplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ein Mix für „Für heute empfohlen“ (wechselt täglich). */
private class PcDayMix(val id: String, val name: String, val about: String, val tracks: List<RTrack>)

/** Ein Eintrag oben in den Schnell-Kacheln: Verlauf (Playlist, Songradio) oder eine zuletzt gehörte Playlist. */
private class Quick(val key: String, val label: String, val playlist: RPlaylist?, val hist: PcHistory.Ctx?, val last: Long)

private class PcStartData(
    val mixes: List<PcDayMix>,
    val moreLike: Pair<String, List<Pair<String, List<RTrack>>>>?,
    val top: List<Pair<String, List<RTrack>>>,
    val newest: List<RTrack>,
    val again: List<Triple<String, String, List<RTrack>>>
)

private fun dayKey(): Long = System.currentTimeMillis() / 86_400_000L

/** Einmal gerechnet bleibt die Startseite stehen – neu nur beim App-Start oder nochmal „Start“ ([Nav.startRefresh]), nicht beim Sync. */
private object StartCache {
    @Volatile var key: Int? = null
    @Volatile var data: PcStartData? = null
}
private fun mainArtist(a: String): String = Names.artistParts(a).firstOrNull() ?: a

private fun computeStart(lib: RLibrary): PcStartData {
    val all = lib.tracks.toList().filter { it.rel.isBlank() || !Taste.isExcluded(it.rel) }
    val byRel = all.filter { it.rel.isNotBlank() }.associateBy { it.rel }
    val byId = all.associateBy { it.id }
    val recent = PcHistory.recentRels(60).mapNotNull { byRel[it] }
    val rnd = java.util.Random(dayKey())
    fun mix(seeds: List<RTrack>, n: Int) = try { PcSuggest.pick(lib, seeds, seeds.map { it.id }.toSet(), n).mapNotNull { byId[it] } } catch (e: Exception) { AppLog.e("Start", "Mix", e); emptyList() }
    val mixes = ArrayList<PcDayMix>()
    if (recent.size >= 3) {
        val seeds = recent.take(15); val l = mix(seeds, 40)
        if (l.size >= 8) mixes += PcDayMix("day:mix", "Mix des Tages", "Passend zu dem, was du zuletzt gehört hast", seeds.take(5) + l)
    }
    val fav = lib.playlists.firstOrNull { it.favorites }?.trackIds?.mapNotNull { byId[it] }.orEmpty()
    if (fav.size >= 3) {
        val seeds = fav.shuffled(rnd).take(12); val l = mix(seeds, 35)
        if (l.size >= 8) mixes += PcDayMix("day:fav", "Mehr wie deine Lieblingssongs", "Ähnliches zu deinen Herzen", seeds.take(5) + l)
    }
    val heard = PcHistory.playedSince(45L * 86_400_000L)
    val old = all.filter { it.plays >= 2 && it.rel !in heard }.map { it to it.plays * (0.5 + rnd.nextDouble()) }.sortedByDescending { it.second }.map { it.first }.take(40)
    if (old.size >= 8) mixes += PcDayMix("day:again", "Wiederentdecken", "Oft gehört – aber länger nicht mehr", old)
    val never = all.filter { it.plays == 0 }.shuffled(rnd).take(40)
    if (never.size >= 8) mixes += PcDayMix("day:new", "Noch nie gehört", "Lieder aus deiner Bibliothek, die noch nie liefen", never)

    val known = { a: String -> a.isNotBlank() && a != "Unbekannt" }
    val byArtist = all.filter { known(it.artist) }.groupBy { mainArtist(it.artist) }
    val topRecent = recent.map { mainArtist(it.artist) }.filter(known).groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val moreLike = topRecent?.let { a ->
        val seeds = byArtist[a].orEmpty().sortedByDescending { it.plays }.take(10)
        val l = if (seeds.isEmpty()) emptyList() else mix(seeds, 60)
        val others = l.map { mainArtist(it.artist) }.filter { known(it) && it != a }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(8).mapNotNull { e -> byArtist[e.key]?.let { e.key to it } }
        if (others.isEmpty()) null else a to others
    }
    val top = byArtist.entries.map { it.key to it.value }.filter { p -> p.second.sumOf { it.plays } > 0 }
        .sortedByDescending { p -> p.second.sumOf { it.plays } }.take(12)
    val newest = all.sortedByDescending { it.added }.take(14)
    val again = all.filter { it.album.isNotBlank() }.groupBy { mainArtist(it.artist) to it.album }
        .filter { e -> e.value.none { it.rel in heard } && e.value.sumOf { it.plays } >= 3 }
        .entries.sortedByDescending { e -> e.value.sumOf { it.plays } }.take(12)
        .map { Triple(it.key.first, it.key.second, it.value) }
    return PcStartData(mixes, moreLike, top, newest, again)
}

private fun openAlbum(album: String, artist: String, tracks: List<RTrack>) {
    Nav.openGroup = ("$album · $artist") to tracks; Nav.artist = null; Nav.page = Page.Library; Nav.playerOpen = false
}

private fun openQuick(q: Quick) {
    val p = q.playlist
    if (p != null) { Nav.toPlaylist(p.id); return }
    val h = q.hist ?: return
    when (h.kind) {
        "playlist" -> Nav.toPlaylist(h.ctx.substring(2))
        "artist" -> Nav.toArtist(h.ctx.removePrefix("a:"))
        "genre" -> Nav.toGenre(h.ctx.removePrefix("g:"))
        "album" -> {
            val r = h.ctx.removePrefix("album:"); val al = r.substringAfter(':'); val ar = r.substringBefore(':')
            PhoneLink.library?.let { lib -> openAlbum(al, ar, lib.tracks.filter { it.album == al && it.artist == ar }.ifEmpty { lib.tracks.filter { it.album == al } }) }
        }
        else -> if (GenLists.get(h.ctx) != null) Nav.toGen(h.ctx) else { Nav.history = h.ctx; Nav.page = Page.Playlists; Nav.playerOpen = false }
    }
}

private fun gutenTag(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (h) { in 5..10 -> "Guten Morgen"; in 11..17 -> "Guten Tag"; else -> "Guten Abend" }
}

/**
 * Startseite am PC (wie bei Spotify, ohne Werbung): oben die zuletzt gehörten Listen als Schnell-Kacheln (2 Reihen à 4),
 * darunter Empfehlungen aus der eigenen Musik – Rolo-AI-Wochenmixe, Mixe für heute, „Mehr wie …“, Lieblings-Interpreten, Neues, Wieder reinhören.
 */
private object QuickOrder {
    private var key: Int? = null
    private var order: List<String> = emptyList()
    fun apply(fresh: List<Quick>, tick: Int): List<Quick> {
        if ((key != tick || order.isEmpty()) && fresh.isNotEmpty()) { order = fresh.take(8).map { it.key }; key = tick }
        val by = fresh.associateBy { it.key }
        return order.mapNotNull { by[it] }
    }
}

@Composable
fun StartScreen() {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    val lib = PhoneLink.library ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val hTick = PcHistory.tick
    // Schnell-Kacheln: Verlauf (am PC) und die zuletzt gehörten Playlists (PC oder Smartphone – das Neuere zählt), zusammen nach Zeit
    val quick = remember(hTick, lib, Nav.startRefresh) {
        val fromHist = PcHistory.recent().mapNotNull { c ->
            if (c.kind == "playlist") lib.playlists.firstOrNull { it.id == c.ctx.substring(2) }?.let { Quick("p:" + it.id, it.name, it, c, maxOf(c.last, it.lastPlayed)) }
            else Quick(c.ctx, c.label, null, c, c.last)
        }
        val have = fromHist.map { it.key }.toHashSet()
        val fromPl = lib.playlists.filter { it.lastPlayed > 0 && "p:" + it.id !in have }.map { Quick("p:" + it.id, it.name, it, null, it.lastPlayed) }
        val byUse = lib.playlists.sortedBy { it.useRank }.filter { (it.owner.isBlank() || it.saved) && "p:" + it.id !in have }.map { Quick("p:" + it.id, it.name, it, null, 0L) }
        // Reihenfolge nur beim App-Start / erneutem „Start“ festlegen – nicht live, sobald man etwas hört
        QuickOrder.apply((fromHist + fromPl).sortedByDescending { it.last }.plus(byUse).distinctBy { it.key }, Nav.startRefresh)
    }
    // erst rechnen, wenn der Musikordner eingelesen ist – sonst bliebe eine leere Startseite stehen
    val key = if (lib.tracks.isEmpty()) -1 else Nav.startRefresh
    var failed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val data by produceState(StartCache.data, key) {
        if (StartCache.key == key && StartCache.data != null) { value = StartCache.data; StartCache.data?.mixes?.forEach { m -> GenLists.put(GenList(m.id, "Für heute", m.name, m.about) { _ -> m.tracks }) }; return@produceState }
        val t0 = System.currentTimeMillis()
        failed = false
        // IO statt Default (Hintergrundarbeit belegt Default) und NonCancellable (Reiterwechsel verwirft das Ergebnis nicht mehr);
        // klappt es beim Start nicht (Bibliothek/Verlauf noch nicht fertig), bis zu 5 Versuche im Abstand von 3 s
        var d: PcStartData? = null
        for (attempt in 1..5) {
            d = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                val r = try { computeStart(lib) } catch (e: Exception) { AppLog.e("Start", "Startseite (Versuch $attempt)", e); null }
                AppLog.i("Start", "Startseite gerechnet in ${System.currentTimeMillis() - t0} ms (${lib.tracks.size} Lieder, ${r?.mixes?.size ?: 0} Mixe, Versuch $attempt)")
                if (r != null && key >= 0) { StartCache.data = r; StartCache.key = key }
                r
            }
            if (d != null) break
            kotlinx.coroutines.delay(3000)
        }
        failed = d == null && StartCache.data == null
        // Mixe für heute als Seiten bekannt machen (wie Playlists) und für „Spielt aus …“
        (d ?: StartCache.data)?.mixes?.forEach { m -> GenLists.put(GenList(m.id, "Für heute", m.name, m.about) { _ -> m.tracks }) }
        value = d ?: StartCache.data
    }
    val state = rememberNavListState()
    Box(Modifier.fillMaxSize()) {
        ScrollColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "hello") {
                Text(gutenTag(), Modifier.padding(start = 24.dp, top = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
            if (quick.isNotEmpty()) item(key = "quick") {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    val cols = if (maxWidth < 700.dp) 2 else 4
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (row in quick.chunked(cols)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (q in row) QuickTile(lib, q, Modifier.weight(1f))
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            item(key = "rolo") { Box(Modifier.padding(top = 18.dp, start = 8.dp)) { RoloStrip(lib, "") } }
            val d = data
            if (d == null && failed) item(key = "failed") { androidx.compose.material3.TextButton(onClick = { Nav.startRefresh++ }, modifier = Modifier.padding(24.dp)) { Text("Startseite konnte nicht geladen werden – nochmal versuchen", color = ORANGE) } }
            else if (d == null) item(key = "loading") { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(24.dp), color = ORANGE) }
            else {
                if (d.mixes.isNotEmpty()) {
                    item(key = "h_day") { Header("Für heute empfohlen") }
                    item(key = "day") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(d.mixes, key = { it.id }) { m -> DayMixCard(m) }
                        }
                    }
                }
                d.moreLike?.let { (a, others) ->
                    item(key = "h_like") { Header("Mehr wie $a") }
                    item(key = "like") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            item(key = "radio") {
                                val rNow = isNowCtx("aradio:$a")
                                Column(Modifier.width(170.dp).clip(RoundedCornerShape(12.dp)).clickable { if (rNow) PhoneLink.togglePlay() else PhoneLink.act("aradio") { put("artist", a) } }.padding(4.dp)) {
                                    // Ecken in Ecken: innen 12 − 4 dp
                                    Box(Modifier.size(162.dp).clip(RoundedCornerShape(Fein.inner(12.dp, 4.dp))).background(Fein.radioBrush), contentAlignment = Alignment.Center) {
                                        if (rNow && PhoneLink.state?.playing == true) RealEq(Color.Black, Modifier.size(56.dp)) else Icon(Icons.Filled.Radio, null, Modifier.size(64.dp), tint = Color.Black)
                                    }
                                    Text("Radio · $a", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (rNow) ORANGE else Color.Unspecified)
                                    Text("Interpreten-Radio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            items(others, key = { it.first }) { (n, l) -> ArtistCard(n, l) }
                        }
                    }
                }
                if (d.top.isNotEmpty()) {
                    item(key = "h_top") { Header("Deine Lieblings-Interpreten") }
                    item(key = "top") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(d.top, key = { it.first }) { (n, l) -> ArtistCard(n, l) }
                        }
                    }
                }
                if (d.newest.isNotEmpty()) {
                    item(key = "h_new") { Header("Neu in deiner Bibliothek") }
                    item(key = "new") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(d.newest, key = { _, t -> t.id }) { i, t ->
                                CardTile(t.title, t.artist, listOf(t.id), false, trackId = t.id, onPlay = { play(d.newest, i, "") }) { Nav.toTrack(t.id) }
                            }
                        }
                    }
                }
                if (d.again.isNotEmpty()) {
                    item(key = "h_again") { Header("Wieder reinhören") }
                    item(key = "again") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(d.again, key = { it.first + "\u0000" + it.second }) { (ar, al, l) ->
                                CardTile(al, "Album · $ar", l.take(1).map { it.id }, false, ctx = albumCtx(l), onPlay = { playButton(l, albumCtx(l)) }) { openAlbum(al, ar, l) }
                            }
                        }
                    }
                }
                if (quick.isEmpty() && d.mixes.isEmpty() && d.top.isEmpty()) item(key = "empty") {
                    Text("Hör ein paar Lieder – dann erscheinen hier deine zuletzt gehörten Listen und Empfehlungen.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 10.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}

/** Schnell-Kachel (wie Spotify oben): Bild links, Name, beim Drüberfahren ▶ rechts. */
@Composable
private fun QuickTile(lib: RLibrary, q: Quick, modifier: Modifier) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val s = PhoneLink.state
    val ctx = q.playlist?.let { "p:" + it.id } ?: q.key
    val now = s?.ctx == ctx
    Row(
        modifier.height(64.dp).clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (hovered) 0.85f else 0.5f))
            .hoverable(hover).clickable { openQuick(q) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(64.dp)) {
            val p = q.playlist
            if (p != null) PlaylistCover(p, Modifier.fillMaxSize(), 160)
            else q.hist?.let { h -> val tr = remember(h.ctx, h.last, lib) { historyTracks(lib, h).take(1) }; HistoryCover(lib, h, tr, Modifier.fillMaxSize()) }
        }
        Text(q.label, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurface)
        if (now && !hovered && s?.playing == true) RealEq(ORANGE, Modifier.padding(end = 18.dp).size(width = 18.dp, height = 16.dp))
        else if (hovered || now) Box(Modifier.padding(end = 10.dp).size(36.dp).clip(CircleShape).background(ORANGE).clickable {
            if (now) PhoneLink.togglePlay()
            else {
                val p = q.playlist
                if (p != null) playButton(p.trackIds.mapNotNull { lib.byId[it] }, "p:" + p.id)
                else q.hist?.let { h -> play(historyTracks(lib, h), 0, h.ctx) }
            }
        }, contentAlignment = Alignment.Center) {
            SwapIcon(if (now && s?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black)
        }
    }
}

/** Karte mit Cover, Titel, Untertitel und ▶ beim Drüberfahren. */
@Composable
private fun CardTile(title: String, sub: String, ids: List<Long>, round: Boolean, ctx: String = "", trackId: Long? = null, onPlay: () -> Unit, onOpen: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    // läuft diese Liste bzw. dieses Lied: Equalizer bleibt sichtbar, Klick pausiert (wie bei Playlists)
    val now = isNowCtx(ctx) || (trackId != null && PhoneLink.state?.track?.id == trackId)
    Column(Modifier.width(170.dp).clip(RoundedCornerShape(10.dp)).hoverable(hover)
        .background(if (hovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent).clickable(onClick = onOpen).padding(4.dp)) {
        Box(Modifier.size(162.dp)) {
            GroupCover(ids, title, Modifier.fillMaxSize().clip(if (round) CircleShape else RoundedCornerShape(Fein.inner(10.dp, 4.dp))), 320)   // Ecken in Ecken
            if (hovered || now) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(44.dp).clip(CircleShape).background(ORANGE).clickable { if (now) PhoneLink.togglePlay() else onPlay() }, contentAlignment = Alignment.Center) {
                if (now && PhoneLink.state?.playing == true) RealEq(Color.Black, Modifier.size(20.dp)) else Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black)
            }
        }
        Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistCard(name: String, tracks: List<RTrack>) {
    val ids = remember(name, tracks) { tracks.sortedByDescending { it.plays }.map { it.id }.take(4) }
    CardTile(name, "Interpret", ids, true, ctx = "a:$name", onPlay = { playButton(tracks, "a:$name") }) { Nav.toArtist(name) }
}

@Composable
private fun DayMixCard(m: PcDayMix) {
    val now = isNowCtx(m.id)
    Column(Modifier.width(170.dp).clickable { Nav.toGen(m.id) }) {
        Box(Modifier.size(170.dp).clip(RoundedCornerShape(14.dp))) {
            MixCover(m.id, m.name, m.tracks, Modifier.fillMaxSize())
            ListPlayButton(m.id, 40.dp, Modifier.align(Alignment.BottomEnd).padding(12.dp)) { play(m.tracks, 0, m.id) }
        }
        Text(m.about, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
