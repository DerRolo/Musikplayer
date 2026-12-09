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
@Volatile private var weeklyCache: List<RoloMix.Mix>? = null
@Volatile private var weeklyKey: Pair<Long, Int>? = null

@Composable
fun RoloStrip(vm: MusicViewModel, query: String) {
    val q = query.trim()
    // Wochenmixe bleiben stehen (auch beim Sync); neu nur beim App-Start, neuer Woche oder Runterziehen zum Aktualisieren
    // erst mit geladener Bibliothek merken – sonst bliebe „Für dich“ leer
    val wKey = RoloMix.weekSeed() to (if (vm.tracks.isEmpty()) -1 else StartRefresh.tick)
    val mixes by produceState(if (q.isEmpty() && weeklyKey == wKey) weeklyCache else null, if (q.isEmpty()) wKey else vm.tracks, q) {
        if (q.isEmpty() && weeklyKey == wKey && weeklyCache != null) { value = weeklyCache; return@produceState }
        val r = if (q.isEmpty()) vm.roloWeekly() else vm.roloForQuery(q)
        if (q.isEmpty() && wKey.second >= 0 && r.isNotEmpty()) { weeklyCache = r; weeklyKey = wKey }
        value = r
    }
    val list = mixes.orEmpty()
    if (list.isEmpty()) return
    remember(list) { list.forEach { registerRolo(vm, it) }; 0 }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
            Text(if (q.isEmpty()) "  Für dich · von ${vm.roloCreator}" else "  Von ${vm.roloCreator}", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht, am Smartphone gewischt
            items(list, key = { it.id }) { m -> RoloCard(vm, m) { openRoloMix(vm, m) } }
        }
    }
}

/** Kachel: Mix-Bild (je Mix gleich), Name, Anzahl, ▶ (Equalizer, solange er läuft) und „+“. */
@Composable
private fun RoloCard(vm: MusicViewModel, m: RoloMix.Mix, onOpen: () -> Unit) {
    val ctx = "rolo:${m.id}"
    val tracks = remember(m.id) { vm.roloTracks(m) }
    val now = vm.playingContext == ctx
    Column(Modifier.width(150.dp).clickable { onOpen() }) {
        Box(Modifier.size(150.dp).clip(RoundedCornerShape(14.dp))) {
            MixCover(m.name, m.name, tracks, Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { vm.roloSave(m) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, "Zur Bibliothek hinzufügen", tint = Color.White)
                }
                ListPlayButton(vm, ctx, 34.dp) { vm.roloPlay(m) }
            }
        }
        Text("${m.keys.size} Lieder · ${vm.roloCreator}", style = MaterialTheme.typography.labelSmall, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/** Mix bekannt machen (für die Seite und „Spielt aus …“) und als Seite öffnen – wie eine Playlist. */
fun openRoloMix(vm: MusicViewModel, m: RoloMix.Mix) {
    registerRolo(vm, m)
    vm.openGen = "rolo:${m.id}"
}

fun registerRolo(vm: MusicViewModel, m: RoloMix.Mix) {
    GenLists.put(GenList("rolo:${m.id}", vm.roloCreator, m.name, m.about) { vm.roloTracks(m) })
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
                ScrollColumn(Modifier.fillMaxSize()) {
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
