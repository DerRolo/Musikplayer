package de.musikplayer.desktop

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Scroll-Zustand einer Hauptansicht, der beim Verlassen gemerkt wird: „Zurück“ / „Vor“ (Nav) stellt die Position wieder her.
 * Für Seitenleiste und rechte Leiste nicht verwenden (die bleiben ohnehin stehen) – dort einen eigenen Zustand übergeben.
 */
@Composable
fun rememberNavListState(): LazyListState {
    val ctx = remember { Nav.scrollCtx() }
    val slot = remember { Nav.takeSlot(ctx) }
    val saved = remember { Nav.savedScroll(ctx, slot) }
    val st = rememberLazyListState(saved?.first ?: 0, saved?.second ?: 0)
    DisposableEffect(st) { onDispose { Nav.saveScroll(ctx, slot, st.firstVisibleItemIndex, st.firstVisibleItemScrollOffset); Nav.freeSlot(ctx) } }
    return st
}

/** Wie [rememberNavListState] für Kachelraster. */
@Composable
fun rememberNavGridState(): LazyGridState {
    val ctx = remember { Nav.scrollCtx() }
    val slot = remember { Nav.takeSlot(ctx) }
    val saved = remember { Nav.savedScroll(ctx, slot) }
    val st = rememberLazyGridState(saved?.first ?: 0, saved?.second ?: 0)
    DisposableEffect(st) { onDispose { Nav.saveScroll(ctx, slot, st.firstVisibleItemIndex, st.firstVisibleItemScrollOffset); Nav.freeSlot(ctx) } }
    return st
}

/** Wie [rememberNavListState] für Seiten (ScrollPage); wartet kurz, falls der Inhalt erst nach dem Laden hoch genug ist. */
@Composable
fun rememberNavScrollState(): ScrollState {
    val ctx = remember { Nav.scrollCtx() }
    val slot = remember { Nav.takeSlot(ctx) }
    val saved = remember { Nav.savedScroll(ctx, slot)?.first ?: 0 }
    val st = rememberScrollState(saved)
    DisposableEffect(st) { onDispose { Nav.saveScroll(ctx, slot, st.value, 0); Nav.freeSlot(ctx) } }
    if (saved > 0) LaunchedEffect(st) {
        withTimeoutOrNull(2000) { snapshotFlow { st.maxValue }.first { it >= saved } }
        st.scrollTo(saved)
    }
    return st
}

/** Liste mit Scrollbalken rechts – wie am Handy: keine lange Liste ohne Balken. */
@Composable
fun ScrollColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberNavListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: androidx.compose.foundation.layout.Arrangement.Vertical = androidx.compose.foundation.layout.Arrangement.Top,
    content: LazyListScope.() -> Unit
) {
    Box(modifier) {
        LazyColumn(Modifier.fillMaxWidth(), state = state, contentPadding = contentPadding, verticalArrangement = verticalArrangement, content = content)
        Box(Modifier.matchParentSize()) {
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/**
 * Waagerechte Reihe (Kacheln zum Durchblättern, z. B. Startseite, Mixe, Zuletzt gehört) mit Scrollbalken darunter –
 * am PC gibt es kein Wischen, ohne Balken käme man mit der Maus nicht weiter. Mausrad scrollt sie ebenfalls.
 */
@Composable
fun ScrollRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: androidx.compose.foundation.layout.Arrangement.Horizontal = androidx.compose.foundation.layout.Arrangement.Start,
    content: LazyListScope.() -> Unit
) {
    androidx.compose.foundation.layout.Column(modifier) {
        // Ränder weich auslaufen lassen, wo noch Kacheln kommen
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().fadeEdges(state), state = state, contentPadding = contentPadding, horizontalArrangement = horizontalArrangement, content = content)
        androidx.compose.foundation.HorizontalScrollbar(rememberScrollbarAdapter(state), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
    }
}

/** Senkrecht scrollender Bereich (Dialoge, Seitenleisten, kurze Seiten) – immer mit Balken rechts. */
@Composable
fun ScrollBox(
    modifier: Modifier = Modifier,
    verticalArrangement: androidx.compose.foundation.layout.Arrangement.Vertical = androidx.compose.foundation.layout.Arrangement.Top,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val st = androidx.compose.foundation.rememberScrollState()
    Box(modifier) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().verticalScroll(st).padding(end = 12.dp), verticalArrangement = verticalArrangement, content = content)
        VerticalScrollbar(rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd).matchParentSize().wrapContentWidth(Alignment.End))
    }
}

/** Seite mit Scrollbalken (Optionen, Abgleich, Dialoge) – überall gleich wie bei Listen. */
@Composable
fun ScrollPage(
    modifier: Modifier = Modifier.fillMaxSize(),
    padding: androidx.compose.ui.unit.Dp = 24.dp,
    spacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val st = rememberNavScrollState()
    Box(modifier) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().verticalScroll(st).padding(start = padding, top = padding, bottom = padding, end = padding + 12.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing), content = content
        )
        VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd).matchParentSize().wrapContentWidth(Alignment.End))
    }
}
