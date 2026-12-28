package de.musikplayer.desktop

import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbDown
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
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.RemoveCircleOutline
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
fun TrackMenu(expanded: Boolean, onDismiss: () -> Unit, track: RTrack, onRemove: (() -> Unit)? = null, onAddToPlaylist: () -> Unit) {
    // aktueller Stand (Herz, Vorschlag) aus der Bibliothek
    val t = PhoneLink.library?.byId?.get(track.id) ?: track
    val close = onDismiss
    var confirmDel by remember { mutableStateOf(false) }
    var feel by remember { mutableStateOf(false) }
    var open by remember(expanded) { mutableStateOf(0) } // 1 = Bewerten, 2 = Datei
    if (feel) FeelDialog(t) { feel = false }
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
        if (onRemove != null) MenuEntry("Aus dieser Playlist entfernen", Icons.Filled.RemoveCircleOutline) { close(); onRemove() }
        if (PcLibrary.byId(t.id) != null) MenuEntry("Bearbeiten …", Icons.Filled.Edit, warn = true) { close(); if (!Edit.on) Edit.set(true); Edit.dialog = Edit.Dialog.Track(t) }
        MenuGroup("Bewerten", Icons.Filled.Mood, open == 1) { open = if (open == 1) 0 else 1 }
        if (open == 1) {
        // Songradio / Rolo-Mix läuft: dieses Lied passt nicht hinein → kommt dort nicht mehr
        val gen = generatedCtx()
        if (gen != null && t.rel.isNotBlank()) MenuEntry("Passt hier nicht rein", Icons.Filled.DoNotDisturbOn) {
            close(); Taste.setNotFit(gen, t.rel, true); PhoneLink.message = "„${t.title}“ kommt hier nicht mehr"
            if (PhoneLink.state?.track?.id == t.id) PhoneLink.next()
        }
        if (t.rel.isNotBlank()) {
            MenuEntry("Wie fühlt sich das an? …", Icons.Filled.Mood) { close(); feel = true }
            @Suppress("UNUSED_VARIABLE") val tt = Taste.tick
            val off = Taste.isExcluded(t.rel)
            MenuEntry(if (off) "Wieder ins Geschmacksprofil" else "Aus Geschmacksprofil ausschließen", if (off) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown) {
                close(); Taste.setExcluded(t.rel, !off)
                PhoneLink.message = if (!off) "Aus dem Geschmacksprofil ausgeschlossen – kommt in Songradio, Vorschlägen und Mixen nicht mehr" else "Wieder im Geschmacksprofil"
                if (!off && gen != null && PhoneLink.state?.track?.id == t.id) PhoneLink.next()
            }
        }
        }
        HorizontalDivider()
        MenuGroup("Datei und Sperren", Icons.Filled.FolderOpen, open == 2) { open = if (open == 2) 0 else 2 }
        if (open == 2) {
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
        MenuEntry("Datei überall löschen …", Icons.Filled.Delete, warn = true) { close(); confirmDel = true }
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
private fun MenuGroup(text: String, icon: ImageVector, open: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, null) },
        trailingIcon = { Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp)) },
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


/** Läuft ein Songradio oder Rolo-Mix: seine gerätübergreifende Kennung („radio:<Pfad des Startlieds>“, „rolo:<Mix>“), sonst null. */
fun generatedCtx(): String? {
    val c = PhoneLink.state?.ctx ?: return null
    return when {
        c.startsWith("rolo:") -> c
        c.startsWith("radio:") -> c.substring(6).toLongOrNull()?.let { id -> PhoneLink.library?.byId?.get(id) }?.rel?.takeIf { it.isNotBlank() }?.let { "radio:" + it.replace('\\', '/').lowercase() }
        else -> null
    }
}

/**
 * „Wie fühlt sich das an?“ (wie am Smartphone): deine Einschätzung, mehrere Stimmungen möglich – nur ein Richtwert neben der Klang-Analyse.
 * Mit dem Smartphone geteilt ([Taste]); Suche, Songradio und Vorschläge nutzen sie.
 */
@Composable
fun FeelDialog(t: RTrack, onClose: () -> Unit) {
    var sel by remember(t.rel) { mutableStateOf(Taste.moods(t.rel)) }
    val auto = remember(t.rel) { PcSoundFeels.of(t.rel, t.size)?.let { f -> MoodWords.MOODS.filter { it.test(f) }.map { it.label } }.orEmpty() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Wie fühlt sich das an?") },
        text = {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Text(t.title + " · " + t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                Text("Kreuze an, was für dich passt (mehrere möglich). Das ist nur ein Richtwert neben der Klang-Analyse.", style = MaterialTheme.typography.bodySmall)
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    for (m in MoodWords.MOODS) {
                        val on = m.label in sel
                        androidx.compose.material3.FilterChip(on, { sel = if (on) sel - m.label else sel + m.label }, { Text(m.label) })
                    }
                }
                if (auto.isNotEmpty()) Text("Klang-Analyse meint: " + auto.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { Taste.setMoods(t.rel, sel); onClose() }) { Text("Speichern", color = ORANGE) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Abbrechen") } }
    )
}
