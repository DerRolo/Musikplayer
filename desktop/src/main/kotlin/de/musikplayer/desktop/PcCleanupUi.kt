package de.musikplayer.desktop

import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Kombi-Ordner am PC (wie am Smartphone): Interpreten-Ordner wie „A; B“ direkt im Musikordner; ihre Lieder (samt Album-Unterordnern)
 * wandern in den Ordner des ersten Interpreten. Alles je Lied zieht mit (PcMoves), das Smartphone übernimmt es über den Sync.
 */
object PcCombos {
    class Combo(val dir: File, val target: File, val tracks: List<PcTrack>)

    fun find(): List<Combo> {
        val root = PcLibrary.dir ?: return emptyList()
        Names.groupByArtistOf(PcLibrary.tracks) { it.artist }
        val out = LinkedHashMap<String, Triple<File, File, MutableList<PcTrack>>>()
        for (t in PcLibrary.tracks) {
            val seg = t.rel.replace('\\', '/').substringBefore('/', "").takeIf { it.isNotEmpty() && t.rel.replace('\\', '/').contains('/') } ?: continue
            val parts = Names.artistParts(seg)
            if (parts.size < 2) continue
            val target = File(root, parts.first().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').trim())
            out.getOrPut(seg) { Triple(File(root, seg), target, ArrayList()) }.third += t
        }
        return out.values.map { Combo(it.first, it.second, it.third) }.sortedByDescending { it.tracks.size }
    }

    /** Verschieben; Rückgabe: alt → neu (rel). */
    suspend fun merge(list: List<Combo>, progress: (Int, Int) -> Unit = { _, _ -> }): Map<String, String> {
        Preview.release()
        val done = LinkedHashMap<String, String>()
        val total = list.sumOf { it.tracks.size }; var i = 0
        for (c in list) for (t in c.tracks) {
            if (i++ % 5 == 0) { progress(i, total); kotlinx.coroutines.yield() }
            val f = PcLibrary.fileOf(t) ?: continue
            val sub = f.parentFile.path.removePrefix(c.dir.path).trimStart('/', '\\')
            val dir = if (sub.isEmpty()) c.target else File(c.target, sub)
            dir.mkdirs()
            var to = File(dir, f.name); var n = 2
            while (to.exists()) { to = File(dir, f.nameWithoutExtension + " ($n)." + f.extension); n++ }
            if (!f.renameTo(to)) continue
            File(f.parentFile, f.nameWithoutExtension + ".lrc").takeIf { it.isFile }?.renameTo(File(dir, to.nameWithoutExtension + ".lrc"))
            val newRel = PcLibrary.relOf(to) ?: continue
            PcShared.recordMove(t.rel, newRel); PcMoves.moved(t.rel, newRel); LocalPlays.rekey(t.rel, newRel)
            done[t.rel] = newRel
        }
        for (c in list) deleteEmpty(c.dir)
        progress(total, total)
        PcLibrary.rescanAwait()
        return done
    }

    suspend fun moveBack(map: Map<String, String>, progress: (Int, Int) -> Unit = { _, _ -> }) {
        val root = PcLibrary.dir ?: return
        var i = 0
        for ((from, to) in map) {
            if (i++ % 5 == 0) { progress(i, map.size); kotlinx.coroutines.yield() }
            val src = File(root, to); val dst = File(root, from)
            if (!src.isFile || dst.exists()) continue
            dst.parentFile?.mkdirs()
            if (src.renameTo(dst)) { PcShared.recordMove(to, from); PcMoves.moved(to, from); LocalPlays.rekey(to, from) }
        }
        PcLibrary.rescanAwait()
    }

    private fun deleteEmpty(d: File) {
        if (!d.isDirectory) return
        d.listFiles()?.filter { it.isDirectory }?.forEach { deleteEmpty(it) }
        if (d.listFiles()?.isEmpty() == true) d.delete()
    }
}

/** Ein Bereich im Aufräumen: Symbol, Name, Kurzbeschreibung. */
private class CleanArea(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val tip: String)

private val CLEAN_AREAS = listOf(
    CleanArea(Icons.Filled.DriveFileRenameOutline, "Namen & Interpreten", "Dateinamen bereinigen, erkannten Interpreten fest übernehmen"),
    CleanArea(Icons.Filled.PersonSearch, "Interpret prüfen", "Interpreten bei MusicBrainz gegenprüfen"),
    CleanArea(Icons.Filled.PersonOff, "Ohne Interpret", "Ordner mit Liedern ohne Interpret zuordnen"),
    CleanArea(Icons.Filled.DriveFileMove, "Einsortieren", "Lieder in den Ordner ihres Interpreten verschieben"),
    CleanArea(Icons.Filled.FolderCopy, "Kombi-Ordner", "Ordner wie „A; B“ auflösen"),
    CleanArea(Icons.Filled.Album, "Alben prüfen", "Ähnliche Alben zusammenführen, Alben mit einem Titel"),
    CleanArea(Icons.Filled.ContentCopy, "Duplikate", "Doppelte Lieder finden und aufräumen"),
    CleanArea(Icons.Filled.FilterAlt, "Namen-Filter", "Texte, die aus Namen entfernt werden (mit dem Smartphone geteilt)"),
)

/** „Neu prüfen“: gemeinsame Daten (auch vom Smartphone, z. B. neue Filter-Wörter) und Musikordner neu lesen; danach rechnet alles neu. */
internal fun refreshCleanup() = PcBusy.run("Neu prüfen") { p ->
    p("Gemeinsame Daten werden gelesen …", 0, 0)
    withContext(Dispatchers.IO) { PcShared.reload() }
    p("Musikordner wird neu eingelesen …", 0, 0)
    PcLibrary.rescanAwait()
    PcDupes.scan()
}

/**
 * Optionen › „Aufräumen“: alle Ordnungs-Werkzeuge an einer Stelle (wie am Smartphone unter „Aufräumen“) – links die Bereiche
 * mit der Zahl, wie viel dort zu prüfen ist, rechts der Bereich als Tabelle. Geändert wird nur auf Klick.
 */
@Composable
fun PcCleanupPage(modifier: Modifier = Modifier) {
    var area by remember { mutableStateOf(Prefs.ui("pc.clean", 0).coerceIn(0, CLEAN_AREAS.size - 1)) }
    val lib = PhoneLink.library
    @Suppress("UNUSED_VARIABLE") val okTick = AlbumOk.tick
    // Zahlen je Bereich – im Hintergrund, erscheinen einzeln (null = wird berechnet)
    val namesN by produceState<Int?>(null, lib, PcShared.tick) { value = lib?.let { l -> withContext(Dispatchers.Default) { PcNameCheck.find(l).size } } }
    val idN = remember(PcLibrary.tracks, PcIdentityCheck.tick, PcShared.tick) { PcIdentityCheck.suggestions().size }
    val unknownN by produceState<Int?>(null, lib) { value = lib?.let { l -> withContext(Dispatchers.Default) { PcNameCheck.unknown(l).size } } }
    val sortN by produceState<Int?>(null, PcLibrary.tracks, PcShared.tick) { value = withContext(Dispatchers.Default) { PcNameCheck.sortCandidates().size } }
    val combosN by produceState<Int?>(null, PcLibrary.tracks) { value = withContext(Dispatchers.Default) { PcCombos.find().size } }
    val albumsN by produceState<Int?>(null, lib, AlbumOk.tick) {
        value = lib?.let { l -> withContext(Dispatchers.Default) { PcAlbumCheck.similarGroups(PcAlbumCheck.mergedAlbums(l.tracks)).count { g -> !AlbumOk.isOk(AlbumOk.group(g.map { it.artist to it.name })) } } }
    }
    @Suppress("UNUSED_VARIABLE") val dTick = PcDupes.ignoreTick
    val dupesN = PcDupes.groups?.count { !PcDupes.ignored(it) }
    val counts = listOf(namesN, idN, unknownN, sortN, combosN, albumsN, dupesN, PcShared.strip.size)
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(250.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val open = counts.take(7).count { (it ?: 0) > 0 }
            OutlinedButton(onClick = { refreshCleanup() }, Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Neu prüfen")
            }
            TextButton(onClick = { PcExport.run() }, Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Prüfdaten exportieren")
            }
            Text(
                if (counts.take(6).any { it == null }) "Wird geprüft …" else if (open == 0) "Alles aufgeräumt ✓" else "In $open Bereichen gibt es etwas zu prüfen",
                Modifier.padding(start = 8.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall,
                color = if (open == 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
            )
            for ((i, a) in CLEAN_AREAS.withIndex()) {
                val on = i == area
                val n = counts[i]
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (on) ORANGE.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { area = i; Prefs.setUi("pc.clean", i) }.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(a.icon, null, tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(a.label, color = if (on) ORANGE else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        Text(a.tip, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    when {
                        i == 7 -> Text("${n ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        n == null && i != 6 -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = ORANGE)
                        n == null -> Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        n == 0 -> Icon(Icons.Filled.Check, "nichts zu tun", Modifier.size(18.dp), tint = Color(0xFF66BB6A))
                        else -> Text(n.toString(), Modifier.clip(RoundedCornerShape(50)).background(ORANGE).padding(horizontal = 8.dp, vertical = 1.dp),
                            color = Color.Black, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (area) {
                0 -> PcNamesSection(Modifier.fillMaxSize())
                1 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { IdentityStatus() }
                2 -> PcUnknownSection(Modifier.fillMaxSize())
                3 -> PcSortSection(Modifier.fillMaxSize())
                4 -> PcCombosSection(Modifier.fillMaxSize())
                5 -> PcAlbumsSection(Modifier.fillMaxSize())
                6 -> PcDupesPage(Modifier.fillMaxSize())
                else -> PcStripSection(Modifier.fillMaxSize())
            }
        }
    }
}

internal fun mmss(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/** ▶/■ zum Reinhören (am PC oder vom Handy). */
@Composable
internal fun PreviewButton(id: Long, durationMs: Long) {
    val playing = Preview.playing?.endsWith(":$id") == true
    IconButton(onClick = { Preview.toggle(id, PcLibrary.byId(id) != null, durationMs) }, Modifier.size(32.dp)) {
        Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Reinhören", tint = ORANGE)
    }
}

/** Großer Dialog „Lied bearbeiten“ für ein Lied öffnen (schaltet Bearbeiten ein). */
internal fun openEdit(t: RTrack) { if (!Edit.on) Edit.set(true); Edit.dialog = Edit.Dialog.Track(t) }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PcAlbumsSection(modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val okTick = AlbumOk.tick
    val lib = PhoneLink.library
    val data by produceState<Pair<List<PcAlbumCheck.Alb>, List<List<PcAlbumCheck.Alb>>>?>(null, lib) {
        value = lib?.let { l -> withContext(Dispatchers.Default) { val a = PcAlbumCheck.mergedAlbums(l.tracks); a to PcAlbumCheck.similarGroups(a) } }
    }
    var sub by remember { mutableStateOf(0) }
    fun gKey(g: List<PcAlbumCheck.Alb>) = AlbumOk.group(g.map { it.artist to it.name })
    fun sKey(a: PcAlbumCheck.Alb) = AlbumOk.single(a.artist, a.name)
    val similar = data?.second.orEmpty().filter { !AlbumOk.isOk(gKey(it)) }
    // nur auffällige Alben mit einem Titel („mp3“, „YouTube“, Download-Seite …) – sonst sind es meist ganz normale Alben, von denen du ein Lied hast
    var allSingles by remember { mutableStateOf(false) }
    val singlesAll = data?.first.orEmpty().filter { it.tracks.size == 1 && !AlbumOk.isOk(sKey(it)) }.sortedWith(compareBy({ Names.fold(it.artist) }, { Names.fold(it.name) }))
    val singles = if (allSingles) singlesAll else singlesAll.filter { PcAlbumCheck.oddSingle(it.name) != null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Identische Alben (gleicher Name, gemeinsamer Interpret) zeigt die App schon als eines. Hier stehen die unsicheren Fälle: ähnlich geschriebene Namen " +
            "und auffällige Alben mit einem Titel (Platzhalter wie „mp3“, Spuren von Download-Seiten oder Kanälen) – normale Alben, von denen du nur ein Lied hast, " +
            "nur unter „alle zeigen“. Entscheidungen werden gemerkt und mit dem Smartphone geteilt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (data == null) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE); Text("Alben werden verglichen …", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(sub == 0, { sub = 0 }, { Text("Ähnlich · ${similar.size}") })
            FilterChip(sub == 1, { sub = 1 }, { Text("Ein Titel · ${singles.size}") })
            Text("${data?.first?.size ?: 0} Alben insgesamt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            if (sub == 0 && similar.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(similar.map { gKey(it) }) }) { Text("Alle so lassen") }
            if (sub == 1) TextButton(onClick = { allSingles = !allSingles }) { Text(if (allSingles) "Nur auffällige" else "Alle ${singlesAll.size} zeigen") }
            if (sub == 1 && singles.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(singles.map { sKey(it) }) }) { Text("Alle behalten") }
        }
        if (sub == 0) {
            if (similar.isEmpty()) Text("Keine auffälligen Alben ✓", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(similar, key = { g -> g.joinToString("|") { it.artist + "\u0000" + it.name } }) { g ->
                    var keep by remember(g) { mutableStateOf(g.indices.maxByOrNull { g[it].tracks.size } ?: 0) }
                    var open by remember(g) { mutableStateOf(false) }
                    val m = remember(g) { PcAlbumCheck.groupMatch(g) }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Übereinstimmung ${m.percent} % · Name ${m.name} % · gleiche Titel ${m.titles} %", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                                color = if (m.percent >= 80) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { open = !open }) {
                                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                                Text(if (open) "Titel ausblenden" else "Titel zeigen")
                            }
                        }
                        // die Alben nebeneinander: Cover, Name, Interpret, Titel – das gewählte bleibt
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            for ((i, a) in g.withIndex()) {
                                val on = i == keep
                                Column(
                                    Modifier.width(280.dp).clip(RoundedCornerShape(10.dp))
                                        .background(if (on) ORANGE.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface)
                                        .then(if (on) Modifier.border(2.dp, ORANGE, RoundedCornerShape(10.dp)) else Modifier)
                                        .clickable { keep = i }.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Cover(a.tracks.firstOrNull()?.id, 72)
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(on, { keep = i }, Modifier.size(28.dp))
                                                Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(a.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${a.tracks.size} Lieder · ${mmss(a.tracks.sumOf { it.durationMs })}" + if (on) " · dieser Name bleibt" else "",
                                                style = MaterialTheme.typography.labelSmall, color = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (open) for (t in a.tracks.sortedBy { it.title.lowercase() }) Row(verticalAlignment = Alignment.CenterVertically) {
                                        PreviewButton(t.id, t.durationMs)
                                        Text(t.title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(mmss(t.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { PhoneLink.edit("album", g.flatMap { it.tracks }.map { it.id }, g[keep].name) },
                                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("Zu „${g[keep].name}“ zusammenführen", maxLines = 1) }
                            OutlinedButton(onClick = { AlbumOk.mark(listOf(gKey(g))) }) { Text("Getrennt lassen") }
                        }
                    }
                }
            }
        } else {
            if (singles.isEmpty()) Text(if (allSingles) "Keine Alben mit nur einem Titel ✓" else "Keine auffälligen Alben mit einem Titel ✓", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f)) {
                items(singles, key = { it.artist + "\u0000" + it.name }) { a ->
                    val t = a.tracks[0]
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Cover(t.id, 48)
                        PreviewButton(t.id, t.durationMs)
                        Column(Modifier.weight(1f)) {
                            Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            PcAlbumCheck.oddSingle(a.name)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ORANGE) }
                            Text("${a.artist} · ${t.title} · ${mmss(t.durationMs)}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val lists = lib?.playlists?.filter { p -> t.id in p.trackIds && !p.favorites }?.map { it.name }.orEmpty()
                            if (lists.isNotEmpty()) Text("In: " + lists.take(3).joinToString(", ") + if (lists.size > 3) " +${lists.size - 3}" else "",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(onClick = { openEdit(t) }) { Icon(Icons.Filled.Edit, "Bearbeiten …", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        OutlinedButton(onClick = { PhoneLink.edit("album", listOf(t.id), "") }) { Text("Album lösen") }
                        TextButton(onClick = { AlbumOk.mark(listOf(sKey(a))) }) { Text("Behalten") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}


@Composable
private fun PcCombosSection(modifier: Modifier) {
    var refresh by remember { mutableStateOf(0) }
    val combos by produceState<List<PcCombos.Combo>?>(null, PcLibrary.tracks, refresh) { value = withContext(Dispatchers.Default) { PcCombos.find() } }
    var off by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<Map<String, String>?>(null) }
    val list = combos.orEmpty()
    val chosen = list.filter { it.dir.path !in off }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Ordner wie „A; B“ sind kein eigener Interpret. Ihre Lieder kommen in den Ordner des ersten Interpreten (Album-Unterordner bleiben). " +
            "In der App steht jedes Lied weiter bei allen Interpreten – ohne Kopie. Playlists und Einstellungen ziehen mit, das Smartphone übernimmt es über den Sync.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        last?.let { m -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${m.size} Dateien verschoben", Modifier.weight(1f), color = ORANGE)
            TextButton(onClick = { PcBusy.run("Kombi-Ordner zurückverschieben") { p -> PcCombos.moveBack(m) { d, n -> p("Dateien werden zurückverschoben …", d, n) }; last = null; refresh++ } }) { Text("Rückgängig") }
        } }
        if (combos == null) { Text("Wird gesucht …", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        if (list.isEmpty()) { Text("Keine Kombi-Ordner – alles sauber.", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} Ordner · ${list.sumOf { it.tracks.size }} Lieder", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Button(onClick = { confirm = true }, enabled = chosen.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("${chosen.size} auflösen") }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.dir.path }) { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.dir.path !in off, { on -> off = if (on) off - c.dir.path else off + c.dir.path })
                    Text(c.dir.name, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("→ ${c.target.name}" + if (c.target.isDirectory) " (vorhanden)" else " (neu)", Modifier.weight(2f), color = ORANGE, maxLines = 1)
                    Text("${c.tracks.size} Lieder", Modifier.width(90.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("${chosen.size} Kombi-Ordner auflösen?") },
        text = { Text("${chosen.sumOf { it.tracks.size }} Lieder werden in den Ordner des ersten Interpreten verschoben. Rückgängig ist danach möglich.") },
        confirmButton = { TextButton(onClick = {
            confirm = false
            val sel = chosen
            PcBusy.run("Kombi-Ordner auflösen") { p ->
                last = PcCombos.merge(sel) { d, n -> p(if (d < n) "Dateien werden verschoben …" else "Musikordner wird neu eingelesen …", d, n) }
                refresh++
            }
        }) { Text("Auflösen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
    )
}
