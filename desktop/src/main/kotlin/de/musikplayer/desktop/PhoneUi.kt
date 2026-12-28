package de.musikplayer.desktop

import kotlinx.coroutines.launch
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.produceState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Replay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// =====================================================================================
//  Oberfläche wie in der Handy-App: gleiche Leisten, Knöpfe, Kacheln, Menüs und Dialoge.
// =====================================================================================

/** Farbfläche für Listen ohne Bild – fest aus dem Namen (wie am Handy). */
fun placeholderColor(label: String): Color = Fein.placeholder((Math.abs(label.hashCode()) % 360).toFloat())

/** Farbe eines Genres – fest aus dem Namen, damit „Rock“ immer gleich aussieht (wie am Handy). */
fun genreColor(name: String): Color {
    val palette = listOf(0xFFE57373, 0xFFFFB74D, 0xFF81C784, 0xFF64B5F6, 0xFFBA68C8, 0xFF4DB6AC, 0xFFF06292, 0xFFA1887F, 0xFF90A4AE, 0xFFFFD54F)
    return Color(palette[Math.floorMod(name.lowercase().hashCode(), palette.size)])
}

/** Suchfeld wie am Handy: rund, Lupe, ✕ zum Leeren. */
@Composable
fun SearchPill(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), singleLine = true,
        placeholder = { Text(placeholder) }, leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Leeren") } },
        shape = RoundedCornerShape(28.dp)
    )
}

/** Umschalter wie am Handy: orange Fläche für den gewählten Teil, Symbol über dem Namen. */
@Composable
fun SegmentSwitch(labels: List<String>, icons: List<ImageVector>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
    ) {
        labels.forEachIndexed { i, l ->
            val on = selected == i
            Column(
                Modifier.weight(1f).background(if (on) ORANGE else Color.Transparent).clickable { onSelect(i) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icons[i], null, Modifier.size(20.dp), tint = if (on) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(l, style = MaterialTheme.typography.labelLarge, maxLines = 1, color = if (on) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Oranger Knopf „+ Neue Playlist“ (wie am Handy an der Stelle des Umschalters). */
@Composable
fun NewListButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
    ) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Text("  $label") }
}

class SortOpt(val label: String, val icon: ImageVector)

/**
 * Sortierung wie am Handy, dauerhaft gemerkt: gewählte Möglichkeit nochmal anklicken dreht die Richtung um,
 * eine andere startet mit ihrer natürlichen Richtung ([defaults]: true = absteigend).
 */
class SortChoice(private val key: String, private val defaults: List<Boolean>, defIndex: Int = 0) {
    var index by mutableStateOf(Prefs.ui("$key.sort", defIndex).coerceIn(0, defaults.lastIndex))
        private set
    var desc by mutableStateOf(Prefs.ui("$key.desc", if (defaults[Prefs.ui("$key.sort", defIndex).coerceIn(0, defaults.lastIndex)]) 1 else 0) == 1)
        private set
    fun pick(i: Int) {
        if (i == index) desc = !desc else { index = i; desc = defaults.getOrElse(i) { false } }
        Prefs.ui["$key.sort"] = index; Prefs.setUi("$key.desc", if (desc) 1 else 0)
    }
    fun <T> apply(ascending: List<T>): List<T> = if (desc) ascending.asReversed() else ascending
}

@Composable
fun rememberSort(key: String, defaults: List<Boolean>, defIndex: Int = 0) = remember(key) { SortChoice(key, defaults, defIndex) }

/** Sortier-Knopf wie am Handy: Pfeile ⇅ mit Menü; gewählte Möglichkeit orange mit ↑/↓. */
@Composable
fun SortMenu(options: List<SortOpt>, choice: SortChoice) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { open = true }.padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.SwapVert, "Sortierung", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(" " + options.getOrNull(choice.index)?.label.orEmpty(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o ->
                val on = i == choice.index
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(o.label, color = if (on) ORANGE else MaterialTheme.colorScheme.onSurface)
                            if (on) Text(if (choice.desc) "  ↓" else "  ↑", color = ORANGE, style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    leadingIcon = { Icon(o.icon, null, tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingIcon = { if (on) Icon(Icons.Filled.Check, null, tint = ORANGE) else Box(Modifier.size(24.dp)) },
                    onClick = { choice.pick(i) }
                )
            }
        }
    }
}

/** Feste Zeile über jeder Liste: links die Anzahl, rechts Knöpfe und Sortierung (wie am Handy). */
@Composable
fun ListToolbar(count: String, sort: @Composable () -> Unit, icons: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(count, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        icons()
        Spacer(Modifier.width(6.dp))
        sort()
    }
}

/** Runder Knopf auf dem Cover: ▶ bzw. Equalizer, solange es läuft. */
@Composable
fun PlayOverlay(playingNow: Boolean, modifier: Modifier, size: Dp, onClick: () -> Unit) {
    Box(modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (playingNow) RealEq(Color.White, Modifier.size(size * 0.5f))
        else Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

/** Quadratisches Bild einer Liste: Bild des ersten Liedes mit Cover, sonst Farbfläche mit Anfangsbuchstabe. */
@Composable
fun GroupCover(firstIds: List<Long>, label: String, modifier: Modifier, px: Int = 320) {
    val img = rememberCover(firstIds.firstOrNull(), px)
    Box(modifier.background(placeholderColor(label)), contentAlignment = Alignment.Center) {
        val b = img
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(label.trim().take(1).uppercase().ifEmpty { "♪" }, color = Color.White.copy(alpha = 0.85f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

/** Bild einer Playlist wie am Handy: Lieblingssongs = Herz, eigenes Bild, sonst Cover des ersten Liedes. */
@Composable
fun PlaylistCover(p: RPlaylist, modifier: Modifier, px: Int = 320) {
    when {
        p.favorites -> Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF7B2FF7), Color(0xFFE5486B)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.5f))
        }
        p.coverStamp > 0L && PhoneLink.connected -> {
            val url = PhoneLink.playlistCoverUrl(p.phoneId.ifEmpty { p.id }, p.coverStamp)
            if (url != null) Box(modifier) { WebImage(url, Modifier.fillMaxSize()) } else GroupCover(p.trackIds, p.name, modifier, px)
        }
        else -> GroupCover(p.trackIds, p.name, modifier, px)
    }
}

private fun lengthText(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60} Std. ${m % 60} Min." else "$m Min."
}

// ---------------------------------------------------------------- Bibliothek

/** Bibliothek wie am Handy: Umschalter Bibliothek · Interpreten · Alben · Genres, Suche, Anzahl, ▶, Zufall, Sortierung. */
@Composable
fun LibraryScreen() {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    val openArtist = Nav.artist
    if (openArtist != null) { ArtistFolder(openArtist); return }
    val lib = PhoneLink.library ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    var mode by remember { mutableStateOf(Prefs.ui("lib.mode", 0)) }
    var query by Nav::search
    var group by remember { mutableStateOf<Pair<String, List<RTrack>>?>(null) }
    // Titel im Player angeklickt: zur Liederliste
    LaunchedEffect(Nav.locate) { if (Nav.locate != null) { mode = 0; query = ""; group = null } }
    // Album in der Suche gewählt: Album-Ordner öffnen
    LaunchedEffect(Nav.openGroup) { Nav.openGroup?.let { group = it; Nav.openGroup = null } }
    // Genre in der Liste angeklickt: Genre-Ordner öffnen
    LaunchedEffect(Nav.genre) {
        val gn = Nav.genre
        if (gn != null) {
            mode = 3; query = ""
            group = gn to lib.tracks.filter { t -> t.genres.ifEmpty { t.genre.split(" · ").filter { it.isNotBlank() } }.any { it.equals(gn, true) } }
            Nav.genre = null
        }
    }
    val g = group
    if (g != null) { GroupFolder(g.first, g.second) { group = null }; return }
    if (lib.tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (PcLibrary.scanning) "Musikordner wird eingelesen …" else "Noch keine Musik – Musikordner unter „Abgleich“ wählen", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        // Suche steckt oben im Fenster (gilt hier für alles: Titel, Interpreten, Alben, Playlists, Hörbücher)
        SegmentSwitch(
            listOf("Bibliothek", "Interpreten", "Alben", "Genres"),
            listOf(Icons.Filled.LibraryMusic, Icons.Filled.Person, Icons.Filled.Album, Icons.Filled.Category), mode
        ) { mode = it; Prefs.setUi("lib.mode", it) }
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) SearchHits(lib, q)
        when (mode) {
            1 -> ArtistsGrid(lib, q)
            2 -> AlbumsGrid(lib, q) { name, list -> group = name to list }
            3 -> GenresGrid(lib, q) { name, list -> group = name to list }
            else -> SongsList(lib, q)
        }
    }
}

/** Treffer außerhalb der Titelliste: Playlists, Hörbücher und Interpreten zur Suche oben – antippen öffnet sie. */
@Composable
private fun SearchHits(lib: RLibrary, q: String) {
    val pls = lib.playlists.filter { SearchEngine.looseMatch(it.name, q) }.take(10)
    val artists = Names.groupByArtistOf(lib.tracks) { it.artist }.keys.filter { it.isNotBlank() && SearchEngine.looseMatch(it, q) }.take(10)
    val gset = lib.tracks.flatMap { it.genres.ifEmpty { it.genre.split(" · ").filter { x -> x.isNotBlank() } } }.distinct().filter { q in it.lowercase() }.take(8)
    if (pls.isEmpty() && artists.isEmpty() && gset.isEmpty()) return
    val chipScroll = rememberScrollState()
    Column {
    Row(Modifier.fillMaxWidth().horizontalScroll(chipScroll).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in pls) androidx.compose.material3.AssistChip(
            onClick = { Nav.toPlaylist(p.id) },
            label = { Text((if (p.audio) "Hörbuch: " else "Playlist: ") + p.name, maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.PlaylistPlay, null, Modifier.size(18.dp)) }
        )
        for (a in artists) androidx.compose.material3.AssistChip(
            onClick = { Nav.toArtist(a) },
            label = { Text("Interpret: $a", maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(18.dp)) }
        )
        for (g in gset) androidx.compose.material3.AssistChip(
            onClick = { Nav.toGenre(g) },
            label = { Text("Genre: $g", maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Category, null, Modifier.size(18.dp)) }
        )
    }
    androidx.compose.foundation.HorizontalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(chipScroll), Modifier.fillMaxWidth().padding(horizontal = 20.dp))
    }
}

@Composable
private fun SongsList(lib: RLibrary, q: String) {
    val sort = rememberSort("lib", listOf(false, false, false, true, true, true))
    val opts = listOf(
        SortOpt("Titel", Icons.Filled.SortByAlpha), SortOpt("Interpret", Icons.Filled.Person), SortOpt("Album", Icons.Filled.Album),
        SortOpt("Meistgehört", Icons.Filled.Headphones), SortOpt("Hinzugefügt", Icons.Filled.CalendarMonth), SortOpt("Dauer", Icons.Filled.Schedule)
    )
    val list = remember(lib, q, sort.index, sort.desc) {
        val f = PcTags.filter(lib.tracks, q)
        val asc = when (sort.index) {
            1 -> f.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
            2 -> f.sortedWith(compareBy({ it.album.lowercase() }, { it.title.lowercase() }))
            3 -> f.sortedBy { it.plays }
            4 -> f.sortedBy { it.added }
            5 -> f.sortedBy { it.durationMs }
            else -> f.sortedBy { it.title.lowercase() }
        }
        sort.apply(asc)
    }
    val listState = rememberNavListState()
    var highlight by remember { mutableStateOf<Long?>(null) }
    // Titel im Player angeklickt: Lied zeigen und kurz markieren
    LaunchedEffect(Nav.locate, list) {
        val id = Nav.locate ?: return@LaunchedEffect
        val i = list.indexOfFirst { it.id == id }
        Nav.locate = null
        if (i >= 0) { listState.scrollToItem((i - 3).coerceAtLeast(0)); highlight = id; kotlinx.coroutines.delay(2500); highlight = null }
    }
    ListToolbar("${list.size} Lieder", sort = { SortMenu(opts, sort) }) {
        IconButton(onClick = { playButton(list) }, enabled = list.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Abspielen", tint = ORANGE) }
        ShuffleToggle("")
    }
    val cur = PhoneLink.state?.track?.id
    TrackTable(list, cur, Modifier.fillMaxSize(), highlight, listState) { l, i -> play(l, i) }
}

/** Kachelraster mit Scrollbalken (Interpreten, Alben, Genres, Playlists). */
@Composable
fun <T> TileGrid(list: List<T>, minSize: Dp, key: (T) -> Any, footer: (@Composable () -> Unit)? = null, header: (@Composable () -> Unit)? = null, cell: @Composable (T) -> Unit) {
    val st = rememberNavGridState()
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(GridCells.Adaptive(minSize), Modifier.fillMaxSize().padding(end = 10.dp), state = st, contentPadding = PaddingValues(10.dp)) {
            if (header != null) item(key = "__header", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
            items(list.size, key = { key(list[it]) }) { cell(list[it]) }
            // ganze Breite unter den Kacheln (scrollt mit), z. B. „Rolo AI“ beim Suchen
            if (footer != null) item(key = "__footer", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { footer() }
        }
        androidx.compose.foundation.VerticalScrollbar(rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/**
 * Gemeinsame Ansicht für Interpreten, Alben, Genres (und Playlists/Hörbücher): Kacheln oder Liste, Auswahl, Sortierung – überall gleich.
 * [tile] zeichnet die Kachel, die Listenzeile ist für alle gleich.
 */
@Composable
private fun <T> GroupView(
    key: String, count: String, sort: @Composable () -> Unit, list: List<T>, id: (T) -> Any, ids: (T) -> List<Long>,
    title: (T) -> String, sub: (T) -> String, minSize: Dp = 170.dp, round: Boolean = false,
    /** Kennung zum Abspielen (für „läuft gerade“: Equalizer, orange). */
    ctxOf: (T) -> String = { "" },
    onOpen: (T) -> Unit, onPlay: (T) -> Unit, tile: @Composable (T) -> Unit
) {
    var grid by remember(key) { mutableStateOf(Prefs.ui("$key.grid", 1) == 1) }
    ListToolbar(count, sort = sort) {
        IconButton(onClick = { grid = !grid; Prefs.setUi("$key.grid", if (grid) 1 else 0) }) {
            Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, if (grid) "Listenansicht" else "Kachelansicht")
        }
    }
    if (grid) TileGrid(list, minSize, id) { x ->
        var menu by remember { mutableStateOf(false) }
        PickBox(ids(x), Modifier.padding(6.dp), { onOpen(x) }, onSecondary = { menu = true }) {
            Box(Modifier.padding(4.dp)) { tile(x) }
            GroupMenu(menu, { menu = false }, title(x), ids(x), { onPlay(x) })
        }
    }
    else ScrollColumn(Modifier.fillMaxSize()) {
        items(list, key = { id(it) }) { x ->
            var menu by remember { mutableStateOf(false) }
            PickBox(ids(x), Modifier.fillMaxWidth(), { onOpen(x) }, onSecondary = { menu = true }) {
                GroupMenu(menu, { menu = false }, title(x), ids(x), { onPlay(x) })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp)) {
                        GroupCover(ids(x), title(x), Modifier.fillMaxSize().clip(if (round) CircleShape else RoundedCornerShape(8.dp)), 160)
                        val now = isNowCtx(ctxOf(x))
                        PlayOverlay(now, Modifier.align(Alignment.Center), 34.dp) { if (now) PhoneLink.togglePlay() else onPlay(x) }
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(title(x), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (isNowCtx(ctxOf(x))) ORANGE else Color.Unspecified)
                        Text(sub(x), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistsGrid(lib: RLibrary, q: String) {
    val sort = rememberSort("artists", listOf(false, true, true))
    val opts = listOf(SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Anzahl Lieder", Icons.Filled.FormatListNumbered), SortOpt("Meistgehört", Icons.Filled.Headphones))
    val artists = remember(lib, q, sort.index, sort.desc) {
        // je Einzelinterpret (ein Lied von „A; B“ steht bei A und bei B – keine Kombi-Interpreten)
        val all = Names.groupByArtistOf(lib.tracks.filter { it.artist.isNotBlank() }) { it.artist }.filterKeys { SearchEngine.looseMatch(it, q) }.toList()
        val asc = when (sort.index) {
            1 -> all.sortedBy { it.second.size }
            2 -> all.sortedBy { e -> e.second.sumOf { it.plays } }
            else -> all.sortedBy { it.first.lowercase() }
        }
        sort.apply(asc)
    }
    GroupView("artists", "${artists.size} Interpreten", { SortMenu(opts, sort) }, artists, { it.first }, { e -> e.second.map { it.id } }, { it.first }, { "${it.second.size} Lieder" },
        round = true, ctxOf = { "a:" + it.first }, onOpen = { Nav.toArtist(it.first) }, onPlay = { playButton(it.second, "a:" + it.first) }) { (a, l) ->
        val now = isNowCtx("a:$a")
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                GroupCover(l.map { it.id }, a, Modifier.fillMaxSize().clip(CircleShape))
                PlayOverlay(now, Modifier.align(Alignment.BottomEnd).padding(4.dp), 36.dp) { if (now) PhoneLink.togglePlay() else playButton(l, "a:$a") }
            }
            Text(a, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
            Text("${l.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AlbumsGrid(lib: RLibrary, q: String, onOpen: (String, List<RTrack>) -> Unit) {
    val sort = rememberSort("albums", listOf(false, false, true))
    val opts = listOf(SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Interpret", Icons.Filled.Person), SortOpt("Anzahl Lieder", Icons.Filled.FormatListNumbered))
    val albums = remember(lib, q, sort.index, sort.desc) {
        // Ein Lied steht in seinem Album und in allen weiteren Alben, die dafür gesetzt wurden
        val all = lib.tracks.flatMap { t -> (listOf(t.album) + t.moreAlbums).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.map { a -> (t.artist.lowercase() + "\u0000" + a.lowercase()) to t.copy(album = a) } }
            .groupBy({ it.first }, { it.second }).values
            .filter { l -> q.isEmpty() || SearchEngine.looseMatch(l[0].album, q) || SearchEngine.looseMatch(l[0].artist, q) }
        val asc = when (sort.index) {
            1 -> all.sortedWith(compareBy({ it[0].artist.lowercase() }, { it[0].album.lowercase() }))
            2 -> all.sortedBy { it.size }
            else -> all.sortedBy { it[0].album.lowercase() }
        }
        sort.apply(asc)
    }
    GroupView("albums", "${albums.size} Alben", { SortMenu(opts, sort) }, albums, { it[0].artist + "\u0000" + it[0].album }, { l -> l.map { it.id } }, { it[0].album }, { it[0].artist + " · ${it.size} Lieder" },
        ctxOf = { albumCtx(it) }, onOpen = { onOpen(it[0].album, it) }, onPlay = { playButton(it, albumCtx(it)) }) { l ->
        val now = isNowCtx(albumCtx(l))
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                GroupCover(l.map { it.id }, l[0].album, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)))
                PlayOverlay(now, Modifier.align(Alignment.BottomEnd).padding(7.dp), 36.dp) { if (now) PhoneLink.togglePlay() else playButton(l, albumCtx(l)) }
            }
            Text(l[0].album, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
            Text(l[0].artist + " · ${l.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GenresGrid(lib: RLibrary, q: String, onOpen: (String, List<RTrack>) -> Unit) {
    val sort = rememberSort("genres", listOf(false, true))
    val opts = listOf(SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Anzahl Lieder", Icons.Filled.FormatListNumbered))
    val genres = remember(lib, q, sort.index, sort.desc) {
        val map = HashMap<String, MutableList<RTrack>>()
        for (t in lib.tracks) for (g in t.genres.ifEmpty { t.genre.split(" · ").filter { it.isNotBlank() } }) map.getOrPut(g) { ArrayList() }.add(t)
        val all = map.toList().filter { SearchEngine.looseMatch(it.first, q) }
        sort.apply(if (sort.index == 1) all.sortedBy { it.second.size } else all.sortedBy { it.first.lowercase() })
    }
    if (genres.isEmpty()) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Noch keine Genres", color = MaterialTheme.colorScheme.onSurfaceVariant) }; return }
    // doppelt so große Kacheln, Hintergrund = Cover eines Liedes des Genres (leicht in der Genre-Farbe getönt)
    GroupView("genres", "${genres.size} Genres", { SortMenu(opts, sort) }, genres, { it.first }, { e -> e.second.map { it.id } }, { it.first }, { "${it.second.size} Lieder" },
        minSize = 340.dp, ctxOf = { "g:" + it.first }, onOpen = { onOpen(it.first, it.second) }, onPlay = { playButton(it.second, "g:" + it.first) }) { (g, l) ->
        val now = isNowCtx("g:$g")
        Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp))) {
            GroupCover(l.map { it.id }, g, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(genreColor(g).copy(alpha = 0.55f)))
            Text(g, Modifier.padding(16.dp), style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${l.size} Lieder", Modifier.align(Alignment.BottomStart).padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
            PlayOverlay(now, Modifier.align(Alignment.BottomEnd).padding(12.dp), 44.dp) { if (now) PhoneLink.togglePlay() else playButton(l, "g:$g") }
        }
    }
}

/** Geöffnetes Album / Genre: Kopf mit Bild, Anzahl und Dauer, großer Abspielknopf, Lieder. */
@Composable
private fun GroupFolder(title: String, tracks: List<RTrack>, onBack: () -> Unit) {
    val cur = PhoneLink.state?.track?.id
    // Album („Album · Interpret“, alle Lieder aus einem Album) oder Genre – für Verlauf und Startseite
    val ctx = remember(title, tracks) {
        val al = tracks.firstOrNull()?.album.orEmpty()
        if (al.isNotBlank() && tracks.all { it.album == al } && title.startsWith(al)) albumCtx(tracks) else "g:$title"
    }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        BigHeader(title, "${tracks.size} Songs · " + lengthText(tracks.sumOf { it.durationMs }), { GroupCover(tracks.map { it.id }, title, it) }, tracks, ctx)
        TrackTable(tracks, cur, Modifier.fillMaxSize()) { l, i -> play(l, i, ctx) }
    }
}

/** Großer Kopf wie am Handy (Playlist, Album, Genre): Bild, Name, Anzahl · Dauer, Zufall und großer ▶. */
@Composable
internal fun BigHeader(title: String, sub: String, cover: @Composable (Modifier) -> Unit, tracks: List<RTrack>, ctx: String = "", menu: @Composable () -> Unit = {}) {
    val playingHere = ctx.isNotEmpty() && PhoneLink.state?.ctx == ctx
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        cover(Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(start = 20.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(ORANGE).clickable(enabled = tracks.isNotEmpty()) { if (playingHere) PhoneLink.togglePlay() else playButton(tracks, ctx) },
                    contentAlignment = Alignment.Center
                ) {
                    // läuft diese Liste: Pause statt ▶ (wie am Handy)
                    if (playingHere && PhoneLink.state?.playing == true) Icon(Icons.Filled.Pause, "Pause", Modifier.size(34.dp), tint = Color.Black)
                    else Icon(Icons.Filled.PlayArrow, "Abspielen", Modifier.size(36.dp), tint = Color.Black)
                }
                // Zufall an/aus (spielt nicht los) – ▶ startet dann zufällig
                ShuffleToggle(ctx, 28.dp)
                menu()
            }
        }
    }
}

// ---------------------------------------------------------------- Playlists & Hörbücher

/** Playlists bzw. Hörbücher & Podcasts – wie die Reiter am Handy. */
@Composable
fun PlaylistsScreen(audio: Boolean) {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    val lib = PhoneLink.library ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    var openId by remember(audio) { mutableStateOf<String?>(null) }
    // Verlauf ‹ ›: Nav merkt sich, welche Playlist offen ist, und kann sie wieder schließen
    Nav.shownSync = openId
    androidx.compose.runtime.DisposableEffect(openId) { Nav.shownPlaylist = openId; onDispose { Nav.shownPlaylist = null } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Nav.shownSync = null } }
    LaunchedEffect(Nav.closeTick) { if (Nav.closeTick != 0) openId = null }
    LaunchedEffect(Nav.playlist) { Nav.playlist?.let { id -> if (lib.playlists.any { it.id == id && it.audio == audio }) { openId = id; Nav.playlist = null } } }
    // Verlauf: "__all__" = ganzer Verlauf, sonst eine Liste daraus (z. B. gerade gestartetes Songradio)
    var history by remember(audio) { mutableStateOf<String?>(null) }
    var historyFromAll by remember(audio) { mutableStateOf(false) }
    LaunchedEffect(Nav.history) { Nav.history?.let { h -> if (!audio) { history = h; historyFromAll = false; openId = null; Nav.history = null } } }
    val openHistory: (PcHistory.Ctx, Boolean) -> Unit = { c, fromAll ->
        if (c.kind == "playlist") { openId = c.ctx.substring(2); history = null }
        else if (GenLists.get(c.ctx) != null) Nav.toGen(c.ctx)   // Rolo-AI-Mix / Mix für heute: Seite wie eine Playlist
        else { history = c.ctx; historyFromAll = fromAll }
    }
    // Rolo-AI-Mix / Mix für heute: Seite wie eine Playlist
    val genCtx = Nav.gen
    if (!audio && genCtx != null) { GenListPage(lib, genCtx) { Nav.genBack() }; return }
    if (history == "__all__") { RecentPage(lib, audio, { openHistory(it, true) }) { history = null }; return }
    val histCtx = history
    if (histCtx != null) { HistoryListPage(lib, histCtx) { history = if (historyFromAll) "__all__" else null; historyFromAll = false }; return }
    val open = lib.playlists.firstOrNull { it.id == openId }
    if (open != null) { PlaylistDetail(lib, open) { openId = null }; return }

    var query by Nav::search
    val key = if (audio) "audiobooks" else "playlists"
    // Zuletzt gehört (Standard) · Meistgehört · Name · Anzahl Lieder – wie am Smartphone; Fixierte bleiben oben
    val sort = rememberSort(key + "2", listOf(true, true, false, true))
    val opts = listOf(
        SortOpt("Zuletzt gehört", Icons.Filled.Restore), SortOpt("Meistgehört", Icons.Filled.Headphones),
        SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Anzahl Lieder", Icons.Filled.FormatListNumbered)
    )
    val histTick = PcHistory.tick
    var grid by remember(audio) { mutableStateOf(Prefs.ui("$key.grid", 1) == 1) }
    val ordered = remember(lib, query, sort.index, sort.desc, audio, if (sort.index == 0) histTick else 0) {
        val base = lib.playlists.filter { it.audio == audio && (it.owner.isBlank() || it.saved) }
        val fq = query.trim().lowercase()
        // Beim Suchen auch Hersteller-Playlists, die noch nicht übernommen sind
        val l = if (fq.isEmpty()) base else lib.playlists.filter { it.audio == audio && SearchEngine.looseMatch(it.name + " " + it.owner + " " + SearchEngine.related(Names.fold(it.name)), fq) }
        // Lieblingssongs ganz oben, dann die fixierten, dann der Rest – fixierte und Rest jeweils nach der gewählten Sortierung
        fun sorted(part: List<RPlaylist>): List<RPlaylist> = sort.apply(when (sort.index) {
            // zuletzt gehört (am PC oder am Smartphone, das Neuere zählt); nie gehörte nach „zuletzt hinzugefügt“ ans Ende
            0 -> part.sortedWith(compareBy<RPlaylist>({ maxOf(it.lastPlayed, PcHistory.lastOf("p:" + it.id)) }, { it.lastAdded }))
            2 -> part.sortedBy { it.name.lowercase() }
            3 -> part.sortedBy { it.trackIds.size }
            else -> part.sortedByDescending { it.useRank }
        })
        l.filter { it.favorites } + sorted(l.filter { !it.favorites && it.pinned }) + sorted(l.filter { !it.favorites && !it.pinned })
    }
    // Reihenfolge einfrieren (wie am Handy): Abspielen ändert „Meistgehört“, die Liste springt aber erst beim nächsten Öffnen
    val pins = lib.playlists.filter { it.pinned }.map { it.id }
    val frozen = remember(query, sort.index, sort.desc, audio, pins) { ordered.map { it.id } }
    val shown = run { val byId = ordered.associateBy { it.id }; ordered.filter { it.id !in frozen } + frozen.mapNotNull { byId[it] } }
    Column(Modifier.fillMaxSize()) {
        if (query.isBlank()) RecentStrip(lib, audio, { openHistory(it, false) }) { history = "__all__" }
        ListToolbar("${shown.size} " + if (audio) "Listen" else "Playlists", sort = { SortMenu(opts, sort) }) {
            IconButton(onClick = { grid = !grid; Prefs.setUi("$key.grid", if (grid) 1 else 0) }) {
                Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, if (grid) "Listenansicht" else "Kachelansicht")
            }
        }
        // „Rolo AI“: ohne Suche die Wochen-Mixe als erste Zeile der Liste (scrollen mit weg), beim Suchen ganz unten
        val discover = if (query.isBlank()) lib.playlists.filter { it.audio == audio && it.owner.isNotBlank() && !it.saved }.sortedBy { it.name.lowercase() } else emptyList()
        val rolo: (@Composable () -> Unit)? = if (!audio && query.isNotBlank()) ({ RoloStrip(lib, query) }) else if (discover.isNotEmpty()) ({
            Column {
                Text("Entdecken", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = ORANGE)
                discover.forEach { p -> PlaylistRow(lib, p) { openId = p.id } }
            }
        }) else null
        val roloTop: (@Composable () -> Unit)? = if (!audio && query.isBlank()) ({ RoloStrip(lib, "") }) else null
        if (shown.isEmpty() && discover.isEmpty()) {
            ScrollBox(Modifier.fillMaxSize()) {
                Text(if (query.isNotBlank()) "Keine eigene Playlist gefunden" else if (audio) "Noch keine Hörbücher" else "Noch keine Playlists",
                    Modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                rolo?.invoke()
            }
        } else if (grid) TileGrid(shown, 170.dp, { it.id }, rolo, roloTop) { p -> PlaylistTile(lib, p) { openId = p.id } }
        else ScrollColumn(Modifier.fillMaxSize()) {
            if (roloTop != null) item(key = "__rolo_w") { roloTop() }
            items(shown, key = { it.id }) { p -> PlaylistRow(lib, p) { openId = p.id } }
            if (rolo != null) item(key = "__rolo") { rolo() }
        }
    }
}

private fun tracksOf(lib: RLibrary, p: RPlaylist) = p.trackIds.mapNotNull { lib.byId[it] }

@Composable
private fun PlaylistTile(lib: RLibrary, p: RPlaylist, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val now = PhoneLink.state?.ctx == "p:" + p.id
    PickBox(p.trackIds, Modifier.padding(6.dp), onOpen, onSecondary = { menu = true }) {
        Column(Modifier.padding(4.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                PlaylistCover(p, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
                PlayOverlay(now, Modifier.align(Alignment.BottomEnd).padding(8.dp), 40.dp) { if (now) PhoneLink.togglePlay() else playButton(tracksOf(lib, p), "p:" + p.id) }
                if (p.pinned) Icon(Icons.Filled.PushPin, "Fixiert", Modifier.align(Alignment.TopStart).padding(8.dp).size(18.dp), tint = Color.White)
                Box(Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menü", tint = Color.White) }
                    PlaylistMenu(menu, { menu = false }, lib, p)
                }
            }
            Text(p.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
            val book = bookLine(lib, p)
            Text(book ?: "${p.trackIds.size} ${if (p.audio) "Kapitel" else "Songs"}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (book != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Hörbuch: „Weiterhören · Kapitel 3/12 · 1:23:45“ – null ohne Stand. */
@Composable
internal fun bookLine(lib: RLibrary, p: RPlaylist): String? {
    if (!p.audio) return null
    @Suppress("UNUSED_VARIABLE") val tick = PcBooks.tick
    val m = PcBooks.resumable(PcBooks.keyOf(p)) ?: return null
    val ids = p.trackIds
    // Kapitel über den Pfad (eigene Bibliothek) oder – bei Steuerung des Smartphones – über den Dateinamen
    val i = ids.indexOfFirst { id -> lib.byId[id]?.let { t -> m.rel.endsWith("/" + t.fileName) || m.rel == t.fileName } == true }
    if (i < 0) return null
    return "Weiterhören · Kapitel ${i + 1}/${ids.size} · ${lengthText(m.posMs)}"
}

/** Hörbuch von vorne hören (Stand vergessen). */
internal fun restartBook(lib: RLibrary, p: RPlaylist) {
    PcBooks.clear(PcBooks.keyOf(p))
    if (Local.on) Local.restartBook(p) else PhoneLink.act("bookRestart") { put("pl", p.id) }
}

@Composable
private fun PlaylistRow(lib: RLibrary, p: RPlaylist, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val now = PhoneLink.state?.ctx == "p:" + p.id
    PickBox(p.trackIds, Modifier.fillMaxWidth(), onOpen, onSecondary = { menu = true }) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(64.dp)) {
            PlaylistCover(p, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), 160)
            PlayOverlay(now, Modifier.align(Alignment.Center), 34.dp) { if (now) PhoneLink.togglePlay() else playButton(tracksOf(lib, p), "p:" + p.id) }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
            val book = bookLine(lib, p)
            Text(book ?: "${p.trackIds.size} ${if (p.audio) "Kapitel" else "Lieder"}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (book != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p.pinned) Icon(Icons.Filled.PushPin, "Fixiert", Modifier.size(18.dp), tint = ORANGE)
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menü") }
            PlaylistMenu(menu, { menu = false }, lib, p)
        }
    }
    }
}

/** ⋮ einer Playlist – wie am Handy. */
@Composable
private fun PlaylistMenu(expanded: Boolean, onDismiss: () -> Unit, lib: RLibrary, p: RPlaylist) {
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    var cover by remember { mutableStateOf(false) }
    var addSongs by remember { mutableStateOf(false) }
    var ownerDlg by remember { mutableStateOf(false) }
    if (addSongs) AddSongsDialog(lib, p) { addSongs = false }
    // Hersteller festlegen/ändern
    if (ownerDlg) NameDialog(
        if (p.owner.isBlank()) "Hersteller festlegen" else "Hersteller ändern", p.owner, "Speichern", { ownerDlg = false }
    ) { n -> ownerDlg = false; PhoneLink.act("plOwner") { put("pl", p.id); put("owner", n.trim()) } }
    val tracks = remember(lib, p) { tracksOf(lib, p) }
    if (cover) PlaylistCoverDialog(p) { cover = false }
    if (rename) NameDialog("Umbenennen", p.name, "Speichern", { rename = false }) { n -> rename = false; PhoneLink.act("plRename") { put("pl", p.id); put("name", n) } }
    if (addTo) AddToPlaylistDialog(tracks) { addTo = false }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text("„${p.name}“ löschen?") },
        text = { Text("Die Lieder selbst bleiben erhalten.") },
        confirmButton = { TextButton(onClick = { delete = false; PhoneLink.act("plDelete") { put("pl", p.id) } }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Abbrechen") } }
    )
    DropdownMenu(expanded, onDismiss) {
        Item("Abspielen", Icons.Filled.PlayArrow) { onDismiss(); playButton(tracks, "p:" + p.id) }
        // wie bei Spotify: direkt aus der Bibliothek suchen und hinzufügen
        Item(if (p.audio) "Kapitel/Folgen hinzufügen …" else "Lieder hinzufügen …", Icons.Filled.Add) { onDismiss(); addSongs = true }
        if (p.audio && PcBooks.resumable(PcBooks.keyOf(p)) != null) Item("Von vorne hören", Icons.Filled.Replay) { onDismiss(); restartBook(lib, p) }
        Item("Zufällig abspielen", Icons.Filled.Shuffle) { onDismiss(); play(tracks.shuffled(), 0, "p:" + p.id) }
        Item("Als Nächstes spielen", Icons.Filled.PlaylistPlay) { onDismiss(); PhoneLink.act("next", tracks.map { it.id }) }
        Item("Zur Warteschlange", Icons.Filled.QueueMusic) { onDismiss(); PhoneLink.act("queue", tracks.map { it.id }) }
        Item("Zu Playlist / Hörbuch …", Icons.Filled.PlaylistAdd) { onDismiss(); addTo = true }
        if (!p.favorites) {
            Item(if (p.pinned) "Fixierung lösen" else "Fixieren", Icons.Filled.PushPin) { onDismiss(); PhoneLink.act("plPin") { put("pl", p.id); put("on", !p.pinned) } }
            // Hersteller (z. B. Electronic Arts): gilt für Playlists und Hörbücher; Hersteller-Playlists stehen nur in der Suche
            if (p.owner.isNotBlank()) {
                Item(if (p.saved) "Aus meinen Playlists entfernen" else "Zu meinen Playlists hinzufügen", if (p.saved) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline) { onDismiss(); PhoneLink.act("plSaved") { put("pl", p.id); put("on", !p.saved) } }
                Item("Hersteller ändern …", Icons.Filled.Business) { onDismiss(); ownerDlg = true }
                Item("Hersteller entfernen (eigene Playlist)", Icons.Filled.PlaylistAdd) { onDismiss(); PhoneLink.act("plOwner") { put("pl", p.id); put("owner", "") } }
            } else Item("Als Hersteller-Playlist festlegen …", Icons.Filled.Business) { onDismiss(); ownerDlg = true }
            Item("Umbenennen …", Icons.Filled.Edit) { onDismiss(); rename = true }
            Item("Cover ändern …", Icons.Filled.Image) { onDismiss(); cover = true }
            if (p.coverStamp > 0) Item("Eigenes Cover entfernen", Icons.Filled.HideImage) { onDismiss(); PhoneLink.act("plCover") { put("pl", p.id); put("url", "") } }
            Item(if (p.audio) "Zu Playlist umwandeln" else "Zu Hörbuch/Podcast umwandeln", if (p.audio) Icons.Filled.PlaylistPlay else Icons.Filled.Headphones) {
                onDismiss(); PhoneLink.act("plAudio") { put("pl", p.id); put("on", !p.audio) }
            }
            Item("Playlist löschen …", Icons.Filled.Delete, danger = true) { onDismiss(); delete = true }
        }
    }
}

/** Cover für Playlist/Hörbuch suchen und setzen (wie am Handy) – das Smartphone speichert es, daher nur mit Verbindung. */
@Composable
private fun PlaylistCoverDialog(p: RPlaylist, onClose: () -> Unit) {
    var q by remember(p) { mutableStateOf(p.name) }
    var search by remember(p) { mutableStateOf(p.name) }
    var results by remember { mutableStateOf<List<Triple<String, String, String>>?>(null) }
    LaunchedEffect(search) {
        results = null
        kotlinx.coroutines.delay(250)
        results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PhoneLink.coverSearch(search) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Cover · ${p.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!PhoneLink.connected) Text("Das Cover speichert das Smartphone – bitte verbinden.", color = MaterialTheme.colorScheme.error)
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                    trailingIcon = { TextButton(onClick = { search = q }) { Text("Suchen") } })
                val r = results
                if (r == null) Text("Suche …", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (r.isEmpty()) Text("Nichts gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else ScrollGridDesktop(r) { (thumb, full, label) ->
                    Column(Modifier.width(140.dp).clickable { onClose(); PhoneLink.act("plCover") { put("pl", p.id); put("url", full) } }.padding(4.dp)) {
                        WebImage(thumb, Modifier.size(132.dp).clip(RoundedCornerShape(8.dp)))
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } }
    )
}

@Composable
private fun Item(text: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val c = if (danger) MaterialTheme.colorScheme.error else LocalContentColor.current
    DropdownMenuItem(text = { Text(text, color = if (danger) c else Color.Unspecified) }, leadingIcon = { Icon(icon, null, tint = c) }, onClick = onClick)
}

@Composable
private fun PlaylistDetail(lib: RLibrary, p: RPlaylist, onBack: () -> Unit) {
    val tracks = remember(lib, p) { tracksOf(lib, p) }
    val cur = PhoneLink.state?.track?.id
    var menu by remember { mutableStateOf(false) }
    var addSongs by remember { mutableStateOf(false) }
    var find by remember(p.id) { mutableStateOf<String?>(null) }
    val fw = Names.fold(find.orEmpty().trim())
    if (addSongs) AddSongsDialog(lib, p) { addSongs = false }
    // Passende Lieder, die noch nicht drin sind
    val key = "p:" + p.id
    val recScope = androidx.compose.runtime.rememberCoroutineScope()
    fun loadRecs() {
        recScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val old = PcSuggest.recs[key].orEmpty()
            val new = try { PcSuggest.pick(lib, tracks.shuffled().take(25), p.trackIds.toSet() + old, 10) } catch (e: Exception) { emptyList() }
            if (new.isNotEmpty()) PcSuggest.recs[key] = new
        }
    }
    androidx.compose.runtime.LaunchedEffect(p.id, tracks.isEmpty()) { if (!p.audio && tracks.isNotEmpty() && PcSuggest.recs[key] == null) loadRecs() }
    val recIds = PcSuggest.recs[key].orEmpty()
    // Steuert der PC das Smartphone, bekommt es dieselbe Liste zum Weiterspielen
    androidx.compose.runtime.LaunchedEffect(recIds, Local.on, PhoneLink.connected) {
        if (!Local.on && PhoneLink.connected && recIds.isNotEmpty()) PhoneLink.phoneCmd(org.json.JSONObject().put("cmd", "recs").put("pl", p.id).put("ids", org.json.JSONArray(recIds)))
    }
    val recs = if (p.audio) emptyList() else recIds.filter { it !in p.trackIds }.mapNotNull { lib.byId[it] }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        BigHeader(
            p.name, (if (p.owner.isNotBlank()) "Hersteller: ${p.owner} · " else "") + "${tracks.size} ${if (p.audio) "Kapitel" else "Songs"} · " + lengthText(tracks.sumOf { it.durationMs }),
            { PlaylistCover(p, it, 480) }, tracks, "p:" + p.id
        ) {
            // Hersteller-Playlist: „+“ legt sie in deine Playlists (wie bei Spotify), nochmal klicken entfernt sie wieder
            if (p.owner.isNotBlank()) IconButton(onClick = { PhoneLink.act("plSaved") { put("pl", p.id); put("on", !p.saved) } }) {
                Icon(if (p.saved) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline, if (p.saved) "Aus meinen Playlists entfernen" else "Zu meinen Playlists hinzufügen", tint = ORANGE)
            }
            IconButton(onClick = { find = if (find == null) "" else null }) { Icon(Icons.Filled.Search, "In der Liste suchen") }
            OutlinedButton(onClick = { addSongs = true }) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text(" Hinzufügen") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menü") }
                PlaylistMenu(menu, { menu = false }, lib, p)
            }
        }
        // Hörbuch: dort weiter, wo man aufgehört hat – oder von vorne
        val book = bookLine(lib, p)
        if (book != null && PhoneLink.state?.ctx != "p:" + p.id) Row(
            Modifier.padding(horizontal = 24.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(ORANGE.copy(alpha = 0.14f))
                .clickable { play(tracks, 0, "p:" + p.id) }.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Bookmark, null, Modifier.size(20.dp), tint = ORANGE)
            Text(book, Modifier.padding(horizontal = 10.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = ORANGE)
            TextButton(onClick = { restartBook(lib, p) }) { Text("Von vorne") }
        }
        if (tracks.isEmpty()) Text("Noch leer – über ⋮ an einem Lied › Playlist hinzufügen.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        find?.let { q -> OutlinedTextField(q, { find = it }, Modifier.padding(horizontal = 24.dp).width(380.dp), singleLine = true, placeholder = { Text("In der Liste suchen") }) }
        TrackTable(tracks, cur, Modifier.fillMaxSize(), match = { fw.isEmpty() || Names.fold("${it.title} ${it.artist} ${it.album}").contains(fw) },
            onMove = if (p.favorites) null else { from, to -> PhoneLink.act("plMove", listOf(from, to)) { put("pl", p.id) } },
            onRemove = { t -> PhoneLink.act("plSet", listOf(t.id)) { put("add", org.json.JSONArray()); put("rem", org.json.JSONArray(listOf(p.id))) } },
            footer = {
            if (fw.isEmpty() && recs.isNotEmpty()) {
                item(key = "rec_h") {
                    androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Empfohlen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ORANGE)
                        TextButton(onClick = { loadRecs() }) { Text("Neu laden", color = ORANGE) }
                    }
                }
                items(recs.size, key = { "rec:${recs[it].id}" }) { i ->
                    val t = recs[i]
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { TrackRow(t, t.id == cur) { play(recs, i, key) } }
                        IconButton(onClick = { PhoneLink.act("plSet", listOf(t.id)) { put("add", org.json.JSONArray(listOf(p.id))); put("rem", org.json.JSONArray()) } }) {
                            Icon(Icons.Filled.Add, "Zur Playlist hinzufügen", tint = ORANGE)
                        }
                    }
                }
            }
        }) { l, i -> play(l, i, "p:" + p.id) }
    }
}

/** Name eingeben (neue Playlist, Umbenennen). */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, Modifier.width(380.dp), singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onOk(v.trim()) }, enabled = v.isNotBlank()) { Text(confirm, color = ORANGE) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

// ---------------------------------------------------------------- Zu Playlist hinzufügen

/** „Zu Playlist hinzufügen“ wie am Handy: Umschalter Playlists ⇄ Hörbücher, Suche, „+ Neu“, Häkchen setzen/entfernen, „Fertig“. */
@Composable
fun AddToPlaylistDialog(tracks: List<RTrack>, onDismiss: () -> Unit) {
    val lib = PhoneLink.library ?: return
    val ids = remember(tracks) { tracks.map { it.id }.toHashSet() }
    val initial = remember(tracks) { lib.playlists.filter { ids.isNotEmpty() && it.trackIds.toHashSet().containsAll(ids) }.map { it.id }.toHashSet() }
    val checked = remember { mutableStateListOf<String>().also { it.addAll(initial) } }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf<String?>(null) }
    var showAudio by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    // Wie viele der Lieder schon drin sind (Stand beim Öffnen, damit beim Anklicken nichts springt)
    val already = remember(tracks) { lib.playlists.associate { p -> val have = p.trackIds.toHashSet(); p.id to ids.count { it in have } } }
    val fq = q.trim().lowercase()
    // wie am Smartphone: fixierte zuerst, dann nach „zuletzt hinzugefügt“; Listen, in denen die Lieder schon stecken, nach oben
    val ordered = lib.playlists.filter { it.audio == showAudio && !it.favorites && (it.owner.isBlank() || it.saved || fq.isNotEmpty()) && (fq.isEmpty() || SearchEngine.looseMatch(it.name + " " + it.owner + " " + SearchEngine.related(Names.fold(it.name)), fq)) }
        .sortedWith(compareByDescending<RPlaylist> { it.pinned }.thenByDescending { it.lastAdded })
        .sortedByDescending { p -> val n = already[p.id] ?: 0; if (n == 0) 0 else if (n >= ids.size) 2 else 1 }
    val toAdd = checked.filter { it !in initial }
    val toRemove = initial.filter { it !in checked }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (tracks.size == 1) "Zu Playlist hinzufügen" else "${tracks.size} Lieder hinzufügen") },
        text = {
            Column(Modifier.width(520.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { showAudio = !showAudio }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                        Icon(if (showAudio) Icons.Filled.Headphones else Icons.Filled.QueueMusic, null, Modifier.size(20.dp))
                        Text(if (showAudio) "  Hörbücher & Podcasts" else "  Playlists")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Text(" Neu") }
                }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 6.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
                    placeholder = { Text(if (showAudio) "Hörbuch suchen" else "Playlist suchen") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
                newName?.let { n ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(true, { if (!it) newName = null })
                        Box(Modifier.padding(start = 10.dp).size(56.dp).clip(RoundedCornerShape(8.dp)).background(placeholderColor(n)), contentAlignment = Alignment.Center) {
                            Text(n.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(n, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("neu", style = MaterialTheme.typography.bodySmall, color = ORANGE)
                        }
                    }
                }
                ScrollColumn(Modifier.fillMaxWidth().height(380.dp)) {
                    items(ordered, key = { it.id }) { p ->
                        val on = p.id in checked
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { if (on) checked.remove(p.id) else checked.add(p.id) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(on, null)
                            PlaylistCover(p, Modifier.padding(start = 10.dp).size(56.dp).clip(RoundedCornerShape(8.dp)), 160)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val n = already[p.id] ?: 0
                                Text(
                                    "${p.trackIds.size} Lieder" + when {
                                        n == 0 -> ""
                                        n >= ids.size -> if (ids.size == 1) " · schon drin" else " · alle schon drin"
                                        else -> " · $n von ${ids.size} schon drin"
                                    },
                                    style = MaterialTheme.typography.bodySmall, color = if (n > 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (p.pinned) Icon(Icons.Filled.PushPin, "Fixiert", Modifier.padding(end = 8.dp).size(18.dp), tint = ORANGE)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val audio = showAudio
                    val nn = newName
                    PhoneLink.act("plSet", tracks.map { it.id }) {
                        put("add", org.json.JSONArray(toAdd)); put("rem", org.json.JSONArray(toRemove))
                        if (nn != null) { put("new", nn); put("audio", audio) }
                    }
                    onDismiss()
                },
                enabled = toAdd.isNotEmpty() || toRemove.isNotEmpty() || newName != null
            ) { Text("Fertig", color = ORANGE) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
    if (creating) NameDialog(if (showAudio) "Neues Hörbuch / Podcast" else "Neue Playlist", "", "Erstellen", { creating = false }) { n -> creating = false; newName = n }
}

/** Kein Handy und keine eigene Musik: kurzer Hinweis statt leerer Seite. */
@Composable
fun NotConnectedPane() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(PhoneLink.status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


/**
 * Equalizer-Symbol (drei Balken) wie am Handy – bewegt sich echt zur Musik: Pegel aus der Wiedergabe am PC bzw. die vorab
 * ausgewerteten Pegel des Liedes, wenn das Handy spielt. Pausiert: Balken stehen still.
 */
@Composable
fun RealEq(color: Color, modifier: Modifier = Modifier.size(width = 18.dp, height = 16.dp)) {
    var bars by remember { mutableStateOf(listOf(0.35f, 0.6f, 0.3f)) }
    LaunchedEffect(Unit) {
        val cur = floatArrayOf(0.35f, 0.6f, 0.3f)
        var t = 0f
        while (true) {
            androidx.compose.runtime.withFrameMillis { }
            t += 0.016f
            val s = PhoneLink.state
            val lv = PhoneLink.levels()
            val target = when {
                s?.playing != true -> floatArrayOf(0.35f, 0.6f, 0.3f)
                lv != null -> {
                    val lo = Math.sqrt(lv.first.coerceIn(0f, 1f).toDouble()).toFloat()
                    val hi = Math.sqrt(lv.second.coerceIn(0f, 1f).toDouble()).toFloat()
                    floatArrayOf(0.12f + 0.88f * lo, 0.12f + 0.88f * ((lo + hi) / 2f), 0.12f + 0.88f * hi)
                }
                // Pegel noch nicht da: ruhige Bewegung, bis sie kommen
                else -> floatArrayOf(0.5f + 0.4f * Math.sin(t * 7.0).toFloat(), 0.5f + 0.4f * Math.sin(t * 9.0 + 1).toFloat(), 0.5f + 0.4f * Math.sin(t * 6.0 + 2).toFloat())
            }
            for (i in 0..2) cur[i] += (target[i] - cur[i]) * 0.35f
            bars = listOf(cur[0], cur[1], cur[2])
        }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (h in bars) Box(Modifier.weight(1f).fillMaxHeight(h.coerceIn(0.08f, 1f)).clip(RoundedCornerShape(1.dp)).background(color))
    }
}

// ---------------------------------------------------------------- Verlauf („Zuletzt gehört“) und Songradio

/** Kennung eines Albums wie am Smartphone: „album:Interpret:Album“. */
internal fun albumCtx(l: List<RTrack>): String = l.firstOrNull()?.let { "album:${it.artist}:${it.album}" } ?: ""

internal fun historyTracks(lib: RLibrary, c: PcHistory.Ctx): List<RTrack> = when (c.kind) {
    "playlist" -> lib.playlists.firstOrNull { it.id == c.ctx.substring(2) }?.let { tracksOf(lib, it) }.orEmpty()
    else -> { val byRel = lib.tracks.associateBy { it.rel }; c.rels.mapNotNull { byRel[it] } }
}

private fun historyKind(kind: String) = when (kind) { "radio" -> "Songradio"; "aradio" -> "Interpreten-Radio"; else -> "Playlist" }

private fun historyAgo(t: Long): String {
    val d = System.currentTimeMillis() - t
    val day = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
    return when {
        d < 60_000 -> "gerade eben"
        d < 3600_000 -> "vor ${d / 60_000} Min."
        t >= day -> "heute " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date(t))
        t >= day - 86_400_000 -> "gestern"
        else -> java.text.SimpleDateFormat("d. MMM", java.util.Locale.GERMANY).format(java.util.Date(t))
    }
}

/** Zuletzt gehörte Listen dieses Reiters (Playlists bzw. Hörbücher; Radios nur bei den Playlists). */
private fun historyFor(lib: RLibrary, audio: Boolean): List<PcHistory.Ctx> = PcHistory.recent().filter { c ->
    // Alben, Interpreten, Genres nur auf der Startseite
    if (c.kind == "album" || c.kind == "artist" || c.kind == "genre") false
    else if (c.kind == "playlist") lib.playlists.any { it.id == c.ctx.substring(2) && it.audio == audio } else !audio
}

@Composable
internal fun HistoryCover(lib: RLibrary, c: PcHistory.Ctx, tracks: List<RTrack>, modifier: Modifier) {
    val p = if (c.kind == "playlist") lib.playlists.firstOrNull { it.id == c.ctx.substring(2) } else null
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (p != null) PlaylistCover(p, Modifier.fillMaxSize(), 320)
        else {
            val img = rememberCover(tracks.firstOrNull()?.id, 320)
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (c.kind == "radio" || c.kind == "aradio") Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Radio, null, Modifier.size(15.dp), tint = Color.White)
            }
        }
    }
}

/** „Zuletzt gehört“ oben auf der Playlist- bzw. Hörbücher-Seite: Kacheln, „Alle“ öffnet den ganzen Verlauf. */
@Composable
private fun RecentStrip(lib: RLibrary, audio: Boolean, onOpen: (PcHistory.Ctx) -> Unit, onAll: () -> Unit) {
    val tick = PcHistory.tick
    val list = remember(tick, lib, audio) { historyFor(lib, audio).take(14) }
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Zuletzt gehört", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = ORANGE)
            TextButton(onClick = onAll) { Text("Alle") }
        }
        ScrollRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.ctx }) { c ->
                val tracks = remember(c.ctx, c.last, lib) { historyTracks(lib, c).take(1) }
                Column(Modifier.width(128.dp).clip(RoundedCornerShape(10.dp)).clickable { onOpen(c) }) {
                    val now = isNowCtx(c.ctx)
                    Box(Modifier.size(128.dp)) {
                        HistoryCover(lib, c, tracks, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)))
                        PlayOverlay(now, Modifier.align(Alignment.BottomEnd).padding(6.dp), 34.dp) { if (now) PhoneLink.togglePlay() else play(historyTracks(lib, c), 0, c.ctx) }
                    }
                    Text(c.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp), color = if (now) ORANGE else Color.Unspecified)
                }
            }
        }
    }
}

/** Ein Songradio (oder Interpreten-Radio) als eigene Seite: durchscrollen, abspielen, neu erzeugen, als Playlist speichern. */
@Composable
private fun HistoryListPage(lib: RLibrary, ctx: String, onBack: () -> Unit) {
    val tick = PcHistory.tick
    val c = remember(tick, ctx) { PcHistory.ctx(ctx) }
    // aus dem Verlauf entfernt: zurück (nicht mitten im Zeichnen umschalten)
    if (c == null) { LaunchedEffect(ctx) { onBack() }; return }
    val tracks = remember(c.ctx, c.rels, lib) { historyTracks(lib, c) }
    val cur = PhoneLink.state?.track?.id
    var save by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        BigHeader(
            c.label.substringAfter(" · "),
            historyKind(c.kind) + " · ${tracks.size} Songs · " + lengthText(tracks.sumOf { it.durationMs }) + " · " + historyAgo(c.last),
            { HistoryCover(lib, c, tracks.take(1), it) }, tracks, ctx
        ) {
            if (c.kind == "radio") IconButton(onClick = {
                c.ctx.removePrefix("radio:").toLongOrNull()?.let { id -> PhoneLink.cmd(org.json.JSONObject().put("cmd", "radio").put("id", id).put("show", false)) }
            }) { Icon(Icons.Filled.Refresh, "Neu erzeugen", Modifier.size(26.dp)) }
            TextButton(onClick = { save = true }) { Icon(Icons.Filled.PlaylistAdd, null); Text("  Als Playlist speichern") }
        }
        if (c.kind == "radio") Text("Erzeugt aus Genres, Schlagwörtern, deinen Playlists und deinem Hörverhalten.", Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TrackTable(tracks, cur, Modifier.fillMaxSize()) { l, i -> play(l, i, ctx) }
    }
    if (save) NameDialog("Als Playlist speichern", if (c.kind == "radio") "Radio: " + c.label.substringAfter(" · ") else c.label, "Speichern", { save = false }) { n ->
        save = false
        PhoneLink.addToPlaylists(tracks.map { it.id }, emptyList(), n)
    }
}

/** Der ganze Verlauf: Listen und zuletzt gehörte Lieder. */
@Composable
private fun RecentPage(lib: RLibrary, audio: Boolean, onOpen: (PcHistory.Ctx) -> Unit, onBack: () -> Unit) {
    val tick = PcHistory.tick
    val lists = remember(tick, lib, audio) { historyFor(lib, audio) }
    val songs = remember(tick, lib) { val byRel = lib.tracks.associateBy { it.rel }; PcHistory.recentRels(150).mapNotNull { byRel[it] } }
    val cur = PhoneLink.state?.track?.id
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        Text("Zuletzt gehört", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium)
        ScrollBox(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
            for (c in lists) Row(Modifier.fillMaxWidth().clickable { onOpen(c) }.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val tracks = remember(c.ctx, lib) { historyTracks(lib, c).take(1) }
                HistoryCover(lib, c, tracks, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(c.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(historyKind(c.kind) + " · " + historyAgo(c.last), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { PcHistory.remove(c.ctx) }) { Icon(Icons.Filled.Close, "Aus dem Verlauf entfernen") }
            }
        }
        if (!audio && songs.isNotEmpty()) {
            Text("Lieder", Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE)
            TrackTable(songs, cur, Modifier.fillMaxSize()) { l, i -> play(l, i, "recent") }
        }
        if (lists.isEmpty() && songs.isEmpty()) Text("Noch nichts gehört", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** Aktionsmenü einer Gruppe (Interpret, Album, Genre) – per Rechtsklick: abspielen, als Nächstes, Warteschlange, zu Playlist. */
@Composable
private fun GroupMenu(expanded: Boolean, onDismiss: () -> Unit, title: String, ids: List<Long>, onPlay: () -> Unit) {
    var addTo by remember { mutableStateOf(false) }
    val lib = PhoneLink.library
    if (addTo && lib != null) AddToPlaylistDialog(ids.mapNotNull { lib.byId[it] }) { addTo = false }
    DropdownMenu(expanded, onDismiss) {
        Text(title, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        HorizontalDivider()
        Item("Abspielen", Icons.Filled.PlayArrow) { onDismiss(); onPlay() }
        Item("Als Nächstes spielen", Icons.Filled.PlaylistPlay) { onDismiss(); PhoneLink.act("next", ids) }
        Item("Zur Warteschlange", Icons.Filled.QueueMusic) { onDismiss(); PhoneLink.act("queue", ids) }
        Item("Zu Playlist / Hörbuch …", Icons.Filled.PlaylistAdd) { onDismiss(); addTo = true }
    }
}


/**
 * „Lieder hinzufügen“ (wie bei Spotify, gleich am Smartphone): in der Bibliothek suchen, mit + direkt in diese Playlist bzw.
 * dieses Hörbuch. Ohne Suchwort: zuletzt neu hinzugekommene Lieder. Bei Hörbüchern auch Hörbuch-Dateien.
 */
@Composable
private fun AddSongsDialog(lib: RLibrary, p: RPlaylist, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val live = PhoneLink.library?.playlists?.firstOrNull { it.id == p.id } ?: p
    val inList = live.trackIds.toHashSet()
    val q = query.trim()
    val res by produceState<List<RTrack>?>(null, q, lib) {
        if (q.isNotEmpty()) kotlinx.coroutines.delay(120)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val src = if (p.audio) lib.tracks + lib.books else lib.tracks
            if (q.isEmpty()) src.sortedByDescending { it.added }.take(40)
            else PcTags.filter(src, q).sortedBy { it.title.lowercase() }.take(300)
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Column { Text(if (p.audio) "Kapitel/Folgen hinzufügen" else "Lieder hinzufügen"); Text("zu „${p.name}“ · ${inList.size} drin", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        text = {
            Column(Modifier.width(640.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("In der Bibliothek suchen") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) })
                if (q.isEmpty()) Text("Zuletzt neu in der Bibliothek", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE)
                val list = res
                if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp), color = ORANGE)
                else if (list.isEmpty()) Text("Nichts gefunden", Modifier.padding(vertical = 12.dp))
                else ScrollColumn(Modifier.heightIn(max = 520.dp)) {
                    items(list, key = { it.id }) { t ->
                        val has = t.id in inList
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(t.id, 40)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (has) Icon(Icons.Filled.CheckCircle, "Schon drin", Modifier.padding(12.dp), tint = ORANGE)
                            else IconButton(onClick = { PhoneLink.addToPlaylists(listOf(t.id), listOf(p.id), null) }) { Icon(Icons.Filled.AddCircleOutline, "Hinzufügen") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fertig", color = ORANGE) } }
    )
}
