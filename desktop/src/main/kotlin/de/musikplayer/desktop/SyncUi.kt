package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import javax.swing.JFileChooser

/** Musikordner wählen (beliebiges Laufwerk). */
fun chooseMusicDir() {
    val ch = JFileChooser(Prefs.musicDir ?: System.getProperty("user.home")).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = "Musikordner wählen"
        isAcceptAllFileFilterUsed = false
    }
    if (ch.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        Prefs.musicDir = ch.selectedFile.absolutePath
        Prefs.save()
        PcLibrary.rescan()
    }
}

/** Abgleich: Musikordner am PC ↔ Handy, in beide Richtungen. Gelöscht wird nie. */
@Composable
fun SyncPage() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Abgleich mit dem Handy", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            InfoButton(
                "Abgleich",
                "Lieder, die du in den Musikordner am PC legst (gern als Interpret\\Album\\Lied), kommen aufs Handy – und neue Lieder " +
                    "vom Handy in den Musikordner. Was es auf der anderen Seite schon gibt, wird übersprungen. Gelöscht wird nie.\n\n" +
                    "Auf dem Handy landen sie unter Music/<Interpret>/<Album>; Lieder ohne Interpret erscheinen unter „Neue Lieder“.\n\n" +
                    "Starten kannst du hier oder auf dem Handy unter Optionen → Meine Geräte."
            )
        }

        // ---------- Musikordner ----------
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Folder, null, tint = ORANGE)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Musikordner am PC", style = MaterialTheme.typography.titleMedium)
                    Text(
                        Prefs.musicDir ?: "Noch keiner gewählt", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            PcLibrary.scanning -> PcLibrary.scanInfo ?: "Lese ein …"
                            Prefs.musicDir != null -> "${PcLibrary.tracks.size} Lieder"
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodySmall, color = ORANGE
                    )
                }
                if (Prefs.musicDir != null) TextButton(onClick = { PcLibrary.rescan() }, enabled = !PcLibrary.scanning) { Text("Neu einlesen") }
                OutlinedButton(onClick = { chooseMusicDir() }) { Text(if (Prefs.musicDir == null) "Ordner wählen" else "Ändern") }
            }
        }

        // ---------- Prüfen ----------
        val busy = PcSync.checking || PcLibrary.scanning
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Mit Handy abgleichen", { PcSync.check() }, enabled = !busy && PhoneLink.connected && Prefs.musicDir != null)
            if (PcSync.checking) CircularProgressIndicator(Modifier.width(24.dp))
            if (!PhoneLink.connected) Text("Handy nicht verbunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcSync.error?.let { Text(it, color = ORANGE) }

        // ---------- Vorschau ----------
        PcSync.plan?.let { plan ->
            var toPhone by remember(plan) { mutableStateOf(plan.toPhone.isNotEmpty()) }
            var toPc by remember(plan) { mutableStateOf(plan.toPc.isNotEmpty()) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (plan.toPhone.isEmpty() && plan.toPc.isEmpty()) {
                        Text("Alles gleich – nichts zu kopieren.", style = MaterialTheme.typography.titleMedium)
                    } else {
                        Direction(Icons.Filled.Computer, Icons.Filled.Smartphone, "Aufs Handy", plan.toPhone.size, toPhone, { toPhone = it },
                            plan.toPhone.map { it.title to it.artist })
                        HorizontalDivider()
                        Direction(Icons.Filled.Smartphone, Icons.Filled.Computer, "Auf den PC", plan.toPc.size, toPc, { toPc = it },
                            plan.toPc.map { it.title to it.artist })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Kopieren", {
                                PcSync.run(if (toPhone) plan.toPhone else emptyList(), if (toPc) plan.toPc else emptyList())
                            }, enabled = toPhone || toPc)
                            TextButton(onClick = { PcSync.clearPlan() }) { Text("Abbrechen") }
                        }
                    }
                }
            }
        }

        // ---------- Fortschritt ----------
        PcSync.toPhoneProgress?.let { ProgressRow("Aufs Handy", it) }
        PcSync.toPcProgress?.let { ProgressRow("Auf den PC", it) }
    }
}

@Composable
private fun Direction(
    from: androidx.compose.ui.graphics.vector.ImageVector, to: androidx.compose.ui.graphics.vector.ImageVector,
    label: String, count: Int, checked: Boolean, onChecked: (Boolean) -> Unit, items: List<Pair<String, String>>
) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChecked, enabled = count > 0)
        Icon(from, null); Icon(Icons.Filled.SwapHoriz, null, tint = ORANGE); Icon(to, null)
        Text("  $label: $count " + if (count == 1) "Lied" else "Lieder", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (count > 0) TextButton(onClick = { open = !open }) { Text(if (open) "Weniger" else "Anzeigen") }
    }
    if (open) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(start = 48.dp)) {
        items(items) { (t, a) ->
            Text(if (a.isBlank()) t else "$t · $a", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProgressRow(label: String, p: SyncProgress) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            if (p.finished) "$label: fertig – ${p.done} kopiert" + (if (p.failed > 0) ", ${p.failed} fehlgeschlagen" else "")
            else "$label: ${p.done} von ${p.total} · ${p.current}",
            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(4.dp))
        LinearProgressIndicator(progress = { if (p.total == 0) 1f else (p.done + p.failed).toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
    }
}

/** Kleines ⓘ wie in der Handy-App: Erklärung auf Klick. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.IconButton(onClick = { open = true }) {
        Icon(Icons.Outlined.Info, "Info: $title", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { open = false }) { Text("OK") } }
    )
}
