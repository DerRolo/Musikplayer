package de.musikplayer.desktop

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow

/**
 * Interpreten-Angabe wie bisher angezeigt („A; B feat. C“), aber jeder einzelne Interpret ist für sich anklickbar
 * ([onOpen] bekommt den Einzelnamen). Ein Lied mit mehreren Interpreten steht bei jedem von ihnen (siehe Names.artistParts).
 */
@Composable
fun ArtistLinks(
    artist: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, underline: Boolean = true,
    maxLines: Int = 1, onOpen: ((String) -> Unit)?
) {
    val parts = remember(artist) { Names.artistParts(artist) }
    val deco = if (onOpen != null && underline) TextDecoration.Underline else null
    if (onOpen == null || parts.size < 2) {
        Text(artist, modifier.then(if (onOpen != null) Modifier.pointerInput(artist) { detectTapGestures { onOpen(parts.first()) } } else Modifier),
            style = style, color = color, textDecoration = deco, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    // Wo steht welcher Einzelname im angezeigten Text? (Groß/klein egal; nicht gefunden = ganzer Text gehört zum ersten)
    val ranges = remember(artist, parts) {
        var from = 0
        parts.mapNotNull { p ->
            val i = artist.indexOf(p, from, ignoreCase = true)
            if (i < 0) null else { from = i + p.length; Triple(i, i + p.length, p) }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        artist,
        modifier.pointerInput(artist, ranges) {
            detectTapGestures { pos ->
                val off = layout?.getOffsetForPosition(pos) ?: 0
                val hit = ranges.firstOrNull { off >= it.first && off < it.second }
                    ?: ranges.minByOrNull { minOf(kotlin.math.abs(off - it.first), kotlin.math.abs(off - it.second)) }
                onOpen(hit?.third ?: parts.first())
            }
        },
        style = style, color = color, textDecoration = deco, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it }
    )
}
