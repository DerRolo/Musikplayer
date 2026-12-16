@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.desktop

import androidx.compose.material.icons.filled.Home
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Breite → Darstellung: ganz zu, nur Symbole oder mit Namen. */
internal fun sideWidth(raw: Float): Float = when { raw < 50f -> 0f; raw < 170f -> 92f; else -> raw }

/**
 * Schmaler Griff am Rand einer Seitenleiste: mit der Maus ziehen ändert die Breite stufenlos (ganz zu · nur Symbole · mit Namen),
 * der kleine Pfeil klappt zwischen Symbolen und Namen um (bzw. holt eine zugeklappte Leiste zurück).
 */
@Composable
internal fun ResizeHandle(left: Boolean, raw: Float, setRaw: (Float) -> Unit, defaultOpen: Float) {
    val dens = LocalDensity.current.density
    val eff = sideWidth(raw)
    val rawNow by androidx.compose.runtime.rememberUpdatedState(raw)
    var rootX by remember { mutableStateOf(0f) }
    Box(
        Modifier.width(14.dp).fillMaxHeight()
            .onGloballyPositioned { rootX = it.positionInRoot().x }
            .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
            .pointerInput(left) {
                // Absolute Mausposition verwenden: der Griff wandert beim Ziehen selbst mit, relative Werte würden zurückfedern
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startAbs = rootX + down.position.x
                    val startW = rawNow
                    drag(down.id) { ch ->
                        val abs = rootX + ch.position.x
                        setRaw((startW + (if (left) abs - startAbs else startAbs - abs) / dens).coerceIn(0f, 620f))
                        ch.consume()
                    }
                    Prefs.save()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)))
        // Pfeil zeigt, wohin die Leiste beim Klicken wandert
        val expanded = eff > 100f
        val pointsLeft = if (left) expanded else !expanded
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                setRaw(if (expanded) 92f else defaultOpen); Prefs.save()
            },
            contentAlignment = Alignment.Center
        ) { Icon(if (pointsLeft) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight, if (expanded) "Verkleinern" else "Vergrößern", Modifier.size(16.dp)) }
    }
}

/**
 * Linke Seitenleiste wie bei Spotify: oben Bibliothek, Playlists, Hörbücher, Neue Lieder; darunter „+“ und alle Playlists und Hörbücher zum Scrollen.
 * Breite per Maus ziehbar; schmal nur Symbole, breit mit Namen und Anzahl.
 */
@Composable
fun Sidebar() {
    var plus by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf<Boolean?>(null) } // null = nein, sonst: Hörbuch?
    val lib = PhoneLink.library
    val shown = !Nav.playerOpen
    val w = sideWidth(Prefs.sidebarW)
    val open = w > 100f

    if (w > 0f) Column(Modifier.width(w.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(vertical = 8.dp)) {
        SideRow(open, Icons.Filled.Home, "Start", shown && Nav.page == Page.Home) { if (Nav.page == Page.Home && shown) Nav.startRefresh++; Nav.page = Page.Home; Nav.playerOpen = false; Nav.artist = null }
        SideRow(open, Icons.Filled.LibraryMusic, "Bibliothek", shown && Nav.page == Page.Library) { Nav.page = Page.Library; Nav.playerOpen = false; Nav.artist = null }
        SideRow(open, Icons.Filled.PlaylistPlay, "Playlists", shown && Nav.page == Page.Playlists) { Nav.gen = null; Nav.page = Page.Playlists; Nav.playerOpen = false }
        SideRow(open, Icons.Filled.Headphones, "Hörbücher", shown && Nav.page == Page.Audio) { Nav.page = Page.Audio; Nav.playerOpen = false }
        SideRow(open, Icons.Filled.FiberNew, "Neue Lieder", shown && Nav.page == Page.New) { Nav.page = Page.New; Nav.playerOpen = false }
        HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))

        // Kopf der Liste: „+“ (wird beim Öffnen zum ×)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (open) Arrangement.Start else Arrangement.Center) {
            if (open) Text("Deine Listen", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
            PlusButton(plus, { plus = it }) { creating = it }
        }

        // Reihenfolge wie bei den Playlists am Handy: Lieblingssongs, Fixierte, dann nach Nutzung; Hörbücher strikt getrennt danach
        val (lists, books) = remember(lib) {
            val l = lib?.playlists.orEmpty().filter { it.owner.isBlank() || it.saved }
            fun order(x: List<RPlaylist>) = x.filter { it.favorites }.plus(x.filter { it.pinned && !it.favorites }).plus(x.filter { !it.favorites && !it.pinned }.sortedByDescending { it.useRank })
            order(l.filter { !it.audio }) to order(l.filter { it.audio })
        }
        ScrollColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp), state = androidx.compose.foundation.lazy.rememberLazyListState()) {
            item(key = "h-pl") { SideHeader(open, "Playlists") }
            items(lists, key = { it.id }) { p -> SideList(open, p) }
            if (books.isNotEmpty()) {
                item(key = "h-hb") { SideHeader(open, "Hörbücher") }
                items(books, key = { it.id }) { p -> SideList(open, p) }
            }
        }
    }
    ResizeHandle(left = true, raw = Prefs.sidebarW, setRaw = { Prefs.sidebarW = it }, defaultOpen = 320f)
    creating?.let { audio ->
        NameDialog(if (audio) "Neues Hörbuch / Podcast" else "Neue Playlist", "", "Erstellen", { creating = null }) { n ->
            creating = null; PhoneLink.act("plNew") { put("name", n); put("audio", audio) }
        }
    }
}

/** „+“ über der Liste: Neue Playlist, Neues Hörbuch, Playlists importieren. Beim Öffnen wird es zum ×; Klick darauf oder daneben schließt. */
@Composable
private fun PlusButton(open: Boolean, setOpen: (Boolean) -> Unit, create: (Boolean) -> Unit) {
    Box {
        IconButton(onClick = { setOpen(!open) }) { Icon(if (open) Icons.Filled.Close else Icons.Filled.Add, if (open) "Schließen" else "Erstellen", Modifier.size(26.dp)) }
        DropdownMenu(expanded = open, onDismissRequest = { setOpen(false) }) {
            DropdownMenuItem(text = { Text("Neue Playlist") }, leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null) }, onClick = { setOpen(false); create(false) })
            DropdownMenuItem(text = { Text("Neues Hörbuch") }, leadingIcon = { Icon(Icons.Filled.Headphones, null) }, onClick = { setOpen(false); create(true) })
            DropdownMenuItem(text = { Text("Playlists importieren") }, leadingIcon = { Icon(Icons.Filled.FileOpen, null) }, onClick = { setOpen(false); Nav.page = Page.Import; Nav.playerOpen = false })
        }
    }
}

@Composable
private fun SideRow(open: Boolean, icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) ORANGE.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = if (open) 14.dp else 0.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (open) Arrangement.Start else Arrangement.Center
    ) {
        Icon(icon, label, Modifier.size(28.dp), tint = if (selected) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        if (open) { Spacer(Modifier.width(16.dp)); Text(label, style = MaterialTheme.typography.bodyLarge, color = if (selected) ORANGE else MaterialTheme.colorScheme.onSurface) }
    }
}

@Composable
private fun SideHeader(open: Boolean, label: String) {
    if (open) Text(label, Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = ORANGE)
    else HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 20.dp))
}

@Composable
private fun SideList(open: Boolean, p: RPlaylist) {
    val lib = PhoneLink.library
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val st = PhoneLink.state
    val ctx = "p:" + p.id
    val now = st?.ctx == ctx
    val playingNow = now && st?.playing == true
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(8.dp)).clickable { Nav.toPlaylist(p.id) }.padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (open) Arrangement.Start else Arrangement.Center
    ) {
        // Cover: ▶ beim Drüberfahren – Klick startet die Playlist sofort (läuft sie schon: Pause/Weiter), ohne sie zu öffnen
        Box(
            Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).hoverable(hover).clickable {
                if (now) PhoneLink.togglePlay() else if (lib != null) playButton(p.trackIds.mapNotNull { lib.byId[it] }, ctx)
            }
        ) {
            PlaylistCover(p, Modifier.fillMaxSize(), 200)
            if (hovered || playingNow) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (hovered) 0.5f else 0.35f)), contentAlignment = Alignment.Center) {
                if (hovered) SwapIcon(if (playingNow) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playingNow) "Pause" else "Abspielen", Modifier.size(32.dp), tint = Color.White)
                else RealEq(ORANGE, Modifier.size(width = 18.dp, height = 16.dp))
            }
            // fixiert: Stecknadel wie am Handy
            if (p.pinned) Icon(Icons.Filled.PushPin, "Fixiert", Modifier.align(Alignment.TopStart).padding(3.dp).size(16.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(2.dp), tint = Color.White)
        }
        if (open) Column(Modifier.padding(start = 12.dp)) {
            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = if (now) ORANGE else MaterialTheme.colorScheme.onSurface)
            Text(if (p.audio) "Hörbuch · ${p.trackIds.size} Kapitel" else "Playlist · ${p.trackIds.size} Lieder", maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
