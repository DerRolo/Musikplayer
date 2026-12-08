package de.musikplayer.app

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Playlists-Reiter: „Für dich · von Rolo AI“ (wöchentliche Mixe) bzw. beim Suchen passende Mixe zum Suchwort.
 * Antippen öffnet den Mix, „+“ fügt ihn als normale Playlist zur Bibliothek hinzu.
 */
@Composable
fun RoloStrip(vm: MusicViewModel, query: String) {
    val q = query.trim()
    val mixes by produceState(if (q.isEmpty()) vm.roloWeeklyNow() else null, vm.tracks, q) {
        value = if (q.isEmpty()) vm.roloWeekly() else vm.roloForQuery(q)
    }
    var open by remember { mutableStateOf<RoloMix.Mix?>(null) }
    val list = mixes.orEmpty()
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
            Text(if (q.isEmpty()) "  Für dich · von ${vm.roloCreator}" else "  Von ${vm.roloCreator}", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { m -> RoloCard(vm, m) { open = m } }
        }
    }
    open?.let { m -> RoloMixDialog(vm, m) { open = null } }
}

/** Kachel: Farbverlauf (je Mix gleich), Name, Anzahl, ▶ und „+“. */
@Composable
private fun RoloCard(vm: MusicViewModel, m: RoloMix.Mix, onOpen: () -> Unit) {
    val hue = Math.floorMod(m.name.hashCode(), 360).toFloat()
    val c1 = Color.hsv(hue, 0.55f, 0.55f); val c2 = Color.hsv((hue + 40f) % 360f, 0.65f, 0.30f)
    // Bild: Cover von bis zu vier verschiedenen Alben aus dem Mix (wie bei Streaming-Diensten), darüber eine Farbe für den Namen
    val pics = remember(m, vm.tracks) { vm.roloTracks(m).distinctBy { Names.fold(it.artist) + "|" + Names.fold(it.albumName) }.take(4) }
    Column(Modifier.width(150.dp).clickable { onOpen() }) {
        Box(Modifier.size(150.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(c1, c2)))) {
            if (pics.size >= 4) Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Cover(listOf(pics[r * 2 + c]), m.name, Modifier.weight(1f).fillMaxHeight(), 200) }
            } else if (pics.isNotEmpty()) Cover(listOf(pics[0]), m.name, Modifier.fillMaxSize(), 300)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c2.copy(alpha = 0.92f), c1.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
            Text(m.name, Modifier.align(Alignment.TopStart).padding(10.dp), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { vm.roloSave(m) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, "Zur Bibliothek hinzufügen", tint = Color.White)
                }
                Box(Modifier.size(34.dp).clip(CircleShape).background(ORANGE).clickable { vm.roloPlay(m) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black)
                }
            }
        }
        Text("${m.keys.size} Lieder · ${vm.roloCreator}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/** Ein Mix geöffnet: Kopf mit Name, Ersteller, Beschreibung; Abspielen, Zufall, „+ Zur Bibliothek“; darunter die Lieder. */
@Composable
fun RoloMixDialog(vm: MusicViewModel, m: RoloMix.Mix, onClose: () -> Unit) {
    val tracks = remember(m, vm.tracks) { vm.roloTracks(m) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("Zurück") }
                }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(m.name, style = MaterialTheme.typography.headlineSmall)
                    Text("${vm.roloCreator} · ${m.about} · ${tracks.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.roloPlay(m); onClose() }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                            Icon(Icons.Filled.PlayArrow, null); Text(" Abspielen")
                        }
                        OutlinedButton(onClick = { vm.roloPlay(m, shuffle = true); onClose() }) { Icon(Icons.Filled.Shuffle, null); Text(" Zufall") }
                        OutlinedButton(onClick = { vm.roloSave(m) }) { Icon(Icons.Filled.Add, null); Text(" Bibliothek") }
                    }
                }
                HorizontalDivider()
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(tracks, key = { _, t -> t.path }) { i, t ->
                        Row(Modifier.fillMaxWidth().clickable { vm.roloPlay(m, i); onClose() }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Cover(listOf(t), t.title, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)), sizePx = 96)
                            Column(Modifier.weight(1f)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
