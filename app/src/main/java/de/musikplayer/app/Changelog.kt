package de.musikplayer.app

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Versionsverlauf („Was ist neu“). Quelle ist assets/CHANGELOG.md – dieselbe Datei liefert auch den Text der
 * GitHub-Releases (oberster Abschnitt). Aufbau:
 *   ## Update 30 · 29.11.2026
 *   + neu   * verbessert   ! behoben   - entfernt
 */
object Changelog {
    enum class Kind(val label: String, val icon: ImageVector, val color: Color) {
        New("Neu", Icons.Filled.Add, Color(0xFF66BB6A)),
        Better("Verbessert", Icons.Filled.AutoAwesome, ORANGE),
        Fixed("Behoben", Icons.Filled.Build, Color(0xFF64B5F6)),
        Removed("Entfernt", Icons.Filled.Remove, Color(0xFFE57373))
    }
    data class Item(val kind: Kind, val text: String)
    data class Section(val title: String, val items: List<Item>)

    fun parse(md: String): List<Section> {
        val out = ArrayList<Section>()
        var title: String? = null
        var items = ArrayList<Item>()
        for (raw in md.lines()) {
            val l = raw.trim()
            if (l.startsWith("## ")) {
                title?.let { out += Section(it, items) }
                title = l.removePrefix("## ").trim(); items = ArrayList()
                continue
            }
            if (title == null || l.length < 2 || l[1] != ' ') continue
            val k = when (l[0]) { '+' -> Kind.New; '*' -> Kind.Better; '!' -> Kind.Fixed; '-' -> Kind.Removed; else -> null } ?: continue
            items += Item(k, l.substring(2).trim())
        }
        title?.let { out += Section(it, items) }
        return out
    }

    /** Verlauf aus der App selbst (geht auch offline). */
    fun bundled(ctx: Context): List<Section> = try {
        parse(ctx.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() })
    } catch (e: Exception) { emptyList() }

    /** „Update 30“ → Version „1.9“, aus den GitHub-Releases (erste Überschrift im Release-Text). Leer ohne Netz. */
    suspend fun versions(ctx: Context): Map<String, String> = withContext(Dispatchers.IO) {
        val repo = Updater.repo(ctx)
        if (repo.isBlank()) return@withContext emptyMap()
        try {
            val c = URL("https://api.github.com/repos/$repo/releases?per_page=60").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "Musikplayer-App")
            c.connectTimeout = 8000; c.readTimeout = 10000
            try {
                if (c.responseCode != 200) return@withContext emptyMap()
                val arr = JSONArray(c.inputStream.use { String(it.readBytes()) })
                val map = HashMap<String, String>()
                // neueste zuerst: bei mehreren Builds desselben Updates gilt der erste (neueste) Name
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val head = parse(o.optString("body")).firstOrNull()?.title?.substringBefore(" · ")?.trim() ?: continue
                    val name = o.optString("tag_name").removePrefix("v").substringBefore("-build")
                    map.putIfAbsent(head, name)
                }
                map
            } finally { c.disconnect() }
        } catch (e: Exception) { emptyMap() }
    }
}

/** Kompakte Liste eines Abschnitts: farbiges Symbol + eine Zeile je Änderung. */
@Composable
fun ChangeItems(items: List<Changelog.Item>, modifier: Modifier = Modifier) {
    Column(modifier) {
        for (it in items) Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
            Icon(it.kind.icon, it.kind.label, Modifier.padding(top = 2.dp).size(16.dp), tint = it.kind.color)
            Text(it.text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Versionsverlauf zum Aufklappen; der erste Abschnitt ist offen. */
@Composable
fun ChangelogList(sections: List<Changelog.Section>, versions: Map<String, String>, installedName: String) {
    val open = remember { mutableStateMapOf<Int, Boolean>() }
    sections.forEachIndexed { i, s ->
        val upd = s.title.substringBefore(" · ").trim()
        val date = s.title.substringAfter(" · ", "").trim()
        val ver = versions[upd]
        val expanded = open[i] ?: (i == 0)
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { open[i] = !expanded }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (ver != null) "Version $ver" else upd, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (ver != null && ver == installedName) Text("  installiert", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                    }
                    Text(listOfNotNull(if (ver != null) upd else null, date.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // kleine Zähler je Art statt Text
                for (k in Changelog.Kind.values()) {
                    val n = s.items.count { it.kind == k }
                    if (n > 0) Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(k.icon, k.label, Modifier.size(14.dp), tint = k.color)
                        Text("$n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.padding(start = 6.dp))
            }
            AnimatedVisibility(expanded) { ChangeItems(s.items, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) }
        }
    }
}
