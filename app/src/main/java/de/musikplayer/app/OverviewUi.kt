package de.musikplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Aufgaben der Gesamtübersicht (gleiche Schlüssel auf Smartphone und PC). */
private val OVERVIEW_ROWS = listOf(
    "ids" to "Klang-IDs", "feel" to "Klangprofile", "genres" to "Genres", "tags" to "Schlagwörter (Abfragen je Interpret/Album)",
    "idcheck" to "Interpret prüfen", "adjust" to "Stille & Lautstärke"
)

private val GREEN = Color(0xFF43A047)

/** Eine Zelle: ✓ fertig (grün), „läuft · 812 von 1800“ (orange) oder „4890 von 5121“. */
@Composable
private fun OverviewCell(a: org.json.JSONArray?, modifier: Modifier) {
    if (a == null) { Text("–", modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val d = a.optInt(0); val t = a.optInt(1); val run = a.optBoolean(2)
    val done = t > 0 && d >= t && !run
    Text(
        when { done -> "✓ fertig"; t <= 0 -> if (run) "läuft" else "–"; run -> "läuft · $d von $t"; else -> "$d von $t" },
        modifier, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = when { done -> GREEN; run -> ORANGE; else -> MaterialTheme.colorScheme.onSurface }
    )
}

/**
 * Gesamtübersicht: Ist die Bibliothek fertig aufgebaut? Je Aufgabe der Stand hier und am PC (wenn erreichbar),
 * alle 10 s neu gezählt, solange die Übersicht zu sehen ist.
 */
@Composable
fun StatusOverview() {
    val ctx = LocalContext.current.applicationContext
    var mine by remember { mutableStateOf<JSONObject?>(null) }
    var pc by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            mine = withContext(Dispatchers.Default) { try { Analysis.overviewJson(ctx) } catch (e: Exception) { null } }
            pc = withContext(Dispatchers.IO) { try { SyncActivity.pcOverview() } catch (e: Exception) { null } }
            delay(10_000)
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val allDone = mine?.let { m -> OVERVIEW_ROWS.all { (k, _) -> m.optJSONArray(k)?.let { it.optInt(1) <= 0 || (it.optInt(0) >= it.optInt(1) && !it.optBoolean(2)) } ?: true } } == true
        Text(if (mine == null) "Stand wird gezählt …" else if (allDone) "Alles fertig ✓" else "Stand der Bibliothek",
            style = MaterialTheme.typography.titleSmall, color = if (allDone) GREEN else MaterialTheme.colorScheme.onSurface)
        Row {
            Text("", Modifier.weight(1.1f))
            Text("Smartphone (${mine?.optInt("count") ?: "…"})", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text(if (pc != null) "PC (${pc?.optInt("count")})" else "PC", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        for ((k, label) in OVERVIEW_ROWS) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1.1f), style = MaterialTheme.typography.bodySmall)
            OverviewCell(mine?.optJSONArray(k), Modifier.weight(1f))
            OverviewCell(pc?.optJSONArray(k), Modifier.weight(1f))
        }
        if (pc == null) Text("PC nicht erreichbar – nur der Stand hier.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Bibliotheksvergleich mit dem PC: Welche Lieder stehen nur hier oder nur dort – und warum.
 * Das Smartphone schickt seine Liste, der PC vergleicht mit seiner und schickt die Unterschiede zurück.
 */
@Composable
fun LibCompareSection() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var res by remember { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bibliothek vergleichen", style = MaterialTheme.typography.titleSmall)
                Text("Welche Lieder nur hier oder nur am PC stehen – und warum", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (busy) CircularProgressIndicator(Modifier.width(24.dp))
            else OutlinedButton(onClick = {
                busy = true; err = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { try { SyncActivity.libCompare() } catch (e: Exception) { null } }
                    if (r == null) err = "Der PC antwortet nicht – PC-App öffnen und nochmal versuchen." else res = r
                    busy = false
                }
            }) { Text("Vergleichen") }
        }
        err?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        res?.let { r ->
            val a = r.optJSONArray("entries") ?: org.json.JSONArray()
            Text("Smartphone: ${Library.tracks.size} Lieder · PC: ${r.optInt("pc")} Lieder · ${a.length()} Unterschied${if (a.length() == 1) "" else "e"}",
                style = MaterialTheme.typography.bodyMedium, color = if (a.length() == 0) GREEN else ORANGE)
            // nach Grund gruppiert, aufklappbar
            val groups = LinkedHashMap<String, MutableList<Pair<String, Boolean>>>()
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { e -> groups.getOrPut(e.optString("why")) { ArrayList() } += e.optString("rel") to e.optBoolean("pc") }
            for ((why, list) in groups) {
                val onPc = list.first().second
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = if (open == why) null else why }.padding(vertical = 6.dp)) {
                    Text((if (onPc) "Nur am PC · " else "Nur hier · ") + why, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text("${list.size}  " + if (open == why) "▲" else "▼", style = MaterialTheme.typography.labelLarge, color = ORANGE)
                }
                if (open == why) for ((rel, _) in list.take(200)) Text(rel, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
