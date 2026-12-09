package de.musikplayer.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Kurzfassung der Release-Notizen (GitHub-Markdown grob bereinigt). */
private fun shortNotes(s: String): String =
    s.lines().map { it.trim().removePrefix("#").removePrefix("#").removePrefix("#").trim().removePrefix("* ").removePrefix("- ") }
        .filter { it.isNotBlank() && !it.startsWith("**Full Changelog") }.take(8).joinToString("\n").take(600)

/** Release-Text: kompakt mit Symbolen (neuer Aufbau) oder grob bereinigt (alte Releases). */
@Composable
private fun ReleaseNotes(notes: String, modifier: Modifier = Modifier) {
    val items = remember(notes) { Changelog.parse(notes).firstOrNull()?.items.orEmpty() }
    if (items.isNotEmpty()) ChangeItems(items, modifier)
    else if (notes.isNotBlank()) Text(shortNotes(notes), modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Beim Start: „Update bereit“ mit Installieren / Später. */
@Composable
fun UpdateDialog() {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Updater.checkOnStart(ctx) }
    val rel = Updater.available ?: return
    if (Updater.dismissedTag == rel.tag) return
    val busy = Updater.progress >= 0f
    AlertDialog(
        onDismissRequest = { if (!busy) Updater.dismissedTag = rel.tag },
        title = { Text("Update bereit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val inst = Updater.installedName(ctx)
                Text("Neue Version ${rel.label(inst)} (installiert: $inst)", style = MaterialTheme.typography.titleSmall)
                ReleaseNotes(rel.notes, Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) // ohne-Balken: waagerecht/Sonderfall am Smartphone
                if (busy) LinearProgressIndicator(progress = { Updater.progress }, modifier = Modifier.fillMaxWidth())
                Updater.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
            }
        },
        confirmButton = { TextButton(onClick = { Updater.ask(rel) }, enabled = !busy) { Text("Installieren") } },
        dismissButton = { TextButton(onClick = { Updater.dismissedTag = rel.tag }, enabled = !busy) { Text("Später") } }
    )
}

/**
 * Einmal warnen, dann ohne weiteres Tippen installieren (wie bei anderen Apps außerhalb des Play Stores):
 * „Trotzdem installieren“ lädt die neue Version und Android installiert sie direkt – die App schließt sich dabei kurz.
 */
@Composable
fun UpdateConfirmHost() {
    val ctx = LocalContext.current.applicationContext
    // eigener Bereich, der bleibt, wenn sich Dialoge schließen – Download und Installation laufen weiter
    val scope = rememberCoroutineScope()
    val rel = Updater.confirmFor ?: return
    AlertDialog(
        onDismissRequest = { Updater.confirmFor = null },
        icon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Warning, null, tint = ORANGE) },
        title = { Text("Version ${rel.label(Updater.installedName(ctx))} installieren?") },
        text = {
            Text("Das Update kommt direkt aus den GitHub-Releases, nicht aus dem Play Store – Android prüft es deshalb nicht selbst. " +
                "Installiere nur, wenn du dem Projekt vertraust.\n\nDie App lädt die neue Version und installiert sie sofort. " +
                "Musik stoppt kurz, die App schließt sich und meldet sich danach mit „Musikplayer aktualisiert“. Deine Daten bleiben.")
        },
        confirmButton = { TextButton(onClick = { Updater.confirmFor = null; scope.launch { Updater.install(ctx, rel) } }) { Text("Trotzdem installieren", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { Updater.confirmFor = null }) { Text("Abbrechen") } }
    )
}

/** Optionen → App-Update: Version, automatische Suche an/aus, jetzt suchen, installieren. */
@Composable
fun UpdatePage(onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Store.autoUpdate) }
    val rel = Updater.available
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader(
            "Update", onBack,
            info = "Updates kommen aus den GitHub-Releases. Nach „Installieren“ einmal „Trotzdem installieren“ – dann lädt die App die neue Version und Android installiert sie direkt (ab Android 12 ohne weiteres Tippen). " +
                "Beim ersten Mal fragt Android, ob die App Updates installieren darf („Apps aus dieser Quelle zulassen“). Lässt ein Gerät das stille Update nicht zu, öffnet sich automatisch der normale Installer. " +
                "Deine Daten bleiben erhalten."
        )
        val inst = Updater.installedName(ctx)
        Text("Installiert: Version $inst · Build ${Updater.installedNumber(ctx)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SettingRow(
            Icons.Filled.Autorenew, "Automatisch nach Updates suchen",
            info = "Bei jedem Start schaut die App im Hintergrund nach. Gibt es eine neue Version, erscheint „Update bereit“.",
            onClick = { auto = !auto; Store.setAutoUpdate(ctx, auto) }
        ) { Switch(checked = auto, onCheckedChange = { auto = it; Store.setAutoUpdate(ctx, it) }) }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch { Updater.check(ctx, manual = true) } }, enabled = Updater.progress < 0f) { Text("Jetzt suchen") }
            if (rel != null) Button(onClick = { Updater.ask(rel) }, enabled = Updater.progress < 0f) { Text("Version ${rel.label(inst)} installieren") }
        }
        if (Updater.progress >= 0f) LinearProgressIndicator(progress = { Updater.progress }, modifier = Modifier.fillMaxWidth().padding(16.dp))
        Updater.status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = ORANGE, modifier = Modifier.padding(16.dp)) }
        // Protokoll (Log) von Smartphone und PC herunterladen – zwei Dateien in „Downloads“
        var logBusy by remember { mutableStateOf(false) }
        var logNote by remember { mutableStateOf<String?>(null) }
        SettingRow(
            Icons.Filled.Download, "Protokoll herunterladen",
            sub = logNote ?: (if (Store.pairedDevices.any { Devices.isOnline(it.id) }) "Smartphone + PC" else "Smartphone"),
            info = "Die App schreibt intern mit, was passiert (Start, Verbindung, Synchronisation, Fehler, Abstürze). Ältere Einträge werden nach und nach überschrieben.\n\n" +
                "Herunterladen legt das Protokoll des Smartphones und – wenn der PC erreichbar ist – das des PCs als zwei Dateien in „Downloads“ ab.",
            onClick = {
                if (!logBusy) { logBusy = true; scope.launch { logNote = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppLog.saveBoth(ctx) }; logBusy = false } }
            }
        ) { if (logBusy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        if (rel != null && rel.notes.isNotBlank()) {
            Text("Neu in Version ${rel.label(inst)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            ReleaseNotes(rel.notes, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        // Versionsverlauf: was neu, verbessert, behoben, entfernt wurde (aus der App, Versionsnummern von GitHub)
        val sections = remember { Changelog.bundled(ctx) }
        var versions by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        LaunchedEffect(Unit) { versions = Changelog.versions(ctx) }
        if (sections.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Verlauf", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                for (k in Changelog.Kind.values()) {
                    androidx.compose.material3.Icon(k.icon, null, Modifier.padding(start = 8.dp).size(14.dp), tint = k.color)
                    Text(" " + k.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ChangelogList(sections, versions, inst)
        }
    }
}
