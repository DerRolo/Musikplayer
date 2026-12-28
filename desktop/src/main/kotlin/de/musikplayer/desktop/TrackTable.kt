@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package de.musikplayer.desktop

import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date

/** Spalten der Lieder-Tabelle. */
enum class TCol { Title, Album, Artist, Genre, Date, Plays, Length }

/** Sortierung durch Klick auf die Spaltenköpfe: erster Klick aufsteigend, nochmal absteigend, ein dritter Klick = Reihenfolge der Liste. */
class TrackSort {
    var col by mutableStateOf<TCol?>(null)
    var desc by mutableStateOf(false)
    fun click(c: TCol) {
        if (col != c) { col = c; desc = false } else if (!desc) desc = true else { col = null; desc = false }
    }
    fun apply(l: List<RTrack>): List<RTrack> {
        val c = col ?: return l
        val cmp: Comparator<RTrack> = when (c) {
            TCol.Title -> compareBy { it.title.lowercase() }
            TCol.Album -> compareBy { it.album.lowercase() }
            TCol.Artist -> compareBy { it.artist.lowercase() }
            TCol.Genre -> compareBy { it.genreList().firstOrNull().orEmpty().lowercase() }
            TCol.Date -> compareBy { it.added }
            TCol.Plays -> compareBy { it.plays }
            TCol.Length -> compareBy { it.durationMs }
        }
        return l.sortedWith(if (desc) cmp.reversed() else cmp)
    }
}

/** Genres eines Liedes (einzeln, sonst aus dem Text „A · B“). */
fun RTrack.genreList(): List<String> = genres.ifEmpty { genre.split(" · ").map { it.trim() }.filter { it.isNotBlank() } }

private val dateFmt = SimpleDateFormat("dd.MM.yyyy")
private fun dateText(ms: Long): String = if (ms <= 0) "" else dateFmt.format(Date(if (ms < 100_000_000_000L) ms * 1000 else ms))

private val W_DATE = 100.dp
private val W_PLAYS = 64.dp
private val W_LEN = 56.dp
private val W_ACT = 36.dp * 4 + 4.dp

/** Kopfzeile: Titel, Album, Interpret, Datum, Hördauer (Kopfhörer), Länge, Aktionen – Klick sortiert. */
@Composable
fun TrackHeader(sort: TrackSort?) {
    @Composable
    fun head(c: TCol, label: String, mod: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
        val on = sort?.col == c
        Row(mod.then(if (sort != null) Modifier.clickable { sort.click(c) } else Modifier).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, label, Modifier.size(16.dp), tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (on) Icon(if (sort?.desc == true) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward, null, Modifier.size(14.dp), tint = ORANGE)
        }
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(60.dp))
            head(TCol.Title, "Titel", Modifier.weight(3f))
            head(TCol.Album, "Album", Modifier.weight(2f))
            head(TCol.Artist, "Interpret", Modifier.weight(2f))
            head(TCol.Genre, "Genre", Modifier.weight(1.4f))
            head(TCol.Date, "Datum", Modifier.width(W_DATE))
            head(TCol.Plays, "Gehört", Modifier.width(W_PLAYS), Icons.Filled.Headphones)
            head(TCol.Length, "Länge", Modifier.width(W_LEN))
            Text("Aktionen", Modifier.width(W_ACT), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        HorizontalDivider()
    }
}

/** Lieder-Tabelle mit Kopfzeile (sortierbar) und Liste. [onPlay] bekommt die sortierte Liste und die Position. */
@Composable
fun TrackTable(
    tracks: List<RTrack>, cur: Long?, modifier: Modifier = Modifier, highlight: Long? = null,
    state: LazyListState = rememberNavListState(), match: (RTrack) -> Boolean = { true }, footer: (LazyListScope.() -> Unit)? = null,
    onMove: ((Long, Long) -> Unit)? = null, onRemove: ((RTrack) -> Unit)? = null, onPlay: (List<RTrack>, Int) -> Unit
) {
    val sort = remember { TrackSort() }
    val list = sort.apply(tracks)
    Column(modifier) {
        TrackHeader(sort)
        ScrollColumn(Modifier.fillMaxSize(), state = state) {
            // Gefiltert wird nur die Anzeige – abgespielt wird weiter die ganze Liste ab dem angeklickten Lied
            val shown = list.filter(match)
            // Ziehen nur in der gespeicherten Reihenfolge: nicht umsortiert, nicht gefiltert
            val movable = onMove != null && shown.map { it.id } == tracks.map { it.id }
            itemsIndexed(shown, key = { _, t -> t.id }) { i, t ->
                val row: @Composable () -> Unit = { TrackRow(t, t.id == cur, t.id == highlight, onRemove?.let { r -> { r(t) } }) { onPlay(list, list.indexOf(t)) } }
                if (!movable) row() else DragRow(i, shown, { onMove?.invoke(t.id, it) }, row)
            }
            footer?.invoke(this)
        }
    }
}

/** Zeile mit Anfasser: mit der Maus hochziehen oder runterziehen, losgelassen liegt das Lied dort. */
@Composable
private fun DragRow(index: Int, list: List<RTrack>, onDrop: (Long) -> Unit, content: @Composable () -> Unit) {
    var dy by remember(list) { mutableStateOf(0f) }
    var height by remember { mutableStateOf(1) }
    Row(
        Modifier.zIndex(if (dy != 0f) 1f else 0f).graphicsLayer { translationY = dy }.onSizeChanged { height = it.height },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.DragIndicator, "Ziehen zum Verschieben", Modifier.padding(start = 6.dp).pointerInput(index, list) {
            detectDragGestures(
                onDragEnd = {
                    val target = (index + kotlin.math.round(dy / height).toInt()).coerceIn(0, list.lastIndex)
                    dy = 0f
                    if (target != index) onDrop(list[target].id)
                },
                onDragCancel = { dy = 0f }
            ) { change, amount -> change.consume(); dy += amount.y }
        }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) { content() }
    }
}

/** Eine Zeile der Tabelle; Rechtsklick öffnet das Aktionsmenü. */
@Composable
fun TrackRow(t: RTrack, active: Boolean, highlight: Boolean = false, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    if (addTo) AddToPlaylistDialog(listOf(t)) { addTo = false }
    val live = PhoneLink.library?.byId?.get(t.id) ?: t
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    PickBox(listOf(t.id), Modifier.fillMaxWidth().onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) menu = true }, onClick) {
        Row(
            Modifier.fillMaxWidth().then(if (highlight) Modifier.background(ORANGE.copy(alpha = 0.18f)) else Modifier).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(t.id, 48)
            Spacer(Modifier.width(12.dp))
            Row(Modifier.weight(3f), verticalAlignment = Alignment.CenterVertically) {
                // läuft gerade: Equalizer wie am Handy (bewegt sich echt zur Musik)
                if (active) { RealEq(ORANGE); Spacer(Modifier.width(8.dp)) }
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) ORANGE else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
            }
            Text(if (t.album.equals(t.artist, true)) "" else t.album, Modifier.weight(2f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.weight(2f).padding(end = 8.dp)) {
                // mehrere Interpreten („A; B“): jeder einzeln anklickbar
                if (t.artist.isNotBlank()) ArtistLinks(t.artist, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)) { a -> Nav.toArtist(a) }
            }
            Row(Modifier.weight(1.4f).padding(end = 8.dp)) {
                val gl = live.genreList()
                gl.take(2).forEachIndexed { i, g ->
                    Text(if (i < gl.take(2).size - 1) "$g · " else g, Modifier.clickable { Nav.toGenre(g) }, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(dateText(t.added), Modifier.width(W_DATE), style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1)
            Row(Modifier.width(W_PLAYS), verticalAlignment = Alignment.CenterVertically) {
                if (t.plays > 0) { Icon(Icons.Filled.Headphones, "Gehört", Modifier.size(14.dp), tint = dim); Text(" ${t.plays}", style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1) }
            }
            Text(fmt(t.durationMs), Modifier.width(W_LEN), style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1)
            Row(Modifier.width(W_ACT), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { PhoneLink.act("fav", listOf(t.id)) }, Modifier.size(36.dp)) {
                    SwapIcon(if (live.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorit", Modifier.size(20.dp), tint = if (live.fav) HEART else dim)
                }
                IconButton(onClick = { PhoneLink.edit("block", listOf(t.id)) }, Modifier.size(36.dp), enabled = Edit.usable) {
                    Icon(Icons.Filled.Block, "Sperren", Modifier.size(20.dp), tint = dim)
                }
                IconButton(onClick = { addTo = true }, Modifier.size(36.dp)) { Icon(Icons.Filled.PlaylistAdd, "Zur Playlist", Modifier.size(22.dp), tint = dim) }
                IconButton(onClick = { menu = true }, Modifier.size(36.dp)) { Icon(Icons.Filled.MoreVert, "Aktionsmenü", Modifier.size(20.dp)) }
            }
        }
        TrackMenu(menu, { menu = false }, t, onRemove) { addTo = true }
    }
}
