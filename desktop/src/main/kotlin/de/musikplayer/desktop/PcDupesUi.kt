package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun sizeText(b: Long) = String.format(java.util.Locale.GERMANY, "%.1f MB", b / 1_048_576.0)
private fun clockText(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }
private val LOSSLESS = setOf("flac", "wav", "alac", "aiff", "ape")

/**
 * Dateien in den Papierkorb, danach Liste und Bibliothek aktualisieren. [gone] = (gelöscht, behaltene Fassung):
 * Playlists, Hörbücher, Lieblingssongs und Höranzahl gehen aufs behaltene Lied über (das Smartphone erledigt das beim
 * nächsten Abgleich – Eintrag „zusammenführen“; bleibt keine Fassung, wird der Eintrag entfernt, nie ein toter Eintrag).
 */
private fun deleteTracks(gone: List<Pair<PcTrack, PcTrack?>>) {
    Preview.release()
    val list = gone.map { it.first }
    val keepOf = gone.associate { it.first.rel to it.second?.rel }
    val pairs = list.mapNotNull { t -> PcLibrary.fileOf(t)?.let { t to it } }
    val failed = Recycle.send(pairs.map { it.second })
    val done = pairs.filter { it.second !in failed }.map { it.first.rel }.toSet()
    for (rel in done) PcShared.recordMerge(rel, keepOf[rel])
    PcDupes.drop(done)
    PcLibrary.rescan { }
}

/**
 * Optionen › „Duplikate“ – gleiche Aufteilung wie der Eingang: Filter mit Anzahl, je Gruppe die Versionen nebeneinander
 * (Cover, ▶ Probehören, Qualität, Angaben), empfohlene Version orange, darunter Grund und Knöpfe.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PcDupesPage(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { if (PcDupes.groups == null) PcDupes.scan() }
    var lvl by remember { mutableStateOf(-1) }
    var showIgnored by remember { mutableStateOf(false) }
    LaunchedEffect(PcDupes.levelRequest) { PcDupes.levelRequest?.let { lvl = it; showIgnored = false; PcDupes.levelRequest = null } }
    var confirm by remember { mutableStateOf<List<PcDupes.Group>?>(null) }
    val all = PcDupes.groups
    @Suppress("UNUSED_VARIABLE") val tick = PcDupes.ignoreTick
    val open = all?.filter { !PcDupes.ignored(it) }.orEmpty()
    val ignoredN = (all?.size ?: 0) - open.size
    val base = if (showIgnored) all?.filter { PcDupes.ignored(it) }.orEmpty() else open
    val shown = base.filter { lvl == -1 || it.level == lvl }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Duplikate", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (PcDupes.busy) { CircularProgressIndicator(Modifier.size(20.dp), color = ORANGE, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
            TextButton(onClick = { PcDupes.scan() }, enabled = !PcDupes.busy) { Text(if (all == null) "Suchen" else "Neu suchen") }
            InfoButton(
                "Duplikate",
                "Gleiche Lieder werden an der Klang-ID erkannt (gleicher Ton, egal wie die Datei heißt oder welches Format sie hat) und zusätzlich an Name, Größe, Länge sowie Titel und Interpret.\n\n" +
                    "Stufen: eindeutig gleich, sehr wahrscheinlich, ähnlich. Die Empfehlung (orange) vergleicht Qualität (kbit/s, verlustfrei zählt am meisten) und Angaben (Titel, Interpret, Album).\n\n" +
                    "Zum Behalten die Versionen anklicken (Haken): eine, mehrere oder alle. „Passt so“ merkt sich die Gruppe, sie taucht dann nicht mehr auf (Filter „Passt so“ zeigt sie wieder). Wo der Klang abweicht oder die Versionen verschiedene Remix-/Live-Vermerke tragen, wird nicht gruppiert. Gelöschtes kommt in den Windows-Papierkorb und verschwindet per Sync auch auf dem Smartphone."
            )
        }
        if (all != null && all.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!showIgnored && lvl == -1, { showIgnored = false; lvl = -1 }, { Text("Alle · ${open.size}") })
                for ((l, name) in listOf(2 to "Eindeutig gleich", 1 to "Sehr wahrscheinlich", 0 to "Ähnlich")) {
                    val n = open.count { it.level == l }
                    if (n > 0) FilterChip(!showIgnored && lvl == l, { showIgnored = false; lvl = if (lvl == l) -1 else l }, { Text("$name · $n") })
                }
                if (ignoredN > 0) FilterChip(showIgnored, { showIgnored = !showIgnored; lvl = -1 }, { Text("Passt so · $ignoredN") })
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${shown.size} Gruppen", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (!showIgnored) Button(
                    onClick = { confirm = shown }, enabled = shown.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
                ) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Text("  Empfehlung für alle ${shown.size}") }
            }
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (PcDupes.busy) "Wird gesucht …" else if (all == null) "Noch nicht gesucht" else "Keine Duplikate gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(shown, key = { g -> g.tracks.joinToString("|") { it.rel } }) { g ->
                DupeCard(g, showIgnored, onDelete = { confirm = listOf(g) })
            }
        }
    }

    confirm?.let { list ->
        val n = list.sumOf { it.tracks.size - 1 }
        val unsure = list.count { it.level < 2 }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (list.size == 1) "Empfehlung übernehmen?" else "Empfehlung für ${list.size} Gruppen übernehmen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Pro Gruppe bleibt die empfohlene Version, $n Dateien kommen in den Papierkorb.")
                    if (unsure > 0) Text("⚠ $unsure Gruppen sind nicht eindeutig – vorher reinhören lohnt sich.", color = ORANGE, style = MaterialTheme.typography.bodySmall)
                    Text("Per Sync verschwinden sie auch auf dem Smartphone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { deleteTracks(list.flatMap { g -> g.tracks.drop(1).map { it to g.tracks.first() } }); confirm = null }) { Text("Übernehmen", color = ORANGE) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } }
        )
    }
}

@Composable
private fun DupeCard(g: PcDupes.Group, ignoredView: Boolean, onDelete: () -> Unit) {
    val key = g.tracks.joinToString("|") { it.rel }
    var keep by remember(key) { mutableStateOf(setOf(g.tracks[0].rel)) }
    var confirmKeep by remember(key) { mutableStateOf(false) }
    val best = g.tracks[0]
    val n = g.tracks.size
    val unsure = g.level < 2
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(best.title.ifBlank { best.fileName } + if (best.artist.isNotBlank()) " – ${best.artist}" else "", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text((if (unsure) "⚠ " else "") + g.label, style = MaterialTheme.typography.labelMedium, color = if (g.level == 2) ORANGE else MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        val maxK = maxOf(g.tracks.maxOf { t -> if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0 }, 320)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            g.tracks.forEachIndexed { i, t ->
                VersionBox(
                    t, i == 0, t.rel in keep, g.notes[t.rel].orEmpty(), maxK, !ignoredView,
                    { keep = if (t.rel in keep) keep - t.rel else keep + t.rel }, Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            (if (unsure) "⚠ nicht eindeutig – bitte anhören. " else "★ ") + "Empfehlung: ${best.fileName} behalten – ${g.recommend}",
            color = if (unsure) MaterialTheme.colorScheme.error else ORANGE, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        FlowRowButtons(Modifier.padding(top = 6.dp)) {
            if (!ignoredView) {
                val del = n - keep.size
                Button(
                    onClick = { confirmKeep = true }, enabled = keep.isNotEmpty() && del > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
                ) { Text(if (keep.isEmpty()) "Mindestens eine Version wählen" else if (del == 0) "Alle ausgewählt" else "${keep.size} behalten, $del löschen") }
                OutlinedButton(onClick = { PcDupes.setIgnored(g, true) }) { Text("Passt so – alle behalten") }
                if (keep != setOf(best.rel)) TextButton(onClick = { keep = setOf(best.rel) }) { Text("Empfehlung wählen") }
            } else OutlinedButton(onClick = { PcDupes.setIgnored(g, false) }) { Text("Wieder prüfen") }
        }
    }
    if (confirmKeep) {
        val gone = g.tracks.filter { it.rel !in keep }
        AlertDialog(
            onDismissRequest = { confirmKeep = false },
            title = { Text("${keep.size} behalten, ${gone.size} löschen?") },
            text = { Text("In den Papierkorb:\n" + gone.joinToString("\n") { "• " + it.fileName } + "\n\nPer Sync verschwinden sie auch auf dem Smartphone.") },
            confirmButton = { TextButton(onClick = { deleteTracks(gone.map { it to g.tracks.firstOrNull { k -> k.rel in keep } }); confirmKeep = false }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmKeep = false }) { Text("Abbrechen") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowButtons(modifier: Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

/** Eine Version: Cover, ▶ Probehören, Datei, Qualitätsbalken, Länge, Größe, Angaben; empfohlene Seite orange. */
@Composable
private fun VersionBox(t: PcTrack, best: Boolean, selected: Boolean, note: String, maxKbps: Int, selectable: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    val file = remember(t.rel) { PcLibrary.fileOf(t) }
    val id = "dup:${t.rel}"
    val playing = Preview.playing == id
    val ext = t.fileName.substringAfterLast('.', "").lowercase()
    val lossless = ext in LOSSLESS
    val kbps = if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0
    Column(
        modifier.clip(RoundedCornerShape(10.dp))
            .border(if (selected && selectable) 2.dp else 1.dp, if (selected && selectable) ORANGE else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .then(if (selectable) Modifier.clickable { onToggle() } else Modifier).padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp)) {
                if (file != null) FileCover(file, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)))
                if (file != null) Box(
                    Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                        .clickable { Preview.toggleFile(id, file, t.durationMs) },
                    contentAlignment = Alignment.Center
                ) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stopp" else "Probehören", tint = Color.White) }
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectable) androidx.compose.material3.Checkbox(selected, { onToggle() }, Modifier.size(24.dp))
                    Text(if (!selectable) "" else if (selected) "  Behalten" else "  Löschen", style = MaterialTheme.typography.labelLarge, color = if (selected) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (best) Text("  ★ empfohlen", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                    if (playing) { Spacer(Modifier.width(8.dp)); Text("♪ läuft", style = MaterialTheme.typography.labelSmall, color = ORANGE) }
                }
                Text(t.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.rel.substringBeforeLast('/', ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.padding(vertical = 2.dp)) {
            Row {
                Text("Qualität", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(if (lossless) "verlustfrei (${ext.uppercase()})" else "$kbps kbit/s · ${ext.uppercase()}", style = MaterialTheme.typography.bodySmall)
            }
            LinearProgressIndicator(progress = { (if (lossless) 1f else kbps.toFloat() / maxKbps).coerceIn(0.03f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = ORANGE)
        }
        Text("Länge ${clockText(t.durationMs)}   ·   ${sizeText(t.size)}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        DupeDetail("Titel", t.title)
        DupeDetail("Interpret", t.artist)
        DupeDetail("Album", t.album)
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = if (best) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun DupeDetail(name: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text(name, Modifier.width(70.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isBlank()) Text("fehlt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
