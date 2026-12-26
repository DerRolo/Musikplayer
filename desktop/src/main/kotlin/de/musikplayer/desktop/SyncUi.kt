package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Search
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.AccountTree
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
            val st = Prefs.syncMode == 1 && Prefs.syncthingDir.isNotBlank()
            InfoButton("Musikordner", if (st)
                "Mit Syncthing wird genau ein Ordner mit dem Smartphone geteilt (oben, „mit Smartphone geteilt“). Dorthin kommen neue Lieder vom Smartphone, und nur was dort liegt, kommt aufs Smartphone.\n\n" +
                    "Weitere Ordner sind „nur am PC“: Ihre Lieder spielt und bearbeitet der PC, sie gehen aber nicht aufs Smartphone und werden nicht vermischt. Sollen sie aufs Smartphone, verschiebe sie in den geteilten Ordner (oder in den Eingang)."
            else "Du kannst mehrere Ordner wählen, auch auf anderen Laufwerken. Alle werden eingelesen und abgeglichen. Der Ordner mit ★ ist das Ziel: Dorthin kommen neue Lieder vom Smartphone (als Interpret\\Album\\Lied).")
        }
        val shared = if (Prefs.syncMode == 1) Prefs.syncthingDir.takeIf { it.isNotBlank() } else null
        fun same(a: String, b: String) = a.trimEnd('\\', '/').equals(b.trimEnd('\\', '/'), true)
        shared?.let { sp ->
            val ok = java.io.File(sp).isDirectory
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 12.dp)) {
                Icon(Icons.Filled.Sync, null, Modifier.size(20.dp), tint = ORANGE)
                Text("  $sp", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                Text(if (ok) "mit Smartphone geteilt  " else "fehlt – Abgleich angehalten  ", style = MaterialTheme.typography.labelSmall, color = if (ok) ORANGE else MaterialTheme.colorScheme.error)
            }
        }
        if (list.isEmpty() && shared == null) Text("Noch keiner gewählt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((i, p) in list.withIndex()) {
            if (shared != null && same(p, shared)) continue
            val ok = java.io.File(p).isDirectory
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                // Mit Syncthing ist das Ziel immer der geteilte Ordner – dann kein ★
                if (shared == null) IconButton(onClick = { if (i > 0) PcLibrary.changeFolders(listOf(p) + list.filterIndexed { k, _ -> k != i }) }) {
                    Icon(if (i == 0) Icons.Filled.Star else Icons.Filled.StarBorder, if (i == 0) "Ziel" else "Als Ziel", tint = if (i == 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                } else Icon(Icons.Filled.Folder, null, Modifier.padding(start = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (shared != null) "  $p" else p, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                if (!ok) Text("nicht gefunden  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                else if (shared != null) Text("nur am PC  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    ScrollPage(spacing = 12.dp) {
        var mode by remember { mutableStateOf(Prefs.syncMode) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Synchronisation", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            InfoButton(
                "Abgleich",
                "Lieder, die du in den Musikordner am PC legst (gern als Interpret\\Album\\Lied), kommen aufs Smartphone – und neue Lieder " +
                    "vom Smartphone in den Musikordner. Gelöscht und überschrieben wird nie; deine Namen am Smartphone bleiben.\n\n" +
                    "Ob ein Lied schon da ist, prüft das Smartphone in vier Stufen: 1. gleiche Datei (auch umbenannt/neu getaggt), " +
                    "2. früherer Name (das Smartphone merkt sich Umbenennungen), 3. gleicher Klang (Klang-Fingerabdruck, auch andere Qualität/Format), " +
                    "4. Name und Länge. Nur bei „Vielleicht schon da“ entscheidest du. Hat eine Seite deutlich bessere Angaben, wird das vorgeschlagen.\n\n" +
                    "Auf dem Smartphone landen sie unter Music/<Interpret>/<Album>; Lieder ohne Interpret erscheinen unter „Neue Lieder“.\n\n" +
                    "Starten kannst du hier oder auf dem Smartphone unter Optionen → Meine Geräte."
            )
        }

        // Eingang: offene Entscheidungen (doppelte neue Lieder)
        if (Inbox.pending.isNotEmpty()) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ORANGE.copy(alpha = 0.15f)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Eingang · ${Inbox.pending.size} Lieder warten auf deine Entscheidung", Modifier.weight(1f), color = ORANGE)
            TextButton(onClick = { Nav.page = Page.Inbox }) { Text("Prüfen", color = ORANGE) }
        }
        // ---------- Art: Abgleich (selbst starten) oder Syncthing (Ordner bleibt von selbst gleich) ----------
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilterChip(mode == 0, { mode = 0; Prefs.syncMode = 0; Prefs.save(); PcLibrary.rescan() },
                label = { Text("Abgleich – du startest, du wählst aus") }, leadingIcon = { Icon(Icons.Filled.SwapHoriz, null) })
            FilterChip(mode == 1, { mode = 1; Prefs.syncMode = 1; if (Prefs.syncthingDir.isBlank()) Prefs.syncthingDir = Prefs.musicDir.orEmpty(); Prefs.save(); PcLibrary.rescan() },
                label = { Text("Syncthing – Ordner bleibt von selbst gleich") }, leadingIcon = { Icon(Icons.Filled.Sync, null) })
            InfoButton("Abgleich oder Syncthing", SYNC_MODE_INFO)
        }
        PhoneLink.state?.sm?.let { sm -> if (sm != mode) Text(if (sm == 1) "Am Smartphone ist Syncthing eingestellt" else "Am Smartphone ist Abgleich eingestellt", color = ORANGE) }

        if (mode == 1) {
            Card(Modifier.fillMaxWidth()) { Box(Modifier.padding(16.dp)) { SyncthingPanel() } }
            SoundIdStatus()
            return@ScrollPage
        }

        // ---------- Musikordner ----------
        Card(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(16.dp)) { MusicFolders() }
        }

        // ---------- Prüfen ----------
        val busy = PcSync.checking || PcLibrary.scanning
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Mit Smartphone abgleichen", { PcSync.check() }, enabled = !busy && PhoneLink.connected && PcLibrary.dir != null)
            if (PcSync.checking) CircularProgressIndicator(Modifier.width(24.dp))
            if (!PhoneLink.connected) Text("Smartphone nicht verbunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcSync.error?.let { Text(it, color = ORANGE) }
        PcSync.orderInfo?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        SoundIdStatus()

        // ---------- Vorschau ----------
        PcSync.plan?.let { plan -> SyncPlanView(plan) }

        // ---------- Fortschritt ----------
        PcSync.toPhoneProgress?.let { ProgressRow("Aufs Smartphone", it) }
        PcSync.toPcProgress?.let { ProgressRow("Auf den PC", it) }
        if (PcSync.toPhoneProgress?.finished == false || PcSync.toPcProgress?.finished == false)
            TextButton(onClick = { PcSync.stop() }) { Text("Abbrechen") }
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
    if (open) ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(start = 48.dp)) {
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
internal fun SoundIdStatus() {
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
                    "dasselbe Lied auf Smartphone und PC, egal wie es heißt. Berechnet wird im Hintergrund, danach nur noch für neue Lieder.\n\n" +
                    "Ohne Klang-ID bleiben Dateien, die nicht gelesen werden können – sie werden nach Name und Länge verglichen."
            )
        }
        if (total > 0 && !ready) LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        var openFailed by remember { mutableStateOf(false) }
        if (failed > 0 && !PcSoundPrints.running) {
            Row(Modifier.fillMaxWidth().clickable { openFailed = !openFailed }, verticalAlignment = Alignment.CenterVertically) {
                Text((if (openFailed) "▾ " else "▸ ") + "$failed ohne Klang-ID – welche?", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { PcSoundPrints.retryFailed() }) { Text("Nochmal versuchen") }
            }
            if (openFailed) {
                val list = remember(failed, PcLibrary.tracks) { PcSoundPrints.failedTracks() }
                ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                    items(list, key = { it.rel }) { t ->
                        Text("${t.title.ifBlank { t.fileName }} · ${t.artist.ifBlank { "?" }}  —  ${t.rel}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * Vorschau des Abgleichs – in Reitern statt einer Riesenliste: Aufs Handy · Auf den PC · Vielleicht · Bessere Angaben.
 * Je Reiter: Filter, „Alle“/„Keine“, Häkchen je Lied, ▶ reinhören, Länge, Auge = nicht mehr vorschlagen.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SyncPlanView(plan: SyncPlan) {
    val selPhone = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(plan.toPhone.indices) } }
    val selPc = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(plan.toPc.indices) } }
    val selMaybe = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val selBetter = remember(plan) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(plan.better.indices) } }
    val hidden = remember(plan) { androidx.compose.runtime.mutableStateListOf<String>() }
    // „Ordnung“: je Lied 1 = so wie am Handy (PC ändert sich), 2 = so wie am PC (Handy ändert sich); nichts gewählt = bleibt
    val orderSel = remember(plan) { androidx.compose.runtime.mutableStateMapOf<OrderItem, Int>() }
    val orderCount = plan.order.sumOf { it.items.size }
    val tabs = listOf(
        Triple("Aufs Smartphone", Icons.Filled.Smartphone, plan.toPhone.size), Triple("Auf den PC", Icons.Filled.Computer, plan.toPc.size),
        Triple("Vielleicht", Icons.Filled.HelpOutline, plan.maybe.size), Triple("Bessere Angaben", Icons.Filled.AutoAwesome, plan.better.size),
        Triple("Ordnung", Icons.Filled.AccountTree, orderCount)
    )
    var tab by remember(plan) { mutableStateOf(tabs.indexOfFirst { it.third > 0 }.coerceAtLeast(0)) }
    var filter by remember(plan) { mutableStateOf("") }
    val nothing = tabs.all { it.third == 0 }

    // Eine Zeile: Position, oben (wird kopiert/übernommen), darunter das Gegenstück, Grund, Ausblende-Schlüssel, liegt „oben“ am PC?
    data class Line(val i: Int, val top: Brief, val bottom: Brief?, val why: String, val key: String, val topOnPc: Boolean)
    val rows: List<Line> = when (tab) {
        0 -> plan.toPhone.mapIndexed { i, b -> Line(i, b, null, "", b.ignoreKey, true) }
        1 -> plan.toPc.mapIndexed { i, b -> Line(i, b, null, "", b.ignoreKey, false) }
        2 -> plan.maybe.mapIndexed { i, m -> Line(i, m.src, m.other, m.why + if (m.srcBetter) " · ★ bessere Angaben" else "", m.ignoreKey, m.toPhone) }
        4 -> emptyList()
        else -> plan.better.mapIndexed { i, b ->
            Line(i, if (b.onPhone) b.pc else b.phone, if (b.onPhone) b.phone else b.pc, if (b.onPhone) "PC-Angaben aufs Smartphone" else "Dateiname vom Smartphone übernehmen", b.ignoreKey, b.onPhone)
        }
    }
    val sel = when (tab) { 0 -> selPhone; 1 -> selPc; 2 -> selMaybe; 3 -> selBetter; else -> androidx.compose.runtime.mutableStateListOf() }
    val q = filter.trim().lowercase()
    val shown = rows.filter { it.key !in hidden && (q.isEmpty() || q in (it.top.line + " " + (it.bottom?.line ?: "") + " " + it.top.fileName).lowercase()) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            plan.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = androidx.compose.ui.graphics.Color(0xFF66BB6A))
                Text("  Schon auf beiden: ${plan.same.values.sum()}", style = MaterialTheme.typography.titleMedium)
                if (plan.same.isNotEmpty()) Text(
                    "   " + plan.same.entries.joinToString(" · ") { "${it.key} ${it.value}" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                ) else Spacer(Modifier.weight(1f))
                if (plan.ignored > 0) TextButton(onClick = { PcSync.unignore() }) { Text("${plan.ignored} ausgeblendet · wieder zeigen") }
            }
            if (nothing) { Text("Alles gleich – nichts zu kopieren.", style = MaterialTheme.typography.titleMedium); return@Column }
            // Reiter
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tabs.forEachIndexed { i, (label, icon, n) ->
                    val chosen = when (i) { 0 -> selPhone.size; 1 -> selPc.size; 2 -> selMaybe.size; 3 -> selBetter.size; else -> orderSel.size }
                    FilterChip(
                        selected = tab == i, onClick = { tab = i; filter = "" }, enabled = n > 0,
                        leadingIcon = { Icon(icon, null, Modifier.width(18.dp)) },
                        label = { Text(if (n == 0) "$label 0" else "$label $chosen/$n") }
                    )
                }
                InfoButton("Abgleich", SYNC_TABS_INFO)
            }
            if (tab == 4) OrderView(plan.order, orderSel)
            else {
            // Filter, Alle/Keine
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Filtern nach Titel, Interpret, Datei") })
                TextButton(onClick = { shown.forEach { if (it.i !in sel) sel += it.i } }) { Text("Alle") }
                TextButton(onClick = { sel.removeAll(shown.map { it.i }.toSet()) }) { Text("Keine") }
                Text("${shown.count { it.i in sel }} von ${shown.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(shown.size) { k ->
                    val l = shown[k]
                    val on = l.i in sel
                    val pk = (if (l.topOnPc) "pc:" else "ph:") + l.top.id
                    Row(Modifier.fillMaxWidth().clickable { if (on) sel -= l.i else sel += l.i }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(on, { if (it) sel += l.i else sel -= l.i })
                        IconButton(onClick = { Preview.toggle(l.top.id, l.topOnPc, l.top.durationMs) }) {
                            Icon(if (Preview.playing == pk) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (Preview.playing == pk) "Anhalten" else "Reinhören", tint = ORANGE)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(l.top.line, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            l.bottom?.let { b ->
                                val bk = (if (l.topOnPc) "ph:" else "pc:") + b.id
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (l.topOnPc) Icons.Filled.Smartphone else Icons.Filled.Computer, null, Modifier.width(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(" " + b.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    // auch das Gegenstück reinhören (zum Vergleichen)
                                    IconButton(onClick = { Preview.toggle(b.id, !l.topOnPc, b.durationMs) }, Modifier.width(28.dp).heightIn(max = 24.dp)) {
                                        Icon(if (Preview.playing == bk) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Gegenstück reinhören", Modifier.width(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            if (l.why.isNotEmpty()) Text(l.why, style = MaterialTheme.typography.labelSmall, color = ORANGE)
                        }
                        Text(fmt(l.top.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
                        IconButton(onClick = { hidden += l.key; sel -= l.i }) { Icon(Icons.Filled.VisibilityOff, "Nicht mehr vorschlagen", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            }
            // Zusammenfassung + Ausführen
            val total = selPhone.size + selPc.size + selMaybe.size + selBetter.size + orderSel.size
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("Ausführen", {
                    PcSync.run(plan, selPhone.toSet(), selPc.toSet(), selMaybe.toSet(), selBetter.toSet(), hidden.toSet(), orderSel.toMap())
                }, enabled = total > 0 || hidden.isNotEmpty())
                TextButton(onClick = { Preview.stop(); PcSync.clearPlan() }) { Text("Abbrechen") }
                Text(
                    listOfNotNull(
                        "${selPhone.size + selMaybe.count { plan.maybe[it].toPhone }} aufs Smartphone",
                        "${selPc.size + selMaybe.count { !plan.maybe[it].toPhone }} auf den PC",
                        if (selBetter.isNotEmpty()) "${selBetter.size} Angaben" else null,
                        if (orderSel.isNotEmpty()) "${orderSel.size} neu geordnet" else null,
                        if (hidden.isNotEmpty()) "${hidden.size} ausblenden" else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private const val SYNC_MODE_INFO =
    "Abgleich: Du startest ihn selbst und wählst, was kopiert, übernommen oder neu geordnet wird.\n\n" +
        "Syncthing (kostenlos, kein Konto, keine Cloud, kein Speicherlimit; am Smartphone in der App eingebaut, am PC mitgeliefert oder installiert) " +
        "hält einen Ordner auf PC und Smartphone von selbst gleich – direkt von Gerät zu Gerät, sobald beide an sind. Neue, umbenannte, " +
        "verschobene Lieder und die Playlists (Ordner „Playlists“) kommen drüben an. Einrichten: Ordner wählen, „Mit Smartphone verbinden“.\n\n" +
        "Gelöschtes wird auch drüben gelöscht, liegt aber immer 30 Tage im Papierkorb.\n\n" +
        "Haken „eingerichtet“ heißt: Smartphone und PC kennen sich. Die Verbindung selbst besteht nur, solange synchronisiert wird (bei ausgeschalteter Automatik ruht sie).\n\n" +
        "Klang-IDs gelten in beiden Arten."

/**
 * Syncthing einrichten und prüfen: Ordner, läuft Syncthing, ist der Ordner geteilt, Papierkorb an?
 * Darunter der Syncthing-Papierkorb mit „Zurückholen“.
 */
@Composable
private fun SyncthingPanel() {
    var dir by remember { mutableStateOf(Prefs.syncthingDir) }
    var tick by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<Syncthing.Status?>(null) }
    var trash by remember { mutableStateOf<List<Syncthing.Trashed>>(emptyList()) }
    LaunchedEffect(dir, tick) {
        // ohne installiertes Syncthing das mitgelieferte starten
        status = withContext(Dispatchers.IO) { Syncthing.ensureRunning(); Syncthing.status(dir) }
        trash = withContext(Dispatchers.IO) { Syncthing.trash(dir) }
    }
    val st = status
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Folder, null, tint = ORANGE)
            Text(dir.ifBlank { "Kein Ordner gewählt" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            OutlinedButton(onClick = {
                pickFolders(dir.ifBlank { null }).firstOrNull()?.let { dir = it; Prefs.syncthingDir = it; Prefs.save(); PcLibrary.rescan() }
            }) { Text("Ordner wählen") }
        }
        // Ein Knopf: Syncthing am PC (installiert oder mitgeliefert) und in der Handy-App einrichten
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var note by remember { mutableStateOf<String?>(null) }
        var prog by remember { mutableStateOf<Triple<Boolean, Int, Long>?>(null) }
        var others by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
        var paused by remember { mutableStateOf(false) }
        LaunchedEffect(dir, tick) {
            while (true) {
                prog = withContext(Dispatchers.IO) { try { Syncthing.phoneProgress(dir) } catch (e: Exception) { null } }
                delay(3000)
            }
        }
        StepLine(st?.running == true, when {
            st?.running == true -> "Syncthing läuft" + if (Syncthing.Managed.running) " (in der App)" else ""
            st?.installed == true -> "Syncthing startet …"
            else -> "Syncthing fehlt"
        }) { if (st?.installed != true) TextButton(onClick = { openUrl(Syncthing.DOWNLOAD) }) { Text("Herunterladen", color = ORANGE) } }
        val f = st?.folder
        val trashOn = f != null && f.versioning == "trashcan"
        // Haken = Handy und PC sind füreinander eingerichtet; die laufende Verbindung steht darunter als Zustand
        StepLine(prog != null, if (prog != null) "Mit dem Smartphone eingerichtet" else "Mit dem Smartphone verbinden") {
            PrimaryButton(if (prog != null) "Neu verbinden" else "Mit Smartphone verbinden", {
                busy = true; note = "Verbinde … (das Smartphone startet Syncthing, kann bis zu 30 s dauern)"
                scope.launch {
                    val (ok, msg) = withContext(Dispatchers.IO) { Syncthing.setupWithPhone(dir) }
                    note = msg; busy = false; if (ok) tick++
                }
            }, enabled = !busy && PhoneLink.connected && dir.isNotBlank())
        }
        if (!PhoneLink.connected) Text("Smartphone nicht verbunden – erst unter „Smartphone koppeln“ verbinden", color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Papierkorb (30 Tage) ist immer an – ohne eigene Zeile
        LaunchedEffect(f?.id, trashOn) { if (f != null && !trashOn) withContext(Dispatchers.IO) { Syncthing.enableTrash(f) }.let { if (it) tick++ } }
        note?.let { Text(it, color = ORANGE) }
        // Fortschritt zum Handy
        prog?.let { (conn, pct, need) ->
            Text(when {
                paused -> "Verbindung: pausiert"
                conn && need > 0 -> "Überträgt … $pct % · ${"%.1f".format(need / 1e9)} GB offen"
                conn -> "Verbindung: aktiv · alles gleich ✓"
                !SyncAuto.both -> "Verbindung: ruht – startet mit „Sync“"
                else -> "Verbindung: wartet aufs Smartphone"
            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (conn && need > 0) LinearProgressIndicator(progress = { pct / 100f }, color = ORANGE, modifier = Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (Syncthing.pause(!paused)) paused = !paused }, enabled = st?.running == true) { Text(if (paused) "Fortsetzen" else "Pausieren") }
            TextButton(onClick = { tick++; scope.launch { others = withContext(Dispatchers.IO) { Syncthing.otherDevices(dir, emptySet()) } } }) { Icon(Icons.Filled.Refresh, null); Text(" Neu prüfen") }
        }
        // Weitere Geräte im Ordner (z. B. die frühere Syncthing-App am Handy) – entfernen, damit nichts doppelt läuft
        LaunchedEffect(dir, tick) { others = withContext(Dispatchers.IO) { try { Syncthing.otherDevices(dir, emptySet()) } catch (e: Exception) { emptyList() } } }
        if (others.size > 1) for ((id, name) in others) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Smartphone, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("  $name", Modifier.weight(1f))
            TextButton(onClick = { if (Syncthing.removeFromFolder(dir, id)) tick++ }) { Text("Aus dem Ordner nehmen") }
        }

        // Syncthing-Papierkorb
        if (trash.isNotEmpty()) {
            HorizontalDivider()
            Text("Papierkorb (Syncthing) · ${trash.size}", style = MaterialTheme.typography.titleSmall)
            ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                items(trash.size) { i ->
                    val t = trash[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(java.text.SimpleDateFormat("dd.MM.yyyy HH:mm").format(java.util.Date(t.deleted)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { if (Syncthing.restore(t)) { tick++; PcLibrary.rescan() } else PhoneLink.message = "Dort liegt schon eine Datei" }) { Text("Zurückholen") }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLine(done: Boolean, text: String, action: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
            tint = if (done) androidx.compose.ui.graphics.Color(0xFF66BB6A) else MaterialTheme.colorScheme.onSurfaceVariant)
        Text("  $text", Modifier.weight(1f))
        action()
    }
}

private fun openUrl(u: String) { try { java.awt.Desktop.getDesktop().browse(java.net.URI(u)) } catch (e: Exception) { } }

private const val SYNC_TABS_INFO =
    "Aufs Smartphone / Auf den PC: neue Lieder – angehakt wird kopiert.\n" +
        "Vielleicht: ähnlich, aber nicht sicher gleich – nicht angehakt; angehakt = trotzdem kopieren.\n" +
        "Bessere Angaben: dasselbe Lied, eine Seite ist sauberer benannt – angehakt = übernehmen.\n\n" +
        "Ordnung: dieselben Lieder, aber anders abgelegt oder benannt. Je Interpret (oder je Lied) wählen: ◀ Stand vom Smartphone oder Stand vom PC ▶. " +
        "Übernommen werden Ordner, Dateiname, Titel, Interpret und Album (in MP3-Dateien auch in der Datei). Nichts gewählt = bleibt, wie es ist.\n\n" +
        "▶ = reinhören. Auge = nicht mehr vorschlagen, auch bei späteren Abgleichen."

/**
 * Reiter „Ordnung“: je Interpret eine Zeile mit kurzer Übersicht (Alben/ohne Album auf beiden Seiten) und der Wahl
 * ◀ Handy / PC ▶. Aufklappen zeigt die Lieder (Ordner/Dateiname je Seite), dort einzeln umstellbar.
 */
@Composable
private fun OrderView(groups: List<OrderGroup>, sel: androidx.compose.runtime.snapshots.SnapshotStateMap<OrderItem, Int>) {
    var filter by remember(groups) { mutableStateOf("") }
    val open = remember(groups) { androidx.compose.runtime.mutableStateListOf<String>() }
    val q = filter.trim().lowercase()
    val shown = groups.filter { q.isEmpty() || q in it.artist.lowercase() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Interpret filtern") })
        TextButton(onClick = { shown.forEach { g -> g.items.forEach { sel[it] = 1 } } }) { Icon(Icons.Filled.Smartphone, null, Modifier.width(16.dp)); Text(" Alle wie Smartphone") }
        TextButton(onClick = { shown.forEach { g -> g.items.forEach { sel[it] = 2 } } }) { Icon(Icons.Filled.Computer, null, Modifier.width(16.dp)); Text(" Alle wie PC") }
        TextButton(onClick = { shown.forEach { g -> g.items.forEach { if (it.rec != 0) sel[it] = it.rec } } }) { Text("★ Empfehlung", color = ORANGE) }
        TextButton(onClick = { shown.forEach { g -> g.items.forEach { sel.remove(it) } } }) { Text("Keine") }
    }
    fun summary(l: List<Brief>): String {
        val albums = l.map { it.album }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.size
        val loose = l.count { it.album.isBlank() }
        return listOfNotNull(if (albums > 0) "$albums " + (if (albums == 1) "Album" else "Alben") else null, if (loose > 0) "$loose ohne Album" else null).joinToString(" · ")
    }
    ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
        items(shown.size) { k ->
            val g = shown[k]
            val isOpen = g.artist in open
            val choices = g.items.map { sel[it] ?: 0 }.toSet()
            val all = if (choices.size == 1) choices.first() else -1
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { if (isOpen) open -= g.artist else open += g.artist }) {
                    Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (isOpen) "Zuklappen" else "Aufklappen")
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(g.artist.ifBlank { "Unbekannt" } + "  ·  ${g.items.size} Lieder", style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Smartphone, null, Modifier.width(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(" " + summary(g.items.map { it.ph }) + "     ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(Icons.Filled.Computer, null, Modifier.width(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(" " + summary(g.items.map { it.pc }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val recPh = g.items.count { it.rec == 1 }; val recPc = g.items.count { it.rec == 2 }
                    if (recPh + recPc > 0) Text(if (recPh >= recPc) "★ Smartphone  " else "★ PC  ", color = ORANGE, style = MaterialTheme.typography.labelMedium)
                    OrderChoice(all) { c -> g.items.forEach { if (c == 0) sel.remove(it) else sel[it] = c } }
                }
                if (isOpen) for (x in g.items) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 2.dp)) {
                        Column(Modifier.weight(1f)) {
                            OrderSideLine(Icons.Filled.Smartphone, x.ph, x.pc, sel[x] == 1, x.rec == 1)
                            OrderSideLine(Icons.Filled.Computer, x.pc, x.ph, sel[x] == 2, x.rec == 2)
                        }
                        OrderChoice(sel[x] ?: 0) { c -> if (c == 0) sel.remove(x) else sel[x] = c }
                    }
                }
            }
        }
    }
}

/** ◀ Handy | PC ▶ – nochmal tippen hebt die Wahl auf. [value] -1 = gemischt. */
@Composable
private fun OrderChoice(value: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilterChip(value == 1, { onPick(if (value == 1) 0 else 1) }, label = { Text("◀ Smartphone") }, leadingIcon = { Icon(Icons.Filled.Smartphone, null, Modifier.width(16.dp)) })
        Spacer(Modifier.width(6.dp))
        FilterChip(value == 2, { onPick(if (value == 2) 0 else 2) }, label = { Text("PC ▶") }, leadingIcon = { Icon(Icons.Filled.Computer, null, Modifier.width(16.dp)) })
    }
}

/** Eine Seite eines Liedes: Ordner/Dateiname, darunter Interpret · Album; was anders ist als drüben, ist orange. Gewählt = fett. */
@Composable
private fun OrderSideLine(icon: androidx.compose.ui.graphics.vector.ImageVector, me: Brief, other: Brief, chosen: Boolean, recommended: Boolean) {
    fun diff(a: String, b: String) = a.trim().lowercase() != b.trim().lowercase()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.width(14.dp), tint = if (chosen) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        // ★ = empfohlene Seite (sauberere Angaben, Album, Interpret/Album-Ordner)
        Text(if (recommended) " ★" else "", color = ORANGE, style = MaterialTheme.typography.bodySmall)
        val path = (if (me.dir.isBlank()) "" else me.dir + "/") + me.fileName
        Text(
            " $path", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (chosen) androidx.compose.ui.text.font.FontWeight.Bold else null,
            color = if (diff(me.dir, other.dir) || diff(me.fileName.substringBeforeLast('.'), other.fileName.substringBeforeLast('.'))) ORANGE else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text(
            "   " + listOf(me.artist, me.album.ifBlank { "ohne Album" }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1,
            color = if (diff(me.artist, other.artist) || diff(me.album, other.album)) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
        )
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

/** Genres am PC: Stand, „Neue Lieder prüfen“ (seit dem letzten Stand), „Alle neu durchsuchen“, automatisch im Hintergrund. */
@Composable
internal fun GenreStatus() {
    val newCount = remember(PcLibrary.tracks, PcGenres.tick, PcGenres.running) { PcGenres.countNew() }
    val green = androidx.compose.ui.graphics.Color(0xFF66BB6A)
    val total = PcLibrary.tracks.size
    val checked = (total - newCount).coerceAtLeast(0)
    val never = !PcGenres.started
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, tint = if (!never && newCount == 0) green else ORANGE)
            Text("  Genres", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                when { PcGenres.running -> "${PcGenres.batchDone} von ${PcGenres.batchTotal}"; never -> "noch nicht durchsucht"; newCount == 0 -> "alles geprüft ✓"; else -> "$checked von $total geprüft" },
                color = if (!PcGenres.running && !never && newCount == 0) green else ORANGE
            )
            InfoButton(
                "Genres",
                "Der PC sucht Genres wie das Smartphone: erst das Genre in der Datei, dann MusicBrainz (bis zu 3 je Lied), zuletzt das Hauptgenre des Interpreten (iTunes). " +
                    "Gefundene Genres sind mit ✦ markiert. Selbst gesetzte Genres werden nie verändert oder gelöscht.\n\n" +
                    "„Fehlende prüfen“ geht nur die Lieder durch, die noch nicht geprüft wurden – bereits vorhandene Ergebnisse bleiben erhalten. „Alle neu durchsuchen“ prüft alles erneut und ersetzt nur automatische Genres – das dauert bei vielen Liedern lange (ca. 1–2 Sekunden je Lied), läuft aber im Hintergrund; Fortschritt steht in der Glocke."
            )
        }
        if (PcGenres.running) LinearProgressIndicator(progress = { if (PcGenres.batchTotal > 0) PcGenres.batchDone.toFloat() / PcGenres.batchTotal else 0f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (PcGenres.running) TextButton(onClick = { PcGenres.stop() }) { Text("Abbrechen") }
            else {
                TextButton(onClick = { PcGenres.start(false) }, enabled = newCount > 0) { Text("Fehlende prüfen") }
                TextButton(onClick = { PcGenres.start(true) }) { Text(if (never) "Alle durchsuchen" else "Alle neu durchsuchen") }
            }
        }
        val withGenre = remember(PcLibrary.tracks, PcGenres.tick, PcGenres.running) { PcGenres.genreCount() }
        Text("$withGenre von $total Liedern mit Genre" + (if (PcGenres.lastScan > 0L) " · Letzter Durchgang: " + java.text.SimpleDateFormat("dd.MM.yyyy HH:mm").format(java.util.Date(PcGenres.lastScan)) else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Switch(PcGenres.autoRun, { PcGenres.setAuto(it) })
            Text("Neue Lieder automatisch im Hintergrund prüfen")
        }
        (PcGenres.result ?: PcGenres.lastSummary.takeIf { it.isNotBlank() })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}


/** Erweiterte Textsuche: Quellen für die unsichtbaren Schlagwörter einzeln zuschalten (wie am Handy). */
@Composable
internal fun TagsStatus() {
    @Suppress("UNUSED_VARIABLE") val tick = PcTags.tick
    var key by remember(PcTags.lastfmKey) { mutableStateOf(PcTags.lastfmKey) }
    var keyErr by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf(false) }
    if (words) SearchWordsDialog { words = false }
    val (na, nb) = PcTags.counts()
    val (pd, po) = remember(PcTags.tick, PcTags.masterOn) { PcTags.progress() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Search, null, tint = ORANGE)
            Text("Erweiterte Textsuche", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(PcTags.info ?: ("$na Interpreten · $nb Alben" + if (po > 0) " · $pd von $po geprüft" else ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Stimmungen über den Klang gehen auch ohne Schlagwörter – daher immer da
            TextButton(onClick = { words = true }) { Text("Suchwörter ansehen") }
            androidx.compose.material3.Switch(PcTags.masterOn, { PcTags.setOn("all", it) })
            InfoButton(
                "Erweiterte Textsuche",
                "Der PC holt im Hintergrund Schlagwörter zu Interpreten und Alben (z. B. „Soundtrack“, Filmtitel, Stimmungen). Sie sind nirgends zu sehen, aber die Suche findet damit Lieder, " +
                    "in deren Namen das Wort nicht vorkommt – auch auf Deutsch (Weltraum = Space). Eigene Schlagwörter: Rechtsklick auf ein Lied › Bearbeiten › Schlagwörter. " +
                    "Smartphone und PC teilen alles über den Sync-Ordner (mit Schnell-Sync sofort, sonst beim normalen Abgleich) und holen nur, was dem anderen fehlt."
            )
        }
        if (PcTags.masterOn) {
            for (s in PcTags.SOURCES) {
                val ok = !s.needsKey || PcTags.lastfmKey.isNotEmpty()
                Row(Modifier.fillMaxWidth().clickable { if (ok) PcTags.setOn(s.id, !PcTags.isOn(s.id)) else keyErr = true }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Switch(PcTags.isOn(s.id) && ok, { if (ok) PcTags.setOn(s.id, it) else keyErr = true })
                    Text(s.label)
                    Text(s.sub, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    InfoButton(s.label, s.info)
                }
            }
            OutlinedTextField(
                key, { key = it; keyErr = false }, Modifier.fillMaxWidth(), singleLine = true,
                isError = keyErr && key.isBlank(),
                label = { Text(if (keyErr && key.isBlank()) "Last.fm-Schlüssel einfügen" else "Last.fm-Schlüssel") },
                trailingIcon = { TextButton(onClick = { PcTags.setLastfmKey(key); keyErr = false }, enabled = key.trim() != PcTags.lastfmKey) { Text("Übernehmen") } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { guide = true }) { Text("So bekommst du ihn") }
                if (PcTags.running) TextButton(onClick = { PcTags.stop() }) { Text("Stopp") } else {
                    TextButton(onClick = { PcTags.start() }) { Text("Fehlende holen") }
                    TextButton(onClick = { confirmAll = true }) { Text("Alles neu holen …") }
                }
            }
        }
    }
    if (confirmAll) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text("Alles neu holen?") },
        text = { Text("Alle Interpreten und Alben werden erneut abgefragt. Das dauert bei großen Bibliotheken lange. Vorhandene Schlagwörter und eigene Einträge bleiben erhalten, neue kommen dazu. Bist du sicher?") },
        confirmButton = { androidx.compose.material3.Button(onClick = { confirmAll = false; PcTags.start(all = true) }) { Text("Ja, alles neu") } },
        dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Abbrechen") } }
    )
    if (guide) androidx.compose.material3.AlertDialog(
        onDismissRequest = { guide = false },
        title = { Text("Last.fm-Schlüssel (kostenlos)") },
        text = {
            Text("1. „Seite öffnen“ klicken und bei Last.fm anmelden (oder kostenlos ein Konto anlegen).\n" +
                "2. Auf der Seite „Application name“: Musikplayer, „Application description“: privater Musikplayer – der Rest bleibt leer – „Submit“.\n" +
                "3. Den „API key“ (lange Zeichenfolge) kopieren.\n" +
                "4. Hierher zurück, in das Feld einfügen, „Übernehmen“. Der Schlüssel wird mit dem Smartphone geteilt – dort musst du nichts eintragen.")
        },
        confirmButton = { androidx.compose.material3.Button(onClick = { try { java.awt.Desktop.getDesktop().browse(java.net.URI("https://www.last.fm/api/account/create")) } catch (e: Exception) { } }) { Text("Seite öffnen") } },
        dismissButton = { TextButton(onClick = { guide = false }) { Text("Schließen") } }
    )
}
