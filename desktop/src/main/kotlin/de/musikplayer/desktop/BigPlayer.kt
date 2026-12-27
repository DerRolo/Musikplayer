package de.musikplayer.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardTab
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

val HEART = Color(0xFFE5486B)

/**
 * Großer Player wie in der Handy-App: klappt aus der unteren Leiste auf. Oben Cover bzw. Platte, Titel, Herz,
 * Fortschritt mit Equalizer-Welle, Steuerung, Ausgabe und Lautstärke (nur hier – die untere Leiste ist dann zu).
 * Weiter unten (scrollen): Empfehlungen aus der Bibliothek des Handys. Warteschlange rechts ein-/ausblendbar.
 */
@Composable
fun BigPlayer(onClose: () -> Unit) {
    val s = PhoneLink.state
    if (!PhoneLink.ready || s == null) {
        Box(Modifier.fillMaxSize()) {
            NotConnectedHint()
            IconButton(onClick = onClose, Modifier.align(Alignment.TopStart).padding(8.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Zuklappen") }
        }
        return
    }
    val t = s.track
    var showQueue by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(250); tick = System.currentTimeMillis() } }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val list = rememberLazyListState()
    // Songtext (Optionen › Songtext im Player): 1 Cover anklicken, 2 Karte unter dem Player, 3 beides
    val lmode = Prefs.lyricsMode
    var lyrRetry by remember { mutableStateOf(0) }
    var lyricsFull by remember { mutableStateOf(false) }
    // aus dem Mini-Player „Songtext“ geöffnet: gleich ausklappen (auch wenn der Songtext im Player sonst aus ist)
    LaunchedEffect(Nav.lyricsRequest) { if (Nav.lyricsRequest > 0) { lyricsFull = true; Nav.lyricsRequest = 0 } }
    val lyr = rememberLyrics(if (lmode != 0 || lyricsFull) t else null, lyrRetry)
    var lyricsOnCover by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    if (addTo && t != null) AddToPlaylistDialog(listOf(t)) { addTo = false }
    var menu by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showFade by remember { mutableStateOf(false) }
    if (showSleep) SleepDialog(s.sleepMs > 0) { showSleep = false }
    if (showFade) FadeDialog(s.fadeMs > 0) { showFade = false }
    val coverOn = (lmode == 1 || lmode == 3) && t != null
    val cardOn = (lmode == 2 || lmode == 3) && t != null

    Row(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val pageH = maxHeight
            ScrollColumn(Modifier.fillMaxSize(), state = list) {
                item(key = "player") {
                    Column(Modifier.fillMaxWidth().height(if (cardOn) pageH - 56.dp else pageH).padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Zuklappen", Modifier.size(30.dp)) }
                            Spacer(Modifier.weight(1f))
                            // wie am Handy: Sleep-Timer, Ausklingen, Aktionsmenü
                            TimerButton(Icons.Filled.Bedtime, if (s.sleepMs > 0) fmt(s.sleepMs) else "Sleep-Timer", s.sleepMs > 0) { showSleep = true }
                            TimerButton(Icons.Filled.VolumeDown, if (s.fadeMs > 0) "${s.fadePct} % · " + fmt(s.fadeMs) else "Ausklingen", s.fadeMs > 0) { showFade = true }
                            Box {
                                IconButton(onClick = { menu = true }, enabled = t != null) { Icon(Icons.Filled.MoreVert, "Aktionsmenü") }
                                if (t != null) TrackMenu(menu, { menu = false }, t) { addTo = true }
                            }
                            IconButton(onClick = { Nav.playerFull = !Nav.playerFull }) {
                                Icon(if (Nav.playerFull) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, if (Nav.playerFull) "Listen wieder zeigen" else "Player ohne Seitenleisten",
                                    tint = if (Nav.playerFull) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { showQueue = !showQueue }) {
                                Icon(Icons.Filled.QueueMusic, "Warteschlange", tint = if (showQueue) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        // Cover bzw. Platte nimmt den Platz, der übrig bleibt
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            val side = minOf(maxWidth, maxHeight)
                            Box(Modifier.size(side)) {
                                if (coverOn && lyricsOnCover) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    LyricsView(lyr, s.playing, Modifier.fillMaxSize(), onRetry = { lyrRetry++ })
                                } else VideoOrCover(t?.let { PhoneLink.library?.byId?.get(it.id) ?: it }, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) {
                                    CoverOrVinyl(t?.id, s.playing, Modifier.fillMaxSize().then(if (coverOn) Modifier.clickable { lyricsOnCover = true } else Modifier))
                                }
                                // Cover ändern: orangefarbenes Symbol direkt am Cover (wie am Handy)
                                if (Edit.usable && t != null && !(coverOn && lyricsOnCover)) Box(
                                    Modifier.align(Alignment.TopEnd).padding(10.dp).size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(ORANGE).clickable { Edit.dialog = Edit.Dialog.Track(PhoneLink.library?.byId?.get(t.id) ?: t) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.Edit, "Bearbeiten", tint = Color.Black) }
                                // Umschalter Cover ↔ Songtext unten links (wie am Handy)
                                if (coverOn) Row(
                                    Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                                        .clickable { lyricsOnCover = !lyricsOnCover }.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(if (lyricsOnCover) Icons.Filled.Image else Icons.Filled.MusicNote, null, Modifier.size(16.dp), tint = Color.White)
                                    Text(if (lyricsOnCover) " Cover" else " Songtext", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(0.8f), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                // wie am Handy: Titel anklicken = Lied in der Bibliothek zeigen, Interpret (unterstrichen) = Interpretenordner.
                                // Bearbeiten geht übers Aktionsmenü ⋮ (bzw. Cover-Knopf und Genre-Zeile bei Stift an)
                                val et = if (Edit.usable && t != null) PhoneLink.library?.byId?.get(t.id) ?: t else null
                                Text(t?.title ?: "Nichts läuft", (if (t != null) Modifier.clickable { Nav.toTrack(t.id) } else Modifier),
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val canArtist = t != null && t.artist.isNotBlank()
                                // mehrere Interpreten: jeder einzeln anklickbar
                                ArtistLinks(t?.artist ?: "", MaterialTheme.typography.titleMedium, ORANGE, onOpen = if (canArtist) { a -> Nav.toArtist(a) } else null)
                                t?.album?.takeIf { it.isNotBlank() }?.let { al ->
                                    Text(al, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                val gt = PhoneLink.library?.byId?.get(t?.id ?: -1L) ?: t
                                GenreLine(gt, Modifier.padding(top = 2.dp), if (et != null) ({ Edit.dialog = Edit.Dialog.Track(et) }) else null)
                                // Vorschläge: wonach sie kommen (dorthin legt „+“ das Lied)
                                if (s.auto) Text(s.autoFrom?.let { "✨ Ähnlich wie „$it“" } ?: "✨ Ähnliche Musik",
                                    PhoneLink.library?.playlists?.firstOrNull { it.name == s.autoPl }?.let { pl -> Modifier.clickable { Nav.toPlaylist(pl.id) } }
                                        ?: if (s.ctx.isNotEmpty()) Modifier.clickable { Nav.toSource(s.ctx) } else Modifier, style = MaterialTheme.typography.bodyMedium, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                // „Spielt aus …“ für jede Quelle (Playlist, Rolo-AI-Mix, Mix für heute, Songradio, Interpret, Album, Genre) – anklicken öffnet sie
                                else {
                                    val c = s.ctx
                                    val name = s.ctxName.ifBlank { GenLists.get(c)?.name.orEmpty() }.ifBlank {
                                        when { c.startsWith("album:") -> c.substringAfterLast(':'); c.startsWith("a:") || c.startsWith("g:") -> c.substring(2); else -> "" }
                                    }
                                    if (c.isNotEmpty() && name.isNotBlank()) Row(
                                        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { Nav.toSource(c) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            when { c.startsWith("radio:") -> "📻 Spielt aus "; c.startsWith("aradio:") -> "📻 Spielt aus "; GenLists.get(c) != null -> "✨ Spielt aus "; else -> "Spielt aus " },
                                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(name, style = MaterialTheme.typography.bodyMedium, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                                    }
                                }
                            }
                            // Zu Playlist (Handy und/oder PC) – wie am Handy neben dem Herz
                            if (t != null) IconButton(onClick = { addTo = true }) {
                                Icon(Icons.Filled.Add, "Zu Playlist", Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (t != null) IconButton(onClick = { PhoneLink.toggleFavorite() }) {
                                SwapIcon(if (s.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Lieblingssong", Modifier.size(30.dp), tint = if (s.fav) HEART else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        // Fortschritt: der Equalizer wächst als Welle direkt aus dem Balken
                        val dur = t?.durationMs?.takeIf { it > 0 } ?: 1L
                        @Suppress("UNUSED_VARIABLE") val now = tick
                        val pos = PhoneLink.displayPos().coerceIn(0, dur)
                        Box(Modifier.fillMaxWidth(0.8f)) {
                        Column(Modifier.fillMaxWidth()) {
                            EqSeekBar(
                                pos.toFloat() / dur, s.playing, t != null, Modifier.fillMaxWidth(),
                                // Spielt der PC: Pegel direkt aus der Wiedergabe. Spielt das Handy: vorab ausgewertete Pegel des Liedes (echt, nicht Zier)
                                levels = {
                                    if (PhoneLink.outputIsPc) PhoneLink.engine.lowLevel to PhoneLink.engine.highLevel
                                    else LevelMap.at(t?.id, PhoneLink.displayPos()).also { s.queue.getOrNull(1)?.let { n -> LevelMap.request(n.id) } }
                                },
                                onDrag = { dragging = it }
                            ) { PhoneLink.seek((it * dur).toLong()) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(fmt(dragging?.let { (it * dur).toLong() } ?: pos), style = MaterialTheme.typography.bodySmall)
                                Text(fmt(t?.durationMs ?: 0), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        // Namensvorschlag schwebt über der Equalizer-Welle (nichts verschiebt sich)
                        t?.let { cur -> RenameChip(PhoneLink.library?.byId?.get(cur.id) ?: cur, Modifier.align(Alignment.TopCenter).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))) }
                        }
                        // Steuerung wie am Handy
                        Row(Modifier.fillMaxWidth(0.8f).padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            // Vorschläge laufen: statt Zufall „Gefällt mir nicht“, statt Wiederholen „+ zur Playlist“ (wie am Handy)
                            if (s.auto) IconButton(onClick = { PhoneLink.dislike() }, Modifier.size(56.dp)) {
                                Icon(Icons.Filled.Block, "Gefällt mir nicht", Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else IconButton(onClick = { PhoneLink.shuffle() }, Modifier.size(56.dp)) {
                                Icon(Icons.Filled.Shuffle, "Zufall", Modifier.size(30.dp), tint = if (s.shuffle) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { PhoneLink.prev() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipPrevious, "Zurück", Modifier.size(44.dp)) }
                            IconButton(onClick = { PhoneLink.togglePlay() }, Modifier.size(84.dp)) {
                                SwapIcon(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Abspielen/Pause", Modifier.size(64.dp))
                            }
                            IconButton(onClick = { PhoneLink.next() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipNext, "Weiter", Modifier.size(44.dp)) }
                            if (s.auto) IconButton(onClick = { PhoneLink.autoAdd() }, Modifier.size(56.dp), enabled = s.autoPl != null) {
                                Icon(if (s.autoIn) Icons.Filled.PlaylistAddCheck else Icons.Filled.PlaylistAdd, s.autoPl?.let { "Zu „$it“" } ?: "Zu Playlist", Modifier.size(30.dp), tint = if (s.autoIn) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            } else IconButton(onClick = { PhoneLink.repeat() }, Modifier.size(56.dp)) {
                                val r = s.repeat
                                Icon(
                                    when (r) { 1 -> Icons.Filled.RepeatOne; 3 -> Icons.Filled.KeyboardTab; else -> Icons.Filled.Repeat },
                                    "Wiederholen", Modifier.size(30.dp), tint = if (r == 0) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE
                                )
                            }
                        }
                        // Ausgabe und die eine Lautstärke
                        Row(Modifier.fillMaxWidth(0.8f), verticalAlignment = Alignment.CenterVertically) {
                            OutputButton(true)
                            Spacer(Modifier.weight(1f))
                            VolumeControl(Modifier.width(220.dp))
                        }
                        // Hinweis, dass unten Empfehlungen kommen (nur ein Pfeil, kein Text)
                        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) Icon(
                            Icons.Filled.KeyboardArrowDown, "Empfehlungen", Modifier.padding(top = 2.dp).size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                }
                if (cardOn) item(key = "lyrics") {
                    Box(Modifier.fillMaxWidth().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
                        LyricsCard(lyr, s.playing, { lyricsFull = true }, Modifier.fillMaxWidth(0.8f))
                    }
                }
                recommendations(t, s.queue)
            }
            if (lyricsFull) LyricsFullScreen(lyr, t, s.playing, { lyricsFull = false }, { lyrRetry++ })
        }
        if (showQueue) {
            Column(Modifier.width(380.dp).fillMaxHeight().padding(top = 16.dp)) {
                Text("Warteschlange", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                // Vorschläge bleiben eine Überraschung (wie am Handy): nur eine Zeile
                if (s.queue.size <= 1) Text(if (s.moreAuto) "Danach: ähnliche Musik" else "Danach kommt nichts mehr.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(s.queue) { i, q -> QueueRow(q, i == 0) { if (i > 0) PhoneLink.jump(i) } }
                    if (s.moreAuto && s.queue.size > 1) item { Text("Danach: ähnliche Musik", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Empfehlungen unter dem Player: ähnliches Genre, mehr vom Interpreten, Meistgehört, Neu – alles aus der Handy-Bibliothek. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.recommendations(current: RTrack?, queue: List<RTrack>) {
    item(key = "rec") {
        val lib = PhoneLink.library
        if (lib == null) { Text("Bibliothek wird geladen …", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return@item }
        val rows = remember(lib, current?.id, queue.size) { Recs.build(lib, current, queue) }
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            for ((title, all) in rows) key(title) {
                var more by remember { mutableStateOf(false) }
                val tracks = if (more) all else all.take(14)
                Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    if (all.size > 14) TextButton(onClick = { more = !more }) { Text(if (more) "Weniger" else "Mehr ansehen") }
                }
                if (more) {
                    androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        tracks.forEachIndexed { i, x -> RecTile(x) { PhoneLink.playList(all.map { it.id }, i) } }
                    }
                } else {
                    // Leiste zum Ziehen unter der Reihe; das letzte Lied wird nicht mehr abgeschnitten
                    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
                    Column {
                        LazyRow(state = rowState, contentPadding = PaddingValues(start = 20.dp, end = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(tracks, key = { _, x -> x.id }) { i, x -> RecTile(x) { PhoneLink.playList(tracks.map { it.id }, i) } }
                        }
                        androidx.compose.foundation.HorizontalScrollbar(
                            androidx.compose.foundation.rememberScrollbarAdapter(rowState),
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            // Alben und Playlists
            val rnd = remember(lib) { java.util.Random(System.currentTimeMillis() / 3_600_000L) }
            val albums = remember(lib) {
                lib.tracks.filter { it.album.isNotBlank() }.groupBy { it.album to it.artist }.filter { it.value.size >= 3 }.entries.toList().shuffled(rnd).take(40)
            }
            if (albums.isNotEmpty()) RecTileRow("Alben für dich", albums.map { (k, v) -> Triple(v.first().id, k.first, k.second) }) { i -> PhoneLink.playList(albums[i].value.map { it.id }, 0) }
            val pls = remember(lib) { lib.playlists.filter { !it.audio && (it.owner.isBlank() || it.saved) && it.trackIds.isNotEmpty() }.sortedWith(compareBy({ !it.favorites }, { !it.pinned }, { it.useRank })).take(40) }
            if (pls.isNotEmpty()) RecTileRow("Deine Playlists", pls.map { Triple(it.trackIds.first(), it.name, "${it.trackIds.size} Lieder") }) { i -> Nav.toPlaylist(pls[i].id) }
        }
    }
}

/** Reihe aus Kacheln (Cover, Name, Zusatz) mit „Mehr ansehen“ – für Alben und Playlists. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RecTileRow(title: String, items: List<Triple<Long, String, String>>, onClick: (Int) -> Unit) {
    var more by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        if (items.size > 14) TextButton(onClick = { more = !more }) { Text(if (more) "Weniger" else "Mehr ansehen") }
    }
    @Composable fun tile(i: Int, x: Triple<Long, String, String>) {
        Column(Modifier.width(200.dp).clip(RoundedCornerShape(10.dp)).clickable { onClick(i) }.padding(4.dp)) {
            Cover(x.first, 192)
            Text(x.second, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(x.third, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (more) {
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.forEachIndexed { i, x -> tile(i, x) }
        }
    } else {
        val st = androidx.compose.foundation.lazy.rememberLazyListState()
        Column {
            LazyRow(state = st, contentPadding = PaddingValues(start = 20.dp, end = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(items.take(14)) { i, x -> tile(i, x) }
            }
            androidx.compose.foundation.HorizontalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(st), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun RecTile(t: RTrack, onClick: () -> Unit) {
    Column(Modifier.width(200.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Cover(t.id, 192)
        Text(t.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Auswahl der Empfehlungen (rein lokal aus der Bibliothek des Handys, nichts geht ins Internet). */
object Recs {
    fun build(lib: RLibrary, cur: RTrack?, queue: List<RTrack>): List<Pair<String, List<RTrack>>> {
        val skip = queue.map { it.id }.toHashSet().also { s -> cur?.let { s += it.id } }
        val pool = lib.tracks.filter { it.id !in skip }
        val out = ArrayList<Pair<String, List<RTrack>>>()
        val rnd = java.util.Random((cur?.id ?: 0L) xor (System.currentTimeMillis() / 3_600_000L))
        fun pick(l: List<RTrack>, n: Int = 60) = l.shuffled(rnd).take(n)
        val genres = cur?.genre?.split(" · ")?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty()
        if (genres.isNotEmpty()) {
            val same = pool.filter { x -> x.artist != cur?.artist && x.genre.split(" · ").any { it.trim().lowercase() in genres } }
            if (same.isNotEmpty()) out += "Mehr wie das · ${cur!!.genre}" to pick(same.sortedByDescending { it.plays }.take(60))
        }
        if (cur != null && cur.artist.isNotBlank()) {
            val by = pool.filter { it.artist == cur.artist }
            if (by.isNotEmpty()) out += "Mehr von ${cur.artist}" to by.sortedByDescending { it.plays }.take(60)
        }
        // Lange nicht im Fokus: oft gehört, aber nicht unter den Top – zum Wiederentdecken
        val byPlays = pool.sortedByDescending { it.plays }
        if (byPlays.size > 30) out += "Wiederentdecken" to pick(byPlays.drop(15).take(80))
        val fresh = pool.sortedByDescending { it.added }.take(60)
        if (fresh.isNotEmpty()) out += "Neu in der Bibliothek" to fresh
        return out
    }
}

@Composable
private fun QueueRow(t: RTrack, active: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(t.id, 40)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) ORANGE else MaterialTheme.colorScheme.onSurface)
            Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(fmt(t.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NotConnectedHint() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Vinyl(false, Modifier.size(260.dp))
            Spacer(Modifier.height(16.dp))
            Text(PhoneLink.status, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Großes Cover; ohne Cover die Schallplatte, mit Cover eine kleine Platte unten rechts (wie am Handy). */
@Composable
fun CoverOrVinyl(id: Long?, spinning: Boolean, modifier: Modifier) {
    val img = rememberCover(id, 600)
    Box(modifier) {
        if (img == null) Vinyl(spinning, Modifier.fillMaxSize())
        else {
            Image(img, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            Vinyl(spinning, Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.3f).padding(4.dp))
        }
    }
}

/**
 * Drehende Schallplatte wie in der Handy-App: schwarzes Vinyl mit Rillen, ockerfarbenes Etikett, kleines Loch,
 * weiße Handschrift auf dem Ring. Dreht nur, solange Musik läuft.
 */
@Composable
fun Vinyl(spinning: Boolean, modifier: Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                angle = (angle + (now - last) / 1_000_000_000f * 36f) % 360f
                last = now
            }
        }
    }
    val hole = MaterialTheme.colorScheme.background
    val typeface = remember {
        listOf("Segoe Print", "Ink Free", "Comic Sans MS").firstNotNullOfOrNull {
            org.jetbrains.skia.FontMgr.default.matchFamilyStyle(it, org.jetbrains.skia.FontStyle.NORMAL)
        } ?: org.jetbrains.skia.FontMgr.default.matchFamilyStyle(null, org.jetbrains.skia.FontStyle.NORMAL)
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(Color(0xFF0B0C10), r, c)
            for (k in 0..26) drawCircle(Color.White.copy(alpha = if (k % 3 == 0) 0.075f else 0.04f), r * (0.72f + 0.0105f * k), c, style = Stroke(0.8.dp.toPx()))
            for (k in 0..5) drawCircle(Color.White.copy(alpha = 0.05f), r * (0.385f + 0.012f * k), c, style = Stroke(0.8.dp.toPx()))
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent), c
                ), r, c
            )
            drawCircle(Color(0xFF2A2B30), r - 1.5.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
            drawCircle(Color(0xFFB97A3E), r * 0.36f, c)
            drawCircle(Color(0xFF9A6230), r * 0.36f, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0xFFC98A4B), r * 0.27f, c, style = Stroke(1.dp.toPx()))
            drawCircle(hole, r * 0.03f, c)
            // Handschrift auf dem schwarzen Ring, Buchstabe für Buchstabe entlang des Kreises
            if (r > 60f) drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                val fontSize = r * 0.15f
                val font = org.jetbrains.skia.Font(typeface, fontSize)
                val paint = org.jetbrains.skia.Paint().apply { color = 0xEBFFFFFF.toInt(); isAntiAlias = true }
                fun arcText(text: String, radius: Float, centerDeg: Float, outward: Boolean) {
                    val widths = text.map { font.measureTextWidth(it.toString()) }
                    val total = widths.sum()
                    // Winkel pro Pixel Bogenlänge
                    val degPerPx = (180f / Math.PI.toFloat()) / radius
                    var a = centerDeg - (if (outward) 1 else -1) * total * degPerPx / 2f
                    for ((i, ch) in text.withIndex()) {
                        val w = widths[i]
                        val mid = a + (if (outward) 1 else -1) * w * degPerPx / 2f
                        val rad = Math.toRadians(mid.toDouble())
                        val x = c.x + radius * Math.cos(rad).toFloat()
                        val y = c.y + radius * Math.sin(rad).toFloat()
                        n.save()
                        n.translate(x, y)
                        n.rotate(mid + if (outward) 90f else -90f)
                        n.drawString(ch.toString(), -w / 2f, if (outward) 0f else fontSize * 0.7f, font, paint)
                        n.restore()
                        a = a + (if (outward) 1 else -1) * w * degPerPx
                    }
                }
                arcText("If it's nice", r * 0.56f, 270f, true)
                arcText("PLAY it twice!", r * 0.56f, 90f, false)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val tl = Offset(size.width / 2f - r, size.height / 2f - r)
            val sz = Size(r * 2f, r * 2f)
            drawArc(Color.White.copy(alpha = 0.07f), -50f, 30f, true, tl, sz)
            drawArc(Color.White.copy(alpha = 0.07f), 130f, 30f, true, tl, sz)
        }
    }
}


@Composable
private fun TimerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurface)
        Text("  $label", color = if (on) ORANGE else MaterialTheme.colorScheme.onSurface)
    }
}

private fun fmtMin(m: Int): String = if (m < 60) "$m Min." else if (m % 60 == 0) "${m / 60} Std." else "${m / 60} Std. ${m % 60} Min."

/** Sleep-Timer wie am Handy (läuft am Handy, gilt auch, wenn der PC spielt). */
@Composable
private fun SleepDialog(running: Boolean, onDismiss: () -> Unit) {
    var minutes by remember { mutableStateOf(Prefs.sleepMinutes.toFloat().coerceIn(5f, 240f)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sleep-Timer", Modifier.weight(1f))
                InfoButton("Sleep-Timer", "Die Musik stoppt nach der eingestellten Zeit. Die letzten 20 Sekunden wird sie leiser, damit sie nicht abrupt endet.")
            }
        },
        text = {
            Column(Modifier.width(420.dp)) {
                Text("Stoppt in ${fmtMin(minutes.toInt())}", style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.Slider(minutes, { minutes = it }, valueRange = 5f..240f, steps = 46)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (m in listOf(15, 30, 45, 60)) androidx.compose.material3.AssistChip({ minutes = m.toFloat() }, { Text(fmtMin(m)) }) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { Prefs.sleepMinutes = minutes.toInt(); Prefs.save(); PhoneLink.act("sleep") { put("min", minutes.toInt()) }; onDismiss() }) { Text("Starten", color = ORANGE) } },
        dismissButton = {
            if (running) androidx.compose.material3.TextButton(onClick = { PhoneLink.act("sleepOff"); onDismiss() }) { Text("Timer aus") }
            else androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

/** Sanft ausklingen wie am Handy: über die Zeit langsam leiser, bei 0 % Stopp. */
@Composable
private fun FadeDialog(running: Boolean, onDismiss: () -> Unit) {
    var minutes by remember { mutableStateOf(Prefs.fadeMinutes.toFloat().coerceIn(5f, 480f)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sanft ausklingen", Modifier.weight(1f))
                InfoButton("Sanft ausklingen", "Die Musik wird über die eingestellte Zeit ganz langsam leiser – über alle Lieder hinweg, nicht nur das aktuelle. Bei 0 % stoppt sie. Die Zeit läuft nur, solange Musik spielt.")
            }
        },
        text = {
            Column(Modifier.width(420.dp)) {
                Text("Leise über ${fmtMin(minutes.toInt())}", style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.Slider(minutes, { minutes = it }, valueRange = 5f..480f, steps = 94)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (m in listOf(30, 60, 120, 240)) androidx.compose.material3.AssistChip({ minutes = m.toFloat() }, { Text(fmtMin(m)) }) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { Prefs.fadeMinutes = minutes.toInt(); Prefs.save(); PhoneLink.act("fade") { put("min", minutes.toInt()) }; onDismiss() }) { Text("Starten", color = ORANGE) } },
        dismissButton = {
            if (running) androidx.compose.material3.TextButton(onClick = { PhoneLink.act("fadeOff"); onDismiss() }) { Text("Beenden") }
            else androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
