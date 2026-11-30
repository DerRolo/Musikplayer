package de.musikplayer.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Bibliothek › Interpreten: alle Interpreten mit Anzahl; anklicken öffnet den Interpretenordner. */
@Composable
fun ArtistsList(lib: RLibrary, q: String) {
    val artists = remember(lib, q) {
        lib.tracks.groupBy { it.artist }.filterKeys { it.isNotBlank() && (q.isEmpty() || q in it.lowercase()) }
            .map { (a, l) -> a to l }.sortedBy { it.first.lowercase() }
    }
    ScrollColumn(Modifier.fillMaxSize()) {
        items(artists, key = { it.first }) { (a, l) ->
            Row(Modifier.fillMaxWidth().clickable { Nav.toArtist(a) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(l.first().id, 40)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(a, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val albums = l.map { it.album }.filter { it.isNotBlank() }.distinct().size
                    Text("${l.size} Lieder" + if (albums > 0) " · $albums Alben" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Interpretenordner wie am Handy: Name, Anzahl, Abspielen, Zufall, Interpreten-Radio; Lieder nach Album.
 * Zurück führt dorthin, wo man herkam (z. B. zurück in den großen Player).
 */
@Composable
fun ArtistFolder(artist: String) {
    val lib = PhoneLink.library ?: return
    val songs = remember(lib, artist) {
        lib.tracks.filter { it.artist == artist }.sortedWith(compareBy({ it.album.isBlank() }, { it.album.lowercase() }, { it.title.lowercase() }))
    }
    val cur = PhoneLink.state?.track?.id
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { Nav.back() }) { Icon(Icons.Filled.ArrowBack, "Zurück") }
            Cover(songs.firstOrNull()?.id, 72)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(artist, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${songs.size} Lieder", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { play(songs, 0) }, enabled = songs.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Abspielen", tint = ORANGE) }
            IconButton(onClick = { play(songs.shuffled(), 0) }, enabled = songs.isNotEmpty()) { Icon(Icons.Filled.Shuffle, "Zufällig", tint = ORANGE) }
            TextButton(onClick = { PhoneLink.act("aradio") { put("artist", artist) } }, enabled = songs.isNotEmpty()) {
                Icon(Icons.Filled.Radio, null); Spacer(Modifier.width(6.dp)); Text("Interpreten-Radio")
            }
            EditToggle()
        }
        if (songs.isEmpty()) { Text("Keine Lieder von „$artist“ (mehr) – vielleicht umbenannt.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
        ScrollColumn(Modifier.fillMaxSize()) {
            var lastAlbum: String? = null
            songs.forEachIndexed { i, t ->
                if (t.album != lastAlbum) {
                    lastAlbum = t.album
                    item(key = "al:" + t.album) {
                        Text(t.album.ifBlank { "Ohne Album" }, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = ORANGE)
                    }
                }
                item(key = t.id) { TrackRow(t, t.id == cur) { play(songs, i) } }
            }
        }
    }
}
