package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Linke Seitenleiste wie bei Spotify: oben Bibliothek, Playlists, Hörbücher, Neue Lieder; darunter „+“ und alle Playlists zum Scrollen.
 * Zugeklappt nur Symbole, aufgeklappt mit Namen und Anzahl.
 */
@Composable
fun Sidebar() {
    var open by remember { mutableStateOf(Prefs.sidebarOpen) }
    var plus by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf<Boolean?>(null) } // null = nein, sonst: Hörbuch?
    val lib = PhoneLink.library
    val shown = !Nav.playerOpen

    Column(Modifier.width(if (open) 300.dp else 76.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(vertical = 8.dp)) {
        SideRow(open, Icons.Filled.LibraryMusic, "Bibliothek", shown && Nav.page == Page.Library) { Nav.page = Page.Library; Nav.playerOpen = false; Nav.artist = null }
        SideRow(open, Icons.Filled.PlaylistPlay, "Playlists", shown && Nav.page == Page.Playlists) { Nav.page = Page.Playlists; Nav.playerOpen = false }
        SideRow(open, Icons.Filled.Headphones, "Hörbücher", shown && Nav.page == Page.Audio) { Nav.page = Page.Audio; Nav.playerOpen = false }
        SideRow(open, Icons.Filled.FiberNew, "Neue Lieder", shown && Nav.page == Page.New) { Nav.page = Page.New; Nav.playerOpen = false }
        HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))

        // Kopf der Playlist-Liste: Zuklappen und „+“ (wird beim Öffnen zum ×)
        if (open) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { open = false; Prefs.sidebarOpen = false; Prefs.save() }) { Icon(Icons.Filled.ChevronLeft, "Seitenleiste einklappen") }
            Text("Playlists", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            PlusButton(plus, { plus = it }) { creating = it }
        } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = { open = true; Prefs.sidebarOpen = true; Prefs.save() }) { Icon(Icons.Filled.ChevronRight, "Seitenleiste ausklappen") }
            PlusButton(plus, { plus = it }) { creating = it }
        }

        val pls = remember(lib) {
            lib?.playlists.orEmpty().filter { !it.audio }.let { l ->
                l.filter { it.favorites || it.pinned }.sortedBy { if (it.favorites) 0 else 1 } + l.filter { !it.favorites && !it.pinned }.sortedByDescending { it.useRank }
            }
        }
        ScrollColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
            items(pls, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(8.dp)).clickable { Nav.toPlaylist(p.id) }.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.padding(start = if (open) 0.dp else 8.dp)) { PlaylistCover(p, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)), 160) }
                    if (open) Column(Modifier.padding(start = 12.dp)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text("Playlist · ${p.trackIds.size} Lieder", maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    creating?.let { audio ->
        NameDialog(if (audio) "Neues Hörbuch / Podcast" else "Neue Playlist", "", "Erstellen", { creating = null }) { n ->
            creating = null; PhoneLink.act("plNew") { put("name", n); put("audio", audio) }
        }
    }
}

/** „+“ über der Playlist-Liste: Neue Playlist, Neues Hörbuch, Playlists importieren. Beim Öffnen wird es zum ×; Klick darauf oder daneben schließt. */
@Composable
private fun PlusButton(open: Boolean, setOpen: (Boolean) -> Unit, create: (Boolean) -> Unit) {
    Box {
        IconButton(onClick = { setOpen(!open) }) { Icon(if (open) Icons.Filled.Close else Icons.Filled.Add, if (open) "Schließen" else "Erstellen") }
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
            .background(if (selected) ORANGE.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = if (open) 14.dp else 0.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (open) Arrangement.Start else Arrangement.Center
    ) {
        Icon(icon, label, Modifier.size(24.dp), tint = if (selected) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        if (open) { Spacer(Modifier.width(16.dp)); Text(label, style = MaterialTheme.typography.bodyLarge, color = if (selected) ORANGE else MaterialTheme.colorScheme.onSurface) }
    }
}
