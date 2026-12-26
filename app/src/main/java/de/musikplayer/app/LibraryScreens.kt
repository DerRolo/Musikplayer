@file:OptIn(ExperimentalFoundationApi::class)

package de.musikplayer.app

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.SegmentedButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.toMutableStateList
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import kotlin.math.roundToInt
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Reagiert einmal, wenn der Reiter ein zweites Mal angetippt wurde (zurück auf die oberste Ebene). */
@Composable
fun OnReset(reset: Int, block: () -> Unit) {
    var handled by rememberSaveable { mutableIntStateOf(reset) }
    LaunchedEffect(reset) { if (reset != handled) { handled = reset; block() } }
}

/** Ausgewählte Lieder (Gedrückt-halten startet die Auswahl). */
class Selection {
    val ids = mutableStateListOf<Long>()
    val active: Boolean get() = ids.isNotEmpty()
    fun toggle(id: Long) { if (!ids.remove(id)) ids.add(id) }
    fun setAll(all: List<Long>) { ids.clear(); ids.addAll(all) }
    fun clear() = ids.clear()
}

/**
 * Alle Wörter der Suche müssen in Titel, Interpret, Album, Genre, den unsichtbaren Schlagwörtern ([Tags]) vorkommen –
 * oder als Stimmung zum Klang passen („traurig“, „ruhig“, „tanzbar“ …, siehe [MoodWords]). Ohne Akzente, Groß-/Kleinschreibung egal.
 */
fun filterTracks(all: List<Track>, query: String): List<Track> {
    val words = Names.fold(query.trim()).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return all
    // Alles, was pro Suchwort gleich bleibt, einmal vorab – nicht je Lied
    val expanded = words.map { Tags.expandWord(it) }
    val moods = words.map { if (it.length >= 3) MoodWords.moodOf(it) else null }
    fun hit(t: Track, e: SearchCache.Entry, i: Int, w: String, typos: Boolean): Boolean {
        if (w in e.hay) return true
        if (w.length >= 3) {
            if (Tags.matchFolded(e.tagTerms, expanded[i])) return true
            if (e.genres.any { w in it }) return true
            val m = moods[i]
            if (m != null) {
                // deine eigene Einschätzung („Wie fühlt sich das an?“) zählt zuerst, dann der gemessene Klang
                if (m.label in Taste.moods(Taste.relOf(t.path))) return true
                val f = SoundFeels.of(t)
                if (f != null && m.test(f)) return true
            }
        }
        return typos && SearchEngine.typoHit(e.hay, w)
    }
    val exact = all.filter { t -> val e = SearchCache.of(t); words.indices.all { hit(t, e, it, words[it], false) } }
    // Nur wenn es kaum echte Treffer gibt: auch Tippfehler zulassen (echte Treffer bleiben vorn)
    if (exact.size >= 6 || words.none { it.length >= 4 }) return exact
    val seen = exact.toHashSet()
    return exact + all.filter { t -> t !in seen && SearchCache.of(t).let { e -> words.indices.all { hit(t, e, it, words[it], true) } } }
}

/**
 * Gefaltete Suchtexte je Lied, einmal berechnet (Titel/Interpret/Album, Schlagwörter, Genres) – vorher wurde alles bei jedem
 * Tastendruck für alle Lieder neu gefaltet (Unicode-Zerlegung), das machte die Suche in der Bibliothek zäh.
 * Wird neu aufgebaut, wenn sich Bibliothek, Genres oder Schlagwörter ändern.
 */
object SearchCache {
    class Entry(val hay: String, val tagTerms: List<String>, val genres: List<String>)
    private val map = java.util.concurrent.ConcurrentHashMap<String, Entry>()
    @Volatile private var stamp = Long.MIN_VALUE

    fun of(t: Track): Entry {
        val s = Library.version * 1_000_003L + Genres.tick * 31L + Tags.stamp()
        if (s != stamp) synchronized(this) { if (s != stamp) { map.clear(); stamp = s } }
        return map.getOrPut(t.path) {
            val hay = t.sortKey + " " + t.artistKey + " " + Names.fold(t.albumName)
            Entry(hay, Tags.foldedTerms(t.artist, t.albumName), Genres.of(t).map { Names.fold(it) })
        }
    }
}

/** Worüber ein Suchwort (ohne Akzente) dieses Lied außerhalb von Titel/Interpret/Album/Schlagwort findet: "genre", "klang" oder null. */
fun searchHit(t: Track, w: String): String? {
    if (w.length < 3) return null
    if (Genres.of(t).any { w in Names.fold(it) }) return "genre"
    val m = MoodWords.moodOf(w) ?: return null
    // deine eigene Einschätzung („Wie fühlt sich das an?“) zählt zuerst
    if (m.label in Taste.moods(Taste.relOf(t.path))) return "klang"
    val f = SoundFeels.of(t) ?: return null
    return if (m.test(f)) "klang" else null
}

fun groupActions(vm: MusicViewModel, list: List<Track>, context: String, actions: TrackActions?, onBlock: (() -> Unit)? = null): GroupActions {
    // Interpret („a:Name“) oder Album („album:Interpret:Album“): im Jam verbergen
    val artist = context.removePrefix("a:").takeIf { context.startsWith("a:") }
    val album = context.removePrefix("album:").takeIf { context.startsWith("album:") }?.let { it.substringBefore(':') + "\u0000" + it.substringAfter(':') }
    return GroupActions(
        onPlay = { vm.play(list, 0, context) },
        isNow = { vm.playingContext == context },
        isPlaying = { vm.isPlaying },
        onShuffle = { vm.playShuffled(list, context) },
        onPlayNext = { vm.playNext(list) },
        onAddToQueue = { vm.addToQueue(list) },
        onAddToPlaylist = actions?.let { a -> { a.onAddManyToPlaylist(list) } },
        onBlock = onBlock ?: artist?.let { a -> { vm.blockArtist(a) } },
        onJamHide = artist?.let { a -> { vm.toggleJamHiddenArtist(a) } } ?: album?.let { k -> { vm.toggleJamHiddenAlbum(k) } },
        jamHidden = (artist != null && artist in Store.jamHiddenArtists) || (album != null && album in Store.jamHiddenAlbums),
        onGenres = actions?.onGenres?.let { g -> { g(list) } },
        // Gesperrt? Interpret: über die Interpreten-Sperre; sonst: alle Lieder der Gruppe gesperrt
        blocked = if (artist != null) artist in Store.blockedArtists || artist in Store.softBlockedArtists
            else list.isNotEmpty() && list.all { vm.isBlocked(it) },
        onUnblock = if (artist != null) ({ vm.unblockArtist(artist) }) else ({ vm.unblockTracks(list.map { it.path }) }),
        onDissolve = if (album != null) ({ vm.dissolveAlbum(list) }) else null,
        onRadio = artist?.let { a -> { vm.startArtistRadio(a) } }
    )
}

/** Auswahl-Leiste für eine Liste von Liedern (überall gleich). */
@Composable
fun TrackSelectionBar(vm: MusicViewModel, list: List<Track>, actions: TrackActions, sel: Selection, removeLabel: String? = null, onRemove: () -> Unit = {}, onDone: () -> Unit = {}) {
    val done = { sel.clear(); onDone() }
    val chosen = { list.filter { it.id in sel.ids } }
    // Aktionen mit Dialog heben die Auswahl erst nach dem Bestätigen auf (nicht schon beim Öffnen)
    val startTick = remember { vm.selectionDoneTick }
    LaunchedEffect(vm.selectionDoneTick) { if (vm.selectionDoneTick != startTick) done() }
    SelectionBar(
        count = sel.ids.size,
        onClose = { done() },
        onSelectAll = { sel.setAll(list.map { it.id }) },
        onPlaylist = { actions.onAddManyToPlaylist(chosen()) },
        onQueue = { vm.addToQueue(chosen()); done() },
        onPlayNext = { vm.playNext(chosen()); done() },
        onDelete = { actions.onDeleteMany(chosen()) },
        onBlock = { actions.onBlockMany(chosen()); done() },
        onBook = actions.onBook?.let { b -> { b(chosen(), true); done() } },
        onAssign = { actions.onAssignMany(chosen()) },
        onCover = { actions.onCoverMany(chosen()) },
        onNormalize = actions.onNormalize?.let { nz -> { nz(chosen()) } },
        onGenres = actions.onGenres?.let { g -> { g(chosen()) } },
        removeLabel = removeLabel,
        onRemove = { onRemove(); done() }
    )
}

/** Liste von Liedern mit Auswahlmodus. Tippen spielt ab, Gedrückt-halten wählt aus. */
@Composable
fun TrackListBody(
    vm: MusicViewModel,
    list: List<Track>,
    context: String,
    actions: TrackActions,
    sel: Selection,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null
) {
    BackHandler(enabled = sel.active) { sel.clear() }
    Column(modifier) {
        if (sel.active) TrackSelectionBar(vm, list, actions, sel)
        val playingId = vm.current?.mediaId?.substringAfterLast(':')?.toLongOrNull()
        val swipeOk = rememberSwipeAllowed(listState)
        Box(Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(LocalSwipeAllowed provides swipeOk) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            if (header != null) item(key = "header") { header() }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                TrackRow(
                    t, actions,
                    playing = t.id == playingId,
                    modifier = Modifier.fillMaxWidth(),
                    selectionMode = sel.active,
                    selected = t.id in sel.ids,
                    onLongClick = { sel.toggle(t.id) }
                ) {
                    if (sel.active) sel.toggle(t.id) else vm.play(list, i, context)
                }
            }
        }
        }
        ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
        }
    }
}

// ---------- Bibliothek (Titel · Interpreten · Alben) ----------

/**
 * Umschalter oben in der Bibliothek (orange = aktiv): Bibliothek · Interpreten · Alben.
 * An derselben Stelle steht bei Playlists und Hörbüchern „+ Neue …“ – so sieht jeder Reiter gleich aus.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibrarySwitch(mode: Int, onMode: (Int) -> Unit) {
    val labels = listOf("Bibliothek", "Interpreten", "Alben", "Genres")
    val icons = listOf(Icons.Filled.LibraryMusic, Icons.Filled.Person, Icons.Filled.Album, Icons.Filled.Category)
    // Vier Teile: Symbol über dem Namen, damit alle Namen ganz zu lesen sind (nebeneinander wurde es zu eng)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
    ) {
        labels.forEachIndexed { i, l ->
            val on = mode == i
            Column(
                Modifier.weight(1f).background(if (on) ORANGE else Color.Transparent).clickable { onMode(i) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icons[i], null, Modifier.size(18.dp), tint = if (on) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    l, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
                    color = if (on) Color.Black else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** Oranger Knopf an der Stelle des Umschalters (Playlists/Hörbücher): „+ Neue Playlist“ usw. */
@Composable
fun NewListButton(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
        androidx.compose.material3.Button(
            onClick = onClick, modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
        ) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Text("  $label") }
    }
}

@Composable
fun LibraryTab(vm: MusicViewModel, actions: TrackActions, sel: Selection, openArtist: String?, onArtistConsumed: () -> Unit, reset: Int, originBack: (() -> Unit)? = null, onArtistClosed: () -> Unit = {}, onOpenPlaylist: (String) -> Unit = {}) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val holder = rememberSaveableStateHolder()
    val songsState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var modeBefore by rememberSaveable { mutableIntStateOf(0) }
    var fromRequest by rememberSaveable { mutableStateOf(false) }
    // Bibliothek erneut antippen: Grundansicht (Titel) und flüssig nach oben
    OnReset(reset) { if (mode != 0) { mode = 0; fromRequest = false }; scope.launch { songsState.animateScrollToItem(0) } }
    // Interpret/Album aus der Suche oder aus „Alben“ öffnen; Zurück führt wieder dorthin (mit Scroll-Position)
    var innerRequest by rememberSaveable { mutableStateOf<String?>(null) }
    val request = openArtist ?: innerRequest
    var genreOpen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        if (request.startsWith(GENRE_REQ)) {
            // Genre aus der Suche: Genre-Ansicht öffnen, Zurück führt wieder zur Suche
            if (mode != 3) modeBefore = mode; fromRequest = true
            genreOpen = request.removePrefix(GENRE_REQ); innerRequest = null; onArtistConsumed(); mode = 3
        } else { if (mode != 1) modeBefore = mode; fromRequest = true; mode = 1 }
    }
    val openInside: (String) -> Unit = { innerRequest = it }
    val switch: @Composable () -> Unit = { LibrarySwitch(mode) { mode = it; fromRequest = false } }
    Column(Modifier.fillMaxSize()) {
        holder.SaveableStateProvider(mode) {
            when (mode) {
                0 -> SongsTab(vm, actions, sel, songsState, switch, openInside, onOpenPlaylist)
                1 -> ArtistsTab(
                    vm, actions, sel, request?.takeUnless { it.startsWith(GENRE_REQ) }, { innerRequest = null; onArtistConsumed() }, reset, switch, originBack,
                    onClosed = { onArtistClosed(); if (fromRequest) { fromRequest = false; mode = modeBefore } }
                )
                2 -> AlbumsTab(vm, actions, reset, switch, openInside)
                else -> GenresTab(vm, actions, switch, genreOpen, { genreOpen = null }, reset) { if (fromRequest) { fromRequest = false; mode = modeBefore } }
            }
        }
    }
}

// ---------- Titel ----------

@Composable
fun SongsTab(
    vm: MusicViewModel, actions: TrackActions, sel: Selection, listState: LazyListState, switch: @Composable () -> Unit,
    onOpenArtist: (String) -> Unit = {}, onOpenPlaylist: (String) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf("") }
    val ssel = remember { Selection() }
    val searchState = rememberLazyListState()
    val allFresh = remember(vm.tracks, vm.sortBy, vm.sortLevel) { Library.sorted(vm.tracks, vm.sortBy, vm.sortLevel) }
    val all = remember(allFresh) { vm.keepOrder("library", listOf(vm.sortBy, vm.sortLevel), allFresh) { it.path } }
    var lastSort by rememberSaveable { mutableIntStateOf(vm.sortBy.ordinal * 3 + vm.sortLevel) }
    LaunchedEffect(vm.sortBy, vm.sortLevel) {
        val now = vm.sortBy.ordinal * 3 + vm.sortLevel
        if (now != lastSort) { lastSort = now; listState.scrollToItem(0) }
    }
    // Suche und Umschalter laufen beim Runterscrollen stufenlos weg (gleicher Kopf wie bei Playlists, Alben …)
    CollapsingHeader("songs", query.isBlank() && all.size >= 14, header = {
        Column(Modifier.fillMaxWidth()) {
            // Gleiche Suche wie im Such-Reiter: Vorschläge, Interpreten, Alben, Playlists, Hörbücher, Titel
            SearchField(query, { query = it }, "Titel, Interpreten, Alben, Playlists", onSubmit = { picked = query; vm.addRecentSearch(query) })
            switch()
        }
    }) {
        if (query.isNotBlank()) {
            GlobalSearchBody(vm, actions, query, { query = it }, picked, ssel, onOpenArtist, onOpenPlaylist, searchState, onPick = { picked = it })
        } else if (vm.loading && all.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val sortLabel = run {
                val naturalDown = vm.sortBy == SortBy.Added || vm.sortBy == SortBy.Duration || vm.sortBy == SortBy.Plays
                val down = if (vm.sortLevel == 1) !naturalDown else naturalDown
                vm.sortBy.label + if (vm.sortLevel != 2) (if (down) " ↓" else " ↑") else " (aus)"
            }
            // Herz = nur Lieblingssongs (wie der Stern bei Interpreten)
            val shownList = remember(all, vm.onlyFavSongs, vm.favoritePaths) { if (vm.onlyFavSongs) all.filter { vm.isFavorite(it.path) } else all }
            val ctx = if (vm.onlyFavSongs) "favsongs" else "all"
            // Feste Leiste: Anzahl · Herz · Abspielen · Zufällig · Kachel/Liste · Sortierung
            // Bibliothek: Titel · Interpret · Hinzugefügt · Länge · Meistgehört; nochmal tippen dreht die Richtung (dann „aus“)
            val songSorts = SortBy.values().map { b ->
                SortOpt(b.label, when (b) {
                    SortBy.Title -> Icons.Filled.SortByAlpha; SortBy.Artist -> Icons.Filled.Person; SortBy.Added -> Icons.Filled.CalendarMonth
                    SortBy.Duration -> Icons.Filled.Timer; SortBy.Plays -> Icons.Filled.Headphones
                })
            }
            val naturalDown = vm.sortBy == SortBy.Added || vm.sortBy == SortBy.Duration || vm.sortBy == SortBy.Plays
            val songDir: Boolean? = if (vm.sortLevel == 2) null else (if (vm.sortLevel == 1) !naturalDown else naturalDown)
            ListToolbar(
                if (vm.onlyFavSongs) "${shownList.size} Lieblingssongs" else "${all.size} Titel",
                sort = { SortMenu(songSorts, vm.sortBy.ordinal, songDir) { vm.cycleSort(SortBy.values()[it]) } }
            ) {
                val newCount = remember(vm.tracks, vm.seenTick) { vm.newTracks().size }
                // „New“: noch nicht bestätigte Lieder (rote Zahl) – öffnet die Prüfliste
                if (newCount > 0) Box {
                    IconButton(onClick = { vm.openNewSongs() }) { Icon(Icons.Filled.FiberNew, "New", tint = ORANGE) }
                    CountBadge(newCount, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 0.dp))
                }
                IconButton(onClick = { vm.onlyFavSongs = !vm.onlyFavSongs }) {
                    SwapIcon(if (vm.onlyFavSongs) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Nur Lieblingssongs", tint = if (vm.onlyFavSongs) HEART_PINK else LocalContentColor.current)
                }
                // ▶ spielt (zufällig, wenn der Zufall-Schalter an ist); der Schalter daneben spielt nicht los
                IconButton(onClick = { vm.playContext(shownList, ctx) }, enabled = shownList.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Abspielen") }
                ShuffleToggle(vm, ctx)
                IconButton(onClick = { vm.showSongsAsGrid(!vm.songGrid) }) {
                    Icon(if (vm.songGrid) Icons.Filled.ViewList else Icons.Filled.GridView, if (vm.songGrid) "Listenansicht" else "Kachelansicht")
                }
            }
            if (shownList.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (all.isEmpty()) "Keine Musik gefunden" else "Noch keine Lieblingssongs – tippe bei einem Lied auf das Herz")
                }
            } else if (vm.songGrid) {
                val gridState = rememberLazyGridState()
                val playingId = vm.current?.mediaId?.substringAfterLast(':')?.toLongOrNull()
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(8.dp)) {
                        itemsIndexed(shownList, key = { _, t -> t.id }) { i, t ->
                            TrackTile(t, t.id == playingId) { vm.play(shownList, i, ctx) }
                        }
                    }
                    GridScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
                }
            } else {
                TrackListBody(vm, shownList, ctx, actions, sel, listState = listState)
            }
        }
    }
}

/** Lied als Kachel (Kachelansicht der Bibliothek): Cover, Titel, Interpret. */
@Composable
fun TrackTile(t: Track, playing: Boolean, onClick: () -> Unit) {
    Column(Modifier.padding(4.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Cover(listOf(t), t.title, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Fein.inner(10.dp, 4.dp))), sizePx = 300)   // Ecken in Ecken
        Text(
            t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- Alben ----------

/** Alle Alben der Bibliothek (Album + Interpret). Gleicher Aufbau wie Interpreten. Tippen öffnet das Album. */
@Composable
fun AlbumsTab(vm: MusicViewModel, actions: TrackActions, reset: Int, switch: @Composable () -> Unit, onOpen: (String) -> Unit) {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    OnReset(reset) { scope.launch { if (vm.albumGrid) gridState.animateScrollToItem(0) else listState.animateScrollToItem(0) } }
    var query by rememberSaveable { mutableStateOf("") }
    var letter by rememberSaveable { mutableStateOf<String?>(null) }
    // Meistgehört (Standard) · Name · Interpret · Meiste Lieder · Hinzugefügt – jeweils mit Richtung
    val sort = rememberSortChoice(vm, "albums2", listOf(true, false, false, true, true))
    val sorts = listOf(
        SortOpt("Meistgehört", Icons.Filled.Headphones), SortOpt("Name", Icons.Filled.SortByAlpha), SortOpt("Interpret", Icons.Filled.Person),
        SortOpt("Meiste Lieder", Icons.Filled.FormatListNumbered), SortOpt("Hinzugefügt", Icons.Filled.CalendarMonth)
    )
    val sortKey = sort.index * 2 + (if (sort.desc) 1 else 0)
    var lastSort by rememberSaveable { mutableIntStateOf(sortKey) }
    LaunchedEffect(sortKey) { if (sortKey != lastSort) { lastSort = sortKey; gridState.scrollToItem(0); listState.scrollToItem(0) } }
    data class Alb(val artist: String, val name: String, val tracks: List<Track>)
    val albums = remember(vm.tracks) {
        // Sichere Dubletten werden zusammengeführt: gleicher Albumname und mindestens ein gemeinsamer Einzelinterpret
        AlbumCheck.mergedAlbums(vm.tracks).map { Alb(it.artist, it.name, it.tracks.sortedBy { t -> t.sortKey }) }
    }
    val available = remember(albums) { albums.map { Names.letterOf(it.name) }.toSet() }
    val active = letter?.takeIf { it in available }
    val shownFresh = remember(albums, query, active, sortKey) {
        val q = Names.fold(query.trim())
        val f = albums.filter { (q.isEmpty() || SearchEngine.looseMatch(it.name, q) || SearchEngine.looseMatch(it.artist, q)) && (active == null || Names.letterOf(it.name) == active) }
        val asc = when (sort.index) {
            1 -> f.sortedBy { Names.fold(it.name) }
            2 -> f.sortedWith(compareBy({ Names.fold(it.artist) }, { Names.fold(it.name) }))
            3 -> f.sortedWith(compareBy<Alb> { it.tracks.size }.thenByDescending { Names.fold(it.name) })
            4 -> f.sortedBy { a -> a.tracks.maxOf { it.modified } }
            else -> f.sortedWith(compareBy<Alb> { a -> a.tracks.sumOf { vm.plays(it.path) } }.thenByDescending { Names.fold(it.name) })
        }
        sort.apply(asc)
    }
    // Reihenfolge festhalten, bis der Reiter verlassen wird
    val shown = remember(shownFresh) { vm.keepOrder("albums", listOf(query, active, sortKey), shownFresh) { it.artist + "\u0000" + it.name } }
    // Feste Leiste über der Liste: Anzahl · Kachel/Liste · Sortierung
    val sortRow: @Composable () -> Unit = {
        ListToolbar("${shown.size} Alben", sort = { SortMenu(sorts, sort) }) {
            IconButton(onClick = { vm.showAlbumsAsGrid(!vm.albumGrid) }) {
                Icon(if (vm.albumGrid) Icons.Filled.ViewList else Icons.Filled.GridView, if (vm.albumGrid) "Listenansicht" else "Kachelansicht")
            }
        }
    }
    CollapsingHeader("albums", shown.size >= 12, header = {
        Column(Modifier.fillMaxWidth()) {
            SearchField(query, { query = it }, "Album oder Interpret suchen")
            switch()
            LetterBar(active, available) { letter = it }
        }
    }) {
        sortRow()
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (albums.isEmpty()) "Keine Alben – Alben kommen aus den Tags oder aus Album-Ordnern" else "Nichts gefunden", textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(24.dp)) }
        } else if (vm.albumGrid) {
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(8.dp)) {
                    items(shown, key = { it.artist + "\u0000" + it.name }) { a ->
                        GroupTile(a.name, a.tracks, a.tracks.size, false, groupActions(vm, a.tracks, "album:${a.artist}:${a.name}", actions)) { onOpen(Names.artistParts(a.artist).first() + "\u0000album:" + a.name) }
                    }
                }
                GridScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(shown, key = { it.artist + "\u0000" + it.name }) { a ->
                        GroupRow(a.name + "  ·  " + a.artist, a.tracks, a.tracks.size, false, groupActions(vm, a.tracks, "album:${a.artist}:${a.name}", actions)) { onOpen(Names.artistParts(a.artist).first() + "\u0000album:" + a.name) }
                    }
                }
                ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

// ---------- Interpreten ----------

@Composable
fun ArtistsTab(
    vm: MusicViewModel,
    actions: TrackActions,
    sel: Selection,
    openRequest: String?,
    onConsumed: () -> Unit,
    reset: Int,
    switch: @Composable () -> Unit,
    originBack: (() -> Unit)? = null,
    onClosed: () -> Unit = {}
) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open != null) wasOpen = true
        else if (wasOpen) { wasOpen = false; onClosed() }
    }
    var view by rememberSaveable { mutableStateOf("") } // "" Überblick, "*" alle Lieder, sonst Albumname
    val gridState = rememberLazyGridState()
    val artistsListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val ovState = rememberLazyListState()
    val albumRowState = rememberLazyListState()
    var lastOpen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(open) {
        if (open != lastOpen) { lastOpen = open; view = ""; ovState.scrollToItem(0); albumRowState.scrollToItem(0) }
    }
    OnReset(reset) {
        if (view != "" || open != null) { view = ""; open = null }
        else scope.launch { if (vm.artistGrid) gridState.animateScrollToItem(0) else artistsListState.animateScrollToItem(0) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var letter by rememberSaveable { mutableStateOf<String?>(null) }
    // Sortierung: Meistgehört (Standard) · Name · Meiste Lieder · Ohne – jeweils mit Richtung ↑/↓
    val aSort = rememberSortChoice(vm, "artists2", listOf(true, false, true, false))
    val aKey = aSort.index * 2 + (if (aSort.desc) 1 else 0)
    var lastSort by rememberSaveable { mutableIntStateOf(aKey) }
    LaunchedEffect(aKey) {
        if (aKey != lastSort) {
            lastSort = aKey
            gridState.scrollToItem(0); artistsListState.scrollToItem(0)
        }
    }
    // Direkt in ein Album geöffnet (aus Suche/Alben): Zurück schließt dann ganz und führt zum Ursprung zurück
    var directView by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openRequest) {
        if (openRequest != null) {
            val a = openRequest.substringBefore('\u0000')
            val v = openRequest.substringAfter('\u0000', "")
            lastOpen = a      // verhindert, dass die Ansicht gleich wieder auf den Überblick springt
            open = a; view = v; directView = v.isNotEmpty()
            onConsumed()
        }
    }
    BackHandler(enabled = open != null) { open = null; view = ""; originBack?.invoke() }

    val groups = remember(vm.tracks) { Names.groupByArtist(vm.tracks) }
    val artist = open
    if (artist == null) {
        val available = remember(groups) { groups.keys.map { Names.letterOf(it) }.toSet() }
        val activeLetter = letter?.takeIf { it in available }
        val namesFresh = remember(groups, query, activeLetter, aKey, vm.onlyFavArtists, vm.favArtists) {
            val q = Names.fold(query.trim())
            val f = groups.keys.filter { (q.isEmpty() || SearchEngine.looseMatch(it, q)) && (activeLetter == null || Names.letterOf(it) == activeLetter) && (!vm.onlyFavArtists || it in vm.favArtists) }
            // aufsteigend sortieren, die Richtung dreht SortChoice.apply um
            val asc = when (aSort.index) {
                0 -> {
                    val plays = HashMap<String, Int>()
                    vm.tracks.forEach { t -> for (p in Names.artistParts(t.artist)) plays[p] = (plays[p] ?: 0) + vm.plays(t.path) }
                    f.sortedWith(compareBy<String> { plays[it] ?: 0 }.thenByDescending { Names.fold(it) })
                }
                1 -> f.sortedBy { Names.fold(it) }
                2 -> f.sortedWith(compareBy<String> { groups[it]?.size ?: 0 }.thenByDescending { Names.fold(it) })
                else -> { val first = HashMap<String, Int>(); vm.tracks.forEachIndexed { i, t -> for (p in Names.artistParts(t.artist)) first.putIfAbsent(p, i) }; f.sortedBy { first[it] ?: Int.MAX_VALUE } }
            }
            aSort.apply(asc)
        }
        val names = remember(namesFresh) { vm.keepOrder("artists", listOf(query, activeLetter, aKey, vm.onlyFavArtists), namesFresh) { it } }
        val sortOptions = listOf(
            SortOpt("Meistgehört", Icons.Filled.Headphones), SortOpt("Name", Icons.Filled.SortByAlpha),
            SortOpt("Meiste Lieder", Icons.Filled.FormatListNumbered), SortOpt("Ohne Sortierung", Icons.Filled.SwapVert)
        )
        // Zeile über der Liste: Anzahl · Stern (nur Favoriten) · Liste/Kachel · Sortierung – gleich wie bei Alben, Playlists, Hörbüchern
        // Feste Leiste über der Liste: Anzahl · Stern (nur Favoriten) · Kachel/Liste · Sortierung
        val sortRow: @Composable () -> Unit = {
            ListToolbar("${names.size} Interpreten", sort = { SortMenu(sortOptions, aSort) }) {
                IconButton(onClick = { vm.onlyFavArtists = !vm.onlyFavArtists }) {
                    Icon(if (vm.onlyFavArtists) Icons.Filled.Star else Icons.Filled.StarBorder, "Nur Favoriten-Interpreten", tint = if (vm.onlyFavArtists) ORANGE else LocalContentColor.current)
                }
                IconButton(onClick = { vm.showArtistsAsGrid(!vm.artistGrid) }) {
                    Icon(if (vm.artistGrid) Icons.Filled.ViewList else Icons.Filled.GridView, if (vm.artistGrid) "Listenansicht" else "Kachelansicht")
                }
            }
        }
        CollapsingHeader("artists", names.size >= 12, header = {
            Column(Modifier.fillMaxWidth()) {
                SearchField(query, { query = it }, "Interpret suchen")
                switch()
                LetterBar(activeLetter, available) { letter = it }
            }
        }) {
            sortRow()
            if (names.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (vm.onlyFavArtists) "Keine Favoriten-Interpreten" + (if (activeLetter != null) " mit „$activeLetter“" else "") else "Keine Interpreten") }
            } else if (vm.artistGrid) {
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        GridCells.Adaptive(112.dp), Modifier.fillMaxSize(),
                        state = gridState,
                        contentPadding = PaddingValues(8.dp)
                    ) {
                        items(names, key = { it }) { name ->
                            val list = remember(groups, name) { (groups[name] ?: emptyList()).sortedBy { it.sortKey } }
                            GroupTile(name, list, list.size, true, groupActions(vm, list, "a:$name", actions) { vm.blockArtist(name) }.copy(onStar = { vm.toggleFavArtist(name) }, starred = name in vm.favArtists), artistCoverName = name) { view = ""; open = name }
                        }
                    }
                    GridScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize(), state = artistsListState) {
                        items(names, key = { it }) { name ->
                            val list = remember(groups, name) { (groups[name] ?: emptyList()).sortedBy { it.sortKey } }
                            ArtistSwipe(vm, name) {
                                GroupRow(name, list, list.size, true, groupActions(vm, list, "a:$name", actions) { vm.blockArtist(name) }.copy(onStar = { vm.toggleFavArtist(name) }, starred = name in vm.favArtists), star = name in vm.favArtists, artistCoverName = name) { view = ""; open = name }
                            }
                        }
                    }
                    ListScrollbar(artistsListState, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    } else {
        // Ansicht eines Interpreten zeigt auch aus der Mediathek gesperrte Lieder (mit Schloss) – sonst stünde dort aus der
        // Suche „6 Lieder“ und beim Öffnen „keine Lieder“, und man käme nicht mehr ans Entsperren
        val fullList = remember(groups, artist, vm.blockTick) {
            // Nur Hörbuch-Interpret (keine Musik): seine Hörbücher und eigenen Audios zeigen
            (Names.groupByArtist(vm.searchableTracks)[artist]
                ?: Names.groupByArtist(Library.allTracks.filter { Store.isBook(it) && !Store.isBlocked(it) })[artist]
                ?: emptyList()).sortedBy { it.sortKey }
        }
        val albums = remember(fullList) { fullList.groupBy { it.albumName }.filterKeys { it.isNotBlank() }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
        val top = remember(fullList, vm.current) { fullList.filter { vm.plays(it.path) > 0 }.sortedByDescending { vm.plays(it.path) }.take(5) }
        val v = view
        BackHandler(enabled = v != "") {
            if (directView) { directView = false; view = ""; open = null; originBack?.invoke() } else view = ""
        }
        val albumDetail = v.startsWith("album:")
        val detailAlbumName = if (albumDetail) v.removePrefix("album:") else ""
        val shown = if (albumDetail) albums[detailAlbumName].orEmpty() else fullList
        val ctx = if (albumDetail) "album:$artist:$detailAlbumName" else "a:$artist"
        var menu by remember { mutableStateOf(false) }
        var editAlbumFor by remember { mutableStateOf<String?>(null) }
        var albumCover by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
        var artistCoverPicker by remember { mutableStateOf(false) }
        albumCover?.let { (an, tl) ->
            CoverPickerDialog(
                initialQuery = "$artist $an",
                suggestions = listOf(artist, an),
                onDismiss = { albumCover = null },
                onUri = { vm.setTrackCover(tl, uri = it) },
                onUrl = { vm.setTrackCover(tl, url = it) },
                onReset = if (vm.hasOwnCover(tl)) ({ vm.setTrackCover(tl) }) else null
            )
        }
        if (artistCoverPicker) CoverPickerDialog(
            initialQuery = artist,
            onDismiss = { artistCoverPicker = false },
            onUri = { vm.setArtistCover(artist, uri = it) },
            onUrl = { vm.setArtistCover(artist, url = it) },
            onReset = if (artist in Store.artistCovers) ({ vm.setArtistCover(artist, reset = true) }) else null
        )
        editAlbumFor?.let { an ->
            val tl = albums[an].orEmpty()
            if (tl.isNotEmpty()) AlbumEditDialog(
                artist, an, tl,
                onDismiss = { editAlbumFor = null },
                onRenameAlbum = { n -> vm.renameAlbum(tl, n); if (view == an) view = n },
                onRenameFiles = { vm.renameAlbum(tl, an); vm.renameFiles(it) },
                onCover = { albumCover = an to tl }
            )
        }
        if (v == "") BackHandler(enabled = sel.active) { sel.clear() }
        Column(Modifier.fillMaxSize()) {
            if (v == "" && sel.active) TrackSelectionBar(vm, fullList, actions, sel)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Zurück wie die System-Zurück-Taste: direkt geöffnetes Album schließt ganz (zurück zu Alben/Suche)
                TextButton(onClick = {
                    if (v != "" && !directView) view = ""
                    else { directView = false; view = ""; open = null; originBack?.invoke() }
                }) { Text("‹ Zurück") }
                if (v != "") Text(
                    if (albumDetail) detailAlbumName else "$artist · alle Lieder",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
                ) else Spacer(Modifier.weight(1f))
                if (!albumDetail && v != "*") IconButton(onClick = { vm.toggleFavArtist(artist) }) {
                    val on = artist in vm.favArtists
                    Icon(if (on) Icons.Filled.Star else Icons.Filled.StarBorder, "Favoriten-Interpret", tint = if (on) ORANGE else LocalContentColor.current)
                }
                if (v != "" && !albumDetail) ShuffleToggle(vm, ctx)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Alle Lieder …") }
                    GroupMenu(
                        menu, { menu = false },
                        (groupActions(vm, shown, ctx, actions) {
                            if (albumDetail) vm.blockTracks(shown) else vm.blockArtist(artist)
                            open = null
                        }).let { ga ->
                            if (albumDetail) ga.copy(onEdit = { editAlbumFor = detailAlbumName }, onDelete = { actions.onDeleteMany(shown) }) else ga
                        }
                    )
                }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine Lieder") }
            } else if (v != "") {
                if (albumDetail) {
                    // gleicher stufenloser Kopf wie bei Playlists und Hörbüchern
                    CollapsingHeader(
                        ctx, true,
                        header = {
                            AlbumDetailHeader(
                                artist = artist, album = detailAlbumName, tracks = shown,
                                onPlay = { if (shown.isNotEmpty()) vm.playContext(shown, ctx) },
                                shuffle = { ShuffleToggle(vm, ctx) }
                            )
                        }
                    ) {
                        TrackListBody(vm, shown, ctx, actions, sel)
                    }
                } else TrackListBody(vm, shown, ctx, actions, sel)
            } else {
                val playingId = vm.current?.mediaId?.substringAfterLast(':')?.toLongOrNull()
                Box(Modifier.fillMaxSize()) {
                    val swipeOkOv = rememberSwipeAllowed(ovState)
                    androidx.compose.runtime.CompositionLocalProvider(LocalSwipeAllowed provides swipeOkOv) {
                    LazyColumn(Modifier.fillMaxSize(), state = ovState) { // ohne-Balken: ListScrollbar weiter unten (ovState)
                        item(key = "hdr") {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box {
                                        ArtistCover(artist, fullList, Modifier.size(104.dp).clip(CircleShape), sizePx = 256)
                                        Box(Modifier.align(Alignment.BottomEnd).size(30.dp).clip(CircleShape).background(ORANGE).clickable { artistCoverPicker = true }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Edit, "Interpreten-Cover bearbeiten", tint = Color.Black, modifier = Modifier.size(17.dp)) }
                                    }
                                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                        Text(artist, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        val totalPlays = fullList.sumOf { vm.plays(it.path) }
                                        Text(
                                            (if (albums.isNotEmpty()) "${albums.size} Alben · " else "") + "${fullList.size} Lieder" + if (totalPlays > 0) " · $totalPlays× gehört" else "",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Button(onClick = { vm.playContext(fullList, ctx) }, Modifier.weight(1f)) {
                                        Icon(Icons.Filled.PlayArrow, null); Text("  Alle Songs abspielen")
                                    }
                                    ShuffleToggle(vm, ctx)
                                }
                            }
                        }
                        if (top.isNotEmpty()) {
                            item { SectionTitle("Meistgehört") }
                            item {
                                FadeRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
                                    itemsIndexed(top, key = { _, t -> "top" + t.id }) { i, t ->
                                        Column(Modifier.width(124.dp).clickable { vm.play(top, i, ctx) }) {
                                            Box {
                                                Cover(listOf(t), t.title, Modifier.size(124.dp).clip(RoundedCornerShape(10.dp)), sizePx = 256)
                                                Text(
                                                    "${i + 1}", color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                    modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                                if (t.id == playingId) MiniEq(ORANGE, LocalIsPlaying.current)
                                            }
                                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = if (t.id == playingId) ORANGE else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Headphones, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(" ${vm.plays(t.path)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (albums.isNotEmpty()) {
                            item { SectionTitle("Alben (${albums.size})") }
                            item {
                                FadeRow(state = albumRowState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
                                    items(albums.entries.toList(), key = { it.key }) { (name, l) ->
                                        val albumCtx = "album:$artist:$name"
                                        AlbumTile(
                                            name, l,
                                            groupActions(vm, l, albumCtx, actions) { vm.blockTracks(l) }
                                                .copy(onEdit = { editAlbumFor = name }, onDelete = { actions.onDeleteMany(l) }),
                                            playingNow = vm.playingContext == albumCtx && vm.isPlaying,
                                            onShuffle = { vm.playContext(l, albumCtx) },
                                            onClick = { view = "album:$name" }
                                        )
                                    }
                                }
                            }
                        }
                        item { SectionTitle("Lieder (${fullList.size})") }
                        itemsIndexed(fullList.take(5), key = { _, t -> "all" + t.id }) { i, t ->
                            TrackRow(
                                t, actions, playing = t.id == playingId, modifier = Modifier.fillMaxWidth(),
                                selectionMode = sel.active, selected = t.id in sel.ids, onLongClick = { sel.toggle(t.id) }
                            ) { if (sel.active) sel.toggle(t.id) else vm.play(fullList, i, ctx) }
                        }
                        if (fullList.size > 5) item {
                            TextButton(onClick = { view = "*" }, Modifier.padding(horizontal = 8.dp)) { Text("Alle ${fullList.size} Lieder anzeigen ›") }
                        }
                    }
                    }
                    ListScrollbar(ovState, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    }
}

@Composable
private fun AlbumDetailHeader(artist: String, album: String, tracks: List<Track>, onPlay: () -> Unit, shuffle: @Composable () -> Unit) {
    val total = tracks.sumOf { it.durationMs }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(tracks, album, Modifier.size(136.dp).clip(RoundedCornerShape(12.dp)), sizePx = 320)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text("ALBUM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(album, style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(artist, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${tracks.size} Songs · ${formatDuration(total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Button(onClick = onPlay, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Filled.PlayArrow, null); Text("  Play")
            }
            shuffle()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

// ---------- Playlists ----------

@Composable
fun PlaylistsTab(
    vm: MusicViewModel,
    actions: TrackActions,
    onNew: () -> Unit,
    onRename: (Playlist) -> Unit,
    onDeleteList: (Playlist) -> Unit,
    openRequest: String?,
    onConsumed: () -> Unit,
    reset: Int,
    /** true = Reiter „Hörbücher & Podcasts“ (eigene Listen, getrennt von den Musik-Playlists). */
    audio: Boolean = false,
    originBack: (() -> Unit)? = null,
    /** Songradio gestartet o. Ä.: diese Liste aus dem Verlauf öffnen. */
    historyRequest: String? = null,
    onHistoryConsumed: () -> Unit = {},
    /** Erzeugte Liste (Rolo-AI-Mix, Mix für heute) öffnen. */
    genRequest: String? = null,
    onGenConsumed: () -> Unit = {}
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var externalOpen by rememberSaveable { mutableStateOf(false) }
    // Verlauf: "__all__" = ganzer Verlauf, sonst eine Liste daraus (z. B. Songradio); historyFromAll = Zurück führt in den Verlauf
    var historyOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var historyFromAll by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(historyRequest) { if (historyRequest != null) { historyOpen = historyRequest; historyFromAll = false; openId = null; onHistoryConsumed() } }
    val openHistoryCtx: (History.Ctx, Boolean) -> Unit = { c, fromAll ->
        if (c.kind == "playlist") { openId = c.ctx.substring(2); historyOpen = null } else { historyOpen = c.ctx; historyFromAll = fromAll }
    }
    val histSel = remember { Selection() }
    var genOpen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(genRequest) { if (genRequest != null) { genOpen = genRequest; historyOpen = null; openId = null; onGenConsumed() } }
    OnReset(reset) { historyOpen = null; historyFromAll = false; genOpen = null }
    val genCtx = genOpen
    if (genCtx != null) {
        GenListPage(vm, actions, histSel, genCtx, onBack = { genOpen = null; originBack?.invoke() })
        return
    }
    if (historyOpen == "__all__") {
        RecentPage(vm, actions, histSel, audio, onOpen = { openHistoryCtx(it, true) }, onBack = { historyOpen = null })
        return
    }
    val histCtx = historyOpen
    if (histCtx != null) {
        HistoryListPage(vm, actions, histSel, histCtx, onBack = { historyOpen = if (historyFromAll) "__all__" else null; historyFromAll = false })
        return
    }
    val plListState = rememberLazyListState()
    val plGridState = rememberLazyGridState()
    val plScope = rememberCoroutineScope()
    OnReset(reset) { if (openId != null) { openId = null; externalOpen = false } else plScope.launch { plListState.animateScrollToItem(0) } }
    LaunchedEffect(openRequest) {
        if (openRequest != null) { openId = openRequest; externalOpen = true; onConsumed() }
    }
    val closePlaylist = {
        openId = null
        if (externalOpen) { externalOpen = false; originBack?.invoke() }
    }
    BackHandler(enabled = openId != null) { closePlaylist() }
    val open = vm.playlists.firstOrNull { it.id == openId }
    if (open == null) {
        val base = vm.playlistsByUse().filter { it.audio == audio }
        var query by rememberSaveable { mutableStateOf("") }
        var letter by rememberSaveable { mutableStateOf("") }
        val sortKey = if (audio) "audiobooks" else "playlists"
        // Zuletzt gehört (Standard) · Meistgehört · Name · Hinzugefügt · Anzahl Lieder – jeweils mit Richtung; Fixierte bleiben oben
        val sort = rememberSortChoice(vm, sortKey + "3", listOf(true, true, false, true, true))
        val sorts = listOf(
            SortOpt("Zuletzt gehört", Icons.Filled.Restore), SortOpt("Meistgehört", Icons.Filled.Headphones), SortOpt("Name", Icons.Filled.SortByAlpha),
            SortOpt("Hinzugefügt", Icons.Filled.CalendarMonth), SortOpt("Anzahl Lieder", Icons.Filled.FormatListNumbered)
        )
        val histTick = History.tick
        val sortIdx = sort.index * 2 + (if (sort.desc) 1 else 0)
        val available = remember(base) { base.map { Names.letterOf(it.name) }.toSet() }
        val fq = Names.fold(query.trim())
        val fresh = remember(base, vm.playlists, query, letter, sortIdx, if (sort.index == 0) histTick else 0) {
            var l = base
            // Beim Suchen auch Hersteller-Playlists, die noch nicht übernommen sind
            if (fq.isNotEmpty()) l = (l + vm.playlists.filter { it.audio == audio && it.owner.isNotBlank() && !it.saved })
                .filter { SearchEngine.looseMatch(it.name + " " + it.owner + " " + SearchEngine.related(Names.fold(it.name)), fq) }
            if (letter.isNotEmpty()) l = l.filter { Names.letterOf(it.name) == letter }
            // aufsteigend; „Meistgehört“ kommt absteigend aus playlistsByUse()
            val asc = when (sort.index) {
                // nie gehörte zuletzt, darunter nach „zuletzt hinzugefügt“
                0 -> l.sortedWith(compareBy<Playlist>({ History.lastOfPlaylist(it.id) }, { it.lastAdded }))
                2 -> l.sortedBy { Names.fold(it.name) }
                3 -> l.sortedBy { it.lastAdded }
                4 -> l.sortedBy { it.trackPaths.size }
                else -> l.asReversed()
            }
            // Lieblingssongs und fixierte bleiben oben (wie bei „Meistgehört“)
            val sorted = sort.apply(asc)
            if (sort.index == 1) sorted else sorted.filter { it.id == FAV_ID } + sorted.filter { it.id != FAV_ID && it.pinned } + sorted.filter { it.id != FAV_ID && !it.pinned }
        }
        // Reihenfolge einfrieren: Abspielen ändert „Meistgehört“, die Liste springt aber nicht unter dem Finger weg –
        // neu sortiert wird erst beim nächsten Öffnen des Reiters (oder bei anderer Sortierung/Suche/Fixierung)
        val pins = base.filter { it.pinned }.map { it.id }
        val ordered = remember(fresh) { vm.keepOrder(sortKey, listOf(query, letter, sortIdx, pins), fresh) { it.id } }
        val grid = if (audio) vm.audiobookGrid else vm.playlistGrid
        CollapsingHeader(if (audio) "audiobooks" else "playlists", ordered.size >= 5, header = {
            Column(Modifier.fillMaxWidth()) {
                // Gleicher Aufbau wie Bibliothek/Interpreten/Alben: Suche (nur in diesem Reiter), oranger Knopf, Buchstaben, Ansicht + Sortierung
                SearchField(query, { query = it }, if (audio) "Hörbücher & Podcasts suchen" else "Playlists suchen")
                NewListButton(if (audio) "Neues Hörbuch / Podcast" else "Neue Playlist", onNew)
                // Zuletzt gehört: Playlists, Songradios, Alben … – Antippen öffnet, „Alle“ zeigt den ganzen Verlauf
                if (query.isBlank()) RecentStrip(vm, audio, onOpen = { openHistoryCtx(it, false) }, onAll = { historyOpen = "__all__" })
                LetterBar(letter.ifEmpty { null }, available) { letter = it ?: "" }
            }
        }) {
            // Umstellen: gesperrte Dateien, die in Hörbüchern stecken, brauchen die Sperre nicht mehr (Hörbücher sind jetzt eigene Art)
            if (audio) {
                @Suppress("UNUSED_VARIABLE") val tick = vm.blockTick
                val lockedBooks = remember(vm.playlists, vm.blockTick) { vm.blockedInBooks() }
                if (lockedBooks.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp)).background(ORANGE.copy(alpha = 0.14f)).padding(12.dp)) {
                    Text("${lockedBooks.size} Dateien in Hörbüchern sind gesperrt", style = MaterialTheme.typography.labelLarge, color = ORANGE)
                    Text("Hörbücher sind jetzt eine eigene Art: sie erscheinen ohne Sperre nicht mehr in der Bibliothek.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.unblockBooks(lockedBooks) }) { Text("Als Hörbuch führen statt sperren", color = ORANGE) }
                }
            }
            ListToolbar("${ordered.size} " + if (audio) "Listen" else "Playlists", sort = { SortMenu(sorts, sort) }) {
                IconButton(onClick = { vm.showPlaylistsAsGrid(!grid, audio) }) {
                    Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView, if (grid) "Listenansicht" else "Kachelansicht")
                }
            }
            // „Rolo AI“: ohne Suche die Wochen-Mixe als erste Zeile der Liste (scrollen mit weg), beim Suchen ganz unten
            val rolo = !audio && query.isNotBlank()
            val roloTop = !audio && query.isBlank() && letter.isEmpty()
            val discover = if (query.isBlank() && letter.isEmpty()) vm.playlists.filter { it.audio == audio && it.owner.isNotBlank() && !it.saved }.sortedBy { Names.fold(it.name) } else emptyList()
            val discoverBlock: @Composable () -> Unit = {
                Column {
                    Text("Entdecken", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = ORANGE)
                    discover.forEach { p -> PlaylistRow(vm, p, onOpen = { openId = p.id }, onEdit = { onRename(p) }, onDelete = { onDeleteList(p) }) }
                }
            }
            if (ordered.isEmpty() && (fq.isNotEmpty() || letter.isNotEmpty())) {
                ScrollPage(Modifier.fillMaxSize()) {
                    Text("Keine eigene Playlist gefunden", Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (rolo) RoloStrip(vm, query)
                }
            } else if (ordered.isEmpty() && discover.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (audio) "Noch keine Hörbücher" else "Noch keine Playlists",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (if (audio) vm.audiobookGrid else vm.playlistGrid) {
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = plGridState, contentPadding = PaddingValues(6.dp)) {
                        if (roloTop) item(key = "rolo_w", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { RoloStrip(vm, "") }
                        items(ordered, key = { it.id }) { p ->
                            PlaylistTile(vm, p, onOpen = { openId = p.id }, onEdit = { onRename(p) }, onDelete = { onDeleteList(p) })
                        }
                        if (rolo) item(key = "rolo", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { RoloStrip(vm, query) }
                        if (discover.isNotEmpty()) item(key = "discover", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { discoverBlock() }
                    }
                    GridScrollbar(plGridState, Modifier.align(Alignment.CenterEnd))
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize(), state = plListState) {
                        if (roloTop) item(key = "rolo_w") { RoloStrip(vm, "") }
                        items(ordered, key = { it.id }) { p ->
                            PlaylistRow(vm, p, onOpen = { openId = p.id }, onEdit = { onRename(p) }, onDelete = { onDeleteList(p) })
                        }
                        if (rolo) item(key = "rolo") { RoloStrip(vm, query) }
                        if (discover.isNotEmpty()) item(key = "discover") { discoverBlock() }
                    }
                    ListScrollbar(plListState, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    } else {
        val entries = vm.playlistEntries(open.id)
        val ctx = "p:${open.id}"
        var mode by rememberSaveable { mutableIntStateOf(Store.sortPref("playlistDetail", 0)) } // 0 eigene Reihenfolge, 1 zuletzt hinzugefügt, 2 Titel, 3 Interpret, 4 Länge
        val modes = listOf("Eigene Reihenfolge", "Zuletzt hinzugefügt", "Titel", "Interpret", "Länge")
        val order = remember(entries) { entries.toMutableStateList() }
        // Stabile Schlüssel (Lied + n-tes Vorkommen) statt Index in der Liste: Nach dem Verschieben ändern sich die Indizes aller Zeilen,
        // das ließ die Liste springen und Zeilen alte Werte behalten.
        val rowKeys = remember(entries) { val seen = HashMap<Long, Int>(); entries.associate { (i, t) -> i to "${t.id}:${seen.merge(t.id, 1, Int::plus)}" } }
        val entriesNow by rememberUpdatedState(entries)
        val all: List<Pair<Int, Track>> = when (mode) {
            0 -> order
            1 -> if (open.id == FAV_ID) entries else entries.reversed()
            2 -> entries.sortedBy { it.second.sortKey }
            3 -> entries.sortedWith(compareBy({ it.second.artistKey }, { it.second.sortKey }))
            else -> entries.sortedByDescending { it.second.durationMs }
        }
        var find by rememberSaveable(open.id) { mutableStateOf<String?>(null) }
        val fw = Names.fold(find.orEmpty().trim())
        val shown = if (fw.isEmpty()) all else all.filter { (_, t) -> Names.fold("${t.title} ${t.artist} ${t.albumName}").contains(fw) }
        val list = shown.map { it.second }
        val full = all.map { it.second }
        val listState = rememberLazyListState()
        val orderRef by rememberUpdatedState(order)
        val rs = remember(open.id) { ReorderState(listState) { from, to -> orderRef.add(to, orderRef.removeAt(from)) } }
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        val psel = remember(open.id) { Selection() }
        var pick by remember(open.id) { mutableStateOf(false) }
        val selecting = pick || psel.active
        val rmLabel = if (open.audio) "Aus Hörbuch entfernen" else "Aus Playlist entfernen"
        // Passende Lieder, die noch nicht drin sind
        val recScope = androidx.compose.runtime.rememberCoroutineScope()
        androidx.compose.runtime.LaunchedEffect(open.id, full.isEmpty()) {
            if (!open.audio && full.isNotEmpty() && Autoplay.recs[ctx] == null) withContext(Dispatchers.Default) { Autoplay.loadRecs(ctx, full) }
        }
        val inList = full.map { it.id }.toSet()
        val recs = if (open.audio) emptyList() else Autoplay.recs[ctx].orEmpty().filter { it.id !in inList && !Store.isBlocked(it) }
        // Kopf (Bild, Steuerung, Sortierung) läuft stufenlos mit dem Finger weg; oben blendet eine schmale Leiste ein
        CollapsingHeader(
            open.id, true,
            compactBar = {
                PlaylistHeader(
                    vm, open, full, compact = true,
                    onBack = { closePlaylist() },
                    onStart = { vm.playContext(full, ctx) },
                    onEdit = { onRename(open) },
                    onDelete = { onDeleteList(open); openId = null }
                )
            },
            header = {
                Column(Modifier.fillMaxWidth()) {
                    PlaylistHeader(
                        vm, open, full, compact = false,
                        onBack = { closePlaylist() },
                        onStart = { vm.playContext(full, ctx) },
                        onEdit = { onRename(open) },
                        onDelete = { onDeleteList(open); openId = null }
                    )
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SortMenu("Sortierung: " + modes[mode], modes, mode) { mode = it; vm.saveSort("playlistDetail", it) }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { find = if (find == null) "" else null }) { Icon(Icons.Filled.Search, "In der Liste suchen") }
                        if (!selecting) TextButton(onClick = { pick = true }) { Text("Auswählen") }
                    }
                    find?.let { q -> SearchField(q, { find = it }, "In der Liste suchen") }
                }
            }
        ) {
            ReorderEffects(rs)
            BackHandler(enabled = selecting) { psel.clear(); pick = false }
            if (selecting) TrackSelectionBar(vm, list, actions, psel, rmLabel, onRemove = {
                vm.removeFromPlaylistAt(open.id, shown.filter { it.second.id in psel.ids }.map { it.first })
            }, onDone = { pick = false })
            val swipeOkPl = rememberSwipeAllowed(listState)
            Box(Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(LocalSwipeAllowed provides swipeOkPl) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                // Index in der gespeicherten Liste als Schlüssel: dasselbe Lied darf mehrfach vorkommen
                itemsIndexed(shown, key = { _, e -> rowKeys[e.first] ?: e.first }) { i, (idx, t) ->
                    val rowActions = actions.copy(onRemoveFromPlaylist = { vm.removeFromPlaylistAt(open.id, idx) }, removeLabel = rmLabel)
                    if (mode == 0 && !selecting && fw.isEmpty()) {
                        val pos by rememberUpdatedState(i)
                        val isDrag = rs.dragging == i
                        Box(
                            Modifier.fillMaxWidth()
                                .then(
                                    if (isDrag) Modifier.zIndex(1f).graphicsLayer { translationY = rs.delta; shadowElevation = 16f }
                                    else Modifier.animateItemPlacement()
                                )
                                .pointerInput(Unit) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); rs.start(pos) },
                                        onDrag = { change, offset -> change.consume(); rs.drag(offset.y) },
                                        onDragEnd = { rs.end(scope) { from, to -> vm.movePlaylistTrack(open.id, entriesNow[from].first, entriesNow[to].first) } },
                                        onDragCancel = { rs.end(scope) { from, to -> vm.movePlaylistTrack(open.id, entriesNow[from].first, entriesNow[to].first) } }
                                    )
                                }
                        ) {
                            TrackRow(t, rowActions, modifier = Modifier.fillMaxWidth(), compact = true) { vm.play(full, all.indexOfFirst { it.first == idx }, ctx) }
                        }
                    } else {
                        TrackRow(
                            t, rowActions, modifier = Modifier.fillMaxWidth(),
                            selectionMode = selecting, selected = t.id in psel.ids, onLongClick = { psel.toggle(t.id) }
                        ) { if (selecting) psel.toggle(t.id) else vm.play(full, all.indexOfFirst { it.first == idx }, ctx) }
                    }
                }
                if (fw.isEmpty() && recs.isNotEmpty()) {
                    item(key = "rec_h") {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Empfohlen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ORANGE)
                            IconButton(onClick = { recScope.launch(Dispatchers.Default) { Autoplay.loadRecs(ctx, full) } }) { Icon(Icons.Filled.Refresh, "Empfehlungen neu laden") }
                        }
                    }
                    itemsIndexed(recs, key = { _, t -> "rec:${t.id}" }) { i, t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TrackRow(t, actions, modifier = Modifier.weight(1f), compact = true) { vm.play(recs, i, ctx) }
                            IconButton(onClick = { vm.addToPlaylist(open.id, listOf(t)) }) { Icon(Icons.Filled.Add, "Zur Playlist hinzufügen", tint = ORANGE) }
                        }
                    }
                }
            }
            }
            ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}


/** Nach rechts wischen = Stern (Favoriten-Interpret), wie das Herz bei Liedern. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ArtistSwipe(vm: MusicViewModel, name: String, content: @Composable () -> Unit) {
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        positionalThreshold = { total -> total * 0.25f },
        confirmValueChange = { v -> if (v == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) vm.toggleFavArtist(name); false }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = state,
        enableDismissFromEndToStart = false,
        enableDismissFromStartToEnd = LocalSwipeAllowed.current,
        backgroundContent = {
            if (state.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) Box(
                Modifier.fillMaxSize().background(ORANGE).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart
            ) { Icon(Icons.Filled.Star, "Favoriten-Interpret", tint = Color.Black) }
        }
    ) { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } }
}
