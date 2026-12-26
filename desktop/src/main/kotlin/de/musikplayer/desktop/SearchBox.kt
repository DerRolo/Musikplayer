package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Such-Index am PC (gleiche Regeln wie am Smartphone, [SearchEngine]) – einmal je Bibliotheksstand. */
object PcSearch {
    @Volatile private var cache: Pair<RLibrary, List<SearchEngine.Item>>? = null

    private fun genresOf(t: RTrack) = t.genres.ifEmpty { t.genre.split(" · ").filter { it.isNotBlank() } }

    fun index(lib: RLibrary): List<SearchEngine.Item> {
        cache?.takeIf { it.first === lib }?.let { return it.second }
        val out = ArrayList<SearchEngine.Item>(lib.tracks.size + 2000)
        for (t in lib.tracks) out += SearchEngine.Item(SearchEngine.SONG, t.title, t.artist, Names.fold(t.title), Names.fold(t.artist) + " " + Names.fold(t.album), minOf(t.plays, 20) / 2, t)
        // Hörbücher und eigene Audios: eigene Gruppe, hinter der Musik
        for (t in lib.books) out += SearchEngine.Item(SearchEngine.SONG, t.title, "Hörbuch · " + t.artist, Names.fold(t.title), Names.fold(t.artist) + " " + Names.fold(t.album), 0, t)
        // Interpreten, die nur in Hörbüchern vorkommen: eigener Treffer, öffnet ihre Hörbücher
        val musicArtists = lib.tracks.map { Names.fold(it.artist) }.toHashSet()
        for ((n, l) in Names.groupByArtistOf(lib.books) { it.artist }) if (n.isNotBlank() && !n.equals("Unbekannt", true) && Names.fold(n) !in musicArtists)
            out += SearchEngine.Item(SearchEngine.ARTIST, n, "Hörbuch · ${l.size} Titel", Names.fold(n), "", 0, n to l)
        for ((n, l) in Names.groupByArtistOf(lib.tracks) { it.artist }) if (n.isNotBlank() && !n.equals("Unbekannt", true))
            out += SearchEngine.Item(SearchEngine.ARTIST, n, "${l.size} Titel", Names.fold(n), "", minOf(l.size, 30) / 3, n to l)
        for ((k, l) in lib.tracks.filter { it.album.isNotBlank() }.groupBy { it.artist to it.album })
            out += SearchEngine.Item(SearchEngine.ALBUM, k.second, k.first, Names.fold(k.second), Names.fold(k.first), minOf(l.size, 10), Triple(k.first, k.second, l.sortedBy { it.title.lowercase() }))
        val byGenre = LinkedHashMap<String, MutableList<RTrack>>()
        for (t in lib.tracks) for (g in genresOf(t)) byGenre.getOrPut(g) { ArrayList() } += t
        for ((g, l) in byGenre) out += SearchEngine.Item(SearchEngine.GENRE, g, "${l.size} Titel", Names.fold(g), "", minOf(l.size, 20) / 4, g to l)
        for (p in lib.playlists) out += SearchEngine.Item(if (p.audio) SearchEngine.BOOK else SearchEngine.PLAYLIST, p.name, (if (p.owner.isNotBlank()) "von ${p.owner} · " else "") + "${p.trackIds.size} Titel", Names.fold(p.name), Names.fold(p.owner) + " " + SearchEngine.related(Names.fold(p.name)), 5, p)
        cache = lib to out
        return out
    }
}

private class PcSearchRes(val q: String, val comps: List<String>, val top: List<SearchEngine.Hit>, val songs: List<RTrack>)

/**
 * Suchfeld oben mit Vorschlagsliste wie bei Spotify: beim Tippen klappt darunter eine Liste auf – Suchbegriffe zum Vervollständigen
 * und gemischte Top-Treffer (Titel, Interpreten, Alben, Playlists, Mixe; höchstens 3 je Art). Pfeiltasten wählen, Enter öffnet bzw.
 * sucht, Esc schließt. Die Bibliothek darunter filtert wie bisher mit.
 */
@Composable
fun SearchBox(modifier: Modifier, placeholder: String, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf("") }      // nach Enter / Auswahl: Liste zu, bis wieder getippt wird
    var sel by remember { mutableStateOf(-1) }
    val lib = PhoneLink.library
    val q = Names.fold(Nav.search.trim())
    val res by produceState<PcSearchRes?>(null, q, lib) {
        if (q.isEmpty() || lib == null) { value = null; return@produceState }
        delay(30)
        value = withContext(Dispatchers.Default) {
            val idx = PcSearch.index(lib)
            val hits = SearchEngine.hits(idx, q)
            val mixes = if (q.length >= 3) try { RoloMix.forQuery(PcRolo.items(lib), Nav.search.trim(), PcRolo.creator) } catch (e: Exception) { emptyList() } else emptyList()
            val mixHits = mixes.map { SearchEngine.Hit(SearchEngine.Item(SearchEngine.MIX, it.name, "Mix · ${PcRolo.creator}", Names.fold(it.name), "", 0, it), 60) }
            PcSearchRes(q, SearchEngine.completions(idx, q), SearchEngine.top((hits + mixHits).sortedByDescending { it.score }),
                hits.filter { it.item.kind == SearchEngine.SONG }.map { it.item.ref as RTrack })
        }
    }
    val r = res?.takeIf { it.q == q }
    val open = focused && q.isNotEmpty() && Nav.search != submitted && r != null && (r.comps.isNotEmpty() || r.top.isNotEmpty())
    val count = (r?.comps?.size ?: 0) + (r?.top?.size ?: 0)

    fun choose(i: Int) {
        val rr = r ?: return
        if (i < rr.comps.size) { val c = rr.comps[i]; onChange(c); submitted = c; sel = -1; return }
        val h = rr.top.getOrNull(i - rr.comps.size) ?: return
        submitted = Nav.search; sel = -1
        val it = h.item
        @Suppress("UNCHECKED_CAST")
        when (it.kind) {
            SearchEngine.SONG -> { val t = it.ref as RTrack; val i2 = rr.songs.indexOfFirst { x -> x.id == t.id }; if (i2 >= 0) play(rr.songs, i2) else play(listOf(t), 0) }
            SearchEngine.ARTIST -> Nav.toArtist(it.name)
            SearchEngine.ALBUM -> { val a = it.ref as Triple<String, String, List<RTrack>>; Nav.openGroup = (a.second + " · " + a.first) to a.third; Nav.artist = null; Nav.page = Page.Library; Nav.playerOpen = false }
            SearchEngine.GENRE -> Nav.toGenre(it.name)
            SearchEngine.PLAYLIST, SearchEngine.BOOK -> Nav.toPlaylist((it.ref as RPlaylist).id)
            SearchEngine.MIX -> { val m = it.ref as RoloMix.Mix; PcRolo.register(m); Nav.toGen("rolo:${m.id}") }
        }
    }

    Box(modifier) {
        OutlinedTextField(
            Nav.search, { onChange(it); sel = -1 },
            Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionDown -> { if (open && count > 0) { sel = (sel + 1).coerceAtMost(count - 1); true } else false }
                    Key.DirectionUp -> { if (open && count > 0) { sel = (sel - 1).coerceAtLeast(-1); true } else false }
                    Key.Enter, Key.NumPadEnter -> { if (open && sel >= 0) choose(sel) else submitted = Nav.search; true }
                    Key.Escape -> { submitted = Nav.search; sel = -1; true }
                    else -> false
                }
            },
            singleLine = true,
            placeholder = { Text(placeholder, maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (Nav.search.isNotEmpty()) IconButton(onClick = { onChange(""); submitted = ""; sel = -1 }) { Icon(Icons.Filled.Close, "Leeren") } },
            shape = RoundedCornerShape(24.dp)
        )
        val below = with(androidx.compose.ui.platform.LocalDensity.current) { 60.dp.roundToPx() }
        if (open && r != null) Popup(alignment = Alignment.TopStart, offset = IntOffset(0, below), properties = PopupProperties(focusable = false), onDismissRequest = { submitted = Nav.search }) {
            Surface(Modifier.width(520.dp), shape = RoundedCornerShape(12.dp), tonalElevation = 8.dp, shadowElevation = 12.dp) {
                ScrollBox(Modifier.heightIn(max = 560.dp).padding(vertical = 6.dp)) {
                    Text("↑ ↓ wählen · Enter öffnen bzw. suchen · Esc schließen", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for ((i, c) in r.comps.withIndex()) Row(
                        Modifier.fillMaxWidth().background(if (sel == i) ORANGE.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { choose(i) }.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Text(buildAnnotatedString {
                            val at = c.indexOf(q)
                            if (at < 0) append(c) else {
                                append(c.substring(0, at)); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(c.substring(at, at + q.length)); pop(); append(c.substring(at + q.length))
                            }
                        }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (r.comps.isNotEmpty() && r.top.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    for ((j, h) in r.top.withIndex()) {
                        val i = r.comps.size + j
                        val it = h.item
                        Row(
                            Modifier.fillMaxWidth().background(if (sel == i) ORANGE.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { choose(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            @Suppress("UNCHECKED_CAST")
                            val coverId: Long? = when (it.kind) {
                                SearchEngine.SONG -> (it.ref as RTrack).id
                                SearchEngine.ARTIST -> (it.ref as Pair<String, List<RTrack>>).second.firstOrNull()?.id
                                SearchEngine.ALBUM -> (it.ref as Triple<String, String, List<RTrack>>).third.firstOrNull()?.id
                                SearchEngine.GENRE -> (it.ref as Pair<String, List<RTrack>>).second.firstOrNull()?.id
                                SearchEngine.MIX -> lib?.let { l -> PcRolo.tracks(l, it.ref as RoloMix.Mix).firstOrNull()?.id }
                                else -> (it.ref as RPlaylist).trackIds.firstOrNull()
                            }
                            Box(Modifier.size(44.dp).clip(if (it.kind == SearchEngine.ARTIST) CircleShape else RoundedCornerShape(6.dp))) {
                                if (it.kind == SearchEngine.MIX) Box(Modifier.size(44.dp).background(ORANGE.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.AutoAwesome, null, tint = ORANGE) }
                                else Cover(coverId, 44)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when (it.kind) {
                                        SearchEngine.SONG -> "Titel · " + it.sub
                                        SearchEngine.ARTIST -> "Interpret"
                                        SearchEngine.ALBUM -> "Album · " + it.sub
                                        SearchEngine.GENRE -> "Genre"
                                        SearchEngine.MIX -> it.sub
                                        SearchEngine.BOOK -> "Hörbuch · " + it.sub
                                        else -> "Playlist · " + it.sub
                                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
    val l = lib
}
