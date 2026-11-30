package de.musikplayer.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Playlist-Dateien im PC-Musikordner (Unterordner „Playlists“, .m3u8): damit Handy-Playlists auch am PC und in anderen Playern (VLC, USB im Auto) gehen.
 * Es kommen nur Lieder hinein, die auch am PC liegen (gefunden wie beim Abgleich).
 */
object PcPlaylists {
    /** Schreibt „<Musikordner>/<Name>.m3u8“. Ergebnis: (geschrieben, fehlen am PC); null = kein Musikordner. */
    fun export(name: String, tracks: List<RTrack>): Pair<Int, Int>? {
        val root = PcLibrary.dir ?: return null
        // wie am Handy: „<Musikordner>/Playlists/<Name>.m3u8“, Pfade relativ dazu („../Interpret/Lied.mp3“)
        val dir = File(root, "Playlists").apply { mkdirs() }
        val lines = StringBuilder("#EXTM3U\n")
        var ok = 0; var missing = 0
        for (t in tracks) {
            val p = PcLibrary.find(t.title, t.artist, t.durationMs, t.fileName, t.size)
            val f = p?.let { PcLibrary.fileOf(it) }
            if (f == null) { missing++; continue }
            val path = if (f.absolutePath.startsWith(root.absolutePath + File.separator, ignoreCase = true)) f.relativeTo(dir).path.replace('\\', '/') else f.absolutePath
            lines.append("#EXTINF:").append(t.durationMs / 1000).append(',').append(listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ")).append('\n')
            lines.append(path).append('\n')
            ok++
        }
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "Playlist" }
        File(dir, "$safe.m3u8").writeText(lines.toString(), Charsets.UTF_8)
        return ok to missing
    }
}

/**
 * „Zu Playlist“ am PC: Handy-Playlists ankreuzen (oder neue anlegen). Unten wählen, wo: 📱 Handy (Standard) und/oder
 * 💻 PC – dann wird die ganze Playlist als Datei in den PC-Musikordner übernommen (nur Lieder, die am PC liegen).
 */
@Composable
fun AddToPlaylistDialog(tracks: List<RTrack>, onDismiss: () -> Unit) {
    val lib = PhoneLink.library
    val pls = lib?.playlists?.filter { !it.audio }.orEmpty()
    val checked = remember { mutableStateListOf<String>() }
    var newName by remember { mutableStateOf("") }
    var toPhone by remember { mutableStateOf(true) }
    if (Prefs.syncMode == 1) toPhone = true
    // Standard „auch am PC“: nur wenn am PC schon Musik liegt (Abgleich gemacht)
    var toPc by remember { mutableStateOf(Prefs.syncMode == 0 && PcLibrary.dir != null && PcLibrary.tracks.isNotEmpty()) }
    var askFolder by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (tracks.size == 1) "„${tracks[0].title}“ zu Playlist" else "${tracks.size} Lieder zu Playlist", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(pls.size) { i ->
                        val p = pls[i]
                        val on = p.id in checked
                        val already = tracks.all { it.id in p.trackIds }
                        Row(Modifier.fillMaxWidth().clickable { if (on) checked -= p.id else checked += p.id }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { if (it) checked += p.id else checked -= p.id })
                            Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (already) "schon drin" else "${p.trackIds.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                OutlinedTextField(newName, { newName = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Neue Playlist") })
                // Wo: Handy und/oder PC – mit Syncthing kommt die Playlist-Datei vom Handy von selbst auf den PC
                if (Prefs.syncMode == 1) Text("Kommt über Syncthing auch auf den PC", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(toPhone, { toPhone = it })
                    Icon(Icons.Filled.Smartphone, null, Modifier.width(18.dp)); Text(" Handy", Modifier.padding(end = 16.dp))
                    Checkbox(toPc, { on -> if (on && PcLibrary.dir == null) askFolder = true else toPc = on })
                    Icon(Icons.Filled.Computer, null, Modifier.width(18.dp)); Text(" PC (ganze Playlist)")
                }
                if (askFolder) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kein Musikordner am PC", Modifier.weight(1f), color = ORANGE)
                    TextButton(onClick = {
                        val picked = pickFolders(null)
                        if (picked.isNotEmpty()) { PcLibrary.changeFolders(picked); toPc = true }
                        askFolder = false
                    }) { Text("Ordner wählen") }
                    TextButton(onClick = { askFolder = false; toPc = false }) { Text("Überspringen") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = (checked.isNotEmpty() || newName.isNotBlank()) && (toPhone || toPc),
                onClick = {
                    val ids = tracks.map { it.id }
                    val name = newName.trim().ifEmpty { null }
                    if (toPhone) PhoneLink.addToPlaylists(ids, checked.toList(), name)
                    if (toPc) {
                        var written = 0; var missing = 0
                        val lists = pls.filter { it.id in checked }.map { p -> p.name to (p.trackIds.mapNotNull { lib?.byId?.get(it) } + tracks).distinctBy { it.id } } +
                            listOfNotNull(name?.let { it to tracks })
                        for ((n, l) in lists) PcPlaylists.export(n, l)?.let { (w, m) -> written += w; missing += m }
                        PhoneLink.message = "Am PC: ${lists.size} Playlist" + (if (lists.size == 1) "" else "s") + " gespeichert" +
                            if (missing > 0) " · $missing Lieder fehlen am PC (Abgleich)" else ""
                    }
                    onDismiss()
                }
            ) { Text("Hinzufügen", color = ORANGE) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
