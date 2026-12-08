package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Aufgaben der Gesamtübersicht (gleiche Schlüssel auf PC und Smartphone). */
private val OVERVIEW_ROWS = listOf(
    "ids" to "Klang-IDs", "feel" to "Klangprofile", "genres" to "Genres", "tags" to "Schlagwörter (Abfragen je Interpret/Album)",
    "idcheck" to "Interpret prüfen", "adjust" to "Stille & Lautstärke"
)
private val GREEN = Color(0xFF43A047)

@Composable
private fun OverviewCell(a: org.json.JSONArray?, modifier: Modifier) {
    if (a == null) { Text("–", modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val d = a.optInt(0); val t = a.optInt(1); val run = a.optBoolean(2)
    val done = t > 0 && d >= t && !run
    Text(
        when { done -> "✓ fertig"; t <= 0 -> if (run) "läuft" else "–"; run -> "läuft · $d von $t"; else -> "$d von $t" },
        modifier, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = when { done -> GREEN; run -> ORANGE; else -> MaterialTheme.colorScheme.onSurface }
    )
}

/**
 * Gesamtübersicht: Ist die Bibliothek fertig aufgebaut? Je Aufgabe der Stand an diesem PC und am Smartphone
 * (wenn verbunden), alle 10 s neu gezählt, solange sie zu sehen ist. „Interpret prüfen“ läuft nur am Smartphone.
 */
@Composable
fun PcStatusOverview() {
    var mine by remember { mutableStateOf<JSONObject?>(null) }
    var phone by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            mine = withContext(Dispatchers.Default) { try { PcTasks.overviewJson() } catch (e: Exception) { null } }
            phone = if (PhoneLink.connected) withContext(Dispatchers.IO) { try { PhoneLink.overview() } catch (e: Exception) { null } } else null
            delay(10_000)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        fun fin(o: JSONObject?) = o != null && OVERVIEW_ROWS.all { (k, _) -> o.optJSONArray(k)?.let { it.optInt(1) <= 0 || (it.optInt(0) >= it.optInt(1) && !it.optBoolean(2)) } ?: true }
        val allDone = fin(mine) && (phone == null || fin(phone))
        Text(if (mine == null) "Stand wird gezählt …" else if (allDone) "Alles fertig ✓" else "Stand der Bibliothek",
            style = MaterialTheme.typography.titleMedium, color = if (allDone) GREEN else MaterialTheme.colorScheme.onSurface)
        Row {
            Text("", Modifier.width(200.dp))
            Text("Dieser PC (${mine?.optInt("count") ?: "…"})", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text(if (phone != null) "Smartphone (${phone?.optInt("count")})" else "Smartphone", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        }
        for ((k, label) in OVERVIEW_ROWS) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.width(200.dp))
            OverviewCell(mine?.optJSONArray(k), Modifier.weight(1f))
            OverviewCell(phone?.optJSONArray(k), Modifier.weight(1f))
        }
        if (phone == null) Text("Smartphone nicht verbunden – nur der Stand hier.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Bibliotheksvergleich: welche Lieder nur hier oder nur am Smartphone stehen – nach Grund gruppiert. */
@Composable
fun PcLibCompare() {
    var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Bibliothek vergleichen", style = MaterialTheme.typography.titleMedium)
                Text("Welche Lieder nur an diesem PC oder nur am Smartphone stehen – und warum", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (PcLibCheck.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = ORANGE)
            OutlinedButton(onClick = { PcLibCheck.run() }, enabled = !PcLibCheck.busy && PhoneLink.connected) { Text("Vergleichen") }
        }
        if (!PhoneLink.connected) Text("Dafür muss das Smartphone verbunden sein.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PcLibCheck.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PcLibCheck.result?.let { r ->
            Text("Dieser PC: ${r.pcCount} Lieder · Smartphone: ${r.phoneCount} Lieder · ${r.entries.size} Unterschied${if (r.entries.size == 1) "" else "e"}",
                color = if (r.entries.isEmpty()) GREEN else ORANGE)
            val groups = r.entries.groupBy { (if (it.onPc) "Nur am PC · " else "Nur am Smartphone · ") + it.reason }
            for ((why, list) in groups) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = if (open == why) null else why }.padding(vertical = 6.dp)) {
                    Text(why, Modifier.weight(1f))
                    Text("${list.size}  " + if (open == why) "▲" else "▼", color = ORANGE)
                }
                if (open == why) for (e in list.take(300)) Text(e.rel, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
