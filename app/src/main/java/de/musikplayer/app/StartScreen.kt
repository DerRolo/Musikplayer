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

private fun computeStart(all: List<Track>): StartData {
    val byPath = all.associateBy { it.path }
    val recent = History.recentTracks(60).mapNotNull { byPath[it.first] }
    val rnd = java.util.Random(dayKey())
    val mixes = ArrayList<DayMix>()
    // 1) Mix des Tages: aus dem, was du zuletzt gehört hast
    if (recent.size >= 3) {
        val seeds = recent.take(15)
        val l = Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 40, source = "day:mix")
        if (l.size >= 8) mixes += DayMix("day:mix", "Mix des Tages", "Passend zu dem, was du zuletzt gehört hast", seeds.take(5) + l)
    }
    // 2) Aus deinen Lieblingssongs: Herzen als Startlieder
    val fav = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.mapNotNull { byPath[it] }.orEmpty()
    if (fav.size >= 3) {
        val seeds = fav.shuffled(rnd).take(12)
        val l = Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 35, source = "day:fav")
        if (l.size >= 8) mixes += DayMix("day:fav", "Mehr wie deine Lieblingssongs", "Ähnliches zu deinen Herzen", seeds.take(5) + l)
    }
    // 3) Wiederentdecken: oft gehört, aber lange nicht mehr
    val heard = History.playedSince(45L * 86_400_000L)
    val old = all.filter { (Store.playCounts[it.path] ?: 0) >= 2 && it.path !in heard }
        .sortedByDescending { (Store.playCounts[it.path] ?: 0) * (0.5 + rnd.nextDouble()) }.take(40)
    if (old.size >= 8) mixes += DayMix("day:again", "Wiederentdecken", "Oft gehört – aber länger nicht mehr", old)
    // 4) Unbekanntes aus deiner Bibliothek: nie gehört
    val never = all.filter { (Store.playCounts[it.path] ?: 0) == 0 }.shuffled(rnd).take(40)
    if (never.size >= 8) mixes += DayMix("day:new", "Noch nie gehört", "Lieder aus deiner Bibliothek, die noch nie liefen", never)

    // Mehr wie …: der Interpret, den du zuletzt am meisten gehört hast → ähnliche Interpreten
    val topRecent = recent.map { it.artist }.filter { it.isNotBlank() && it != UNKNOWN_ARTIST }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val moreLike = topRecent?.let { a ->
        val seeds = all.filter { it.artist == a }.sortedByDescending { Store.playCounts[it.path] ?: 0 }.take(10)
        val l = if (seeds.isEmpty()) emptyList() else Autoplay.pick(seeds, seeds.map { it.id }.toSet(), n = 60, source = "start:like")
        val others = l.filter { it.artist != a && it.artist.isNotBlank() && it.artist != UNKNOWN_ARTIST }.groupBy { it.artist }
            .entries.sortedByDescending { it.value.size }.take(8).map { e -> e.key to all.filter { it.artist == e.key } }
        if (others.isEmpty()) null else a to others
    }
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
    val recentLists = remember(hTick, vm.playlists) { History.recent().take(8) }
    val src = vm.searchableTracks
    // nach Stand von Bibliothek, Tag und Verlauf (in 10er-Schritten, damit nicht jedes Lied alles neu rechnet)
    val data by produceState<StartData?>(null, System.identityHashCode(src), dayKey(), hTick / 10, Taste.tick) {
        value = withContext(Dispatchers.Default) { try { computeStart(src) } catch (e: Exception) { AppLog.e("Start", "Startseite", e); null } }
    }
    var openMix by remember { mutableStateOf<DayMix?>(null) }
    fun openCtx(c: History.Ctx) {
        when {
            c.ctx.startsWith("p:") -> onOpenPlaylist(c.ctx.substring(2))
            c.ctx.startsWith("a:") -> onOpenArtist(c.ctx.substring(2))
            c.ctx.startsWith("album:") -> { val r = c.ctx.removePrefix("album:"); onOpenArtist(Names.artistParts(r.substringBefore(':')).first() + "\u0000album:" + r.substringAfter(':')) }
            c.ctx.startsWith("g:") -> onOpenArtist(GENRE_REQ + c.ctx.substring(2))
            else -> vm.openHistory = c.ctx   // Songradio, Interpreten-Radio, Mixe: als Liste im Verlauf
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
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
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        // 2) Rolo-AI-Wochenmixe
        item(key = "rolo") { RoloStrip(vm, "") }
        val d = data
        if (d == null) item(key = "loading") { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = ORANGE) }
        else {
            // 3) Für heute empfohlen
            if (d.dayMixes.isNotEmpty()) {
                item(key = "h_day") { StartHeader("Für heute empfohlen") }
                item(key = "day") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(d.dayMixes, key = { it.id }) { m -> MixCard(m.name, m.about, m.tracks, m.id) { openMix = m } }
                    }
                }
            }
            // 4) Mehr wie …
            d.moreLike?.let { (a, others) ->
                item(key = "h_like") { StartHeader("Mehr wie $a") }
                item(key = "like") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item(key = "radio") {
                            Column(Modifier.width(120.dp).clickable { vm.startArtistRadio(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(ORANGE, Color(0xFF7A2E00)))), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Radio, null, Modifier.size(48.dp), tint = Color.Black)
                                }
                                Text("Radio · $a", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        items(others, key = { it.first }) { (n, l) -> ArtistCircle(n, l) { onOpenArtist(Names.artistParts(n).firstOrNull() ?: n) } }
                    }
                }
            }
            // 5) Deine Lieblings-Interpreten
            if (d.topArtists.isNotEmpty()) {
                item(key = "h_top") { StartHeader("Deine Lieblings-Interpreten") }
                item(key = "top") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(d.topArtists, key = { it.first }) { (n, l) -> ArtistCircle(n, l) { onOpenArtist(Names.artistParts(n).firstOrNull() ?: n) } }
                    }
                }
            }
            // 6) Neu in deiner Bibliothek
            if (d.newSongs.isNotEmpty()) {
                item(key = "h_new") { StartHeader("Neu in deiner Bibliothek") }
                item(key = "new") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(d.newSongs, key = { _, t -> t.id }) { i, t ->
                            Column(Modifier.width(130.dp).clickable { vm.play(d.newSongs, i, "new") }) {
                                Cover(listOf(t), t.title, Modifier.size(130.dp).clip(RoundedCornerShape(10.dp)), 300)
                                Text(t.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(d.again, key = { it.first + "\u0000" + it.second }) { (ar, al, l) ->
                            Column(Modifier.width(130.dp).clickable { onOpenArtist(Names.artistParts(ar).first() + "\u0000album:" + al) }) {
                                Cover(l.take(1), al, Modifier.size(130.dp).clip(RoundedCornerShape(10.dp)), 300)
                                Text(al, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    openMix?.let { m -> DayMixDialog(vm, m) { openMix = null } }
}

@Composable
private fun StartHeader(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun ArtistCircle(name: String, tracks: List<Track>, onClick: () -> Unit) {
    Column(Modifier.width(110.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(tracks.take(4), name, Modifier.size(110.dp).clip(CircleShape), 256)
        Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Interpret", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Karte für einen Mix: Collage aus 4 Covern, darüber die Farbe und der Name (wie die Rolo-Mixe). */
@Composable
private fun MixCard(name: String, about: String, tracks: List<Track>, id: String, onClick: () -> Unit) {
    val hue = Math.floorMod(id.hashCode(), 360).toFloat()
    val c1 = Color.hsv(hue, 0.55f, 0.55f); val c2 = Color.hsv((hue + 40f) % 360f, 0.65f, 0.30f)
    val pics = remember(id, tracks) { tracks.distinctBy { Names.fold(it.artist) + "|" + Names.fold(it.albumName) }.take(4) }
    Column(Modifier.width(160.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(160.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(c1, c2)))) {
            if (pics.size >= 4) Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Cover(listOf(pics[r * 2 + c]), name, Modifier.weight(1f).fillMaxSize(), 200) }
            } else if (pics.isNotEmpty()) Cover(listOf(pics[0]), name, Modifier.fillMaxSize(), 300)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c2.copy(alpha = 0.9f), Color.Transparent, Color.Black.copy(alpha = 0.4f)))))
            Text(name, Modifier.padding(10.dp), style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text(about, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Mix für heute öffnen: Abspielen, Zufall, als Playlist speichern, Liederliste. */
@Composable
private fun DayMixDialog(vm: MusicViewModel, m: DayMix, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Column { Text(m.name); Text("${m.about} · ${m.tracks.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.play(m.tracks, 0, m.id); onClose() }) { Icon(Icons.Filled.PlayArrow, null); Text(" Abspielen") }
                    OutlinedButton(onClick = { vm.play(m.tracks.shuffled(), 0, m.id); onClose() }) { Icon(Icons.Filled.Shuffle, null); Text(" Zufall") }
                }
                TextButton(onClick = { vm.createPlaylist(m.name + " · " + java.text.SimpleDateFormat("d.M.", java.util.Locale.GERMANY).format(java.util.Date()), m.tracks); onClose() }) { Text("Als Playlist speichern") }
                HorizontalDivider()
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(m.tracks, key = { _, t -> t.id }) { i, t ->
                        Row(Modifier.fillMaxWidth().clickable { vm.play(m.tracks, i, m.id); onClose() }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(listOf(t), t.title, Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)), 96)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } }
    )
}
