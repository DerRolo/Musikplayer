@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.app

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Globale Suche wie bei Spotify: Interpreten, Alben, Playlists, Hörbücher und Titel in einer Liste. */
@Composable
fun SearchTab(
    vm: MusicViewModel,
    actions: TrackActions,
    reset: Int,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf("") }
    val ssel = remember { Selection() }
    OnReset(reset) { query = ""; picked = ""; ssel.clear() }
    val q = Names.fold(query.trim())
    Column(Modifier.fillMaxSize(), verticalArrangement = if (q.isEmpty()) Arrangement.Center else Arrangement.Top) {
        SearchField(query, { query = it }, "Titel, Interpreten, Alben, Playlists", onSubmit = { picked = query; vm.addRecentSearch(query) })
        GlobalSearchBody(vm, actions, query, { query = it }, picked, ssel, onOpenArtist, onOpenPlaylist, onPick = { picked = it })
    }
}

/** Ergebnis einer Suche (im Hintergrund berechnet). */
private class SearchRes(val q: String, val hits: List<SearchEngine.Hit>, val comps: List<String>, val tracks: List<Track>)

/**
 * Inhalt der globalen Suche (ohne Suchfeld). Wird vom Such-Reiter UND vom Suchfeld oben in der Bibliothek benutzt,
 * damit beide genau dasselbe finden und anzeigen. [onOpenArtist] bekommt „Interpret“ oder „Interpret\u0000album:Album“.
 *
 * Wie bei Spotify (gleich am PC): beim Tippen oben „Vorschläge“ – Suchbegriffe zum Vervollständigen und gemischte Top-Treffer
 * (Titel, Interpreten, Alben, Playlists, Mixe, höchstens 3 je Art). Darunter die Abschnitte, die Art mit dem besten Treffer zuerst,
 * je 3 Einträge mit „Alle anzeigen“. Gerechnet wird im Hintergrund – das Tippen bleibt flüssig.
 */
@Composable
fun GlobalSearchBody(
    vm: MusicViewModel,
    actions: TrackActions,
    query: String,
    setQuery: (String) -> Unit,
    picked: String,
    ssel: Selection,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onPick: (String) -> Unit = {}
) {
    val q = Names.fold(query.trim())
    val index by androidx.compose.runtime.produceState<List<SearchEngine.Item>?>(null, System.identityHashCode(vm.searchableTracks), System.identityHashCode(vm.playlists), Genres.tick) { value = vm.searchIndex() }
    val session = remember { SearchEngine.Session() }
    // Sofort antworten (ohne Wartezeit): Treffer und Vorschläge kommen aus dem schon vorbereiteten Index und dem engen Trefferkreis des letzten
    // Buchstabens – Millisekunden. Lieder, die nur über Schlagwort/Genre/Klang passen, folgen kurz danach, wenn das Tippen pausiert.
    // Ist der Index noch nicht fertig (kurz nach dem Start), erscheinen schon Lieder direkt aus der Bibliothek, statt eines Ladebalkens.
    val res by androidx.compose.runtime.produceState<SearchRes?>(null, q, index) {
        val idx = index
        if (q.isEmpty()) { value = null; return@produceState }
        val t0 = System.currentTimeMillis()
        if (idx == null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                SearchRes(q, emptyList(), emptyList(), Library.sorted(filterTracks(vm.searchableTracks, query), SortBy.Title))
            }
            return@produceState
        }
        val first = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val hits = SearchEngine.hits(idx, q, session)
            val songHits = hits.filter { it.item.kind == SearchEngine.SONG }.map { it.item.ref as Track }
            SearchRes(q, hits, SearchEngine.completions(session.candidates(idx, q), q), songHits)
        }
        value = first
        val ms1 = System.currentTimeMillis() - t0
        if (ms1 >= 30) AppLog.i("Suche", "„$q“ Treffer in $ms1 ms (${idx.size} Einträge)")
        kotlinx.coroutines.delay(120)
        val t1 = System.currentTimeMillis()
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val seen = first.tracks.mapTo(HashSet()) { it.id }
            // dazu Lieder, die nur über Schlagwort, Genre oder Klang passen (nach Titel)
            val more = Library.sorted(filterTracks(vm.searchableTracks, query).filter { it.id !in seen }, SortBy.Title)
            SearchRes(q, first.hits, first.comps, first.tracks + more)
        }
        val ms2 = System.currentTimeMillis() - t1
        if (ms2 >= 80) AppLog.i("Suche", "„$q“ Zusatztreffer in $ms2 ms")
    }
    val mixes by androidx.compose.runtime.produceState<List<RoloMix.Mix>>(emptyList(), q) {
        if (q.length < 3) { value = emptyList(); return@produceState }
        kotlinx.coroutines.delay(400)
        value = vm.roloForQuery(query.trim())
    }
    var expanded by remember(q) { mutableStateOf(setOf<Int>()) }

    LaunchedEffect(vm.blockTick) { ssel.clear() }
    Column(Modifier.fillMaxWidth()) {
        val showSug = query != picked
        val r = res
        if (q.isEmpty()) {
            val recent = vm.blockTick.let { Store.recentSearches }
            if (recent.isEmpty()) {
                Text(
                    "Suche nach Titeln, Interpreten, Alben, Genres oder Playlists", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else {
                Header("Zuletzt gesucht")
                for (rs in recent) {
                    Row(Modifier.fillMaxWidth().clickable { setQuery(rs); onPick(rs) }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rs, Modifier.weight(1f).padding(start = 16.dp), maxLines = 1)
                        IconButton(onClick = { vm.removeRecentSearch(rs) }) { Icon(Icons.Filled.Close, "Entfernen") }
                    }
                }
            }
        } else if (r == null) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), color = ORANGE)
        } else if (r.hits.isEmpty() && r.tracks.isEmpty() && mixes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nichts gefunden") }
        } else {
            val playingId = vm.current?.mediaId?.substringAfterLast(':')?.toLongOrNull()
            val mixHits = mixes.map { SearchEngine.Hit(SearchEngine.Item(SearchEngine.MIX, it.name, "Mix · von ${vm.roloCreator}", Names.fold(it.name), "", 0, it), 60) }
            val top = SearchEngine.top((r.hits + mixHits).sortedByDescending { it.score })
            val byKind = SearchEngine.byKind(r.hits.filter { it.item.kind != SearchEngine.SONG })
            val (bookTracks, music) = remember(r) { r.tracks.partition { Store.isBook(it) } }
            // Abschnitte: die Art mit dem besten Treffer zuerst (Titel nur über Schlagwort/Genre/Klang zählen wenig)
            val best = HashMap<Int, Int>()
            for ((k, l) in byKind) best[k] = l.first().score
            if (r.tracks.isNotEmpty()) best[SearchEngine.SONG] = r.hits.firstOrNull { it.item.kind == SearchEngine.SONG }?.score ?: 30
            val order = best.keys.sortedWith(compareByDescending<Int> { best[it] ?: 0 }.thenBy { it })
            fun openHit(h: SearchEngine.Hit) {
                vm.addRecentSearch(query)
                val it = h.item
                when (it.kind) {
                    SearchEngine.SONG -> { val t = it.ref as Track; val l = if (Store.isBook(t)) bookTracks else music; val i = l.indexOfFirst { x -> x.id == t.id }; if (i >= 0) vm.play(l, i, "s") else vm.play(listOf(t), 0, "s") }
                    SearchEngine.ARTIST -> onOpenArtist(it.name)
                    SearchEngine.ALBUM -> { @Suppress("UNCHECKED_CAST") val a = it.ref as Triple<String, String, List<Track>>; onOpenArtist(a.first + "\u0000album:" + a.second) }
                    SearchEngine.GENRE -> onOpenArtist(GENRE_REQ + it.name)
                    SearchEngine.PLAYLIST, SearchEngine.BOOK -> onOpenPlaylist((it.ref as Playlist).id)
                    SearchEngine.MIX -> openRoloMix(vm, it.ref as RoloMix.Mix)
                }
            }
            ScrollColumn(Modifier.fillMaxSize(), state = listState) {
                if (showSug) {
                    // Suchbegriffe zum Vervollständigen (antippen = so suchen)
                    items(r.comps, key = { "c_$it" }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { setQuery(c); onPick(c); vm.addRecentSearch(c) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(boldPrefix(c, q), Modifier.weight(1f).padding(start = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // gemischte Top-Treffer
                    items(top, key = { "s_" + it.item.kind + "_" + it.item.name + "_" + it.item.sub }) { h -> SuggestRow(vm, h) { openHit(h) } }
                    item(key = "sug_end") { androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
                }
                for (kind in order) {
                    if (kind == SearchEngine.SONG) {
                        if (music.isEmpty()) continue
                        val n = if (SearchEngine.SONG in expanded) music.size else minOf(5, music.size)
                        if (ssel.active) item(key = "selection_t") { TrackSelectionBar(vm, music, actions, ssel) }
                        item(key = "h_t") { Header("Titel · ${music.size}") }
                        itemsIndexed(music.take(n), key = { _, t -> "t_" + t.id }) { i, t ->
                            TrackRow(
                                t, actions, playing = t.id == playingId, modifier = Modifier.fillMaxWidth(),
                                selectionMode = ssel.active, selected = t.id in ssel.ids, onLongClick = { ssel.toggle(t.id) }
                            ) {
                                if (ssel.active) ssel.toggle(t.id) else { vm.addRecentSearch(query); vm.play(music, i, "s") }
                            }
                        }
                        if (music.size > 5) item(key = "m_t") { MoreRow(SearchEngine.SONG in expanded, "Alle ${music.size} Titel anzeigen") { expanded = expanded xor SearchEngine.SONG } }
                        continue
                    }
                    val list = byKind[kind].orEmpty()
                    if (list.isEmpty()) continue
                    // Playlists: eigene und Hörbücher getrennt wie die Reiter
                    val title = when (kind) { SearchEngine.ARTIST -> "Interpreten"; SearchEngine.ALBUM -> "Alben"; SearchEngine.GENRE -> "Genres"; SearchEngine.BOOK -> "Hörbücher & Podcasts"; else -> "Playlists" }
                    val n = if (kind in expanded) list.size else minOf(3, list.size)
                    item(key = "h_$kind") { Header("$title · ${list.size}") }
                    items(list.take(n), key = { "k${kind}_" + it.item.name + "|" + it.item.sub }) { h -> SectionRow(vm, h, actions) { openHit(h) } }
                    if (list.size > 3) item(key = "m_$kind") { MoreRow(kind in expanded, "Alle ${list.size} anzeigen") { expanded = expanded xor kind } }
                }
                // Hörbücher und eigene Audios: eigener Abschnitt hinter der Musik
                if (bookTracks.isNotEmpty()) {
                    val n = if (99 in expanded) bookTracks.size else minOf(5, bookTracks.size)
                    item(key = "h_hb") { Header("Hörbücher & eigene Audios · ${bookTracks.size}") }
                    itemsIndexed(bookTracks.take(n), key = { _, t -> "hb_" + t.id }) { i, t ->
                        TrackRow(t, actions, playing = t.id == playingId, modifier = Modifier.fillMaxWidth()) { vm.addRecentSearch(query); vm.play(bookTracks, i, "s") }
                    }
                    if (bookTracks.size > 5) item(key = "m_hb") { MoreRow(99 in expanded, "Alle ${bookTracks.size} anzeigen") { expanded = expanded xor 99 } }
                }
                // „Rolo AI“: passende Mixe zum Suchwort – ganz unten, nach deinen eigenen Treffern, scrollt mit
                item(key = "rolo") { RoloStrip(vm, query) }
            }
        }
    }
}

private infix fun Set<Int>.xor(k: Int): Set<Int> = if (k in this) this - k else this + k

/** Eingabe fett, der vervollständigte Rest normal (wie bei Spotify). */
private fun boldPrefix(c: String, q: String): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    val i = c.indexOf(q)
    if (i < 0) { append(c); return@buildAnnotatedString }
    append(c.substring(0, i))
    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append(c.substring(i, i + q.length)); pop()
    append(c.substring(i + q.length))
}

@Composable
private fun MoreRow(open: Boolean, label: String, onClick: () -> Unit) {
    Text(if (open) "Weniger anzeigen" else label, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        style = MaterialTheme.typography.labelLarge, color = ORANGE)
}

/** Ein Eintrag in einem Abschnitt (Interpret, Album, Genre, Playlist) – mit Menü wie bisher. */
@Composable
private fun SectionRow(vm: MusicViewModel, h: SearchEngine.Hit, actions: TrackActions, onOpen: () -> Unit) {
    val it = h.item
    @Suppress("UNCHECKED_CAST")
    when (it.kind) {
        SearchEngine.ARTIST -> { val (name, list) = it.ref as Pair<String, List<Track>>; GroupRow(name, list, list.size, true, groupActions(vm, list, "a:$name", actions), artistCoverName = name, onClick = onOpen) }
        SearchEngine.ALBUM -> { val (ar, al, list) = it.ref as Triple<String, String, List<Track>>; GroupRow("$al  ·  $ar", list, list.size, false, groupActions(vm, list, "album:$ar:$al", actions), onClick = onOpen) }
        SearchEngine.GENRE -> { val (name, list) = it.ref as Pair<String, List<Track>>; GroupRow(name, list, list.size, false, groupActions(vm, list, "g:$name", actions), onClick = onOpen) }
        else -> { val p = it.ref as Playlist; val list = vm.playlistEntries(p.id).map { e -> e.second }; GroupRow(p.name, list, p.trackPaths.size, false, groupActions(vm, list, "p:${p.id}", null), onClick = onOpen) }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
    )
}

/** Vorschlag in der gemischten Liste: Bild (rund bei Interpreten), Name, Art · Interpret. */
@Composable
private fun SuggestRow(vm: MusicViewModel, h: SearchEngine.Hit, onClick: () -> Unit) {
    val it = h.item
    @Suppress("UNCHECKED_CAST")
    val pics: List<Track> = remember(it) {
        when (it.kind) {
            SearchEngine.SONG -> listOf(it.ref as Track)
            SearchEngine.ARTIST -> (it.ref as Pair<String, List<Track>>).second.take(4)
            SearchEngine.ALBUM -> (it.ref as Triple<String, String, List<Track>>).third.take(1)
            SearchEngine.GENRE -> (it.ref as Pair<String, List<Track>>).second.take(4)
            SearchEngine.MIX -> vm.roloTracks(it.ref as RoloMix.Mix).take(4)
            else -> vm.playlistEntries((it.ref as Playlist).id).map { e -> e.second }.take(4)
        }
    }
    val label = when (it.kind) {
        SearchEngine.SONG -> "Titel · " + it.sub
        SearchEngine.ARTIST -> "Interpret"
        SearchEngine.ALBUM -> "Album · " + it.sub
        SearchEngine.GENRE -> "Genre"
        SearchEngine.MIX -> it.sub
        SearchEngine.BOOK -> "Hörbuch · " + it.sub
        else -> "Playlist · " + it.sub
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(pics, it.name, Modifier.size(48.dp).clip(RoundedCornerShape(if (it.kind == SearchEngine.ARTIST) 24.dp else 8.dp)), 128)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.basicMarquee(iterations = 1, initialDelayMillis = 1000, velocity = 40.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
