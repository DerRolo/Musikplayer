package de.musikplayer.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

/** Optionen › Genres: „Erweiterte Textsuche“ – Quellen für die unsichtbaren Schlagwörter einzeln zuschalten. */
@Composable
fun TagsSection() {
    val ctx = LocalContext.current.applicationContext
    @Suppress("UNUSED_VARIABLE") val tick = Tags.tick
    LaunchedEffect(Unit) { Tags.init(ctx) }
    val uri = LocalUriHandler.current
    var guide by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    var key by remember(Tags.lastfmKey) { mutableStateOf(Tags.lastfmKey) }
    var keyErr by remember { mutableStateOf(false) }
    val (na, nb) = Tags.counts()
    val (pd, po) = remember(Tags.tick, Tags.masterOn) { Tags.progress() }
    Text("Erweiterte Textsuche", Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    SettingRow(
        Icons.Filled.Search, "Schlagwörter für die Suche", sub = Tags.info ?: ("$na Interpreten · $nb Alben mit Schlagwörtern" + if (po > 0) " · $pd von $po geprüft" else ""),
        info = "Die App holt im Hintergrund Schlagwörter zu deinen Interpreten und Alben (z. B. „Soundtrack“, „Filmmusik“, den Filmtitel, Stimmungen). " +
            "Du siehst sie nirgends, aber die Suche findet damit Lieder, in deren Namen das Wort nicht vorkommt – auch auf Deutsch (Weltraum = Space). " +
            "Smartphone und PC teilen die Ergebnisse über den Sync-Ordner (mit Schnell-Sync sofort, sonst beim normalen Abgleich) und holen nur, was dem anderen fehlt.",
        onClick = { Tags.setOn("all", !Tags.masterOn) }
    ) { Switch(Tags.masterOn, { Tags.setOn("all", it) }) }
    if (Tags.masterOn) {
        for (s in Tags.SOURCES) {
            val ok = !s.needsKey || Tags.lastfmKey.isNotEmpty()
            SettingRow(null, s.label, sub = s.sub, info = s.info,
                onClick = { if (ok) Tags.setOn(s.id, !Tags.isOn(s.id)) else keyErr = true }) { Switch(Tags.isOn(s.id) && ok, { if (ok) Tags.setOn(s.id, it) else keyErr = true }) }
        }
        OutlinedTextField(
            key, { key = it; keyErr = false }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true,
            isError = keyErr && key.isBlank(),
            label = { Text(if (keyErr && key.isBlank()) "Last.fm-Schlüssel einfügen" else "Last.fm-Schlüssel") }
        )
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { guide = true }) { Text("So bekommst du ihn") }
            TextButton(onClick = { Tags.setLastfmKey(key); keyErr = false }, enabled = key.trim() != Tags.lastfmKey) { Text("Übernehmen") }
            if (Tags.running) TextButton(onClick = { Tags.stop() }) { Text("Stopp") }
        }
        if (!Tags.running) androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { Tags.start() }) { Text("Fehlende holen") }
            TextButton(onClick = { confirmAll = true }) { Text("Alles neu holen …") }
        }
    }
    if (confirmAll) AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text("Alles neu holen?") },
        text = { Text("Alle Interpreten und Alben werden erneut abgefragt. Das dauert bei großen Bibliotheken lange. Vorhandene Schlagwörter und eigene Einträge bleiben erhalten, neue kommen dazu. Bist du sicher?") },
        confirmButton = { Button(onClick = { confirmAll = false; Tags.start(all = true) }) { Text("Ja, alles neu") } },
        dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Abbrechen") } }
    )
    if (guide) AlertDialog(
        onDismissRequest = { guide = false },
        title = { Text("Last.fm-Schlüssel (kostenlos)") },
        text = {
            Text("1. „Seite öffnen“ tippen und bei Last.fm anmelden (oder kostenlos ein Konto anlegen).\n" +
                "2. Auf der Seite „Application name“: Musikplayer, „Application description“: privater Musikplayer – der Rest bleibt leer – „Submit“.\n" +
                "3. Den „API key“ (lange Zeichenfolge) kopieren.\n" +
                "4. Hierher zurück, in das Feld einfügen, „Übernehmen“. Der Schlüssel wird mit dem PC geteilt – dort musst du nichts eintragen.")
        },
        confirmButton = { Button(onClick = { try { uri.openUri("https://www.last.fm/api/account/create") } catch (e: Exception) { } }) { Text("Seite öffnen") } },
        dismissButton = { TextButton(onClick = { guide = false }) { Text("Schließen") } }
    )
}

/** Eigene Schlagwörter für das Album (bzw. den Interpreten) dieses Liedes, durch Komma getrennt. */
@Composable
fun TagsEditDialog(t: Track, onDismiss: () -> Unit) {
    val album = t.albumName.takeIf { it.isNotBlank() && !it.equals(t.artist, true) } ?: ""
    var v by remember { mutableStateOf(Tags.manualOf(t.artist, album).joinToString(", ")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schlagwörter") },
        text = {
            Column {
                Text(if (album.isNotEmpty()) "Für das Album „$album“ – alle Lieder darin werden damit gefunden." else "Für den Interpreten „${t.artist}“ – alle seine Lieder werden damit gefunden.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("z. B. Ip Man, Kampfsport, Film") })
                Text("Nur für die Suche, nirgends sichtbar. Geht automatisch auch an den PC.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { Button(onClick = { Tags.setManual(t.artist, album, v.split(',', ';')); Tags.syncShared(); onDismiss() }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
