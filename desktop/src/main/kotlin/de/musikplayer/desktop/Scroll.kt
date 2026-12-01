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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Liste mit Scrollbalken rechts – wie am Handy: keine lange Liste ohne Balken. */
@Composable
fun ScrollColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: LazyListScope.() -> Unit
) {
    Box(modifier) {
        LazyColumn(Modifier.fillMaxWidth(), state = state, contentPadding = contentPadding, content = content)
        Box(Modifier.matchParentSize()) {
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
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
    val st = androidx.compose.foundation.rememberScrollState()
    Box(modifier) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().verticalScroll(st).padding(start = padding, top = padding, bottom = padding, end = padding + 12.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing), content = content
        )
        VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd).matchParentSize().wrapContentWidth(Alignment.End))
    }
}
