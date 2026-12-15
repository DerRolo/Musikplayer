package de.musikplayer.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Lieder einer Liste aus dem Verlauf: Radios mit ihrer gespeicherten Liste, sonst frisch aus der Bibliothek. */
fun tracksOfHistory(c: History.Ctx): List<Track> {
    val ctx = c.ctx
    return when {
        c.kind == "radio" || c.kind == "aradio" -> {
            val byPath = Library.tracks.associateBy { it.path }
            c.paths.mapNotNull { byPath[Store.resolve(it)] ?: byPath[it] }
        }
        ctx.startsWith("album:") -> {
            val rest = ctx.removePrefix("album:")
            val name = rest.substringAfterLast(':'); val artist = rest.substringBeforeLast(':')
            Library.tracks.filter { it.albumName == name && (it.artist == artist || artist in Names.artistParts(it.artist)) }.sortedBy { it.sortKey }
        }
        else -> Library.tracksFor(ctx)
    }
}

private fun iconOf(kind: String): ImageVector = when (kind) {
    "radio", "aradio" -> Icons.Filled.Radio
    "album" -> Icons.Filled.Album
    "artist" -> Icons.Filled.Person
    "genre" -> Icons.Filled.Category
    else -> Icons.Filled.QueueMusic
}

private fun kindLabel(kind: String): String = when (kind) {
    "radio" -> "Songradio"; "aradio" -> "Interpreten-Radio"; "album" -> "Album"; "artist" -> "Interpret"; "genre" -> "Genre"; else -> "Playlist"
}

/** „vor 5 Min.“, „heute 14:03“, „gestern“, „3. Dez.“ */
fun agoText(t: Long): String {
    val d = System.currentTimeMillis() - t
    val cal = java.util.Calendar.getInstance()
    val today = cal.apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
    return when {
        d < 60_000 -> "gerade eben"
        d < 3600_000 -> "vor ${d / 60_000} Min."
        t >= today -> "heute " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date(t))
        t >= today - 86_400_000 -> "gestern"
        else -> java.text.SimpleDateFormat("d. MMM", java.util.Locale.GERMANY).format(java.util.Date(t))
    }
}

/** Cover einer Liste aus dem Verlauf (Playlist mit ihrem Bild, sonst die Lieder) mit kleinem Art-Symbol. */
@Composable
internal fun HistoryCover(c: History.Ctx, tracks: List<Track>, modifier: Modifier) {
    Box(modifier) {
        val p = if (c.kind == "playlist") Store.playlists.firstOrNull { it.id == c.ctx.substring(2) } else null
        if (p != null) PlaylistCover(p, tracks, Modifier.fillMaxSize(), 256)
        else if (c.kind == "artist") ArtistCover(c.ctx.substring(2), tracks, Modifier.fillMaxSize())
        else Cover(tracks, c.label, Modifier.fillMaxSize(), 256)
        if (c.kind != "playlist") Box(
            Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) { Icon(iconOf(c.kind), null, Modifier.size(15.dp), tint = Color.White) }
    }
}

/** Liste aus dem Verlauf direkt abspielen (Cover antippen); läuft sie schon, Pause/Weiter. Playlists mit ihrem gespeicherten Modus. */
fun playHistory(vm: MusicViewModel, c: History.Ctx) {
    if (vm.playingContext == c.ctx) { vm.togglePlay(); return }
    val p = if (c.kind == "playlist") Store.playlists.firstOrNull { it.id == c.ctx.substring(2) } else null
    if (p != null) { vm.playPlaylist(p); return }
    val l = tracksOfHistory(c)
    if (l.isNotEmpty()) vm.playContext(l, c.ctx)
}

/** Cover einer Verlaufs-Kachel mit ▶: Tippen startet die Liste sofort, der Rest der Kachel öffnet sie. */
@Composable
fun PlayableHistoryCover(vm: MusicViewModel, c: History.Ctx, tracks: List<Track>, modifier: Modifier, buttonSize: androidx.compose.ui.unit.Dp) {
    val now = vm.playingContext == c.ctx
    Box(modifier.clickable { playHistory(vm, c) }) {
        HistoryCover(c, tracks, Modifier.fillMaxSize())
        PlayOverlay(now && vm.isPlaying, Modifier.align(Alignment.BottomEnd).padding(3.dp), buttonSize) { playHistory(vm, c) }
    }
}

/**
 * „Zuletzt gehört“ oben im Playlist- bzw. Hörbücher-Reiter: Kacheln der letzten Listen (Playlists, Songradios, Alben …).
 * Antippen öffnet die Liste, „Alle“ den ganzen Verlauf.
 */
@Composable
fun RecentStrip(vm: MusicViewModel, audio: Boolean, onOpen: (History.Ctx) -> Unit, onAll: () -> Unit) {
    val tick = History.tick
    val list = remember(tick, vm.playlists, audio) {
        History.recent().filter { c ->
            val isAudio = c.kind == "playlist" && Store.playlists.any { it.id == c.ctx.substring(2) && it.audio }
            isAudio == audio
        }.take(12)
    }
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Zuletzt gehört", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onAll) { Text("Alle") }
        }
        FadeRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
            items(list, key = { it.ctx }) { c ->
                val tracks = remember(c.ctx, c.last, vm.tracks) { tracksOfHistory(c).take(4) }
                val now = vm.playingContext == c.ctx
                Column(Modifier.width(104.dp).clickable { onOpen(c) }) {
                    PlayableHistoryCover(vm, c, tracks, Modifier.size(104.dp).clip(RoundedCornerShape(10.dp)), 30.dp)
                    Text(c.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp), color = if (now) ORANGE else Color.Unspecified)
                }
            }
        }
    }
}

/**
 * Eine Liste aus dem Verlauf als eigene Seite – vor allem das Songradio („appinterne Playlist“):
 * durchscrollen, ein Lied antippen, alles abspielen, mischen, neu erzeugen oder als echte Playlist speichern.
 */
@Composable
fun HistoryListPage(vm: MusicViewModel, actions: TrackActions, sel: Selection, ctx: String, onBack: () -> Unit) {
    BackHandler { onBack() }
    val tick = History.tick
    val c = remember(tick, ctx) { History.ctx(ctx) }
    // aus dem Verlauf entfernt: zurück (nicht mitten im Zeichnen umschalten)
    if (c == null) { androidx.compose.runtime.LaunchedEffect(ctx) { onBack() }; return }
    val tracks = remember(c.ctx, c.last, c.paths.size, vm.tracks) { tracksOfHistory(c) }
    var save by remember { mutableStateOf(false) }
    val playing = vm.playingContext == ctx
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Zurück") }
            Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TrackListBody(vm, tracks, ctx, actions, sel, header = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HistoryCover(c, tracks.take(4), Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(kindLabel(c.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(c.label.substringAfter(" · "), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${tracks.size} Lieder · ${agoText(c.last)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (c.kind == "radio") Text("Erzeugt aus Genres, Schlagwörtern, deinen Playlists und deinem Hörverhalten", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                            .clickable { if (playing) vm.togglePlay() else vm.playContext(tracks, ctx) },
                        contentAlignment = Alignment.Center
                    ) { if (playing && vm.isPlaying) MiniEq(Color.Black) else Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black) }
                    ShuffleToggle(vm, ctx)
                    if (c.kind == "radio") IconButton(onClick = {
                        Library.tracks.firstOrNull { it.id == ctx.removePrefix("radio:").toLongOrNull() }?.let { vm.startSongRadio(it, show = false) }
                    }) { Icon(Icons.Filled.Refresh, "Neu erzeugen") }
                    OutlinedButton(onClick = { save = true }) { Icon(Icons.Filled.PlaylistAdd, null); Text("  Als Playlist") }
                }
            }
        })
    }
    if (save) {
        var name by remember { mutableStateOf(c.label.substringAfter(" · ").let { if (c.kind == "radio") "Radio: $it" else it }) }
        AlertDialog(
            onDismissRequest = { save = false },
            title = { Text("Als Playlist speichern") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { vm.createPlaylist(name.trim(), tracks); vm.message = "Playlist „${name.trim()}“ angelegt"; save = false }, enabled = name.isNotBlank()) { Text("Speichern", color = ORANGE) } },
            dismissButton = { TextButton(onClick = { save = false }) { Text("Abbrechen") } }
        )
    }
}

/** Der ganze Verlauf: zuletzt gehörte Listen (oben) und Lieder. */
@Composable
fun RecentPage(vm: MusicViewModel, actions: TrackActions, sel: Selection, audio: Boolean, onOpen: (History.Ctx) -> Unit, onBack: () -> Unit) {
    BackHandler { onBack() }
    val tick = History.tick
    val lists = remember(tick, vm.playlists, audio) {
        History.recent().filter { c -> (c.kind == "playlist" && Store.playlists.any { it.id == c.ctx.substring(2) && it.audio }) == audio }
    }
    val songs = remember(tick, vm.tracks) {
        val byPath = Library.tracks.associateBy { it.path }
        History.recentTracks(150).mapNotNull { (p, _) -> byPath[p] }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Zurück") }
            Icon(Icons.Filled.Restore, null, tint = MaterialTheme.colorScheme.primary)
            Text("  Zuletzt gehört", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        TrackListBody(vm, if (audio) emptyList() else songs, "recent", actions, sel, header = {
            Column(Modifier.fillMaxWidth()) {
                for (c in lists) {
                    val tracks = remember(c.ctx, c.last) { tracksOfHistory(c).take(4) }
                    Row(Modifier.fillMaxWidth().clickable { onOpen(c) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayableHistoryCover(vm, c, tracks, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)), 24.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(kindLabel(c.kind) + " · " + agoText(c.last), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { History.remove(c.ctx) }) { Icon(Icons.Filled.Close, "Aus dem Verlauf entfernen", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (!audio && songs.isNotEmpty()) Text("Lieder", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
                if (lists.isEmpty() && songs.isEmpty()) Text("Noch nichts gehört", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        })
    }
}
