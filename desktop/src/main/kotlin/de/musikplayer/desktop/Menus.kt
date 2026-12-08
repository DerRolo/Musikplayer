package de.musikplayer.desktop

import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Aktionsmenü eines Liedes – wie am Handy und überall gleich (Liste, Warteschlange, großer Player):
 * oben die Schnellreihe (Als Nächstes, Warteschlange, Playlist, Favorit), darunter Songradio, Interpret,
 * „Bearbeiten ›“, Datei im Ordner zeigen, unten Sperren. Bearbeiten nur mit Stift an (Handy verbunden).
 */
@Composable
fun TrackMenu(expanded: Boolean, onDismiss: () -> Unit, track: RTrack, onAddToPlaylist: () -> Unit) {
    // aktueller Stand (Herz, Vorschlag) aus der Bibliothek
    val t = PhoneLink.library?.byId?.get(track.id) ?: track
    val close = onDismiss
    var confirmDel by remember { mutableStateOf(false) }
    if (confirmDel) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDel = false },
        title = { Text("Lied löschen?") },
        text = { Text("„${t.title}“ von ${t.artist.ifBlank { "?" }} kommt in den Windows-Papierkorb und verschwindet per Sync auch auf dem Smartphone.") },
        confirmButton = { androidx.compose.material3.Button(onClick = { confirmDel = false; deleteFromPc(t) }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("Löschen") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDel = false }) { Text("Abbrechen") } }
    )
    DropdownMenu(expanded, onDismiss) {
        Row(Modifier.padding(horizontal = 4.dp)) {
            QuickAction(Icons.Filled.PlaylistPlay, "Als Nächstes") { close(); PhoneLink.act("next", listOf(t.id)) }
            QuickAction(Icons.Filled.QueueMusic, "Warteschlange") { close(); PhoneLink.act("queue", listOf(t.id)) }
            QuickAction(Icons.Filled.PlaylistAdd, "Playlist") { close(); onAddToPlaylist() }
            QuickAction(if (t.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorit", if (t.fav) HEART else LocalContentColor.current) {
                close(); PhoneLink.act("fav", listOf(t.id))
            }
        }
        HorizontalDivider()
        MenuEntry("Songradio", Icons.Filled.Radio) { close(); PhoneLink.radio(t.id) }
        if (t.artist.isNotBlank()) MenuEntry("Zum Interpreten", Icons.Filled.Person) { close(); Nav.toArtist(t.artist) }
        // Bearbeiten = ein Dialog mit allem (Cover, Name, Interpret, Album, Genres, Schlagwörter) – keine Einzelpunkte mehr
        if (PcLibrary.byId(t.id) != null) MenuEntry("Bearbeiten …", Icons.Filled.Edit, warn = true) { close(); if (!Edit.on) Edit.set(true); Edit.dialog = Edit.Dialog.Track(t) }
        MenuEntry("Datei im Ordner zeigen", Icons.Filled.FolderOpen) { close(); showInFolder(t) }
        HorizontalDivider()
        // Hörbuch statt Musik (verschwindet aus Bibliothek/Suche/Mixen, bleibt bei den Hörbüchern) – unabhängig vom Sperren
        if (Edit.usable) {
            val isBook = PhoneLink.library?.books?.any { it.id == t.id } == true
            if (isBook) MenuEntry("Kein Hörbuch (wieder Musik)", Icons.Filled.MusicNote) { close(); PhoneLink.edit("unbook", listOf(t.id)) }
            else MenuEntry("Als Hörbuch markieren", Icons.Filled.MenuBook) { close(); PhoneLink.edit("book", listOf(t.id)) }
            // ganzer Ordner: gilt auch für später hinzugefügte Dateien
            val dir = t.rel.replace('\\', '/').substringBeforeLast('/', "")
            if (dir.isNotEmpty()) {
                if (BookFolders.isMarked(dir)) MenuEntry("Ordner „${dir.substringAfterLast('/')}“ wieder Musik", Icons.Filled.MusicNote) { close(); BookFolders.set(dir, false) }
                else MenuEntry("Ordner „${dir.substringAfterLast('/')}“ als Hörbuch", Icons.Filled.MenuBook) { close(); BookFolders.set(dir, true) }
            }
        }
        if (Edit.usable) MenuEntry("Sperren", Icons.Filled.Lock, warn = true) { close(); PhoneLink.edit("block", listOf(t.id)) }
        MenuEntry("Löschen …", Icons.Filled.Delete, warn = true) { close(); confirmDel = true }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, tint: Color = LocalContentColor.current, onClick: () -> Unit) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Menüeintrag; orange = ändert Dateien bzw. sperrt (wie am Handy). */
@Composable
private fun MenuEntry(text: String, icon: ImageVector, warn: Boolean = false, onClick: () -> Unit) {
    val c = if (warn) ORANGE else Color.Unspecified
    DropdownMenuItem(
        text = { Text(text, color = c) },
        leadingIcon = { Icon(icon, null, tint = if (warn) ORANGE else LocalContentColor.current) },
        onClick = onClick
    )
}

@Composable
private fun MenuGroup(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = ORANGE) },
        leadingIcon = { Icon(icon, null, tint = ORANGE) },
        trailingIcon = { Icon(Icons.Filled.ChevronRight, null, Modifier.size(18.dp)) },
        onClick = onClick
    )
}

/** Die Datei dieses Liedes im Explorer zeigen – wenn sie auf diesem PC liegt (Musikordner/Syncthing). */
fun showInFolder(t: RTrack) {
    val f = PcLibrary.find(t.title, t.artist, t.durationMs, t.fileName, t.size)?.let { PcLibrary.fileOf(it) }
    if (f == null || !f.exists()) { PhoneLink.message = "Diese Datei liegt nicht auf diesem PC"; return }
    try { ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() }
    catch (e: Exception) { try { java.awt.Desktop.getDesktop().open(f.parentFile) } catch (e2: Exception) { PhoneLink.message = "Ordner ließ sich nicht öffnen" } }
}

/** Lied vom PC löschen (Windows-Papierkorb); Syncthing nimmt es auch vom Handy. */
fun deleteFromPc(t: RTrack) {
    val f = PcLibrary.find(t.title, t.artist, t.durationMs, t.fileName, t.size)?.let { PcLibrary.fileOf(it) }
    if (f == null || !f.exists()) { PhoneLink.message = "Diese Datei liegt nicht auf diesem PC"; return }
    Preview.release()
    if (Recycle.sendOne(f)) { PhoneLink.message = "„${t.title}“ in den Papierkorb gelegt"; PcLibrary.rescan { } }
    else PhoneLink.message = "Löschen fehlgeschlagen (Datei in Benutzung?)"
}
