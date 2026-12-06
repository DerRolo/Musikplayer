package de.musikplayer.desktop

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
    var section by remember(expanded) { mutableStateOf(0) } // 0 Übersicht, 1 Bearbeiten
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
        if (section == 0) {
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
            MenuGroup("Bearbeiten", Icons.Filled.Edit) { if (!Edit.on) Edit.set(true); section = 1 }
            MenuEntry("Datei im Ordner zeigen", Icons.Filled.FolderOpen) { close(); showInFolder(t) }
            HorizontalDivider()
            if (Edit.usable) MenuEntry("Sperren", Icons.Filled.Lock, warn = true) { close(); PhoneLink.edit("block", listOf(t.id)) }
            MenuEntry("Löschen …", Icons.Filled.Delete, warn = true) { close(); confirmDel = true }
        } else {
            DropdownMenuItem(text = { Text("Bearbeiten", style = MaterialTheme.typography.titleSmall) }, leadingIcon = { Icon(Icons.Filled.ChevronLeft, "Zurück") }, onClick = { section = 0 })
            HorizontalDivider()
            // Bearbeiten braucht kein Smartphone: der PC hat die Datei selbst. Nur Lieder, die nicht auf dem PC liegen, gehen nicht.
            if (!PhoneLink.connected && PcLibrary.byId(t.id) == null) Text("Dieses Lied liegt nicht auf dem PC", Modifier.padding(16.dp, 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                t.proposal?.let { pr ->
                    DropdownMenuItem(
                        text = { Text((if (t.proposalUnsure) "⚠ " else "") + "Name übernehmen: $pr", Modifier.width(320.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (t.proposalTaken) Color.Unspecified else ORANGE) },
                        leadingIcon = { Icon(Icons.Filled.Save, null, tint = if (t.proposalTaken) LocalContentColor.current else ORANGE) }, enabled = !t.proposalTaken,
                        onClick = { close(); PhoneLink.edit("rename", listOf(t.id), pr) }
                    )
                }
                MenuEntry("Interpret zuordnen", Icons.Filled.Person) { close(); Edit.dialog = Edit.Dialog.Text("artist", "Interpret", t.artist, listOf(t.id), "Interpret") }
                MenuEntry("Album …", Icons.Filled.Album) { close(); Edit.dialog = Edit.Dialog.Text("album", "Album", t.album, listOf(t.id), "Album (leer = ohne Album)") }
                MenuEntry("Genres …", Icons.Filled.Category) { close(); Edit.dialog = Edit.Dialog.Genres(t) }
                MenuEntry("Schlagwörter …", Icons.Filled.Search) { close(); Edit.dialog = Edit.Dialog.Tags(t) }
                MenuEntry("Cover ändern …", Icons.Filled.Image) { close(); Edit.dialog = Edit.Dialog.Cover(t) }
                MenuEntry("Datei bearbeiten …", Icons.Filled.Edit, warn = true) {
                    close(); Edit.dialog = Edit.Dialog.Track(t)
                }
            }
        }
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
