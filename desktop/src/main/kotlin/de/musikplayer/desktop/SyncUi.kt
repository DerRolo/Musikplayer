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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Star
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.HelpOutline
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

/**
 * Ordner auswählen (beliebiges Laufwerk, mehrere auf einmal mit Strg). Windows-Aussehen, oben lässt sich ein Pfad
 * eintippen bzw. einfügen. „Hinzufügen“ ohne Auswahl nimmt den gerade geöffneten Ordner.
 */
fun pickFolders(start: String?): List<String> {
    try { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) } catch (e: Exception) { }
    val ch = JFileChooser(start ?: System.getProperty("user.home")).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isMultiSelectionEnabled = true
        dialogTitle = "Musikordner hinzufügen"
        approveButtonText = "Hinzufügen"
        isAcceptAllFileFilterUsed = false
    }
    if (ch.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return emptyList()
    val sel = ch.selectedFiles.orEmpty().filter { it.isDirectory }.ifEmpty { listOfNotNull(ch.selectedFile?.takeIf { it.isDirectory } ?: ch.currentDirectory) }
    return sel.map { it.absolutePath }
}

/** Ordner hinzufügen (öffnet die Auswahl). */
fun chooseMusicDir() {
    val add = pickFolders(PcLibrary.folders.lastOrNull())
    if (add.isNotEmpty()) PcLibrary.changeFolders(PcLibrary.folders + add)
}

/**
 * Musikordner: Liste (der erste mit ★ ist das Ziel für neue Lieder vom Handy), entfernen, als Ziel setzen,
 * hinzufügen per Auswahl oder Pfad einfügen. Wird im Abgleich und in den Optionen gezeigt.
 */
@Composable
fun MusicFolders() {
    var path by remember { mutableStateOf("") }
    var pathError by remember { mutableStateOf(false) }
    val list = PcLibrary.folders
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Folder, null, tint = ORANGE)
            Text("  Musikordner am PC", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                when { PcLibrary.scanning -> PcLibrary.scanInfo ?: "Lese ein …"; list.isNotEmpty() -> "${PcLibrary.tracks.size} Lieder"; else -> "" },
                style = MaterialTheme.typography.bodySmall, color = ORANGE
            )
            if (list.isNotEmpty()) TextButton(onClick = { PcLibrary.rescan() }, enabled = !PcLibrary.scanning) { Text("Neu einlesen") }
            InfoButton("Musikordner", "Du kannst mehrere Ordner wählen, auch auf anderen Laufwerken. Alle werden eingelesen und abgeglichen. Der Ordner mit ★ ist das Ziel: Dorthin kommen neue Lieder vom Handy (als Interpret\\Album\\Lied).")
        }
        if (list.isEmpty()) Text("Noch keiner gewählt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((i, p) in list.withIndex()) {
            val ok = java.io.File(p).isDirectory
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { if (i > 0) PcLibrary.changeFolders(listOf(p) + list.filterIndexed { k, _ -> k != i }) }) {
                    Icon(if (i == 0) Icons.Filled.Star else Icons.Filled.StarBorder, if (i == 0) "Ziel" else "Als Ziel", tint = if (i == 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(p, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                if (!ok) Text("nicht gefunden  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                IconButton(onClick = { PcLibrary.changeFolders(list.filterIndexed { k, _ -> k != i }) }) { Icon(Icons.Filled.Close, "Entfernen") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { chooseMusicDir() }) { Icon(Icons.Filled.CreateNewFolder, null); Text("  Ordner wählen") }
            OutlinedTextField(
                path, { path = it; pathError = false }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("oder Pfad einfügen, z. B. D:\\Musik") }, isError = pathError,
                trailingIcon = {
                    IconButton(onClick = {
                        val f = java.io.File(path.trim().trim('"'))
                        if (f.isDirectory) { PcLibrary.changeFolders(list + f.absolutePath); path = "" } else pathError = true
                    }, enabled = path.isNotBlank()) { Icon(Icons.Filled.Add, "Hinzufügen") }
                }
            )
        }
        if (pathError) Text("Diesen Ordner gibt es nicht", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                    "vom Handy in den Musikordner. Gelöscht und überschrieben wird nie; deine Namen am Handy bleiben.\n\n" +
                    "Ob ein Lied schon da ist, prüft das Handy in vier Stufen: 1. gleiche Datei (auch umbenannt/neu getaggt), " +
                    "2. früherer Name (das Handy merkt sich Umbenennungen), 3. gleicher Klang (Klang-Fingerabdruck, auch andere Qualität/Format), " +
                    "4. Name und Länge. Nur bei „Vielleicht schon da“ entscheidest du. Hat eine Seite deutlich bessere Angaben, wird das vorgeschlagen.\n\n" +
                    "Auf dem Handy landen sie unter Music/<Interpret>/<Album>; Lieder ohne Interpret erscheinen unter „Neue Lieder“.\n\n" +
                    "Starten kannst du hier oder auf dem Handy unter Optionen → Meine Geräte."
            )
        }

        // ---------- Musikordner ----------
        Card(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(16.dp)) { MusicFolders() }
        }

        // ---------- Prüfen ----------
        val busy = PcSync.checking || PcLibrary.scanning
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Mit Handy abgleichen", { PcSync.check() }, enabled = !busy && PhoneLink.connected && PcLibrary.dir != null)
            if (PcSync.checking) CircularProgressIndicator(Modifier.width(24.dp))
            if (!PhoneLink.connected) Text("Handy nicht verbunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcSync.error?.let { Text(it, color = ORANGE) }

        SoundIdStatus()

        // ---------- Vorschau ----------
        PcSync.plan?.let { plan ->
            var toPhone by remember(plan) { mutableStateOf(plan.toPhone.isNotEmpty()) }
            var toPc by remember(plan) { mutableStateOf(plan.toPc.isNotEmpty()) }
            // „Vielleicht“: nicht angehakt; bessere Angaben: angehakt (Vorschlag)
            val maybe = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>() }
            val better = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(plan.better.indices) } }
            val nothing = plan.toPhone.isEmpty() && plan.toPc.isEmpty() && plan.maybe.isEmpty() && plan.better.isEmpty()
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    plan.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = androidx.compose.ui.graphics.Color(0xFF66BB6A))
                        Text("  Schon auf beiden: ${plan.same.values.sum()}", style = MaterialTheme.typography.titleMedium)
                        if (plan.same.isNotEmpty()) Text(
                            "   " + plan.same.entries.joinToString(" · ") { "${it.key} ${it.value}" },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (nothing) Text("Alles gleich – nichts zu kopieren.", style = MaterialTheme.typography.titleMedium)
                    else {
                        Direction(Icons.Filled.Computer, Icons.Filled.Smartphone, "Aufs Handy", plan.toPhone.size, toPhone, { toPhone = it },
                            plan.toPhone.map { it.title to it.artist })
                        HorizontalDivider()
                        Direction(Icons.Filled.Smartphone, Icons.Filled.Computer, "Auf den PC", plan.toPc.size, toPc, { toPc = it },
                            plan.toPc.map { it.title to it.artist })
                        if (plan.maybe.isNotEmpty()) {
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.HelpOutline, null, tint = ORANGE)
                                Text("  Vielleicht schon da (${plan.maybe.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                InfoButton("Vielleicht schon da", "Ähnlich, aber nicht sicher gleich. Angehakt = trotzdem kopieren. ★ = bessere Angaben.")
                            }
                            for ((i, m) in plan.maybe.withIndex()) PairRow(
                                i in maybe, { if (it) maybe += i else maybe -= i }, m.toPhone, m.src, m.other,
                                m.srcBetter, !m.srcBetter, m.why
                            )
                        }
                        if (plan.better.isNotEmpty()) {
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AutoAwesome, null, tint = ORANGE)
                                Text("  Bessere Angaben (${plan.better.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                InfoButton("Bessere Angaben", "Dasselbe Lied, aber eine Seite hat sauberere Angaben (Interpret, Titel ohne Zusätze, Album). Angehakt = übernehmen: aufs Handy (Interpret, Album, Dateiname) bzw. die Datei hier am PC umbenennen.")
                            }
                            for ((i, b) in plan.better.withIndex()) PairRow(
                                i in better, { if (it) better += i else better -= i }, b.onPhone,
                                if (b.onPhone) b.pc else b.phone, if (b.onPhone) b.phone else b.pc, true, false,
                                if (b.onPhone) "PC-Angaben aufs Handy" else "Datei am PC wie am Handy benennen"
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Ausführen", {
                                PcSync.run(plan, toPhone, toPc, maybe.toSet(), better.toSet())
                            }, enabled = toPhone || toPc || maybe.isNotEmpty() || better.isNotEmpty())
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

/**
 * Stand der Klang-IDs, immer sichtbar: „4500 von 4500 ✓“, während der Berechnung mit Balken,
 * fehlgeschlagene Lieder („12 ohne Klang-ID“) mit „Nochmal versuchen“.
 */
@Composable
private fun SoundIdStatus() {
    LaunchedEffect(PcLibrary.tracks, PcSoundPrints.running) { withContext(Dispatchers.Default) { PcSoundPrints.count() } }
    val total = PcSoundPrints.total
    val done = PcSoundPrints.done
    val failed = PcSoundPrints.failed
    val ready = total >= 0 && done >= total
    val green = androidx.compose.ui.graphics.Color(0xFF66BB6A)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.GraphicEq, null, tint = if (ready) green else ORANGE)
            Text("  Klang-IDs", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                when { total < 0 -> "…"; ready -> "${total - failed} von $total ✓"; else -> "$done von $total" },
                color = if (ready) green else ORANGE
            )
            InfoButton(
                "Klang-IDs",
                "Jedes Lied im Musikordner bekommt einmal eine Klang-ID (Ton-Schlüssel und Klang-Fingerabdruck). Damit erkennt der Abgleich " +
                    "dasselbe Lied auf Handy und PC, egal wie es heißt. Berechnet wird im Hintergrund, danach nur noch für neue Lieder.\n\n" +
                    "Ohne Klang-ID bleiben Dateien, die nicht gelesen werden können – sie werden nach Name und Länge verglichen."
            )
        }
        if (total > 0 && !ready) LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        if (failed > 0 && !PcSoundPrints.running) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$failed ohne Klang-ID", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { PcSoundPrints.retryFailed() }) { Text("Nochmal versuchen") }
        }
    }
}

/** Zwei Lieder untereinander (oben das, was kopiert bzw. übernommen würde), Richtung als Symbol, ★ = bessere Angaben. */
@Composable
private fun PairRow(checked: Boolean, onChecked: (Boolean) -> Unit, toPhone: Boolean, top: Brief, bottom: Brief, topStar: Boolean, bottomStar: Boolean, why: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 24.dp)) {
        Checkbox(checked, onChecked)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (toPhone) Icons.Filled.Computer else Icons.Filled.Smartphone, null, Modifier.width(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" " + (if (topStar) "★ " else "") + top.line, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (toPhone) Icons.Filled.Smartphone else Icons.Filled.Computer, null, Modifier.width(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" " + (if (bottomStar) "★ " else "") + bottom.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(why, style = MaterialTheme.typography.labelSmall, color = ORANGE)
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
