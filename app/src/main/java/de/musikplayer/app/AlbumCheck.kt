package de.musikplayer.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.ui.draw.clip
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
    /**
     * Album mit einem Titel, das verdächtig aussieht (sonst sind das ganz normale Alben, von denen du nur ein Lied hast):
     * Platzhalter statt Albumname („mp3“, „Unknown“, „YouTube“), Spuren von Download-Seiten oder Kanälen
     * („yt1s.com“, „VEVO“, „Lyric Video“). Rückgabe: Grund, null = unauffällig. („A / B“ ist meist eine echte Single mit B-Seite – zählt nicht.)
     */
    fun oddSingle(album: String): String? {
        val a = album.trim()
        if (a.isEmpty()) return null
        if (Regex("(?i)^(mp3|m4a|wav|flac|ogg|aac|opus|audio|music|musik|youtube|yt|downloads?|unknown( album)?|unbekannt(es album)?|untitled|no album|kein album|album|single|tracks?|new|neu|various( artists)?|<unknown>)$").matches(a)) return "Platzhalter statt Albumname"
        if (Regex("(?i)youtube|vevo|yt1s|ytmp3|y2mate|savefrom|\\.(com|net|org|cc|to)\\b|\\.(mp3|m4a|wav)\\b|- topic\\b|lyric video|official (music )?video|official audio").containsMatchIn(a)) return "Spur eines Downloads/Kanals im Albumnamen"
        return null
    }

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

    private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10, "xi" to 11, "xii" to 12)
    private val SERIES_WORDS = setOf("vol", "volume", "teil", "part", "pt", "cd", "disc", "disk", "episode", "folge", "band", "chapter", "kapitel", "no", "nr")

    /**
     * Zählmarken im Albumnamen: Zahlen („2“), römische Zahlen („II“) und Wörter wie Volume/Teil/Part/CD/Folge.
     * Unterscheiden sich zwei Namen darin, sind es verschiedene Alben (Vol. 1 ≠ Vol. 2) – nie zum Zusammenführen vorschlagen.
     * Jahreszahlen (1900–2099) zählen nicht (z. B. „Remastered 2011“).
     */
    fun seriesMarks(name: String): List<String> {
        val words = Names.fold(name).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        for ((i, w) in words.withIndex()) {
            val n = w.toIntOrNull()
            when {
                n != null && n in 1900..2099 -> {}
                n != null -> out += "#$n"
                w in ROMAN && (words.size > 1) && (i > 0) -> out += "#${ROMAN[w]}"
                else -> {
                    // „vol2“, „part3“, „cd2“
                    val m = Regex("^([a-z]+)(\\d+)$").find(w)
                    if (m != null && m.groupValues[1] in SERIES_WORDS) out += "#${m.groupValues[2].toInt()}"
                }
            }
        }
        return out
    }

    /** Wie gut passen zwei Alben zusammen (0–100): Namensähnlichkeit und gemeinsame Titel. */
    class Match(val percent: Int, val name: Int, val titles: Int)

    fun match(a: Alb, b: Alb): Match {
        val ka = key(a.name); val kb = key(b.name)
        val maxLen = maxOf(ka.length, kb.length).coerceAtLeast(1)
        val nameSim = (100 * (1.0 - lev(ka, kb).toDouble() / maxLen)).toInt().coerceIn(0, 100)
        val ta = a.tracks.map { Names.fold(it.title) }.toSet(); val tb = b.tracks.map { Names.fold(it.title) }.toSet()
        val overlap = if (ta.isEmpty() || tb.isEmpty()) 0 else (100 * ta.intersect(tb).size / minOf(ta.size, tb.size))
        return Match(((nameSim * 6 + overlap * 4) / 10), nameSim, overlap)
    }

    /** Übereinstimmung einer Gruppe: schlechtester Wert gegenüber dem größten Album. */
    fun groupMatch(g: List<Alb>): Match {
        val best = g.maxByOrNull { it.tracks.size }!!
        val ms = g.filter { it !== best }.map { match(best, it) }
        return ms.minByOrNull { it.percent } ?: Match(100, 100, 100)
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
                    // Volume/Teil/römische Zahlen unterscheiden sich = verschiedene Alben
                    if (seriesMarks(list[i].name) != seriesMarks(list[j].name)) continue
                    val close = kj.startsWith(ki) || ki.startsWith(kj) || lev(ki, kj) <= (if (maxOf(ki.length, kj.length) > 10) 2 else 1)
                    // oder stark übereinstimmende Titellisten
                    val ta = list[i].tracks.map { Names.fold(it.title) }.toSet(); val tb = list[j].tracks.map { Names.fold(it.title) }.toSet()
                    val overlap = ta.intersect(tb).size
                    if (close || (overlap >= 2 && overlap * 2 >= minOf(ta.size, tb.size))) { g += list[j]; used[j] = true }
                }
                if (g.size > 1) { val sig = g.map { it.artist + "\u0000" + it.name }.toSet(); if (seen.add(sig)) out += g }
            }
        }
        return out.sortedByDescending { groupMatch(it).percent }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun AlbumCheckPage(vm: MusicViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Entscheidungen bleiben (AlbumOk: gespeichert und mit dem PC geteilt)
    @Suppress("UNUSED_VARIABLE") val okTick = AlbumOk.tick
    fun gKey(g: List<AlbumCheck.Alb>) = AlbumOk.group(g.map { it.artist to it.name })
    fun sKey(a: AlbumCheck.Alb) = AlbumOk.single(a.artist, a.name)
    // Ergebnis zwischengespeichert: beim Zurückgehen sofort da; gerechnet wird nur nach Änderungen an der Bibliothek
    val data by androidx.compose.runtime.produceState(vm.albumCheckCached(), vm.tracks) { value = vm.albumCheckData() }
    val albums = data?.first ?: emptyList()
    val similarAll = data?.second ?: emptyList()
    val similar = similarAll.filter { !AlbumOk.isOk(gKey(it)) }
    val loadingA = data == null
    var single by rememberSaveable { mutableStateOf(false) }   // Einzelansicht: eine Karte nach der anderen, links/rechts wischen
    // nur auffällige Alben mit einem Titel („mp3“, „YouTube“, Download-Seite …) – sonst sind es meist ganz normale Alben, von denen du ein Lied hast
    var allSingles by rememberSaveable { mutableStateOf(false) }
    val singlesAll = remember(albums, okTick) { albums.filter { it.tracks.size == 1 && !AlbumOk.isOk(sKey(it)) }.sortedWith(compareBy({ Names.fold(it.artist) }, { Names.fold(it.name) })) }
    val singles = remember(singlesAll, allSingles) { if (allSingles) singlesAll else singlesAll.filter { AlbumCheck.oddSingle(it.name) != null } }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Alben prüfen", onBack, info = "Identische Alben (gleicher Name, gemeinsamer Interpret) werden unter „Alben“ schon automatisch als eines gezeigt. " +
            "Hier stehen die unsicheren Fälle: ähnlich geschriebene Namen und auffällige Alben mit nur einem Titel (Platzhalter wie „mp3“ oder „Unknown“, Spuren von Download-Seiten oder Kanälen). " +
            "Normale Alben, von denen du nur ein Lied hast, stehen nur unter „alle zeigen“. Es ändert sich nichts ohne dein Tippen.") { ViewToggle(listOf(VIEW_SINGLE, VIEW_LIST), if (single) 0 else 1) { single = it == 0 } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LetterChip("Ähnlich · ${if (loadingA) "…" else similar.size.toString()}", tab == 0, true) { tab = 0 }
            LetterChip("Ein Titel · ${singles.size}", tab == 1, true) { tab = 1 }
            Spacer(Modifier.weight(1f))
            // alle gezeigten so lassen – wird gemerkt und nicht wieder vorgeschlagen
            if (tab == 0 && similar.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(similar.map { gKey(it) }) }) { Text("Alle so lassen") }
            if (tab == 1 && singles.isNotEmpty()) TextButton(onClick = { AlbumOk.mark(singles.map { sKey(it) }) }) { Text("Alle behalten") }
        }
        if (loadingA) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), color = ORANGE)
            Text("Alben werden verglichen – Ergebnisse erscheinen gleich …", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${albums.size} Alben insgesamt", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tab == 1) TextButton(onClick = { allSingles = !allSingles }) { Text(if (allSingles) "Nur auffällige" else "Alle ${singlesAll.size} zeigen") }
        }
        if (tab == 0) {
            if (similar.isEmpty()) { if (!loadingA) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine auffälligen Alben") } }
            else if (single) {
                val list = similar
                val pager = androidx.compose.foundation.pager.rememberPagerState { list.size }
                if (list.isNotEmpty()) {
                    Text("Gruppe ${(pager.currentPage + 1).coerceAtMost(list.size)} von ${list.size} – zum Weiterblättern wischen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
                    androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize(), key = { i -> list[i].joinToString("|") { it.artist + it.name } }) { i ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            SimilarCard(vm, list[i], swipe = false) { AlbumOk.mark(listOf(gKey(list[i]))) }
                        }
                    }
                }
            }
            else ScrollColumn(Modifier.fillMaxSize()) {
                items(similar, key = { g -> g.joinToString("|") { it.artist + it.name } }) { g ->
                    SimilarCard(vm, g) { AlbumOk.mark(listOf(gKey(g))) }
                    HorizontalDivider()
                }
            }
        } else {
            if (singles.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (allSingles) "Keine Alben mit nur einem Titel" else "Keine auffälligen Alben mit einem Titel ✓") }
            else if (single) {
                val list = singles
                val pager = androidx.compose.foundation.pager.rememberPagerState { list.size }
                if (list.isNotEmpty()) {
                    Text("Album ${(pager.currentPage + 1).coerceAtMost(list.size)} von ${list.size} – zum Weiterblättern wischen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
                    androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize(), key = { i -> list[i].artist + "\u0000" + list[i].name }) { i ->
                        val a = list[i]
                        Column(
                            Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Cover(a.tracks.take(1), a.name, Modifier.size(180.dp).clip(RoundedCornerShape(12.dp)), sizePx = 384)
                            Text(a.name, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Text("${a.artist} · ${a.tracks[0].title}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Text((AlbumCheck.oddSingle(a.name) ?: "Album mit nur 1 Titel") + " · ${formatDuration(a.tracks[0].durationMs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val lists = vm.playlists.filter { a.tracks[0].path in it.trackPaths }.map { it.name }
                            if (lists.isNotEmpty()) Text("In: " + lists.take(3).joinToString(", ") + if (lists.size > 3) " +${lists.size - 3}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val playing = vm.isPlaying && vm.playingTrackId == a.tracks[0].id
                            OutlinedButton(onClick = { vm.previewToggle(a.tracks[0]) }) {
                                Icon(if (playing) androidx.compose.material.icons.Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                                Text(if (playing) "  Stopp" else "  Anhören")
                            }
                            androidx.compose.material3.Button(onClick = { vm.removeAlbum(a.tracks) }, Modifier.fillMaxWidth()) { Text("Album lösen") }
                            TextButton(onClick = { AlbumOk.mark(listOf(sKey(a))) }, Modifier.fillMaxWidth()) { Text("Album behalten") }
                        }
                    }
                }
            }
            else ScrollColumn(Modifier.fillMaxSize()) {
                items(singles, key = { it.artist + "\u0000" + it.name }) { a ->
                    SwipeChoice(rightLabel = "Album behalten", leftLabel = "Album lösen",
                        onRight = { AlbumOk.mark(listOf(sKey(a))) }, onLeft = { vm.removeAlbum(a.tracks) }) {
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Cover(a.tracks.take(1), a.name, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), sizePx = 128)
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                Text("${a.artist} · ${a.tracks[0].title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Text((AlbumCheck.oddSingle(a.name) ?: "Album mit nur 1 Titel") + " · nach links wischen: Album lösen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.previewToggle(a.tracks[0]) }) {
                                Icon(if (vm.isPlaying && vm.playingTrackId == a.tracks[0].id) androidx.compose.material.icons.Icons.Filled.Pause else Icons.Filled.PlayArrow, "Hörprobe", tint = ORANGE, modifier = Modifier.size(30.dp))
                            }
                            TextButton(onClick = { vm.removeAlbum(a.tracks) }) { Text("Lösen") }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Eine Gruppe ähnlicher Alben nebeneinander: Cover, Titelzahl, aufklappbare Titel, Übereinstimmung – du wählst, welcher Name bleibt. */
@Composable
private fun SimilarCard(vm: MusicViewModel, g: List<AlbumCheck.Alb>, swipe: Boolean = true, onDismiss: () -> Unit) {
    var keep by remember(g) { mutableIntStateOf(g.indices.maxByOrNull { g[it].tracks.size } ?: 0) }
    var open by remember(g) { mutableStateOf(setOf<Int>()) }
    val m = remember(g) { AlbumCheck.groupMatch(g) }
    SwipeChoice(enabled = swipe, rightLabel = "Getrennt lassen", leftLabel = "Zusammenführen", onRight = onDismiss, onLeft = { vm.renameAlbum(g.flatMap { it.tracks }, g[keep].name) }) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Übereinstimmung ${m.percent} % · Name ${m.name} % · gleiche Titel ${m.titles} %",
            style = MaterialTheme.typography.labelMedium,
            color = if (m.percent >= 80) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
        )
        for ((i, a) in g.withIndex()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (i == keep) ORANGE.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = i == keep, onClick = { keep = i })
                    Cover(a.tracks.take(4), a.name, Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)), sizePx = 128)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text("${a.artist} · ${a.tracks.size} Lieder" + if (i == keep) " · dieser Name bleibt" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    IconButton(onClick = { open = if (i in open) open - i else open + i }) { Icon(if (i in open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Titel zeigen") }
                }
                if (i in open) Column(Modifier.padding(start = 48.dp, top = 4.dp)) {
                    for (t in a.tracks.sortedBy { it.title.lowercase() }) Text("• ${t.title}  ·  ${formatDuration(t.durationMs)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.renameAlbum(g.flatMap { it.tracks }, g[keep].name) }) { Text("Zu „${g[keep].name}“ zusammenführen", maxLines = 1) }
            TextButton(onClick = onDismiss) { Text("Getrennt lassen") }
        }
    }
    }
}

/** Wisch-Karte: nach rechts = erste Auswahl, nach links = zweite Auswahl; der Hintergrund beschriftet die Aktion. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SwipeChoice(rightLabel: String, leftLabel: String, onRight: () -> Unit, onLeft: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(positionalThreshold = { it * 0.35f }, confirmValueChange = { v ->
        when (v) {
            androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> onRight()
            androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> onLeft()
            else -> {}
        }
        false
    })
    androidx.compose.material3.SwipeToDismissBox(state = state, backgroundContent = {
        when (state.dismissDirection) {
            androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2E7D32)).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) { Text(rightLabel, color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleSmall) }
            androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> Box(Modifier.fillMaxSize().background(ORANGE).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterEnd) { Text(leftLabel, color = androidx.compose.ui.graphics.Color.Black, style = MaterialTheme.typography.titleSmall) }
            else -> {}
        }
    }) { content() }
}
