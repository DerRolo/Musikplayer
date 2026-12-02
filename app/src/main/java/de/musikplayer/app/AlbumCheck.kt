package de.musikplayer.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Album-Prüfung. Sichere Dubletten (gleicher Name, gemeinsamer Einzelinterpret) werden in „Alben“ schon automatisch als ein Album gezeigt.
 * Hier stehen die unsicheren Fälle zur Prüfung: ähnlich geschriebene Namen und Alben mit nur einem Titel. Nichts wird ohne Bestätigung geändert.
 */
object AlbumCheck {
    data class Alb(val artist: String, val name: String, val tracks: List<Track>) {
        val parts: List<String> get() = Names.artistParts(artist)
    }

    private fun key(name: String) = Names.fold(name).filter { it.isLetterOrDigit() }

    /** Alben je (Name, Interpret); gleiche Namen mit gemeinsamem Einzelinterpret werden zu einem Album. */
    fun mergedAlbums(tracks: List<Track>): List<Alb> {
        Names.groupByArtist(tracks)   // Einzelinterpreten bekannt machen
        val raw = tracks.filter { it.albumName.isNotBlank() }.groupBy { it.artist to it.albumName }
        val byName = raw.entries.groupBy { key(it.key.second) }
        val out = ArrayList<Alb>()
        for ((_, group) in byName) {
            // Gruppen mit gemeinsamem Einzelinterpreten zusammenfassen (Union-Find über die Interpretenteile)
            val clusters = ArrayList<MutableList<Map.Entry<Pair<String, String>, List<Track>>>>()
            for (e in group) {
                val p = Names.artistParts(e.key.first).map { Names.fold(it) }.toSet()
                val hit = clusters.filter { c -> c.any { o -> Names.artistParts(o.key.first).map { Names.fold(it) }.any { it in p } } }
                if (hit.isEmpty()) clusters += mutableListOf(e)
                else { val first = hit.first(); first += e; for (o in hit.drop(1)) { first += o; clusters.remove(o) } }
            }
            for (c in clusters) {
                val tr = c.flatMap { it.value }.distinctBy { it.path }
                // Anzeigename: der häufigste Interpret-Eintrag, der Albumname des größten Teils
                val artist = c.maxByOrNull { it.value.size }!!.key.first
                val name = c.maxByOrNull { it.value.size }!!.key.second
                out += Alb(artist, name, tr)
            }
        }
        return out
    }

    private fun lev(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    /** Gruppen ähnlich geschriebener Albumnamen desselben Einzelinterpreten (nicht identisch – die sind schon zusammengeführt). */
    fun similarGroups(albums: List<Alb>): List<List<Alb>> {
        val byArtist = HashMap<String, MutableList<Alb>>()
        for (a in albums) for (p in a.parts) byArtist.getOrPut(Names.fold(p)) { ArrayList() }.add(a)
        val seen = HashSet<Set<String>>()
        val out = ArrayList<List<Alb>>()
        for ((_, list) in byArtist) {
            val used = BooleanArray(list.size)
            for (i in list.indices) {
                if (used[i]) continue
                val g = mutableListOf(list[i]); val ki = key(list[i].name)
                for (j in i + 1 until list.size) {
                    if (used[j]) continue
                    val kj = key(list[j].name)
                    if (ki.length < 4 || kj.length < 4) continue
                    val close = kj.startsWith(ki) || ki.startsWith(kj) || lev(ki, kj) <= (if (maxOf(ki.length, kj.length) > 10) 2 else 1)
                    // oder stark übereinstimmende Titellisten
                    val ta = list[i].tracks.map { Names.fold(it.title) }.toSet(); val tb = list[j].tracks.map { Names.fold(it.title) }.toSet()
                    val overlap = ta.intersect(tb).size
                    if (close || (overlap >= 2 && overlap * 2 >= minOf(ta.size, tb.size))) { g += list[j]; used[j] = true }
                }
                if (g.size > 1) { val sig = g.map { it.artist + "\u0000" + it.name }.toSet(); if (seen.add(sig)) out += g }
            }
        }
        return out.sortedByDescending { it.sumOf { a -> a.tracks.size } }
    }
}

@Composable
fun AlbumCheckPage(vm: MusicViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val albums = remember(vm.tracks) { AlbumCheck.mergedAlbums(vm.tracks) }
    val similar = remember(albums) { AlbumCheck.similarGroups(albums) }
    val singles = remember(albums) { albums.filter { it.tracks.size == 1 }.sortedWith(compareBy({ Names.fold(it.artist) }, { Names.fold(it.name) })) }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Alben prüfen", onBack, info = "Identische Alben (gleicher Name, gemeinsamer Interpret) werden unter „Alben“ schon automatisch als eines gezeigt. " +
            "Hier stehen die unsicheren Fälle: ähnlich geschriebene Namen und Alben mit nur einem Titel. Es ändert sich nichts ohne dein Tippen.")
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LetterChip("Ähnlich · ${similar.size}", tab == 0, true) { tab = 0 }
            LetterChip("Ein Titel · ${singles.size}", tab == 1, true) { tab = 1 }
        }
        Text("${albums.size} Alben insgesamt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (tab == 0) {
            if (similar.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine auffälligen Alben") }
            else ScrollColumn(Modifier.fillMaxSize()) {
                items(similar, key = { g -> g.joinToString("|") { it.artist + it.name } }) { g ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        for (a in g) Text("${a.name} · ${a.artist} · ${a.tracks.size} Lieder", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            // Zusammenführen: alle Lieder bekommen den Namen des größten Albums
                            OutlinedButton(onClick = { val best = g.maxByOrNull { it.tracks.size }!!; vm.renameAlbum(g.flatMap { it.tracks }, best.name) }) {
                                Text("Zu „${g.maxByOrNull { it.tracks.size }!!.name}“ zusammenführen", maxLines = 1)
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        } else {
            if (singles.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine Alben mit nur einem Titel") }
            else ScrollColumn(Modifier.fillMaxSize()) {
                items(singles, key = { it.artist + "\u0000" + it.name }) { a ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text("${a.artist} · ${a.tracks[0].title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        // Album-Zuordnung entfernen (Lied bleibt in der Bibliothek)
                        TextButton(onClick = { vm.removeAlbum(a.tracks) }) { Text("Album lösen") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
