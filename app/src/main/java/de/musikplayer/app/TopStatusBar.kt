package de.musikplayer.app

import androidx.compose.foundation.clickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Obere Leiste (wie am PC): links Verbindungspunkt (grün = der PC antwortet) mit dem Namen des PCs,
 * rechts Glocke (was läuft, warum, Verlauf), Synchronisation (nur mit Verbindung) und Profil.
 */
@Composable
fun TopStatusBar(onSyncSettings: () -> Unit, onProfile: () -> Unit, exactDupes: Int = 0, onDupes: () -> Unit = {}) {
    var bell by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val up = SyncActivity.linkUp
    val green = Color(0xFF66BB6A)
    // Blinken nur bei echter Arbeit mit verbundenem PC – ein reines Durchsehen des eigenen Ordners zählt nicht
    val busy = up && (SyncActivity.step != null || SyncActivity.transferring || SyncActivity.working)
    // auch eindeutig doppelte Lieder bleiben als Punkt an der Glocke, bis sie aufgeräumt oder als „Passt so“ markiert sind
    val dot = busy || SyncActivity.available || SyncActivity.pending > 0 || SyncActivity.askFromPc || exactDupes > 0
    val name = SyncActivity.pcName
    val rot by rememberInfiniteTransition(label = "rot").animateFloat(0f, -360f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "r")
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(1f, 0.15f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "b")
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (up) green else Color.Gray))
        Text(
            when { name == null -> "Kein PC gekoppelt"; up -> name; else -> "$name · nicht verbunden" },
            Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
            color = if (up) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        IconButton(onClick = { bell = true }) {
            Box {
                Icon(Icons.Filled.Notifications, "Benachrichtigungen")
                if (dot) Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(CircleShape).background(Color.Red.copy(alpha = if (busy) blink else 1f)))
            }
        }
        IconButton(onClick = { scope.launch { SyncActivity.syncNow() } }, enabled = up && SyncActivity.syncBlock() == null) {
            Icon(Icons.Filled.Sync, "Synchronisation", Modifier.rotate(if (up && SyncActivity.step != null) rot else 0f),
                tint = if ((up && SyncActivity.step != null) || SyncActivity.available) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (up) 1f else 0.4f))
        }
        IconButton(onClick = onProfile) { ProfileIcon(28.dp) }
    }
    if (bell) SyncBellDialog(onClose = { bell = false }, onSyncSettings = { bell = false; onSyncSettings() }, exactDupes = exactDupes, onDupes = { bell = false; onDupes() })
}

@Composable
private fun SyncBellDialog(onClose: () -> Unit, onSyncSettings: () -> Unit, exactDupes: Int = 0, onDupes: () -> Unit = {}) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val up = SyncActivity.linkUp
    var showLog by remember { mutableStateOf(false) }
    if (showLog) AlertDialog(
        onDismissRequest = { showLog = false },
        title = { Text("Verlauf") },
        text = {
            // Übernommenes und Sync-Ereignisse zusammen, neueste zuerst
            val f = remember { java.text.SimpleDateFormat("dd.MM. HH:mm", java.util.Locale.GERMANY) }
            val all = remember(TransferLog.entries.size, SyncActivity.log.size) {
                (TransferLog.all().map { it.time to TransferLog.line(it) } + SyncActivity.log.map { it.time to "${f.format(java.util.Date(it.time))}  ${it.text}" })
                    .sortedByDescending { it.first }.map { it.second }
            }
            ScrollColumn(Modifier.heightIn(max = 520.dp)) {
                items(all.size) { i -> Text(all[i], style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = { showLog = false }) { Text("Schließen") } }
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Benachrichtigungen") },
        text = {
            ScrollPage(Modifier.heightIn(max = 460.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                StatusCard(
                    if (up) androidx.compose.ui.graphics.Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                    if (up) "Verbunden · ${SyncActivity.pcName ?: "PC"}" else "Nicht verbunden", null
                )
                // Synchronisation ist eine eigene Aussage und gibt es nur mit Verbindung
                if (up && !SyncActivity.available) StatusCard(androidx.compose.ui.graphics.Color(0xFF2E7D32), "Synchronisation bereit", null)
                SyncActivity.step?.let { Section("Läuft gerade", it + (SyncActivity.progressText()?.let { p -> "\n$p" } ?: "")) }
                    ?: SyncActivity.progressText()?.let { Section("Überträgt", it) }
                if (SyncActivity.step != null && !SyncActivity.stopping && !SyncActivity.stopRequested)
                    TextButton(onClick = { SyncActivity.requestStop(ctx) }) { Text("Synchronisation abbrechen", color = ORANGE) }
                if (SyncActivity.askFromPc) StatusCard(ORANGE, "Anfrage vom PC", "Der PC möchte synchronisieren und wartet auf deine Antwort.")
                if (SyncActivity.available) Column {
                    StatusCard(ORANGE, "Synchronisation verfügbar",
                        "Neues auf " + (if (SyncActivity.availOwn && SyncActivity.availPeer) "Smartphone und PC" else if (SyncActivity.availOwn) "dem Smartphone" else "dem PC"))
                    Row {
                        TextButton(onClick = { onClose(); scope.launch { SyncActivity.syncNow() } }) { Text("Jetzt synchronisieren", color = ORANGE) }
                        TextButton(onClick = { SyncActivity.dismissAvail(ctx) }) { Text("Ausblenden") }
                    }
                }
                SyncActivity.result?.let { r ->
                    Column {
                        Section("Ergebnis", r)
                        if (!r.startsWith("Synchronisation erfolgreich")) TextButton(onClick = { Devices.onMessage?.invoke(ProtocolExport.save(ctx)) }) { Text("Protokoll", color = ORANGE) }
                    }
                }
                if (exactDupes > 0) Column {
                    StatusCard(ORANGE, if (exactDupes == 1) "1 Lied ist doppelt" else "$exactDupes Lieder sind doppelt", "gleicher Klang")
                    TextButton(onClick = onDupes) { Text("Ansehen", color = ORANGE) }
                }
                if (SyncActivity.pending > 0) Section("Eingang am PC", "${SyncActivity.pending} Lieder warten auf dich")
                val log = TransferLog.all()
                if (log.isNotEmpty() || SyncActivity.log.isNotEmpty()) Column {
                    Text("Zuletzt", style = MaterialTheme.typography.labelLarge)
                    for (e in log.take(3)) Text(TransferLog.line(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("Verlauf", Modifier.clickable { showLog = true }.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = ORANGE,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                }
            }
        },
        confirmButton = { TextButton(onClick = onSyncSettings) { Text("Einstellungen") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Schließen") } }
    )
}

@Composable
private fun Section(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Farbige Statuskarte ganz oben in der Glocke: auf einen Blick, wie es um Verbindung und Synchronisation steht. */
@Composable
private fun StatusCard(color: androidx.compose.ui.graphics.Color, title: String, text: String?) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.16f)).padding(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, color = color)
            if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
