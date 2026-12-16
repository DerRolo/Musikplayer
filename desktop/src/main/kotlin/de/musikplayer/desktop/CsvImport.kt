package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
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
    /** Zeile + gefundenes Lied (null = nicht gefunden) + sicher? + von Hand gewählt / rausgenommen */
    data class Hit(val row: Row, val track: RTrack?, val sure: Boolean, val manual: Boolean = false, val skip: Boolean = false)
    class Job(val file: File, name: String, hits: List<Hit>) {
        var name by mutableStateOf(name)
        var done by mutableStateOf<String?>(null)
        /** Statt eine Playlist mit diesem Namen anzulegen: in diese vorhandene Playlist ergänzen (Kennung), null = nach Namen. */
        var target by mutableStateOf<String?>(null)
        /** Optional: Hersteller (z. B. „Electronic Arts“) – dann wird sie eine Hersteller-Playlist (nur in der Suche, mit „+“ in deine Playlists holbar). */
        var owner by mutableStateOf("")
        val hits = androidx.compose.runtime.mutableStateListOf<Hit>().also { it.addAll(hits) }
        val found get() = hits.count { it.track != null && !it.skip }
        val ratio get() = if (hits.isEmpty()) 0f else found.toFloat() / hits.size
    }

    var jobs by mutableStateOf<List<Job>>(emptyList())
    var busy by mutableStateOf<String?>(null)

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
        .replace('ø', 'o').replace("ß", "ss").replace('&', ' ').replace("'", "").replace("’", "")
    fun tokens(s: String): List<String> = fold(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    /** Füllwörter und Zusätze, die in umbenannten Dateien oft fehlen */
    private val noise = setOf("remastered", "remaster", "version", "original", "edit", "radio", "mix", "feat", "ft", "featuring", "prod",
        "the", "a", "an", "der", "die", "das", "and", "und", "of", "mp3", "official", "video", "audio", "lyrics")
    private val versions = setOf("slowed", "live", "acoustic", "reverb", "instrumental", "remix", "sped", "nightcore", "extended")
    private fun core(s: String): List<String> {
        val cut = s.replace(Regex("\\s+-\\s+.*(remaster|version|edit|mix).*$", RegexOption.IGNORE_CASE), "")
        return tokens(cut).filter { it !in noise && !(it.length == 4 && it.all(Char::isDigit) && it.startsWith("19") || it.length == 4 && it.startsWith("20") && it.all(Char::isDigit)) }
    }

    private class C(val t: RTrack, val words: Set<String>, val artist: Set<String>)

    /**
     * Passendes Lied suchen – Groß/Klein, Interpret und Album im Dateinamen spielen keine Rolle:
     * Alle Titel-Wörter müssen im Titel oder Dateinamen stehen (bei langen Titeln reicht fast alles),
     * dazu zählen Länge (fast gleich = starkes Zeichen) und Interpret. Fassungen (slowed, live …) müssen passen.
     */
    fun match(rows: List<Row>, lib: List<RTrack>): List<Hit> {
        val cands = lib.map { t ->
            val base = t.fileName.substringBeforeLast('.')
            C(t, (tokens(t.title) + tokens(base)).toHashSet(), (tokens(t.artist) + tokens(base)).toHashSet())
        }
        val byWord = HashMap<String, MutableList<C>>()
        for (c in cands) for (w in c.words) byWord.getOrPut(w) { ArrayList() }.add(c)
        val used = HashSet<Long>()
        return rows.map { r -> best(r, byWord, used)?.let { (c, sure) -> used += c.t.id; Hit(r, c.t, sure) } ?: Hit(r, null, false) }
    }

    private fun best(r: Row, byWord: Map<String, List<C>>, used: Set<Long>): Pair<C, Boolean>? {
        val tw = core(r.title).ifEmpty { tokens(r.title) }.distinct()
        if (tw.isEmpty()) return null
        val aw = r.artists.flatMap { tokens(it) }.filter { it !in noise }.toSet()
        val rv = tokens(r.title).filter { it in versions }.toSet()
        // alle Lieder, die mindestens ein Titel-Wort teilen
        val pool = LinkedHashSet<C>()
        for (w in tw) byWord[w]?.let { pool.addAll(it) }
        var best: C? = null; var bestScore = 0.0; var bestFrac = 0.0; var bestDd = Long.MAX_VALUE; var bestArt = false
        for (c in pool) {
            val frac = tw.count { it in c.words }.toDouble() / tw.size
            if (frac < 0.6) continue
            val dd = if (r.durationMs > 0 && c.t.durationMs > 0) Math.abs(r.durationMs - c.t.durationMs) else Long.MAX_VALUE
            val art = aw.isNotEmpty() && aw.any { it in c.artist }
            val cv = c.words.filter { it in versions }.toSet()
            var score = frac * 4
            score += when { dd <= 2000 -> 3.0; dd <= 5000 -> 2.0; dd <= 12000 -> 0.8; dd == Long.MAX_VALUE -> 0.5; else -> -1.0 }
            if (art) score += 1.5
            if (cv != rv) score -= 2.0
            if (c.t.id in used) score -= 0.5
            if (score > bestScore) { bestScore = score; best = c; bestFrac = frac; bestDd = dd; bestArt = art }
        }
        val b = best ?: return null
        // Titel komplett + (Länge fast gleich oder Interpret) = gefunden; sonst nur mit sehr ähnlicher Länge
        val ok = (bestFrac >= 0.999 && (bestDd <= 5000 || bestArt)) || (bestFrac >= 0.75 && bestDd <= 2000)
        if (!ok) return null
        val sure = bestFrac >= 0.999 && bestDd <= 3000
        return b to sure
    }

    /** Für „Selbst zuordnen“: Lieder, die zum Suchtext passen (Titel, Interpret, Dateiname), passende Länge zuerst. */
    fun search(q: String, lib: List<RTrack>, durationMs: Long): List<RTrack> {
        val w = tokens(q)
        if (w.isEmpty()) return emptyList()
        return lib.filter { t -> val all = (tokens(t.title) + tokens(t.artist) + tokens(t.fileName)).toHashSet(); w.all { x -> all.any { it.startsWith(x) } } }
            .sortedBy { if (durationMs > 0) Math.abs(it.durationMs - durationMs) else 0L }.take(60)
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    /** Erst die Bibliothek frisch holen (neue Lieder vom Handy), dann suchen. */
    fun load(files: List<File>) {
        if (files.isEmpty()) return
        scope.launch {
            busy = "Bibliothek wird aktualisiert …"
            // eigener Musikordner (frisch eingelesen) – das Handy braucht es dafür nicht
            PcLibrary.rescan()
            kotlinx.coroutines.delay(300)
            var t = 0
            while (PcLibrary.scanning && t < 600) { kotlinx.coroutines.delay(200); t++ }
            val lib = PhoneLink.library?.tracks.orEmpty()
            val add = ArrayList<Job>()
            for ((i, f) in files.withIndex()) {
                busy = "Suche Lieder … ${i + 1} von ${files.size}: ${nameOf(f)}"
                val j = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    try { Job(f, nameOf(f), match(read(f), lib)) } catch (e: Exception) { null }
                }
                if (j != null) add += j else PhoneLink.message = "${f.name} ließ sich nicht lesen"
            }
            jobs = jobs.filter { j -> add.none { it.file == j.file } } + add
            busy = null
        }
    }

    /** Als Playlist anlegen bzw. in die gleichnamige ergänzen. */
    fun create(j: Job) {
        val ids = j.hits.filter { !it.skip }.mapNotNull { it.track?.id }.distinct()
        if (ids.isEmpty()) { PhoneLink.message = "Keine Lieder gefunden"; return }
        val lists = PhoneLink.library?.playlists.orEmpty()
        val existing = j.target?.let { id -> lists.firstOrNull { it.id == id } } ?: lists.firstOrNull { it.name.equals(j.name.trim(), true) && !it.favorites }
        PhoneLink.act("plSet", ids) {
            if (existing != null) put("add", org.json.JSONArray(listOf(existing.id))).put("rem", org.json.JSONArray())
            else put("add", org.json.JSONArray()).put("rem", org.json.JSONArray()).put("new", j.name.trim()).put("audio", false).put("owner", j.owner.trim())
        }
        j.done = if (existing != null) "In „${existing.name}“ ergänzt (${ids.size})" else "Playlist angelegt (${ids.size} Lieder)"
    }

    fun pickFiles(): List<File> {
        val d = java.awt.FileDialog(null as java.awt.Frame?, "Exportify-CSV wählen", java.awt.FileDialog.LOAD)
        d.isMultipleMode = true
        d.setFilenameFilter { _, n -> n.lowercase().endsWith(".csv") }
        d.file = "*.csv"
        d.isVisible = true
        return d.files?.toList().orEmpty()
    }

    /** Ganzen Ordner wählen: alle CSV-Dateien darin (auch in Unterordnern). */
    fun pickFolder(): List<File> {
        val ch = javax.swing.JFileChooser().apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Ordner mit Exportify-CSVs wählen" }
        if (ch.showOpenDialog(null) != javax.swing.JFileChooser.APPROVE_OPTION) return emptyList()
        return ch.selectedFile?.walkTopDown()?.maxDepth(3)?.filter { it.isFile && it.extension.equals("csv", true) }?.sortedBy { it.name.lowercase() }?.toList().orEmpty()
    }
}

/** Seite „Import“: Exportify-Link, CSV oder Ordner wählen, Übersicht sortierbar, je Playlist prüfen, reinhören, selbst zuordnen, anlegen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportScreen() {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    var sort by remember { mutableStateOf(Prefs.ui("import.sort", 0)) }
    var openJob by remember { mutableStateOf<CsvImport.Job?>(null) }
    var pickFor by remember { mutableStateOf<CsvImport.Job?>(null) }
    pickFor?.let { pj -> PickPlaylistDialog({ pickFor = null }) { id -> pj.target = id; pickFor = null } }
    val oj = openJob
    if (oj != null && oj in CsvImport.jobs) { ImportDetail(oj) { openJob = null }; return }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Playlists importieren", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            InfoButton(
                "Playlists importieren",
                "1. Auf exportify.net mit Spotify anmelden und die Playlists als CSV exportieren.\n" +
                    "2. Hier einzelne CSV-Dateien oder gleich einen ganzen Ordner wählen.\n" +
                    "3. Die App sucht jedes Lied in deiner Bibliothek – Groß/Klein, Interpret und Album im Dateinamen spielen keine Rolle, " +
                    "die Länge hilft. Doppelte Lieder in einer Liste zählen einmal.\n" +
                    "4. Playlist öffnen: reinhören, Nicht-Gefundene selbst zuordnen, Falsches rausnehmen, Namen ändern – dann übernehmen.\n\n" +
                    "Gibt es schon eine Playlist mit dem Namen, werden die Lieder dort ergänzt."
            )
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { try { java.awt.Desktop.getDesktop().browse(java.net.URI("https://exportify.net")) } catch (e: Exception) { } }) {
                Icon(Icons.Filled.OpenInBrowser, null, Modifier.size(18.dp)); Text("  Exportify öffnen")
            }
            Button(onClick = { CsvImport.load(CsvImport.pickFiles()) }, enabled = CsvImport.busy == null,
                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Icon(Icons.Filled.FileOpen, null, Modifier.size(18.dp)); Text("  CSV-Dateien wählen") }
            Button(onClick = { CsvImport.load(CsvImport.pickFolder()) }, enabled = CsvImport.busy == null,
                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp)); Text("  Ganzen Ordner wählen") }
            val open = CsvImport.jobs.filter { it.done == null && it.found > 0 }
            if (open.size > 1) OutlinedButton(onClick = { open.forEach { CsvImport.create(it) } }) { Text("Alle ${open.size} übernehmen", color = ORANGE) }
        }
        CsvImport.busy?.let { b ->
            Text(b, Modifier.padding(horizontal = 20.dp), color = ORANGE, style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), color = ORANGE)
        }
        if (CsvImport.jobs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (CsvImport.busy != null) "" else "Noch keine Datei gewählt", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${CsvImport.jobs.size} Playlists", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            listOf("Meiste gefunden", "Bester Anteil", "Name").forEachIndexed { i, l ->
                androidx.compose.material3.FilterChip(sort == i, { sort = i; Prefs.setUi("import.sort", i) }, { Text(l) }, Modifier.padding(start = 6.dp))
            }
        }
        val list = when (sort) {
            1 -> CsvImport.jobs.sortedByDescending { it.ratio }
            2 -> CsvImport.jobs.sortedBy { it.name.lowercase() }
            else -> CsvImport.jobs.sortedByDescending { it.found }
        }
        ScrollColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.file.path }) { j -> ImportCard(j, { openJob = j }, { pickFor = j }) }
        }
    }
}

/** Übersicht einer Datei: Name, Ziel (neue oder bestehende Playlist), x von y mit Balken, Zuordnen und Übernehmen. */
@Composable
private fun ImportCard(j: CsvImport.Job, onOpen: () -> Unit, onPick: () -> Unit) {
    val total = j.hits.size
    val targetName = j.target?.let { id -> PhoneLink.library?.playlists?.firstOrNull { it.id == id }?.name }
    val existing = targetName ?: PhoneLink.library?.playlists?.firstOrNull { it.name.equals(j.name.trim(), true) }?.name
    val done = j.done
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).clickable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(placeholderColor(j.name)), contentAlignment = Alignment.Center) {
            Text("${(j.ratio * 100).toInt()}%", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(j.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (existing != null) "Ergänzt „$existing“" else "Neue Playlist",
                style = MaterialTheme.typography.bodySmall, color = if (existing != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Column(Modifier.width(260.dp).padding(end = 14.dp)) {
            Text("${j.found} von $total gefunden" + (j.hits.count { it.track != null && !it.sure && !it.manual }.takeIf { it > 0 }?.let { " · $it unsicher" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = if (j.found == total) Color(0xFF66BB6A) else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            LinearProgressIndicator(progress = { j.ratio }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(5.dp).clip(RoundedCornerShape(3.dp)), color = ORANGE)
        }
        if (done != null) Text("✓ $done", color = Color(0xFF66BB6A), style = MaterialTheme.typography.bodySmall)
        else {
            OutlinedButton(onClick = { if (j.target != null) j.target = null else onPick() }) { Text(if (j.target != null) "Lösen" else "Zuordnen", color = ORANGE) }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { CsvImport.create(j) }, enabled = j.found > 0, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                Text(if (existing != null) "Ergänzen" else "Übernehmen")
            }
        }
        IconButton(onClick = { CsvImport.jobs = CsvImport.jobs - j }) { Icon(Icons.Filled.Close, "Entfernen") }
    }
}

/** Eine Playlist prüfen: Name, Filter, jede Zeile mit ▶, Selbst zuordnen, Rausnehmen. */
@Composable
private fun ImportDetail(j: CsvImport.Job, onBack: () -> Unit) {
    var filter by remember { mutableStateOf(0) } // 0 alle, 1 nicht gefunden, 2 unsicher, 3 gefunden
    var assign by remember { mutableStateOf<Int?>(null) }
    var pickList by remember { mutableStateOf(false) }
    val targetName = j.target?.let { id -> PhoneLink.library?.playlists?.firstOrNull { it.id == id }?.name }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (targetName != null) OutlinedTextField(targetName, { }, Modifier.weight(1f), singleLine = true, readOnly = true, label = { Text("Wird ergänzt in Playlist") }, enabled = j.done == null)
            else OutlinedTextField(j.name, { j.name = it }, Modifier.weight(1f), singleLine = true, label = { Text("Name der Playlist") }, enabled = j.done == null)
            // Hersteller (optional): z. B. „Need for Speed Underground 2“ von „Electronic Arts“ – steht dann nur in der Suche
            if (targetName == null) {
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(j.owner, { j.owner = it }, Modifier.width(260.dp), singleLine = true, label = { Text("Hersteller (optional)") }, enabled = j.done == null)
            }
            if (j.done == null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { if (targetName != null) j.target = null else pickList = true }) { Text(if (targetName != null) "Lösen" else "Zuordnen", color = ORANGE) }
            }
            Spacer(Modifier.width(12.dp))
            val done = j.done
            if (done != null) Text("✓ $done", color = Color(0xFF66BB6A))
            else Button(onClick = { CsvImport.create(j) }, enabled = j.found > 0, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                Icon(Icons.Filled.PlaylistAdd, null, Modifier.size(18.dp)); Text("  ${j.found} Lieder übernehmen")
            }
        }
        val miss = j.hits.count { it.track == null }
        val unsure = j.hits.count { it.track != null && !it.sure && !it.manual }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Alle · ${j.hits.size}", "Nicht gefunden · $miss", "Unsicher · $unsure", "Gefunden · ${j.found}").forEachIndexed { i, l ->
                androidx.compose.material3.FilterChip(filter == i, { filter = i }, { Text(l) })
            }
        }
        val shown = j.hits.withIndex().filter { (_, h) ->
            when (filter) { 1 -> h.track == null; 2 -> h.track != null && !h.sure && !h.manual; 3 -> h.track != null && !h.skip; else -> true }
        }
        ScrollColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.index }) { (i, h) -> ImportRow(h, onAssign = { assign = i }, onSkip = { j.hits[i] = h.copy(skip = !h.skip) }) }
        }
    }
    if (pickList) PickPlaylistDialog({ pickList = false }) { id -> j.target = id; pickList = false }
    assign?.let { i ->
        val h = j.hits.getOrNull(i)
        if (h != null) AssignDialog(h, { assign = null }) { t -> j.hits[i] = h.copy(track = t, sure = true, manual = true, skip = false); assign = null }
    }
}

@Composable
private fun ImportRow(h: CsvImport.Hit, onAssign: () -> Unit, onSkip: () -> Unit) {
    val t = h.track
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onAssign).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            when { h.skip -> "–"; t == null -> "✗"; h.manual -> "✎"; h.sure -> "✓"; else -> "?" }, Modifier.width(24.dp), fontWeight = FontWeight.Bold,
            color = when { h.skip -> MaterialTheme.colorScheme.onSurfaceVariant; t == null -> MaterialTheme.colorScheme.error; h.sure || h.manual -> Color(0xFF66BB6A); else -> ORANGE }
        )
        if (t != null) Box(Modifier.size(40.dp)) {
            Cover(t.id, 40)
            val on = Preview.playing == "pc:" + t.id
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.45f)).clickable { Preview.toggle(t.id, true, t.durationMs) },
                contentAlignment = Alignment.Center) { Icon(if (on) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Reinhören", tint = Color.White) }
        } else Box(Modifier.size(40.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text("${h.row.title} – ${h.row.artists.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (h.skip) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified)
            Text(
                if (t != null) "→ ${t.title} · ${t.artist} · ${fmt(t.durationMs)}" else "Nicht gefunden – anklicken zum Selbst-Zuordnen",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(fmt(h.row.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onAssign) { Text(if (t == null) "Zuordnen" else "Ändern", color = ORANGE) }
        if (t != null) TextButton(onClick = onSkip) { Text(if (h.skip) "Wieder rein" else "Raus") }
    }
}

/** Selbst zuordnen: in der Bibliothek suchen (vorbelegt mit dem Titel), reinhören, anklicken. */
@Composable
private fun AssignDialog(h: CsvImport.Hit, onDismiss: () -> Unit, onPick: (RTrack) -> Unit) {
    var q by remember { mutableStateOf(h.row.title) }
    val lib = PhoneLink.library?.tracks.orEmpty()
    val res = remember(q, lib) { CsvImport.search(q, lib, h.row.durationMs) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zuordnen: ${h.row.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(600.dp)) {
                Text("${h.row.artists.joinToString(", ")} · ${fmt(h.row.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Titel, Interpret oder Dateiname") })
                if (res.isEmpty()) Text("Nichts gefunden – weniger Wörter versuchen", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollColumn(Modifier.fillMaxWidth().height(380.dp)) {
                    items(res, key = { it.id }) { t ->
                        val on = Preview.playing == "pc:" + t.id
                        val dd = if (h.row.durationMs > 0) Math.abs(t.durationMs - h.row.durationMs) else Long.MAX_VALUE
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { Preview.stop(); onPick(t) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { Preview.toggle(t.id, true, t.durationMs) }) { Icon(if (on) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Reinhören", tint = ORANGE) }
                            Column(Modifier.weight(1f)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${t.artist} · ${t.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(fmt(t.durationMs), style = MaterialTheme.typography.bodySmall, color = if (dd <= 3000) Color(0xFF66BB6A) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { Preview.stop(); onDismiss() }) { Text("Abbrechen") } }
    )
}

/** „Zuordnen“: eine vorhandene Playlist wählen, in die ergänzt wird (statt den Namen der CSV zu übernehmen). */
@Composable
private fun PickPlaylistDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val all = PhoneLink.library?.playlists.orEmpty().sortedBy { it.name.lowercase() }
    val shown = remember(q, all) { all.filter { q.isBlank() || it.name.contains(q, true) } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("In welche Playlist ergänzen?") },
        text = {
            Column(Modifier.width(480.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Playlist suchen") })
                if (all.isEmpty()) Text("Keine Playlists gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollColumn(Modifier.fillMaxWidth().height(340.dp)) {
                    items(shown, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(p.id) }.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.trackIds.size}" + if (p.audio) " · Hörbuch" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
