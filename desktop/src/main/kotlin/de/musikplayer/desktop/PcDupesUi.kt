package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun sizeText(b: Long) = if (b >= 1_048_576) String.format(java.util.Locale.GERMANY, "%.1f MB", b / 1_048_576.0) else "${b / 1024} KB"
private fun clockText(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/** Optionen › „Duplikate“: gleiche Lieder am PC finden (Klang-ID, Name, Größe, Länge), nach Sicherheit sortiert, mit Empfehlung. */
@Composable
fun PcDupesPage(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { if (PcDupes.groups == null) PcDupes.scan() }
    var lvl by remember { mutableStateOf(-1) }
    val marked = remember { mutableStateListOf<String>() }
    var confirm by remember { mutableStateOf(false) }
    val all = PcDupes.groups
    val groups = all?.filter { lvl == -1 || (lvl == 2 && it.level == 2) || (lvl == 0 && it.level < 2) }
    val byRel = remember(PcLibrary.tracks) { PcLibrary.tracks.associateBy { it.rel } }
    val toDelete = marked.mapNotNull { byRel[it] }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { marked.clear(); PcDupes.scan() }, enabled = !PcDupes.busy) { Text(if (all == null) "Suchen" else "Neu suchen") }
            if (PcDupes.busy) CircularProgressIndicator(Modifier.size(20.dp))
            if (all != null && all.isNotEmpty()) {
                FilterChip(lvl == -1, { lvl = -1 }, label = { Text("Alle (${all.size})") })
                FilterChip(lvl == 2, { lvl = 2 }, label = { Text("Eindeutig gleich (${all.count { it.level == 2 }})") })
                FilterChip(lvl == 0, { lvl = 0 }, label = { Text("Ähnlich (${all.count { it.level < 2 }})") })
            }
            Box(Modifier.weight(1f))
            if (groups != null && groups.isNotEmpty()) {
                TextButton(onClick = { marked.clear(); groups.forEach { g -> marked.addAll(g.tracks.drop(1).map { it.rel }) } }) { Text("Empfehlung markieren (${groups.size})") }
                TextButton(onClick = { marked.clear() }, enabled = marked.isNotEmpty()) { Text("Keine") }
            }
            TextButton(onClick = { confirm = true }, enabled = toDelete.isNotEmpty()) { Text("${toDelete.size} löschen …", color = if (toDelete.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            InfoButton("Duplikate", "Gleiche Lieder werden an der Klang-ID erkannt (gleicher Ton, egal wie die Datei heißt oder welches Format sie hat) und zusätzlich an Name, Größe, Länge sowie Titel und Interpret. Stufen: eindeutig gleich, sehr wahrscheinlich, ähnlich. Das erste Lied jeder Gruppe wird empfohlen (bessere Qualität bzw. sauberere Angaben). Gelöschtes kommt in den Papierkorb von Windows.")
        }
        if (groups != null && groups.isEmpty()) Text(if (PcDupes.busy) "Wird gesucht …" else "Keine Duplikate gefunden.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            groups?.forEachIndexed { gi, g ->
                item(key = "h$gi${g.tracks[0].rel}") {
                    Text(
                        "${g.tracks.size} Versionen · ${g.label}", Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall, color = if (g.level == 2) ORANGE else MaterialTheme.colorScheme.primary
                    )
                }
                itemsIndexed(g.tracks, key = { _, t -> "d$gi${t.rel}" }) { i, t ->
                    val playing = Preview.playing == "pc:${t.id}"
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t.rel in marked, { if (it) marked.add(t.rel) else marked.remove(t.rel) })
                        Column(Modifier.weight(1f)) {
                            Text(t.title.ifBlank { t.fileName } + if (t.artist.isNotBlank()) " – ${t.artist}" else "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
                            Text("${t.rel} · ${sizeText(t.size)} · ${clockText(t.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            g.notes[t.rel]?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (i == 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        IconButton(onClick = { Preview.toggle(t.id, true, t.durationMs) }, Modifier.size(32.dp)) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Anhören", tint = ORANGE) }
                    }
                }
                item(key = "s$gi${g.tracks[0].rel}") { HorizontalDivider() }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("${toDelete.size} Dateien löschen?") },
        text = { Text("Die Dateien kommen in den Papierkorb von Windows und lassen sich dort wiederherstellen. Per Sync verschwinden sie auch auf dem Handy.") },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                Preview.release()
                val pairs = toDelete.mapNotNull { t -> PcLibrary.fileOf(t)?.let { t to it } }
                val failed = Recycle.send(pairs.map { it.second })
                val done = pairs.filter { it.second !in failed }.map { it.first.rel }.toSet()
                marked.clear()
                PcDupes.drop(done)
                PcLibrary.rescan { }
            }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
    )
}
