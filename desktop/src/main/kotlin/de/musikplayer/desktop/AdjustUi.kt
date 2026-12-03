package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt

private fun secs(ms: Long) = String.format(Locale.GERMANY, "%.1f s", ms / 1000.0)
private fun dbs(v: Double) = String.format(Locale.GERMANY, "%+.1f dB", v)

/**
 * Optionen › „Stille & Lautstärke“: Schalter und Feineinstellung, Stand der Messung und – je Reiter – welche Lieder
 * wirklich angepasst würden (Häkchen = anwenden, ohne Häkchen = dieses Lied nie).
 */
@Composable
fun AdjustPage() {
    PcAdjust.tick
    var sub by remember { mutableStateOf(0) }
    val total = PcLibrary.tracks.size
    val analyzed = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.running) { PcAdjust.analyzedCount() }
    val stale = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.thr) { PcAdjust.staleSilenceCount() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // --- Schalter ---
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(PcAdjust.skipSilence, { PcAdjust.skipSilence = it; PcAdjust.save() })
            Text("Stille am Anfang und Ende überspringen")
            InfoButton("Stille überspringen", "Am PC wird beim Abspielen die Stille vor dem ersten und nach dem letzten Ton übergangen (wie am Handy). Die Dateien bleiben unverändert. Gemessen wird einmal je Lied (unten).")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(PcAdjust.normalize, { PcAdjust.normalize = it; PcAdjust.save() })
            Text("Lautstärke angleichen")
            InfoButton("Lautstärke angleichen", "Leise Lieder werden beim Abspielen angehoben, laute abgesenkt – auf die Ziel-Lautheit (Standard −14 LUFS wie Spotify). Zum Schutz vor Übersteuern wird höchstens bis knapp unter die Vollaussteuerung angehoben. Die Dateien bleiben unverändert.")
        }
        // --- Feineinstellung ---
        Text("Feineinstellung", style = MaterialTheme.typography.titleSmall)
        fun db(thr: Int) = String.format(Locale.GERMANY, "%.0f dB", 20 * log10(thr.coerceAtLeast(1) / 32768.0))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Empfindlichkeit für Stille: ${db(PcAdjust.thr)}", Modifier.width(260.dp))
            Slider(PcAdjust.thr.toFloat(), { PcAdjust.thr = it.roundToInt() }, valueRange = 5f..300f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
            InfoButton("Empfindlichkeit", "Alles leiser als dieser Pegel gilt als Stille. Kleiner = nur echte Stille wird übersprungen. Nach einer Änderung müssen die Lieder neu gemessen werden („Alle neu messen“).")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vorlauf (bleibt vorn): ${PcAdjust.keepMs} ms", Modifier.width(260.dp))
            Slider(PcAdjust.keepMs.toFloat(), { PcAdjust.keepMs = ((it / 50).roundToInt() * 50) }, valueRange = 0f..2000f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nachlauf (bleibt hinten): ${PcAdjust.tailMs} ms", Modifier.width(260.dp))
            Slider(PcAdjust.tailMs.toFloat(), { PcAdjust.tailMs = ((it / 100).roundToInt() * 100) }, valueRange = 0f..3000f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ziel-Lautheit: ${String.format(Locale.GERMANY, "%.0f", PcAdjust.target)} LUFS", Modifier.width(260.dp))
            Slider(PcAdjust.target.toFloat(), { PcAdjust.target = it.roundToInt().toDouble() }, valueRange = -23f..-8f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
        HorizontalDivider()
        // --- Messung ---
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Gemessen: $analyzed von $total" + if (stale > 0) " · $stale mit alter Empfindlichkeit" else "", Modifier.weight(1f))
            if (PcAdjust.running) TextButton(onClick = { PcAdjust.stop() }) { Text("Abbrechen") }
            else {
                TextButton(onClick = { PcAdjust.start(false) }, enabled = PcAdjust.countNew() > 0) { Text("Neue Lieder messen") }
                TextButton(onClick = { PcAdjust.start(true) }) { Text("Alle neu messen") }
            }
        }
        if (PcAdjust.running) {
            LinearProgressIndicator(progress = { if (PcAdjust.batchTotal > 0) PcAdjust.batchDone.toFloat() / PcAdjust.batchTotal else 0f }, modifier = Modifier.fillMaxWidth())
            Text("${PcAdjust.batchDone} von ${PcAdjust.batchTotal} – läuft im Hintergrund, Fortschritt auch in der Glocke", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcAdjust.result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(PcAdjust.autoRun, { PcAdjust.autoRun = it; PcAdjust.save() })
            Text("Neue Lieder automatisch im Hintergrund messen")
        }
        HorizontalDivider()
        // --- Welche Lieder würden angepasst? ---
        val silence = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.thr, PcAdjust.keepMs, PcAdjust.tailMs) { PcAdjust.silenceRows() }
        val loud = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.target) { PcAdjust.loudRows() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(sub == 0, { sub = 0 }, label = { Text("Stille (${silence.size})") })
            FilterChip(sub == 1, { sub = 1 }, label = { Text("Lautstärke (${loud.size})") })
        }
        val rows = if (sub == 0) silence else loud
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (sub == 0) "Diese Lieder würden am Anfang/Ende gekürzt. Häkchen = anwenden." else "Diese Lieder würden lauter/leiser. Häkchen = anwenden.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { if (sub == 0) PcAdjust.setTrim(rows.map { it.t }, true) else PcAdjust.setNorm(rows.map { it.t }, true) }, enabled = rows.isNotEmpty()) { Text("Alle anwenden") }
            TextButton(onClick = { if (sub == 0) PcAdjust.setTrim(rows.map { it.t }, false) else PcAdjust.setNorm(rows.map { it.t }, false) }, enabled = rows.isNotEmpty()) { Text("Keine") }
        }
        if (rows.isEmpty()) Text(if (analyzed == 0) "Noch nichts gemessen – oben „Neue Lieder messen“." else "Nichts zu ändern.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(rows, key = { it.t.rel }) { r ->
                val on = if (sub == 0) PcAdjust.trimOn(r.t) else PcAdjust.normOn(r.t)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { if (sub == 0) PcAdjust.setTrim(listOf(r.t), it) else PcAdjust.setNorm(listOf(r.t), it) })
                    Column(Modifier.weight(1f)) {
                        Text(r.t.title.ifBlank { r.t.fileName }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (sub == 0) "Anfang −${secs(r.headMs)}" + if (r.tailMs > 0) " · Ende −${secs(r.tailMs)}" else ""
                        else "${dbs(r.gainDb ?: 0.0)}  (${String.format(Locale.GERMANY, "%.1f", r.lufs)} → ${String.format(Locale.GERMANY, "%.0f", PcAdjust.target)} LUFS)",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}
