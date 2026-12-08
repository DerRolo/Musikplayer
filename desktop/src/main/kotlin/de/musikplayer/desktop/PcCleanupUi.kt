package de.musikplayer.desktop

import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.foundation.background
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
    fun merge(list: List<Combo>): Map<String, String> {
        Preview.release()
        val done = LinkedHashMap<String, String>()
        for (c in list) for (t in c.tracks) {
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
        PcLibrary.rescan { }
        return done
    }

    fun moveBack(map: Map<String, String>) {
        val root = PcLibrary.dir ?: return
        for ((from, to) in map) {
            val src = File(root, to); val dst = File(root, from)
            if (!src.isFile || dst.exists()) continue
            dst.parentFile?.mkdirs()
            if (src.renameTo(dst)) { PcShared.recordMove(to, from); PcMoves.moved(to, from); LocalPlays.rekey(to, from) }
        }
        PcLibrary.rescan { }
    }

    private fun deleteEmpty(d: File) {
        if (!d.isDirectory) return
        d.listFiles()?.filter { it.isDirectory }?.forEach { deleteEmpty(it) }
        if (d.listFiles()?.isEmpty() == true) d.delete()
    }
}

/** Optionen › „Aufräumen“: Alben prüfen und Kombi-Ordner – wie am Smartphone, als Tabellen. */
@Composable
fun PcCleanupPage(modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(0) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, { Text("Alben prüfen") })
            FilterChip(tab == 1, { tab = 1 }, { Text("Kombi-Ordner") })
        }
        if (tab == 0) PcAlbumsSection(Modifier.weight(1f)) else PcCombosSection(Modifier.weight(1f))
    }
}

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
    val singles = data?.first.orEmpty().filter { it.tracks.size == 1 && !AlbumOk.isOk(sKey(it)) }.sortedWith(compareBy({ Names.fold(it.artist) }, { Names.fold(it.name) }))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Ähnlich geschriebene Alben zusammenführen und Alben mit nur einem Titel lösen oder behalten. Entscheidungen werden gemerkt und mit dem Smartphone geteilt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (data == null) { Text("Alben werden verglichen …", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(sub == 0, { sub = 0 }, { Text("Ähnlich · ${similar.size}") })
            FilterChip(sub == 1, { sub = 1 }, { Text("Ein Titel · ${singles.size}") })
            Spacer(Modifier.weight(1f))
            if (sub == 0 && similar.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(similar.map { gKey(it) }) }) { Text("Alle so lassen") }
            if (sub == 1 && singles.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(singles.map { sKey(it) }) }) { Text("Alle behalten") }
        }
        if (sub == 0) LazyColumn(Modifier.weight(1f)) {
            items(similar, key = { g -> g.joinToString("|") { it.artist + "\u0000" + it.name } }) { g ->
                var keep by remember(g) { mutableStateOf(g.indices.maxByOrNull { g[it].tracks.size } ?: 0) }
                val m = remember(g) { PcAlbumCheck.groupMatch(g) }
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Übereinstimmung ${m.percent} % · Name ${m.name} % · gleiche Titel ${m.titles} %", style = MaterialTheme.typography.labelMedium,
                        color = if (m.percent >= 80) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    for ((i, a) in g.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(i == keep, { keep = i })
                        Text(a.name, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(a.artist, Modifier.weight(1.5f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${a.tracks.size} Lieder", Modifier.width(90.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { PhoneLink.edit("album", g.flatMap { it.tracks }.map { it.id }, g[keep].name) }) { Text("Zu „${g[keep].name}“ zusammenführen", maxLines = 1) }
                        TextButton(onClick = { AlbumOk.mark(listOf(gKey(g))) }) { Text("Getrennt lassen") }
                    }
                }
                HorizontalDivider()
            }
        } else LazyColumn(Modifier.weight(1f)) {
            items(singles, key = { it.artist + "\u0000" + it.name }) { a ->
                val t = a.tracks[0]
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.IconButton(onClick = { Preview.toggle(t.id, PcLibrary.byId(t.id) != null, t.durationMs) }) {
                        androidx.compose.material3.Icon(if (Preview.playing?.endsWith(":${t.id}") == true) androidx.compose.material.icons.Icons.Filled.Stop else androidx.compose.material.icons.Icons.Filled.PlayArrow, "Reinhören", tint = ORANGE)
                    }
                    Text(a.name, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${a.artist} · ${t.title}", Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { PhoneLink.edit("album", listOf(t.id), "") }) { Text("Album lösen") }
                    TextButton(onClick = { AlbumOk.mark(listOf(sKey(a))) }) { Text("Behalten") }
                }
                HorizontalDivider()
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
            TextButton(onClick = { PcCombos.moveBack(m); last = null; refresh++ }) { Text("Rückgängig") }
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
        confirmButton = { TextButton(onClick = { confirm = false; last = PcCombos.merge(chosen); refresh++ }) { Text("Auflösen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
    )
}
