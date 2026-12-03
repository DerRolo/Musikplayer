package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlaylistAdd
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Rechte Leiste (nicht im großen Player): Infos zum laufenden Lied (Cover, Titel, Interpret, Album, Genre, Herz, Playlist, Hördauer)
 * und darunter die Warteschlange. Läuft nichts: Empfehlungen aus der Bibliothek. Breite ziehbar, ganz einklappbar.
 */
@Composable
fun RightPanel() {
    val w = sideWidth(Prefs.rightW)
    // schmal heißt hier: ganz zu (Symbole gibt es nicht) – unter 170 dp ist die Leiste zu
    val open = w > 100f
    ResizeHandle(left = false, raw = if (open) Prefs.rightW else 0f, setRaw = { Prefs.rightW = it }, defaultOpen = 340f)
    if (!open) return
    val s = PhoneLink.state
    val t = s?.track
    var addTo by remember { mutableStateOf(false) }
    if (addTo && t != null) AddToPlaylistDialog(listOf(t)) { addTo = false }
    val lib = PhoneLink.library
    val rec = remember(lib, t == null) { if (t == null && lib != null) Recs.build(lib, null, emptyList()).firstOrNull() else null }
    Column(Modifier.width(w.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
        ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (t != null) {
                val live = PhoneLink.library?.byId?.get(t.id) ?: t
                item(key = "now") {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            val b = rememberCover(t.id, 600)
                            if (b != null) androidx.compose.foundation.Image(b, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            else Icon(Icons.Filled.MusicNote, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (t.artist.isNotBlank()) Text(t.artist, Modifier.clickable { Nav.toArtist(t.artist) }, style = MaterialTheme.typography.bodyLarge, textDecoration = TextDecoration.Underline, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (t.album.isNotBlank() && !t.album.equals(t.artist, true)) Text(t.album, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { addTo = true }) { Icon(Icons.Filled.PlaylistAdd, "Zur Playlist") }
                            IconButton(onClick = { PhoneLink.act("fav", listOf(t.id)) }) {
                                Icon(if (live.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorit", tint = if (live.fav) HEART else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        GenreLine(live, Modifier.padding(top = 6.dp))
                        if (live.plays > 0) Text("${live.plays}× gehört", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val q = s.queue.drop(1)
                if (q.isNotEmpty()) {
                    item(key = "qh") { Text("Warteschlange", Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium) }
                    itemsIndexed(q, key = { i, x -> "q$i-${x.id}" }) { i, x -> MiniRow(x) { PhoneLink.jump(i + 1) } }
                }
            } else {
                item(key = "rh") { Text("Empfehlungen", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
                if (rec != null) itemsIndexed(rec.second, key = { _, x -> "r${x.id}" }) { i, x -> MiniRow(x) { PhoneLink.playList(rec.second.map { it.id }, i) } }
                else item(key = "none") { Text("Noch nichts da", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun MiniRow(t: RTrack, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(t.id, 44)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(fmt(t.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
