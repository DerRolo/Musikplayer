package de.musikplayer.desktop

import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/**
 * Optionen › Klang & Suche › „Interpret prüfen“ (wie am Smartphone): Stand und Start, darunter die Vorschläge als ausklappbare
 * Tabelle mit eigener Scrollfläche – Filter Sicher / Prüfen / Erledigt, Sortieren über die Spaltenköpfe, ▶ reinhören,
 * ✓ übernehmen, ⊘ ablehnen, „Alle sicheren übernehmen“.
 */
@Composable
internal fun IdentityStatus() {
    @Suppress("UNUSED_VARIABLE") val tick = PcIdentityCheck.tick
    val eligible = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.eligible().size }
    val checked = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.checkedCount() }
    val sugg = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.suggestions() }
    val rejected = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.rejectedList() }
    var open by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf(0) }       // 0 sicher, 1 prüfen, 2 erledigt
    var sortCol by remember { mutableStateOf(3) }      // 0 Titel, 1 bisher, 2 gefunden, 3 Sicherheit
    var asc by remember { mutableStateOf(false) }
    val green = Color(0xFF66BB6A)
    val sure = sugg.filter { it.second.score >= Identity.SURE }
    val unsure = sugg.filter { it.second.score < Identity.SURE }
    val fin = checked >= eligible && eligible > 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.PersonSearch, null, tint = ORANGE)
            Text("Interpret prüfen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (fin) "alles geprüft ✓" else "$checked von $eligible geprüft", color = if (fin) green else MaterialTheme.colorScheme.onSurfaceVariant)
            InfoButton(
                "Interpret prüfen",
                "Für jedes Lied (länger als 30 s) wird bei MusicBrainz nach Titel und Länge gesucht und geschaut, welcher Interpret dazu passt.\n\n" +
                    "Bisher = dein Interpret · Gefunden = laut MusicBrainz · Sicherheit = wie eindeutig der Treffer war. " +
                    "Unter 90 % heißt meist nur: es gibt ein anderes Lied mit gleichem Namen – dann ⊘ (bleibt bei deinem).\n\n" +
                    "Automatisch angezeigt wird ein gefundener Interpret nur, wenn deiner fehlt oder unsicher ist und die Prüfung ab 90 % sicher ist. " +
                    "PC und Smartphone teilen die Ergebnisse. MusicBrainz erlaubt 1 Anfrage pro Sekunde je Internetanschluss."
            )
        }
        if (PcIdentityCheck.running) {
            LinearProgressIndicator(progress = { checked.toFloat() / eligible.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
            Text("läuft · ${PcIdentityCheck.computedRun} selbst geprüft · ${PcIdentityCheck.adoptedRun} vom Smartphone übernommen" +
                (if (PcTasks.paused) " · angehalten" else if (PcTasks.syncPause) " · ruht während des Syncs" else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcIdentityCheck.info?.takeIf { it.startsWith("Pausiert") }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!PcIdentityCheck.running) {
                if (checked < eligible) TextButton(onClick = { PcIdentityCheck.start(false) }) { Text("Fehlende prüfen") }
                TextButton(onClick = { PcIdentityCheck.start(true) }) { Text("Alle neu prüfen") }
            }
            if (sure.isNotEmpty()) TextButton(onClick = { PcIdentityCheck.accept(sure) }) { Text("Alle ${sure.size} sicheren übernehmen", color = ORANGE) }
        }
        if (sugg.isEmpty() && rejected.isEmpty()) {
            Text(if (checked == 0) "Noch nichts geprüft." else "Keine Vorschläge – alle geprüften Interpreten passen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        // Kopf der ausklappbaren Liste
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = ORANGE)
            Text("Vorschläge (${sugg.size})", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        }
        if (!open) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == 0, { filter = 0 }, { Text("Sicher · ${sure.size}") }, leadingIcon = { Icon(Icons.Filled.Verified, null, Modifier.size(16.dp)) })
            FilterChip(filter == 1, { filter = 1 }, { Text("Prüfen · ${unsure.size}") }, leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(16.dp)) })
            FilterChip(filter == 2, { filter = 2 }, { Text("Erledigt · ${rejected.size}") }, leadingIcon = { Icon(Icons.Filled.TaskAlt, null, Modifier.size(16.dp)) })
        }
        val base = when (filter) { 0 -> sure; 1 -> unsure; else -> rejected }
        fun cur(t: PcTrack) = PcShared.of(t.rel)?.artist?.ifBlank { null } ?: t.artist
        val cmp: Comparator<Pair<PcTrack, PcIdentityCheck.R>> = when (sortCol) {
            0 -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.first.title }
            1 -> compareBy(String.CASE_INSENSITIVE_ORDER) { cur(it.first) }
            2 -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.artist }
            else -> compareBy { it.second.score }
        }
        val rows = remember(base, sortCol, asc) { base.sortedWith(if (asc) cmp else cmp.reversed()) }
        @Composable
        fun Head(label: String, col: Int, m: Modifier) {
            Row(m.clickable { if (sortCol == col) asc = !asc else { sortCol = col; asc = col != 3 } }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (sortCol == col) ORANGE else MaterialTheme.colorScheme.onSurface)
                if (sortCol == col) Icon(if (asc) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, Modifier.size(14.dp), tint = ORANGE)
            }
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(36.dp))
            Head("Titel", 0, Modifier.weight(3f)); Head("Bisher", 1, Modifier.weight(2f)); Head("Gefunden", 2, Modifier.weight(2f)); Head("Sicherheit", 3, Modifier.width(100.dp))
            Spacer(Modifier.width(112.dp))
        }
        if (rows.isEmpty()) Text("Nichts in dieser Ansicht.", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(rows, key = { it.first.rel }) { (t, r) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val playing = Preview.playing == "pc:${t.id}"
                    IconButton(onClick = { Preview.toggle(t.id, true, t.durationMs) }, Modifier.size(32.dp)) {
                        Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Reinhören", tint = ORANGE)
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(t.title.ifBlank { t.fileName }, Modifier.weight(3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cur(t).ifBlank { "–" }, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(r.artist, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = ORANGE)
                    val c = when { r.score >= Identity.SURE -> green; r.score >= 70 -> ORANGE; else -> MaterialTheme.colorScheme.error }
                    Row(Modifier.width(100.dp)) {
                        Text("${r.score} %", Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium, color = c)
                    }
                    // volle Bearbeitung (Name, Interpret, Album, Cover, Genres) für dieses Lied
                    IconButton(onClick = { PhoneLink.library?.byId?.get(t.id)?.let { rt -> if (!Edit.on) Edit.set(true); Edit.dialog = Edit.Dialog.Track(rt) } }, Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Edit, "Bearbeiten …", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.width(80.dp)) {
                        if (filter == 2) TextButton(onClick = { PcIdentityCheck.unreject(t) }) { Text("Wieder prüfen") }
                        else {
                            IconButton(onClick = { PcIdentityCheck.accept(listOf(t to r)) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Check, "Übernehmen", tint = ORANGE) }
                            IconButton(onClick = { PcIdentityCheck.reject(listOf(t to r)) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Block, "Ablehnen (bisherigen behalten)", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}
