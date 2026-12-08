@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package de.musikplayer.desktop

import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp

/**
 * Mehrfachauswahl wie am Handy – für Lieder, Interpreten, Alben, Genres, Playlists und Hörbücher gleich:
 * Strg/Umschalt + Klick oder der Kreis oben links (beim Darüberfahren) wählt aus; ist etwas gewählt, wählt jeder Klick weiter aus.
 * Gewählt werden immer Lieder (bei Gruppen: alle Lieder der Gruppe).
 */
object Pick {
    var set by mutableStateOf<Set<Long>>(emptySet())
    val active: Boolean get() = set.isNotEmpty()
    fun has(ids: List<Long>) = ids.isNotEmpty() && ids.all { it in set }
    fun toggle(ids: List<Long>) { set = if (has(ids)) set - ids.toSet() else set + ids }
    fun clear() { set = emptySet() }
    fun tracks(): List<RTrack> { val lib = PhoneLink.library ?: return emptyList(); return lib.tracks.filter { it.id in set } }
}

/** Auswahlfähiger Bereich: Klick = [onClick], mit Strg/Umschalt oder bei aktiver Auswahl = auswählen. */
@Composable
fun PickBox(ids: List<Long>, modifier: Modifier = Modifier, onClick: () -> Unit, onSecondary: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    var ctrl by remember { mutableStateOf(false) }
    var hover by remember { mutableStateOf(false) }
    val sel = Pick.has(ids)
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .onPointerEvent(PointerEventType.Enter) { hover = true }
            .onPointerEvent(PointerEventType.Exit) { hover = false }
            .onPointerEvent(PointerEventType.Press) {
                ctrl = it.keyboardModifiers.isCtrlPressed || it.keyboardModifiers.isShiftPressed
                // Rechtsklick: Aktionsmenü (wo es eins gibt)
                if (it.buttons.isSecondaryPressed) onSecondary?.invoke()
            }
            .background(if (sel) ORANGE.copy(alpha = 0.18f) else Color.Transparent)
            .clickable { if (ctrl || Pick.active) Pick.toggle(ids) else onClick() }
    ) {
        content()
        if ((hover || Pick.active) && ids.isNotEmpty()) Icon(
            if (sel) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, if (sel) "Abwählen" else "Auswählen",
            Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black.copy(alpha = 0.35f)).clickable { Pick.toggle(ids) },
            tint = if (sel) ORANGE else Color.White
        )
    }
}

/** Leiste über dem Inhalt, solange etwas gewählt ist. */
@Composable
fun PickBar() {
    if (!Pick.active) return
    var addTo by remember { mutableStateOf(false) }
    val ids = Pick.set.toList()
    if (addTo) AddToPlaylistDialog(Pick.tracks()) { addTo = false }
    Row(
        Modifier.fillMaxWidth().background(ORANGE.copy(alpha = 0.16f)).padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${ids.size} Lieder ausgewählt", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE)
        TextButton(onClick = { PhoneLink.act("next", ids) }) { Icon(Icons.Filled.PlaylistPlay, null, Modifier.size(18.dp)); Text("  Als Nächstes") }
        TextButton(onClick = { PhoneLink.act("queue", ids) }) { Icon(Icons.Filled.QueueMusic, null, Modifier.size(18.dp)); Text("  Warteschlange") }
        TextButton(onClick = { addTo = true }) { Icon(Icons.Filled.PlaylistAdd, null, Modifier.size(18.dp)); Text("  Zur Playlist") }
        TextButton(onClick = { PhoneLink.act("fav", ids) }) { Icon(Icons.Filled.Favorite, null, Modifier.size(18.dp)); Text("  Favorit") }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        TextButton(onClick = { Pick.clear() }) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Text("  Abwählen") }
    }
}
