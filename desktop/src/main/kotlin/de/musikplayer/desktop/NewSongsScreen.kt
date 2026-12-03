package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Neue Lieder (wie am Handy): was seit dem letzten „Alle gesehen“ in die Bibliothek gekommen ist – zum Beispiel per Sync oder aus dem Eingang.
 * Beim allerersten Öffnen gilt alles Vorhandene als gesehen.
 */
@Composable
fun NewSongsScreen() {
    if (!PhoneLink.ready) { NotConnectedPane(); return }
    val lib = PhoneLink.library ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(lib) {
        if (!Prefs.seenInit && lib.tracks.isNotEmpty()) { Prefs.seenIds.addAll(lib.tracks.map { it.id }); Prefs.seenInit = true; Prefs.save(); tick++ }
    }
    val sort = rememberSort("new", listOf(true, false, false))
    val opts = listOf(SortOpt("Hinzugefügt", Icons.Filled.CalendarMonth), SortOpt("Titel", Icons.Filled.SortByAlpha), SortOpt("Interpret", Icons.Filled.Person))
    val q = Nav.search.trim().lowercase()
    val list = remember(lib, tick, q, sort.index, sort.desc) {
        val f = lib.tracks.filter { it.id !in Prefs.seenIds && (q.isEmpty() || PcTags.matches(it, q)) }
        sort.apply(when (sort.index) {
            1 -> f.sortedBy { it.title.lowercase() }
            2 -> f.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            else -> f.sortedBy { it.added }
        })
    }
    if (Prefs.seenInit && list.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine neuen Lieder", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Top) {
        ListToolbar("${list.size} neu", sort = { SortMenu(opts, sort) }) {
            IconButton(onClick = { play(list, 0, "new") }, enabled = list.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Alle abspielen", tint = ORANGE) }
            androidx.compose.material3.OutlinedButton(onClick = { Prefs.seenIds.addAll(list.map { it.id }); Prefs.save(); tick++ }, enabled = list.isNotEmpty()) {
                Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = ORANGE); Text("  Alle: Passt so")
            }
        }
        val cur = PhoneLink.state?.track?.id
        TrackTable(list, cur, Modifier.fillMaxSize()) { l, i -> play(l, i, "new") }
    }
}
