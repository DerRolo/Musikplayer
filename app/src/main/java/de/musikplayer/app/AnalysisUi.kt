package de.musikplayer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Kurzer Stand für den Menüeintrag (eine Zeile). */
fun analysisSubtitle(): String = Analysis.waiting?.takeIf { Analysis.running }
    ?: Analysis.lines().firstOrNull()
    ?: if (Store.bgAnalysis) "Im Hintergrund: an" else "Im Hintergrund: aus"

/** Optionen › Hintergrund-Analyse: Schalter, Pause und Stand von Klang-IDs, Genres und Schlagwörtern. */
@Composable
fun AnalysisPage(onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    var bg by remember { mutableStateOf(Store.bgAnalysis) }
    var charge by remember { mutableStateOf(Store.bgOnlyCharging) }
    // Stände neu zählen (im Hintergrund, alle paar Sekunden – nicht auf dem Haupt-Thread)
    var ids by remember { mutableStateOf(SoundPrints.done to SoundPrints.total) }
    var tags by remember { mutableStateOf(0 to 0) }
    var feels by remember { mutableStateOf(SoundFeels.done to SoundFeels.total) }
    // Stand am PC (wenn erreichbar): für „gemeinsam mit dem PC“
    var pcw by remember { mutableStateOf<org.json.JSONObject?>(null) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            if (SoundPrints.total < 0) try { SoundPrints.count(ctx) } catch (e: Exception) { }
            if (SoundFeels.total < 0) try { SoundFeels.count(ctx) } catch (e: Exception) { }
        }
        while (true) {
            ids = SoundPrints.done to SoundPrints.total
            feels = SoundFeels.done to SoundFeels.total
            pcw = withContext(Dispatchers.IO) { try { SyncActivity.pcWork() } catch (e: Exception) { null } }
            tags = withContext(Dispatchers.Default) { try { Tags.init(ctx); Tags.progress() } catch (e: Exception) { 0 to 0 } }
            delay(3000)
        }
    }
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader(
            "Hintergrund-Analyse", onBack,
            info = "Klang-IDs (sichere Erkennung beim Abgleich), Klangprofile (Tempo, Energie, Helligkeit – für passende Vorschläge), " +
                "Genres und Schlagwörter für die Suche rechnet die App nach und nach aus. Was der PC schon berechnet hat, wird übernommen. " +
                "Gespeichert wird laufend – nach einem Neustart geht es dort weiter.\n\n" +
                "Musik geht immer vor: Die rechenintensiven Klang-IDs pausieren, solange du die App bedienst. " +
                "Ist alles fertig, beendet sich die Analyse von selbst; danach werden nur neue Lieder geprüft."
        )
        SettingRow(
            Icons.Filled.Insights, "Im Hintergrund analysieren",
            sub = if (bg) "Auch bei geschlossener App, mit Fortschritt in der Benachrichtigung" else "Nur, solange die App offen ist",
            info = "An: Die Analyse läuft auch weiter, wenn die App zu ist – mit Fortschritt und Pause-Knopf in der Benachrichtigung. " +
                "Aus: nur bei offener App (spart Akku).",
            onClick = { bg = !bg; Store.setBgAnalysis(ctx, bg); Analysis.settingsChanged(ctx) }
        ) { Switch(checked = bg, onCheckedChange = { bg = it; Store.setBgAnalysis(ctx, it); Analysis.settingsChanged(ctx) }) }
        SettingRow(
            Icons.Filled.BatteryChargingFull, "Nur beim Laden", enabled = bg,
            info = "Bei geschlossener App nur rechnen, wenn das Smartphone am Ladekabel hängt. Bei offener App läuft es wie gewohnt.",
            onClick = { charge = !charge; Store.setBgOnlyCharging(ctx, charge) }
        ) { Switch(checked = charge, enabled = bg, onCheckedChange = { charge = it; Store.setBgOnlyCharging(ctx, it) }) }

        // auf einen Blick: ist alles fertig – hier und am PC?
        StatusOverview()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val w = Analysis.waiting
            Text(
                when {
                    !Analysis.running -> "Gerade nichts zu tun"
                    w != null -> w
                    else -> "Läuft"
                },
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                color = if (Analysis.running && w == null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (Analysis.running) OutlinedButton(onClick = { Analysis.paused = !Analysis.paused }) {
                androidx.compose.material3.Icon(if (Analysis.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null)
                Text(if (Analysis.paused) "  Fortsetzen" else "  Pause")
            } else OutlinedButton(onClick = { Analysis.paused = false; Analysis.kick(ctx) }) { Text("Jetzt prüfen") }
        }

        AnalysisRow("Klang-IDs", ids.first, ids.second,
            if (SoundPrints.running) team(SoundPrints.remaining, SoundPrints.batchTotal, SoundPrints.computedRun, SoundPrints.adoptedRun, pcw?.optJSONObject("sp")) else null)
        AnalysisRow("Klangprofile (Vorschläge)", feels.first, feels.second,
            if (SoundFeels.running && SoundFeels.batchTotal > 0)
                team((SoundFeels.batchTotal - SoundFeels.batchDone).coerceAtLeast(0), SoundFeels.batchTotal, SoundFeels.computedRun, SoundFeels.adoptedRun, pcw?.optJSONObject("sf"))
            else null)
        AnalysisRow(
            "Genres", if (Genres.running) Genres.done else 0, if (Genres.running) Genres.total else 0,
            when {
                !Store.autoGenres -> "Automatisch erkennen ist aus (Optionen › Genres)"
                MusicBrainzGenres.waitingForPc -> "Wartet, solange der PC sucht – MusicBrainz erlaubt 1 Anfrage je Sekunde pro Internetanschluss. Ergebnisse des PCs werden übernommen."
                Genres.running -> Genres.info
                else -> Genres.result ?: "Fertig"
            }
        )
        AnalysisRow("Schlagwörter", tags.first, tags.second, if (MusicBrainzGenres.waitingForPc && Tags.running) "Wartet, solange der PC sucht (gleicher Internetanschluss)" else Tags.info)
        AnalysisRow(
            "Interpret prüfen (MusicBrainz)", IdentityCheck.done, IdentityCheck.total,
            IdentityCheck.info ?: if (IdentityCheck.running) null else "Fertig – Vorschläge unter Aufräumen › Namen & Interpreten übernehmen"
        )
    }
}

/**
 * Stand einer geteilten Aufgabe: Läuft sie auch am PC, der gemeinsame Stand (hier von hinten, PC von vorn; was eines fertig hat,
 * überspringt das andere – „noch etwa“ ist der kleinere Rest), sonst nur der eigene.
 */
private fun team(rem: Int, tot: Int, calc: Int, took: Int, pc: org.json.JSONObject?): String {
    if (pc != null && pc.optBoolean("run")) {
        val left = minOf(rem, pc.optInt("rem"))
        return "Gemeinsam mit dem PC: noch etwa $left von ${maxOf(tot, pc.optInt("tot"))}\n" +
            "Hier (von hinten): $calc berechnet, $took übernommen · PC (von vorn): ${pc.optInt("calc")} berechnet, ${pc.optInt("took")} übernommen"
    }
    return "noch $rem von $tot" + if (took > 0) " · $took vom PC übernommen" else ""
}

/** Eine Analyse: Name, Balken, Zahl und Stand. total ≤ 0 = kein Balken. */
@Composable
private fun AnalysisRow(title: String, done: Int, total: Int, note: String?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (total > 0) Text("$done von $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (total > 0) LinearProgressIndicator(
            progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, color = ORANGE,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
