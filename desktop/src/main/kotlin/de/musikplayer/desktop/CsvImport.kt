package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import java.io.File
import java.text.Normalizer

/**
 * Playlists aus Spotify übernehmen: mit Exportify (exportify.net) als CSV exportieren, hier einlesen.
 * Jede Zeile wird in der Bibliothek gesucht – auch wenn die Lieder umbenannt sind (Titel, Interpret, Dateiname, Länge).
 * Gefundene Lieder werden zur Playlist; Name = Dateiname ohne „.csv“, Unterstriche als Leerzeichen.
 */
object CsvImport {
    class Row(val title: String, val artists: List<String>, val album: String, val durationMs: Long, val uri: String)
    /** Zeile + gefundenes Lied (null = nicht gefunden) + sicher? */
    class Hit(val row: Row, val track: RTrack?, val sure: Boolean)
    class Job(val file: File, name: String, val hits: List<Hit>) {
        var name by mutableStateOf(name)
        var done by mutableStateOf<String?>(null)
        val found get() = hits.count { it.track != null }
    }

    var jobs by mutableStateOf<List<Job>>(emptyList())

    /** Name aus dem Dateinamen: „Etwas_andere_Vibes.csv“ → „Etwas andere Vibes“. */
    fun nameOf(f: File): String = f.nameWithoutExtension.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        .replaceFirstChar { it.uppercase() }

    /** CSV lesen (Anführungszeichen, Kommas und Zeilenumbrüche in Feldern, "" als Anführungszeichen). */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>(); val cell = StringBuilder(); var q = false; var i = 0
        val t = text.removePrefix("﻿")
        while (i < t.length) {
            val c = t[i]
            if (q) {
                if (c == '"') { if (i + 1 < t.length && t[i + 1] == '"') { cell.append('"'); i++ } else q = false } else cell.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row.add(cell.toString()); cell.clear() }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.clear(); if (row.any { it.isNotEmpty() }) rows.add(row); row = ArrayList() }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString()); if (row.any { it.isNotEmpty() }) rows.add(row)
        return rows
    }

    fun read(f: File): List<Row> {
        val all = parseCsv(f.readText(Charsets.UTF_8))
        if (all.isEmpty()) return emptyList()
        val h = all[0].map { it.trim().lowercase() }
        fun col(vararg names: String) = names.firstNotNullOfOrNull { n -> h.indexOf(n).takeIf { it >= 0 } } ?: -1
        val iT = col("track name", "name", "title"); val iA = col("artist name(s)", "artist name", "artist", "artists")
        val iAl = col("album name", "album"); val iD = col("duration (ms)", "duration_ms", "duration"); val iU = col("track uri", "uri", "isrc")
        if (iT < 0) return emptyList()
        val seen = HashSet<String>()
        return all.drop(1).mapNotNull { r ->
            val title = r.getOrNull(iT)?.trim().orEmpty(); if (title.isEmpty()) return@mapNotNull null
            val artists = r.getOrNull(iA).orEmpty().split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }
            val uri = r.getOrNull(iU).orEmpty().ifEmpty { title + "|" + artists.joinToString() }
            // gleiches Lied doppelt in der Liste: nur einmal
            if (!seen.add(uri)) return@mapNotNull null
            Row(title, artists, r.getOrNull(iAl).orEmpty().trim(), r.getOrNull(iD)?.trim()?.toLongOrNull() ?: 0L, uri)
        }
    }

    // ---------- Suche in der Bibliothek ----------

    private fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace('ø', 'o').replace("ß", "ss").replace('&', ' ')
    private fun tokens(s: String): List<String> = fold(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    /** Zusätze, die oft fehlen oder anders heißen: „- Remastered 2016“, „(Original-Version)“, „feat. …“ */
    private val noise = setOf("remastered", "remaster", "version", "original", "edit", "radio", "mix", "feat", "ft", "featuring", "the", "a", "der", "die", "das", "and", "und")
    private fun core(s: String): List<String> {
        val cut = s.replace(Regex("\\s+-\\s+.*(remaster|version|edit|mix|live).*$", RegexOption.IGNORE_CASE), "")
        return tokens(cut).filter { it !in noise && !(it.length == 4 && it.all(Char::isDigit)) }
    }

    /** Passendes Lied suchen: Titel-Wörter müssen im Titel oder Dateinamen stehen, dazu Interpret und/oder Länge. */
    fun match(rows: List<Row>, lib: List<RTrack>): List<Hit> {
        class C(val t: RTrack, val words: Set<String>, val artist: Set<String>)
        val cands = lib.map { t -> C(t, (tokens(t.title) + tokens(t.fileName.substringBeforeLast('.'))).toHashSet(), (tokens(t.artist) + tokens(t.fileName)).toHashSet()) }
        // schneller suchen: nach erstem Titelwort vorsortieren
        val byWord = HashMap<String, MutableList<C>>()
        for (c in cands) for (w in c.words) byWord.getOrPut(w) { ArrayList() }.add(c)
        val used = HashSet<Long>()
        return rows.map { r ->
            val tw = core(r.title).ifEmpty { tokens(r.title) }
            val aw = r.artists.flatMap { tokens(it) }.filter { it !in noise }
            val pool = tw.minByOrNull { byWord[it]?.size ?: 0 }?.let { byWord[it] }.orEmpty()
            var best: C? = null; var bestScore = 0.0
            for (c in pool) {
                val hitT = tw.count { it in c.words }.toDouble() / tw.size
                if (hitT < 1.0) continue
                val hitA = if (aw.isEmpty()) 0.5 else aw.count { it in c.artist }.toDouble() / aw.size
                val dd = if (r.durationMs > 0 && c.t.durationMs > 0) Math.abs(r.durationMs - c.t.durationMs) else Long.MAX_VALUE
                val dur = when { dd <= 3000 -> 1.0; dd <= 8000 -> 0.6; dd == Long.MAX_VALUE -> 0.3; else -> 0.0 }
                // Version im Titel („slowed“, „live“ …) muss zusammenpassen
                val extra = c.words.count { it in setOf("slowed", "live", "acoustic", "reverb", "instrumental", "remix") } -
                    tokens(r.title).count { it in setOf("slowed", "live", "acoustic", "reverb", "instrumental", "remix") }
                val score = hitT * 2 + hitA * 2 + dur * 1.5 - (if (extra != 0) 1.5 else 0.0) - (if (c.t.id in used) 0.5 else 0.0)
                if (score > bestScore) { bestScore = score; best = c }
            }
            // mindestens Titel + (Interpret oder Länge)
            val ok = best != null && bestScore >= 3.0
            if (ok) used += best!!.t.id
            Hit(r, if (ok) best!!.t else null, bestScore >= 4.5)
        }
    }

    fun load(files: List<File>) {
        val lib = PhoneLink.library?.tracks.orEmpty()
        val add = files.mapNotNull { f ->
            try { Job(f, nameOf(f), match(read(f), lib)) } catch (e: Exception) { PhoneLink.message = "${f.name}: ${e.message}"; null }
        }
        jobs = jobs.filter { j -> add.none { it.file == j.file } } + add
    }

    /** Als Playlist anlegen bzw. in die gleichnamige ergänzen. */
    fun create(j: Job) {
        val ids = j.hits.mapNotNull { it.track?.id }.distinct()
        if (ids.isEmpty()) { PhoneLink.message = "Keine Lieder gefunden"; return }
        val existing = PhoneLink.library?.playlists?.firstOrNull { it.name.equals(j.name.trim(), true) && !it.favorites }
        PhoneLink.act("plSet", ids) {
            if (existing != null) put("add", org.json.JSONArray(listOf(existing.id))).put("rem", org.json.JSONArray())
            else put("add", org.json.JSONArray()).put("rem", org.json.JSONArray()).put("new", j.name.trim()).put("audio", false)
        }
        j.done = if (existing != null) "In „${existing.name}“ ergänzt" else "Playlist angelegt"
    }

    fun pickFiles(): List<File> {
        val d = java.awt.FileDialog(null as java.awt.Frame?, "Exportify-CSV wählen", java.awt.FileDialog.LOAD)
        d.isMultipleMode = true
        d.setFilenameFilter { _, n -> n.lowercase().endsWith(".csv") }
        d.file = "*.csv"
        d.isVisible = true
        return d.files?.toList().orEmpty()
    }
}

/** Seite „Import“: Exportify-Link, CSV wählen, je Datei gefunden x von y, Liste aufklappbar, anlegen. */
@Composable
fun ImportScreen() {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Playlists importieren", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            InfoButton(
                "Playlists importieren",
                "1. Auf exportify.net mit Spotify anmelden und die Playlists als CSV exportieren.\n" +
                    "2. Hier „CSV-Dateien wählen“ – mehrere auf einmal gehen.\n" +
                    "3. Die App sucht jedes Lied in deiner Bibliothek, auch wenn es umbenannt ist (Titel, Interpret, Dateiname, Länge). " +
                    "Doppelte Lieder in einer Liste zählen einmal.\n" +
                    "4. „Als Playlist anlegen“ – gibt es schon eine mit dem Namen, werden die Lieder dort ergänzt.\n\n" +
                    "Der Name kommt aus dem Dateinamen (Unterstriche werden Leerzeichen) und lässt sich vorher ändern. Nicht gefundene Lieder siehst du in der Liste."
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { try { java.awt.Desktop.getDesktop().browse(java.net.URI("https://exportify.net")) } catch (e: Exception) { } }) {
                Icon(Icons.Filled.OpenInBrowser, null, Modifier.size(18.dp)); Text("  Exportify öffnen")
            }
            Button(
                onClick = { val f = CsvImport.pickFiles(); if (f.isNotEmpty()) CsvImport.load(f) },
                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
            ) { Icon(Icons.Filled.FileOpen, null, Modifier.size(18.dp)); Text("  CSV-Dateien wählen") }
            val open = CsvImport.jobs.filter { it.done == null && it.found > 0 }
            if (open.size > 1) OutlinedButton(onClick = { open.forEach { CsvImport.create(it) } }) { Text("Alle ${open.size} anlegen", color = ORANGE) }
        }
        if (CsvImport.jobs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Noch keine Datei gewählt", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Column
        }
        ScrollColumn(Modifier.fillMaxSize()) {
            items(CsvImport.jobs, key = { it.file.path }) { j -> ImportCard(j) }
        }
    }
}

@Composable
private fun ImportCard(j: CsvImport.Job) {
    var open by remember { mutableStateOf(false) }
    val total = j.hits.size
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(j.name, { j.name = it }, Modifier.weight(1f), singleLine = true, label = { Text("Name der Playlist") }, enabled = j.done == null)
            Spacer(Modifier.width(12.dp))
            val done = j.done
            if (done != null) Text("✓ $done", color = Color(0xFF66BB6A))
            else Button(onClick = { CsvImport.create(j) }, enabled = j.found > 0, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                Icon(Icons.Filled.PlaylistAdd, null, Modifier.size(18.dp))
                val exists = PhoneLink.library?.playlists?.any { it.name.equals(j.name.trim(), true) } == true
                Text(if (exists) "  Ergänzen" else "  Als Playlist anlegen")
            }
            IconButton(onClick = { CsvImport.jobs = CsvImport.jobs - j }) { Icon(Icons.Filled.Close, "Entfernen") }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${j.found} von $total gefunden", style = MaterialTheme.typography.titleSmall, color = if (j.found == total) Color(0xFF66BB6A) else ORANGE)
            val unsure = j.hits.count { it.track != null && !it.sure }
            if (unsure > 0) Text("  ·  $unsure unsicher", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { open = !open }) { Text(if (open) "Liste zu" else "Liste ansehen"); Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) }
        }
        LinearProgressIndicator(progress = { if (total > 0) j.found.toFloat() / total else 0f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = ORANGE)
        if (open) Column(Modifier.padding(top = 8.dp)) {
            // nicht gefundene zuerst – die interessieren
            for (h in j.hits.sortedBy { if (it.track == null) 0 else if (!it.sure) 1 else 2 }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (h.track == null) "✗" else if (h.sure) "✓" else "?", Modifier.width(22.dp),
                        color = if (h.track == null) MaterialTheme.colorScheme.error else if (h.sure) Color(0xFF66BB6A) else ORANGE, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Text("${h.row.title} – ${h.row.artists.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        h.track?.let { t -> Text("→ ${t.title} · ${t.artist}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Text(fmt(h.row.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
