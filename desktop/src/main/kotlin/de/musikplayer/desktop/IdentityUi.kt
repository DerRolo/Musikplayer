package de.musikplayer.desktop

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
 * Optionen › Klang & Suche › „Interpret prüfen“ (wie am Smartphone): Stand, Start/Neu prüfen und die Vorschläge als Tabelle –
 * Titel, bisheriger Interpret, gefundener Interpret, Sicherheit; ✓ übernehmen, ⊘ ablehnen, „Alle sicheren übernehmen“.
 */
@Composable
internal fun IdentityStatus() {
    @Suppress("UNUSED_VARIABLE") val tick = PcIdentityCheck.tick
    val eligible = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.eligible().size }
    val checked = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.checkedCount() }
    val sugg = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.suggestions() }
    var showAll by remember { mutableStateOf(false) }
    val green = Color(0xFF66BB6A)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.PersonSearch, null, tint = ORANGE)
            Text("Interpret prüfen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$checked von $eligible geprüft" + if (checked >= eligible && eligible > 0) " ✓" else "",
                color = if (checked >= eligible && eligible > 0) green else MaterialTheme.colorScheme.onSurfaceVariant)
            InfoButton(
                "Interpret prüfen",
                "Für jedes Lied (länger als 30 s) wird bei MusicBrainz nach Titel und Länge gesucht und geschaut, welcher Interpret dazu passt. " +
                    "Stimmt er mit deinem überein, ist das Lied bestätigt. Sonst entsteht ein Vorschlag mit Sicherheit in Prozent. " +
                    "Ist der bisherige Interpret unsicher (keiner, Kanal-Name) und die Prüfung eindeutig (ab 90 %), zeigt die App gleich den gefundenen – die Datei bleibt, bis du übernimmst.\n\n" +
                    "PC und Smartphone teilen die Ergebnisse über den Sync-Ordner: was eines geprüft hat, übernimmt das andere. " +
                    "MusicBrainz erlaubt 1 Anfrage pro Sekunde je Internetanschluss – solange der PC prüft, wartet das Smartphone."
            )
        }
        if (PcIdentityCheck.running) {
            val tot = PcIdentityCheck.total.coerceAtLeast(1)
            LinearProgressIndicator(progress = { PcIdentityCheck.done.toFloat() / tot }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
            Text("${PcIdentityCheck.done} von ${PcIdentityCheck.total} · ${PcIdentityCheck.computedRun} selbst geprüft · ${PcIdentityCheck.adoptedRun} vom Smartphone übernommen" +
                (if (PcTasks.paused) " · angehalten" else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcIdentityCheck.info?.takeIf { it.startsWith("Pausiert") }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!PcIdentityCheck.running) {
                TextButton(onClick = { PcIdentityCheck.start(false) }, enabled = checked < eligible) { Text("Fehlende prüfen") }
                TextButton(onClick = { PcIdentityCheck.start(true) }) { Text("Alle neu prüfen") }
            }
            val sure = sugg.filter { it.second.score >= Identity.SURE }
            if (sure.isNotEmpty()) TextButton(onClick = { PcIdentityCheck.accept(sure) }) { Text("Alle ${sure.size} sicheren übernehmen (ab ${Identity.SURE} %)", color = ORANGE) }
        }
        if (sugg.isEmpty()) {
            Text(if (checked == 0) "Noch nichts geprüft." else "Keine Vorschläge – alle geprüften Interpreten passen oder sind entschieden.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Text("Vorschläge (${sugg.size})", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        // Tabelle: Titel | bisher | gefunden | Sicherheit | Aktionen
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Titel", Modifier.weight(3f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Bisher", Modifier.weight(2f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Gefunden", Modifier.weight(2f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Sicherheit", Modifier.width(90.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("", Modifier.width(80.dp))
        }
        val shown = if (showAll) sugg else sugg.take(50)
        for ((t, r) in shown) {
            val cur = PcShared.of(t.rel)?.artist?.ifBlank { null } ?: t.artist
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.title.ifBlank { t.fileName }, Modifier.weight(3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(cur.ifBlank { "–" }, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(r.artist, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = ORANGE)
                val c = when { r.score >= Identity.SURE -> green; r.score >= 70 -> ORANGE; else -> MaterialTheme.colorScheme.error }
                Row(Modifier.width(90.dp)) {
                    Text("${r.score} %", Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium, color = c)
                }
                Row(Modifier.width(80.dp)) {
                    IconButton(onClick = { PcIdentityCheck.accept(listOf(t to r)) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Check, "Übernehmen", tint = ORANGE) }
                    IconButton(onClick = { PcIdentityCheck.reject(listOf(t to r)) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Block, "Ablehnen (bisherigen behalten)", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        if (sugg.size > 50) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Weniger zeigen" else "Alle ${sugg.size} zeigen") }
    }
}
