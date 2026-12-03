package de.musikplayer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Kopf über einer Liste (Playlist, Hörbuch, Album …), der beim Runterscrollen stufenlos mit dem Finger wegläuft und beim
 * Hochscrollen (am Listenanfang) genauso zurückkommt – ohne Sprung. Gemeinsame Komponente: überall, wo ein großer Kopf über einer
 * Liste steht, diese verwenden (AI_RULES 5).
 *
 * [compactBar] (optional): schmale Leiste, die in dem Maß einblendet, wie der Kopf verschwindet (z. B. Zurück, Name, Abspielen).
 * [canCollapse]: bei kurzen Listen bleibt der Kopf stehen (sonst würde die Liste beim Einklappen wieder „loslaufen“).
 */
@Composable
fun CollapsingHeader(
    key: Any,
    canCollapse: Boolean,
    modifier: Modifier = Modifier,
    compactBar: (@Composable () -> Unit)? = null,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit
) {
    // Eingeklappt-Zustand je Liste merken (auch nach Wechsel in einen Detailbildschirm und zurück)
    var offPx by remember(key) { mutableFloatStateOf(CollapseMemory.map[key.toString()] ?: 0f) }
    androidx.compose.runtime.SideEffect { CollapseMemory.map[key.toString()] = offPx }
    val fullRef = remember(key) { intArrayOf(0) }
    val can by rememberUpdatedState(canCollapse)
    // kurze Liste: Kopf wieder ganz zeigen
    if (!canCollapse && offPx != 0f) offPx = 0f
    val conn = remember(key) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (!can || dy >= 0f || offPx >= fullRef[0]) return Offset.Zero
                val n = (offPx - dy).coerceAtMost(fullRef[0].toFloat())
                val used = offPx - n
                offPx = n
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy <= 0f || offPx <= 0f) return Offset.Zero
                val n = (offPx - dy).coerceAtLeast(0f)
                val used = offPx - n
                offPx = n
                return Offset(0f, used)
            }
        }
    }
    Column(modifier.fillMaxSize().nestedScroll(conn)) {
        val progress = if (fullRef[0] > 0) (offPx / fullRef[0]).coerceIn(0f, 1f) else 0f
        if (compactBar != null) Box(
            Modifier.fillMaxWidth().clipToBounds()
                .layout { m, c -> val p = m.measure(c); val h = (p.height * progress).roundToInt(); layout(p.width, h) { p.placeRelative(0, h - p.height) } }
                .graphicsLayer { alpha = progress }
        ) { compactBar() }
        Box(
            Modifier.fillMaxWidth().clipToBounds()
                .layout { m, c ->
                    val p = m.measure(c.copy(maxHeight = Constraints.Infinity))
                    fullRef[0] = p.height
                    val o = offPx.roundToInt().coerceIn(0, p.height)
                    layout(p.width, p.height - o) { p.placeRelative(0, -o) }
                }
        ) { header() }
        body()
    }
}

/** Merkt je Kopf-Schlüssel, wie weit er eingeklappt war. */
object CollapseMemory { val map = HashMap<String, Float>() }
