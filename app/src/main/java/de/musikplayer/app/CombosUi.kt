package de.musikplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Aufräumen › „Kombi-Ordner aufräumen“: Ordner wie „A; B“ oder „A feat. B“ im Musikordner. Ihre Lieder wandern (samt Album-Unterordnern)
 * in den Ordner des ersten Interpreten – die Datei liegt nur einmal, in der App steht das Lied trotzdem bei jedem Interpreten.
 * Playlists, Höranzahl, Messwerte, Schnitte ziehen mit; Rückgängig möglich.
 */
@Composable
fun ComboFoldersPage(vm: MusicViewModel, onBack: () -> Unit) {
    val combos by produceState<List<Library.Combo>?>(null, vm.tracks) { value = vm.combosCached() }
    var off by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    val list = combos.orEmpty()
    val chosen = list.filter { it.dir.path !in off }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Kombi-Ordner aufräumen", onBack, info = "Ein Ordner wie „A; B“ ist kein eigener Interpret. Seine Lieder kommen in den Ordner des ersten Interpreten (A), " +
            "Album-Unterordner bleiben erhalten. In der App steht jedes Lied weiterhin bei allen seinen Interpreten – ohne Kopie. " +
            "Playlists, Höranzahl und Einstellungen ziehen mit, der PC übernimmt die Verschiebung über den Sync. Rückgängig ist möglich.")
        if (combos == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = ORANGE)
        else if (list.isEmpty()) Text("Keine Kombi-Ordner – alles sauber.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${list.size} Ordner · ${list.sumOf { it.tracks.size }} Lieder", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Button(onClick = { confirm = true }, enabled = chosen.isNotEmpty() && !vm.loading,
                    colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("${chosen.size} auflösen") }
            }
            ScrollColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.dir.path }) { c ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(c.dir.path !in off, { on -> off = if (on) off - c.dir.path else off + c.dir.path })
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(c.dir.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("→ ${c.target.name}" + (if (c.target.isDirectory) " (vorhanden)" else " (neu)") + " · ${c.tracks.size} Lieder",
                                style = MaterialTheme.typography.bodySmall, color = ORANGE)
                        }
                    }
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("${chosen.size} Kombi-Ordner auflösen?") },
        text = { Text("${chosen.sumOf { it.tracks.size }} Lieder werden in den Ordner des ersten Interpreten verschoben. Playlists und Einstellungen ziehen mit. Rückgängig ist danach möglich.") },
        confirmButton = { TextButton(onClick = { confirm = false; vm.mergeComboFolders(chosen) }) { Text("Auflösen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
    )
}
