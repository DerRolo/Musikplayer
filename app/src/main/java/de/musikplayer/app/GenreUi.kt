@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package de.musikplayer.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Startet in der Bibliothek die Genre-Ansicht (über die Suche): „\u0001genre:Name“. */
const val GENRE_REQ = "\u0001genre:"

/** Farbe eines Genres – fest aus dem Namen, damit „Rock“ immer gleich aussieht. */
fun genreColor(name: String): Color {
    val palette = listOf(0xFFE57373, 0xFFFFB74D, 0xFF81C784, 0xFF64B5F6, 0xFFBA68C8, 0xFF4DB6AC, 0xFFF06292, 0xFFA1887F, 0xFF90A4AE, 0xFFFFD54F)
    return Color(palette[Math.floorMod(name.lowercase().hashCode(), palette.size)])
}

/**
 * Genres für ein oder mehrere Lieder: alle bekannten Genres als Chips (angetippt = gesetzt, „–“ = nur bei manchen),
 * eigenes Genre hinzufügen, „Automatisch“ setzt zurück auf Tag bzw. Erkennung.
 */
@Composable
fun GenreDialog(vm: MusicViewModel, tracks: List<Track>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    // Ausgangslage: welche Genres haben wie viele der Lieder?
    val start = remember(tracks) { tracks.associate { it.path to Genres.of(it).toMutableList() } }
    val work = remember(tracks) { mutableStateListOf<Pair<String, List<String>>>().also { l -> start.forEach { (k, v) -> l.add(k to v.toList()) } } }
    val known = remember { Genres.names(vm.tracks) }
    val extra = remember { mutableStateListOf<String>() }
    var input by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    val all = (known + extra + work.flatMap { it.second }).distinctBy { it.lowercase() }
    fun count(g: String) = work.count { (_, l) -> l.any { it.equals(g, true) } }
    fun toggle(g: String) {
        val everyone = count(g) == work.size
        for (i in work.indices) {
            val (p, l) = work[i]
            work[i] = p to (if (everyone) l.filterNot { it.equals(g, true) } else if (l.any { it.equals(g, true) }) l else l + g)
        }
    }
    val anyManual = tracks.any { Genres.isManual(it) }
    val autoNow = tracks.any { !Genres.isManual(it) && Genres.of(it).isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (tracks.size == 1) "Genres" else "Genres · ${tracks.size} Lieder", Modifier.weight(1f))
                InfoButton(
                    "Genres",
                    "Antippen setzt ein Genre, nochmal antippen entfernt es. „–“ heißt: nur einige der gewählten Lieder haben es.\n\n" +
                        "Genres kommen automatisch aus der Datei oder werden nach Interpret erkannt (✦). Sobald du hier etwas änderst, gilt deine Wahl. " +
                        "„Automatisch“ setzt wieder auf die Erkennung zurück."
                )
            }
        },
        text = {
            ScrollPage {
                if (autoNow) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
                    Text("  automatisch erkannt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Ein Feld für beides: suchen und, wenn es das Genre noch nicht gibt, neu anlegen
                OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth().padding(bottom = 6.dp), singleLine = true, label = { Text("Genre suchen oder neu") })
                val q = input.trim()
                // Gewählte zuerst, danach nach Häufigkeit; ohne Suche nur die häufigsten
                val (mine, others) = all.filter { it.contains(q, true) }.partition { count(it) > 0 }
                val list = mine + if (q.isEmpty() && !showAll) others.take(20) else others
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (g in list) {
                        val n = count(g)
                        FilterChip(
                            selected = n > 0, onClick = { toggle(g) },
                            label = { Text(g) },
                            leadingIcon = if (n in 1 until work.size) ({ Icon(Icons.Filled.Remove, "nur bei manchen", Modifier.size(16.dp)) }) else null
                        )
                    }
                }
                val new = Genres.parse(q).firstOrNull()
                if (new != null && all.none { it.equals(new, true) }) TextButton(onClick = { extra += new; toggle(new); input = "" }) { Text("„$new“ neu anlegen", color = ORANGE) }
                if (q.isEmpty() && others.size > 20) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Weniger anzeigen" else "Alle ${all.size} Genres anzeigen") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val changes = work.filter { (p, l) -> start[p]?.map { it.lowercase() }?.toSet() != l.map { it.lowercase() }.toSet() }.associate { it.first to (it.second as List<String>?) }
                if (changes.isNotEmpty()) { Store.setTrackGenres(ctx, changes); Genres.changed() }
                vm.selectionDone()
                onDismiss()
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (anyManual) TextButton(onClick = {
                    Store.setTrackGenres(ctx, tracks.associate { it.path to null }); Genres.changed(); vm.selectionDone(); onDismiss()
                }) { Text("Automatisch") }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        }
    )
}

/** Bibliothek → Genres: Kacheln mit Anzahl; Antippen zeigt die Lieder des Genres. */
@Composable
fun GenresTab(vm: MusicViewModel, actions: TrackActions, switch: @Composable () -> Unit, open: String?, onOpenConsumed: () -> Unit, reset: Int = 0, onClosed: () -> Unit = {}) {
    @Suppress("UNUSED_VARIABLE") val tick = Genres.tick
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    // Scroll-Positionen hier oben halten: so bleiben sie erhalten, während ein Genre offen ist (Zurück = wieder an derselben Stelle)
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Nochmal auf den Reiter tippen: offenes Genre schließen, sonst nach oben – wie bei Interpreten und Alben
    OnReset(reset) {
        if (genre != null) genre = null
        else scope.launch { gridState.animateScrollToItem(0); listState.animateScrollToItem(0) }
    }
    LaunchedEffect(open) { if (open != null) { genre = open; onOpenConsumed() } }
    val all = remember(vm.tracks, Genres.tick) { Genres.all(vm.tracks) }
    val g = genre
    if (g != null) {
        val close = { genre = null; onClosed() }
        BackHandler { close() }
        val list = remember(all, g) { all.firstOrNull { it.first.equals(g, true) }?.second.orEmpty().sortedBy { it.sortKey } }
        val sel = remember(g) { Selection() }
        var menu by remember { mutableStateOf(false) }
        // Gleicher Aufbau wie Interpret/Album: „‹ Zurück“, Name, Zufällig, ⋮ – darunter die Liederliste mit Auswahl und Scrollbalken
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = close) { Text("‹ Zurück") }
                Text("$g · ${list.size} Lieder", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { vm.playContext(list, "g:$g") }, enabled = list.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Abspielen") }
                ShuffleToggle(vm, "g:$g")
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Alle Lieder …") }
                    GroupMenu(menu, { menu = false }, groupActions(vm, list, "g:$g", actions))
                }
            }
            if (list.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine Lieder") }
            else TrackListBody(vm, list, "g:$g", actions, sel)
        }
        return
    }
    // Gleicher Aufbau wie Bibliothek, Interpreten und Alben: Suchfeld, Umschalter, Buchstaben, feste Leiste
    var query by rememberSaveable { mutableStateOf("") }
    var letter by rememberSaveable { mutableStateOf<String?>(null) }
    var grid by rememberSaveable { mutableStateOf(true) }
    val sort = rememberSortChoice(vm, "genres", listOf(true, false, true))
    val sorts = listOf(
        SortOpt("Meiste Lieder", Icons.Filled.FormatListNumbered), SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Meistgehört", Icons.Filled.Headphones)
    )
    val available = remember(all) { all.map { Names.letterOf(it.first) }.toSet() }
    val active = letter?.takeIf { it in available }
    val shown = remember(all, query, active, sort.index, sort.desc) {
        val q = Names.fold(query.trim())
        val f = all.filter { (q.isEmpty() || q in Names.fold(it.first)) && (active == null || Names.letterOf(it.first) == active) }
        val asc = when (sort.index) {
            1 -> f.sortedBy { Names.fold(it.first) }
            2 -> f.sortedBy { (_, l) -> l.sumOf { vm.plays(it.path) } }
            else -> f.sortedWith(compareBy<Pair<String, List<Track>>> { it.second.size }.thenByDescending { Names.fold(it.first) })
        }
        sort.apply(asc)
    }
    CollapsingHeader("genres", shown.size >= 12, header = {
        Column(Modifier.fillMaxWidth()) {
            SearchField(query, { query = it }, "Genre suchen")
            switch()
            LetterBar(active, available) { letter = it }
        }
    }) {
        ListToolbar("${shown.size} Genres", sort = { SortMenu(sorts, sort) }) {
            IconButton(onClick = { grid = !grid }) {
                Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, if (grid) "Listenansicht" else "Kachelansicht")
            }
        }
        // Erkennung läuft: kurzer Stand statt Erklärtext
        Genres.info?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(14.dp), tint = ORANGE)
                Text("  $it", style = MaterialTheme.typography.labelSmall, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (Genres.total > 0) androidx.compose.material3.LinearProgressIndicator(
                progress = { Genres.done.toFloat() / Genres.total }, color = ORANGE,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Category, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        when { all.isNotEmpty() -> "Nichts gefunden"; Genres.info != null -> "Genres werden erkannt …"; else -> "Noch keine Genres" },
                        Modifier.padding(top = 8.dp)
                    )
                }
            }
            return@CollapsingHeader
        }
        if (grid) ScrollGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(8.dp)) {
            items(shown, key = { it.first }) { (name, list) -> GenreTile(vm, name, list, actions) { genre = name } }
        } else ScrollColumn(Modifier.fillMaxSize(), state = listState) {
            items(shown, key = { it.first }) { (name, list) ->
                GroupRow(name, list, list.size, false, groupActions(vm, list, "g:$name", actions)) { genre = name }
            }
        }
    }
}

/** Farbige Genre-Kachel mit Anzahl; gedrückt halten öffnet dasselbe Menü wie bei Alben und Interpreten. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GenreTile(vm: MusicViewModel, name: String, list: List<Track>, actions: TrackActions, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier.padding(4.dp).fillMaxWidth().aspectRatio(1.8f).clip(RoundedCornerShape(12.dp))
            .background(genreColor(name).copy(alpha = 0.85f))
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(12.dp)
    ) {
        // Hintergrund: Cover eines Liedes des Genres, getönt in der Genre-Farbe (wie in der Listenansicht gibt es Bilder)
        Cover(list.take(1), name, Modifier.matchParentSize(), sizePx = 256)
        Box(Modifier.matchParentSize().background(genreColor(name).copy(alpha = 0.6f)))
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${list.size}", Modifier.align(Alignment.BottomEnd), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.9f))
        GroupMenu(menu, { menu = false }, groupActions(vm, list, "g:$name", actions))
    }
}

/** Kleine Genre-Anzeige (z. B. im großen Player): „Pop · Soundtrack“, ✦ wenn automatisch erkannt. */
@Composable
fun GenreLine(t: Track?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    @Suppress("UNUSED_VARIABLE") val tick = Genres.tick
    val g = t?.let { Genres.of(it) }.orEmpty()
    if (g.isEmpty()) return
    Row(modifier.then(if (onClick != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        if (!Genres.isManual(t!!)) Icon(Icons.Filled.AutoAwesome, "automatisch erkannt", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(" " + g.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
