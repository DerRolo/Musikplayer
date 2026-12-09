package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.produceState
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
import kotlinx.coroutines.withContext

/**
 * Prüfungen fürs Aufräumen am PC – gleiche Regeln wie am Smartphone:
 *  - Namen & Interpreten: Dateiname nach dem Namensvorschlag, erkannter Interpret (Kanal-Namen, „Interpret - Titel“ …) fest übernehmen.
 *    Sicherheit = das Schwächere aus Namensvorschlag (unsicher → 50 %, sonst 97 %) und Interpret-Erkennung.
 *  - Ohne Interpret: Lieder ohne Interpret, nach Ordner.
 *  - Einsortieren: Lieder mit fest zugeordnetem Interpret (am PC oder Handy gesetzt), die nicht im Ordner eines ihrer Interpreten liegen.
 */
object PcNameCheck {
    class C(val t: RTrack, val pc: PcTrack, val newName: String?, val oldArtist: String, val newArtist: String?, val score: Int, val why: String, val taken: Boolean)

    fun isUnknown(a: String) = a.isBlank() || a.equals("Unbekannt", true) || a == "<unknown>" || a.equals("unknown", true)

    fun find(lib: RLibrary): List<C> {
        val pcs = PcLibrary.tracks.associateBy { it.id }
        val known = Identity.Known(PcLibrary.tracks.map { it.artist }.filter { it.isNotBlank() && Identity.stripChannel(it) == null } +
            PcLibrary.tracks.mapNotNull { PcShared.of(it.rel)?.artist })
        val out = ArrayList<C>()
        for (t in lib.tracks) {
            val pc = pcs[t.id] ?: continue
            // Syncthing-Konfliktkopien nicht umbenennen – die gehören unter „Duplikate“ aufgeräumt
            if (pc.fileName.contains(".sync-conflict-", ignoreCase = true)) continue
            val base = pc.fileName.substringBeforeLast('.')
            val manual = !PcShared.of(pc.rel)?.artist.isNullOrBlank()
            val res = if (manual) null else Identity.resolve(pc.artist.ifBlank { null }, pc.title, base, known)
            var newArtist: String? = null
            var artistScore = 100
            var why = ""
            var proposalOnly = false
            if (!manual && !isUnknown(t.artist) && !t.artist.equals(pc.artist.trim(), true)) {
                // die App zeigt schon einen anderen Interpreten (sicher erkannt) – fest übernehmen
                newArtist = t.artist
                val checked = PcShared.checkedArtist(pc.rel)
                artistScore = when {
                    res != null && res.artist.equals(t.artist, true) -> { why = res.reason; res.score }
                    checked != null && checked.first.equals(t.artist, true) -> { why = "Gegenprüfung MusicBrainz"; checked.second }
                    else -> 70
                }
            } else if (res != null && res.score < Identity.SURE && !res.artist.equals(pc.artist.trim(), true)) {
                // nur ein Vorschlag (z. B. Tag „7clouds Christmas Music“, im Namen „Frank Sinatra - …“): zum Prüfen
                newArtist = res.artist; artistScore = res.score; why = res.reason; proposalOnly = true
            }
            // früher fest übernommen, nach heutigen Regeln wohl falsch („God's promise“ aus „God's promise - Speed Up“, „Guitar Cover“,
            // „Fallout 4 Soundtrack“): Rückweg als Vorschlag zum Prüfen – vom ursprünglichen Titel-Tag aus
            val repair = if (manual) Identity.recheckFixed(PcShared.of(pc.rel)?.artist.orEmpty(), pc.artist.ifBlank { null }, pc.title, known) else null
            if (repair != null) { newArtist = repair.artist; artistScore = repair.score; why = repair.reason; proposalOnly = true }
            // Name passend zum neuen Interpreten (sonst bliebe „Frank Sinatra - “ vorn stehen)
            var taken = t.proposalTaken
            // Titel zum neuen Interpreten: aus der Erkennung, sonst „X - Y“ mit dem Interpreten auf einer Seite („Mr. Sandman - The Chordettes“)
            val titleFor = newArtist?.let { a -> repair?.title ?: res?.takeIf { it.artist.equals(a, true) }?.title ?: Identity.titleFor(base, a) }
            val newName = if (newArtist != null && (titleFor != null || proposalOnly)) {
                val n = Names.fileBaseName(Names.clean(titleFor ?: base, newArtist, false))
                if (n.isBlank() || n == base) null else {
                    val f = PcLibrary.fileOf(pc)
                    taken = f?.parentFile?.let { d -> java.io.File(d, n + "." + f.extension).let { it.exists() && !it.path.equals(f.path, true) } } == true
                    n
                }
            } else t.proposal?.takeIf { it != base }
            if (newName == null && newArtist == null) continue
            val nameScore = if (newName == null) 100 else if (Names.unsure(base, newName)) 50 else 97
            out += C(t, pc, newName, pc.artist, newArtist, minOf(nameScore, artistScore), why, taken)
        }
        return out
    }

    /** Lieder ohne Interpret (nur die am PC – zuordnen geht über die gemeinsamen Daten auch fürs Handy). */
    fun unknown(lib: RLibrary): List<RTrack> = lib.tracks.filter { isUnknown(it.artist) }

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').trim()

    /** Liegt die Datei schon im Ordner eines ihrer Interpreten (oder einem Unterordner davon)? */
    fun inArtistTree(rel: String, artist: String): Boolean {
        val parts = Names.artistParts(artist).map { safe(it) }
        return rel.replace('\\', '/').substringBeforeLast('/', "").split('/').any { seg -> parts.any { it.equals(seg, true) } }
    }

    /** (Lied, Interpret, Zielordner) – nur Lieder mit fest zugeordnetem Interpret, wie am Smartphone. */
    fun sortCandidates(): List<Triple<PcTrack, String, String>> = PcLibrary.tracks.mapNotNull { t ->
        val a = PcShared.of(t.rel)?.artist?.ifBlank { null } ?: return@mapNotNull null
        if (isUnknown(a) || inArtistTree(t.rel, a)) null else Triple(t, a, safe(Names.artistParts(a).first()))
    }
}

/** Etikett „97 %“: grün ab 90 (sicher), orange ab 70, sonst rot. */
@Composable
internal fun ScoreTag(score: Int) {
    val c = when { score >= Identity.SURE -> Color(0xFF66BB6A); score >= 70 -> ORANGE; else -> MaterialTheme.colorScheme.error }
    Text("$score %", Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium, color = c)
}

@Composable
private fun SortHead(label: String, col: Int, cur: Int, asc: Boolean, m: Modifier, onClick: (Int) -> Unit) {
    Row(m.clickable { onClick(col) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (cur == col) ORANGE else MaterialTheme.colorScheme.onSurface, maxLines = 1)
        if (cur == col) Icon(if (asc) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, Modifier.size(14.dp), tint = ORANGE)
    }
}

/** Aufräumen › Namen & Interpreten: Tabelle mit Filter Sicher/Prüfen/Alle, Suche, Sortieren über die Spaltenköpfe, Auswahl. */
@Composable
internal fun PcNamesSection(modifier: Modifier) {
    val lib = PhoneLink.library
    var refresh by remember { mutableStateOf(0) }
    val cands by produceState<List<PcNameCheck.C>?>(null, lib, PcShared.tick, refresh) { value = lib?.let { l -> withContext(Dispatchers.Default) { PcNameCheck.find(l) } } }
    var filter by remember { mutableStateOf(0) }   // 0 sicher, 1 prüfen, 2 alle
    var query by remember { mutableStateOf("") }
    var sortCol by remember { mutableStateOf(2) }  // 0 jetzt, 1 neu, 2 Interpret, 3 Sicherheit
    var asc by remember { mutableStateOf(true) }
    var sel by remember { mutableStateOf(setOf<Long>()) }
    var confirm by remember { mutableStateOf<List<PcNameCheck.C>?>(null) }
    val all = cands.orEmpty()
    val sure = all.filter { it.score >= Identity.SURE }
    val shown = remember(all, filter, query, sortCol, asc) {
        val q = Names.fold(query.trim())
        val base = all.filter { c -> when (filter) { 0 -> c.score >= Identity.SURE; 1 -> c.score < Identity.SURE; else -> true } }
            .filter { c -> q.isEmpty() || Names.fold(c.pc.fileName).contains(q) || Names.fold(c.t.artist).contains(q) || Names.fold(c.newName ?: "").contains(q) }
        val cmp: Comparator<PcNameCheck.C> = when (sortCol) {
            0 -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.pc.fileName }
            1 -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.newName ?: it.pc.fileName }
            2 -> compareBy<PcNameCheck.C, String>(String.CASE_INSENSITIVE_ORDER) { it.newArtist ?: it.t.artist }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.pc.fileName }
            else -> compareBy { it.score }
        }
        base.sortedWith(if (asc) cmp else cmp.reversed())
    }
    val shownSure = shown.filter { it.score >= Identity.SURE }
    val chosen = all.filter { it.t.id in sel }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Namen & Interpreten", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { refreshCleanup() }) { Text("Neu prüfen") }
            InfoButton("Namen & Interpreten", "Wie die App Lieder nennt – Dateiname ohne Nummern, Unterstriche usw. – und der erkannte Interpret " +
                "(Kanal-Namen wie „…VEVO“, „Interpret - Titel“, Schreibweisen, Gegenprüfung bei MusicBrainz). In der App gilt das schon; " +
                "die Datei ändert sich erst, wenn du übernimmst.\n\nDie Prozentzahl sagt, wie sicher das ist. Ab 90 % gilt ein Vorschlag als sicher – " +
                "„sichere übernehmen“ nimmt nur diese. Darunter lieber kurz reinhören oder mit ✎ selbst ändern.\n\n" +
                "Umbenannt wird am PC; Playlists, Herzen, Höranzahl und Einstellungen ziehen mit, das Smartphone übernimmt es über den Sync. " +
                "Das gerade laufende Lied wird übersprungen (Windows sperrt die offene Datei).")
        }
        if (cands == null) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE); Text("Wird berechnet …", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        if (all.isEmpty()) { Text("Alle Namen passen schon ✓", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(filter == 0, { filter = 0 }, { Text("Sicher · ${sure.size}") }, leadingIcon = { Icon(Icons.Filled.Verified, null, Modifier.size(16.dp)) })
            FilterChip(filter == 1, { filter = 1 }, { Text("Prüfen · ${all.size - sure.size}") }, leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(16.dp)) })
            FilterChip(filter == 2, { filter = 2 }, { Text("Alle · ${all.size}") }, leadingIcon = { Icon(Icons.Filled.DoneAll, null, Modifier.size(16.dp)) })
            OutlinedTextField(query, { query = it }, Modifier.width(260.dp), singleLine = true, placeholder = { Text("Suchen …") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { confirm = shownSure }, enabled = shownSure.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                Text(if (query.isBlank()) "Alle ${shownSure.size} sicheren übernehmen …" else "${shownSure.size} sichere Treffer übernehmen …")
            }
            OutlinedButton(onClick = { confirm = chosen }, enabled = chosen.isNotEmpty()) { Text("Auswahl übernehmen (${chosen.size}) …") }
            if (sel.isNotEmpty()) TextButton(onClick = { sel = emptySet() }) { Text("Auswahl aufheben") }
        }
        // Tabelle
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(shown.isNotEmpty() && shown.all { it.t.id in sel }, { on -> sel = if (on) sel + shown.map { it.t.id } else sel - shown.map { it.t.id }.toSet() }, Modifier.size(32.dp))
            Spacer(Modifier.width(36.dp))
            val click: (Int) -> Unit = { c -> if (sortCol == c) asc = !asc else { sortCol = c; asc = c != 3 } }
            SortHead("Dateiname jetzt", 0, sortCol, asc, Modifier.weight(3f), click)
            SortHead("Neu", 1, sortCol, asc, Modifier.weight(3f), click)
            SortHead("Interpret", 2, sortCol, asc, Modifier.weight(2f), click)
            SortHead("Sicherheit", 3, sortCol, asc, Modifier.width(90.dp), click)
            Spacer(Modifier.width(72.dp))
        }
        if (shown.isEmpty()) Text("Nichts in dieser Ansicht.", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ScrollColumn(Modifier.weight(1f)) {
            items(shown, key = { it.t.id }) { c ->
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.t.id in sel, { on -> sel = if (on) sel + c.t.id else sel - c.t.id }, Modifier.size(32.dp))
                    PreviewButton(c.t.id, c.t.durationMs)
                    Spacer(Modifier.width(4.dp))
                    Text(c.pc.fileName.substringBeforeLast('.'), Modifier.weight(3f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (c.newName != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    Column(Modifier.weight(3f)) {
                        Text(c.newName ?: "bleibt", maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (c.newName != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (c.taken) Text("Name gibt es schon – wird intern unterschieden", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(2f)) {
                        if (c.newArtist != null) {
                            Text(c.oldArtist.ifBlank { "unbekannt" } + " → " + c.newArtist, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ORANGE)
                            if (c.why.isNotEmpty()) Text(c.why, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else Text(c.t.artist.ifBlank { "–" }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.width(90.dp)) { ScoreTag(c.score) }
                    IconButton(onClick = { openEdit(c.t) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Edit, "Ändern …", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { confirm = listOf(c) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Check, "Übernehmen", tint = ORANGE) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
    confirm?.let { list ->
        val names = list.count { it.newName != null }; val artists = list.count { it.newArtist != null }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (list.size == 1) "Übernehmen?" else "${list.size} Lieder übernehmen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (names > 0) Text("$names Dateien werden umbenannt.")
                    if (artists > 0) Text("$artists Lieder bekommen den erkannten Interpreten fest zugeordnet.")
                    if (list.size == 1) list[0].let { c ->
                        c.newName?.let { Text("${c.pc.fileName.substringBeforeLast('.')}\n→ $it", color = ORANGE) }
                        c.newArtist?.let { Text("Interpret: ${c.oldArtist.ifBlank { "unbekannt" }} → $it", color = ORANGE) }
                    }
                    Text("Playlists, Herzen, Höranzahl und Einstellungen ziehen mit; das Smartphone übernimmt es über den Sync.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    val items = list.map { Triple(it.t.id, it.newName, it.newArtist) }
                    PcBusy.run(if (names > 0) "Namen übernehmen" else "Interpreten übernehmen") { p ->
                        Local.bulk(items, move = false) { d, n -> p(if (d < n) "Dateien werden umbenannt …" else "Musikordner wird neu eingelesen …", d, n) }
                        sel = sel - items.map { it.first }.toSet(); refresh++
                    }
                }) { Text("Übernehmen", color = ORANGE) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } }
        )
    }
}

/** Aufräumen › Ohne Interpret: Ordner mit Liedern ohne Interpret – aufklappen, reinhören, einen Interpreten für alle (oder die markierten) setzen. */
@Composable
internal fun PcUnknownSection(modifier: Modifier) {
    val lib = PhoneLink.library
    val list by produceState<List<RTrack>?>(null, lib) { value = lib?.let { l -> withContext(Dispatchers.Default) { PcNameCheck.unknown(l) } } }
    val artists = remember(lib) { lib?.tracks?.map { it.artist }?.filter { !PcNameCheck.isUnknown(it) }?.distinct()?.sortedBy { Names.fold(it) }.orEmpty() }
    val folders = remember(list) { list.orEmpty().groupBy { it.rel.replace('\\', '/').substringBeforeLast('/', "") }.toList().sortedByDescending { it.second.size } }
    var open by remember { mutableStateOf<String?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ohne Interpret", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            InfoButton("Ohne Interpret", "Lieder, zu denen die App keinen Interpreten kennt – nach Ordner. Ein Interpret für den ganzen Ordner (oder nur die angehakten Lieder) " +
                "wird fest zugeordnet und mit dem Smartphone geteilt; die Datei selbst bleibt. Danach kannst du sie unter „Einsortieren“ in den Interpreten-Ordner schieben.")
        }
        if (list == null) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE); return@Column }
        if (folders.isEmpty()) { Text("Alle Lieder haben einen Interpreten ✓", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Text("${list!!.size} Lieder in ${folders.size} Ordnern", style = MaterialTheme.typography.labelLarge)
        ScrollColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(folders, key = { it.first }) { (dir, tracks) ->
                val isOpen = open == dir
                var input by remember(dir) { mutableStateOf("") }
                var picked by remember(dir) { mutableStateOf(setOf<Long>()) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { open = if (isOpen) null else dir }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = ORANGE)
                        Column(Modifier.weight(1f)) {
                            Text(dir.substringAfterLast('/').ifBlank { "(Musikordner)" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dir.ifBlank { "/" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${tracks.size} Lieder", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isOpen) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(input, { input = it }, Modifier.width(300.dp), singleLine = true, label = { Text("Interpret") })
                            val ids = if (picked.isEmpty()) tracks.map { it.id } else picked.toList()
                            Button(onClick = { PhoneLink.edit("artist", ids, input.trim()); input = ""; picked = emptySet() }, enabled = input.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                                Text(if (picked.isEmpty()) "Allen ${tracks.size} zuordnen" else "${picked.size} markierten zuordnen")
                            }
                        }
                        val q = Names.fold(input.trim())
                        val sugg = if (q.length < 2) emptyList() else artists.filter { Names.fold(it).contains(q) && !it.equals(input.trim(), true) }.take(6)
                        if (sugg.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (a in sugg) FilterChip(false, { input = a }, { Text(a, maxLines = 1) })
                        }
                        for (t in tracks.sortedBy { it.fileName.lowercase() }) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(t.id in picked, { on -> picked = if (on) picked + t.id else picked - t.id }, Modifier.size(32.dp))
                            PreviewButton(t.id, t.durationMs)
                            Text(t.fileName.substringBeforeLast('.').ifBlank { t.title }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(mmss(t.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            IconButton(onClick = { openEdit(t) }, Modifier.size(32.dp)) { Icon(Icons.Filled.Edit, "Bearbeiten …", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

/** Aufräumen › Einsortieren: Lieder mit fest zugeordnetem Interpret in „Musikordner/<Interpret>“ verschieben (Album-Unterordner gibt es dabei nicht). */
@Composable
internal fun PcSortSection(modifier: Modifier) {
    var refresh by remember { mutableStateOf(0) }
    val cands by produceState<List<Triple<PcTrack, String, String>>?>(null, PcLibrary.tracks, PcShared.tick, refresh) { value = withContext(Dispatchers.Default) { PcNameCheck.sortCandidates() } }
    var off by remember { mutableStateOf(setOf<Long>()) }
    var confirm by remember { mutableStateOf(false) }
    val list = cands.orEmpty()
    val chosen = list.filter { it.first.id !in off }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nach Interpret einsortieren", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            InfoButton("Einsortieren", "Lieder, denen du (am PC oder Smartphone) einen Interpreten zugeordnet hast, die aber nicht im Ordner dieses Interpreten liegen, " +
                "kommen nach „Musikordner\\<Interpret>“. Bei mehreren Interpreten in den Ordner des ersten – die App zeigt das Lied trotzdem bei allen. " +
                "Lieder, die schon im Interpreten-Ordner oder einem Unterordner (Album) liegen, bleiben. Playlists und Einstellungen ziehen mit, das Smartphone übernimmt es über den Sync.")
        }
        if (cands == null) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE); return@Column }
        if (list.isEmpty()) { Text("Nichts einzusortieren ✓", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} Lieder", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Button(onClick = { confirm = true }, enabled = chosen.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("${chosen.size} einsortieren …") }
        }
        ScrollColumn(Modifier.weight(1f)) {
            items(list, key = { it.first.id }) { (t, a, folder) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(t.id !in off, { on -> off = if (on) off - t.id else off + t.id }, Modifier.size(32.dp))
                    PreviewButton(t.id, t.durationMs)
                    Column(Modifier.weight(3f)) {
                        Text(t.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.rel.replace('\\', '/').substringBeforeLast('/', "").ifBlank { "(Musikordner)" }, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(a, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("→ $folder", Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = ORANGE)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("${chosen.size} Lieder einsortieren?") },
        text = { Text("Die Dateien werden in den Ordner ihres Interpreten verschoben (neue Ordner werden angelegt). Playlists und Einstellungen ziehen mit.") },
        confirmButton = { TextButton(onClick = {
            confirm = false
            val items = chosen.map { Triple(it.first.id, null as String?, null as String?) }
            PcBusy.run("Einsortieren") { p ->
                Local.bulk(items, move = true) { d, n -> p(if (d < n) "Dateien werden verschoben …" else "Musikordner wird neu eingelesen …", d, n) }
                off = emptySet(); refresh++
            }
        }) { Text("Verschieben", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
    )
}

/** Vorlagen für den Namen-Filter (wie am Smartphone): angeboten, wenn sie in deiner Bibliothek vorkommen. */
private val STRIP_PRESETS = listOf(
    "(Official Video)", "[Official Video]", "(Official Music Video)", "[Official Music Video]",
    "(Official Audio)", "[Official Audio]", "(Lyrics)", "[Lyrics]", "(Lyric Video)", "(Audio)",
    "(HD)", "[HD]", "(HQ)", "[HQ]", "(Video)", "(Music Video)", "(Visualizer)", "(Remastered)"
)

/**
 * Aufräumen › Namen-Filter (wie am Smartphone): Texte, die aus Titeln und Namensvorschlägen entfernt werden. Eine gemeinsame Liste
 * für PC und Smartphone – die zuletzt geänderte gilt auf beiden (auch Löschungen). Nach einer Änderung rechnen die Vorschläge neu.
 */
@Composable
internal fun PcStripSection(modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val tick = PcShared.tick
    val list = PcShared.strip
    var input by remember { mutableStateOf("") }
    val raw = remember(PcLibrary.tracks) { PcLibrary.tracks.map { it.fileName.substringBeforeLast('.') + " " + it.title } }
    fun hits(s: String) = raw.count { it.contains(s, ignoreCase = true) }
    fun examples(s: String) = PcLibrary.tracks.filter { (it.fileName + " " + it.title).contains(s, ignoreCase = true) }.take(3).map { it.fileName }
    fun add(s: String) { val t = s.trim(); if (t.isNotEmpty() && list.none { it.equals(t, true) }) PcShared.setStrip(list + t) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Namen-Filter", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            InfoButton("Namen-Filter", "Texte, die aus Titeln entfernt werden (z. B. Markierungen von YouTube-Downloads wie „(Official Video)“). " +
                "Gilt für die Anzeige und die Namensvorschläge; die Dateien ändern sich erst, wenn du unter „Namen & Interpreten“ übernimmst.\n\n" +
                "PC und Smartphone teilen eine Liste: die zuletzt geänderte gilt auf beiden – auch Löschungen. " +
                "Das andere Gerät übernimmt sie beim nächsten Abgleich der gemeinsamen Daten; „Neu prüfen“ holt sie sofort.")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(input, { input = it }, Modifier.width(360.dp), singleLine = true, label = { Text("Text entfernen") })
            Button(onClick = { add(input); input = "" }, enabled = input.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("Hinzufügen") }
            if (input.isNotBlank()) Text("${hits(input.trim())} Treffer", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ScrollColumn(Modifier.weight(1f)) {
            val found = STRIP_PRESETS.filter { p -> list.none { it.equals(p, true) } && hits(p) > 0 }
            if (found.isNotEmpty()) {
                item { Text("Gefunden in deiner Bibliothek", Modifier.padding(top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE) }
                items(found, key = { "p$it" }) { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p, Modifier.weight(1f))
                        Text("${hits(p)} Treffer", Modifier.width(120.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { add(p) }) { Text("Hinzufügen") }
                    }
                }
            }
            item { Text("Aktive Filter (${list.size})", Modifier.padding(top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE) }
            if (list.isEmpty()) item { Text("Noch keine.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { "s$it" }) { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s)
                        val h = hits(s)
                        Text(if (h == 0) "keine Treffer" else "$h Treffer, z. B.: " + examples(s).joinToString(" | "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { PcShared.setStrip(list - s) }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}
