package de.musikplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import java.net.URL

/**
 * Bearbeiten am PC – nur wenn der Schalter „Bearbeiten“ an ist und das Handy verbunden ist.
 * Ausgeführt wird alles am Handy (gleiche Logik); Dateiänderungen kommen per Syncthing/Abgleich zurück.
 */
object Edit {
    var on by mutableStateOf(Prefs.editMode)
        private set
    fun set(v: Boolean) { on = v; Prefs.editMode = v; Prefs.save() }
    val usable: Boolean get() = on && PhoneLink.connected

    /** Offener Dialog (einer zur Zeit, angezeigt von [EditDialogHost]). */
    sealed class Dialog {
        class Text(val op: String, val title: String, val initial: String, val ids: List<Long>, val hint: String) : Dialog()
        class Genres(val t: RTrack) : Dialog()
        class Cover(val t: RTrack) : Dialog()
    }
    var dialog by mutableStateOf<Dialog?>(null)
}

/** Schalter „Bearbeiten“ (Bibliothek, großer Player, Optionen). */
@Composable
fun EditToggle() {
    FilterChip(Edit.on, { Edit.set(!Edit.on) }, label = { Text("Bearbeiten") }, leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)) })
}

/** Menüeinträge zum Bearbeiten eines Liedes (im ⋮-Menü), nur wenn Bearbeiten an ist. */
@Composable
fun EditMenuItems(t: RTrack, close: () -> Unit) {
    if (!Edit.usable) return
    HorizontalDivider()
    t.proposal?.let { pr ->
        DropdownMenuItem(
            text = { Text((if (t.proposalUnsure) "⚠ " else "") + "Name übernehmen: $pr", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Filled.Save, null) }, enabled = !t.proposalTaken,
            onClick = { close(); PhoneLink.edit("rename", listOf(t.id), pr) }
        )
    }
    DropdownMenuItem(text = { Text("Umbenennen …") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
        onClick = { close(); Edit.dialog = Edit.Dialog.Text("rename", "Dateiname", t.proposal ?: t.fileName.substringBeforeLast('.').ifEmpty { t.title }, listOf(t.id), "Name") })
    DropdownMenuItem(text = { Text("Interpret …") }, leadingIcon = { Icon(Icons.Filled.Person, null) },
        onClick = { close(); Edit.dialog = Edit.Dialog.Text("artist", "Interpret", t.artist, listOf(t.id), "Interpret") })
    DropdownMenuItem(text = { Text("Album …") }, leadingIcon = { Icon(Icons.Filled.Album, null) },
        onClick = { close(); Edit.dialog = Edit.Dialog.Text("album", "Album", t.album, listOf(t.id), "Album (leer = ohne Album)") })
    DropdownMenuItem(text = { Text("Genres …") }, leadingIcon = { Icon(Icons.Filled.Category, null) },
        onClick = { close(); Edit.dialog = Edit.Dialog.Genres(t) })
    DropdownMenuItem(text = { Text("Cover …") }, leadingIcon = { Icon(Icons.Filled.Image, null) },
        onClick = { close(); Edit.dialog = Edit.Dialog.Cover(t) })
    DropdownMenuItem(text = { Text(if (t.fav) "Aus Lieblingssongs" else "Zu Lieblingssongs") },
        leadingIcon = { Icon(if (t.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = if (t.fav) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) },
        onClick = { close(); PhoneLink.edit("fav", listOf(t.id)) })
    DropdownMenuItem(text = { Text("Sperren") }, leadingIcon = { Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.error) },
        onClick = { close(); PhoneLink.edit("block", listOf(t.id)) })
}

/** Alle Bearbeiten-Dialoge an einer Stelle (im Hauptfenster eingehängt). */
@Composable
fun EditDialogHost() {
    when (val d = Edit.dialog) {
        null -> {}
        is Edit.Dialog.Text -> TextEditDialog(d)
        is Edit.Dialog.Genres -> GenresEditDialog(d.t)
        is Edit.Dialog.Cover -> CoverEditDialog(d.t)
    }
}

@Composable
private fun TextEditDialog(d: Edit.Dialog.Text) {
    var v by remember(d) { mutableStateOf(d.initial) }
    // Vorschläge: vorhandene Interpreten/Alben (wie am Handy)
    val lib = PhoneLink.library
    val sugg = remember(v, d.op) {
        val q = v.trim().lowercase()
        if (q.length < 2) emptyList() else when (d.op) {
            "artist" -> lib?.tracks?.map { it.artist }?.distinct()?.filter { q in it.lowercase() && !it.equals(v.trim(), true) }?.take(6).orEmpty()
            "album" -> lib?.tracks?.map { it.album }?.filter { it.isNotBlank() }?.distinct()?.filter { q in it.lowercase() && !it.equals(v.trim(), true) }?.take(6).orEmpty()
            else -> emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = { Edit.dialog = null },
        title = { Text(d.title) },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(d.hint) })
                for (s in sugg) Text(s, Modifier.fillMaxWidth().clickable { v = s }.padding(6.dp), color = ORANGE)
            }
        },
        confirmButton = {
            TextButton(onClick = { Edit.dialog = null; PhoneLink.edit(d.op, d.ids, v.trim()) }, enabled = v.isNotBlank() || d.op == "album") { Text("Speichern", color = ORANGE) }
        },
        dismissButton = { TextButton(onClick = { Edit.dialog = null }) { Text("Abbrechen") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenresEditDialog(t: RTrack) {
    val chosen = remember(t) { mutableStateListOf<String>().also { it.addAll(t.genres) } }
    var add by remember { mutableStateOf("") }
    // alle vorhandenen Genres, häufige zuerst
    val all = remember(PhoneLink.library) {
        PhoneLink.library?.tracks.orEmpty().flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(60)
    }
    AlertDialog(
        onDismissRequest = { Edit.dialog = null },
        title = { Text("Genres · ${t.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 260.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    for (g in (chosen + all).distinct()) FilterChip(g in chosen, { if (g in chosen) chosen -= g else chosen += g }, label = { Text(g) })
                }
                OutlinedTextField(add, { add = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Neues Genre") },
                    trailingIcon = { TextButton(onClick = { add.trim().takeIf { it.isNotEmpty() }?.let { if (it !in chosen) chosen += it }; add = "" }) { Text("Dazu") } })
            }
        },
        confirmButton = { TextButton(onClick = { Edit.dialog = null; PhoneLink.edit("genres", listOf(t.id), values = chosen.toList()) }) { Text("Speichern", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { Edit.dialog = null }) { Text("Abbrechen") } }
    )
}

/** Cover suchen (über das Handy, gleiche Quellen) und eins anklicken. */
@Composable
private fun CoverEditDialog(t: RTrack) {
    var q by remember(t) { mutableStateOf(listOf(t.artist, t.album.ifBlank { t.title }).filter { it.isNotBlank() }.joinToString(" ")) }
    var search by remember(t) { mutableStateOf(q) }
    var results by remember { mutableStateOf<List<Triple<String, String, String>>?>(null) }
    LaunchedEffect(search) {
        results = null
        delay(250)
        results = withContext(Dispatchers.IO) { PhoneLink.coverSearch(search) }
    }
    AlertDialog(
        onDismissRequest = { Edit.dialog = null },
        title = { Text("Cover · ${t.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                    trailingIcon = { TextButton(onClick = { search = q }) { Text("Suchen") } })
                val r = results
                if (r == null) Text("Suche …", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (r.isEmpty()) Text("Nichts gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else ScrollGridDesktop(r) { (thumb, full, label) ->
                    Column(Modifier.width(140.dp).clickable { Edit.dialog = null; PhoneLink.edit("cover", listOf(t.id), full) }.padding(4.dp)) {
                        WebImage(thumb, Modifier.size(132.dp).clip(RoundedCornerShape(8.dp)))
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { Edit.dialog = null }) { Text("Abbrechen") } }
    )
}

/** Kachelraster mit Scrollbalken für die Cover-Treffer (ohne Lazy-Liste – im Dialog sicher). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ScrollGridDesktop(list: List<T>, cell: @Composable (T) -> Unit) {
    val st = androidx.compose.foundation.rememberScrollState()
    Box(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(st).padding(end = 12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (x in list) cell(x)
            }
        }
        androidx.compose.foundation.VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd))
    }
}

private val webCache = HashMap<String, ImageBitmap>()

/** Bild aus dem Netz (Cover-Vorschau); nie das alte Bild eines anderen Treffers zeigen. */
@Composable
fun WebImage(url: String, modifier: Modifier) {
    val img by produceState<ImageBitmap?>(webCache[url], url) {
        value = webCache[url]
        if (value == null) value = withContext(Dispatchers.IO) {
            try { URL(url).openStream().use { SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }.also { webCache[url] = it } } catch (e: Exception) { null }
        }
    }
    val i = img
    if (i != null) Image(i, null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)))
}

/**
 * Namensvorschlag am PC (wie am Handy über dem Equalizer): schwebt, Speichern → weg, nichts verschiebt sich.
 */
@Composable
fun RenameChip(t: RTrack, modifier: Modifier) {
    val pr = t.proposal ?: return
    if (!Edit.usable) return
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text((if (t.proposalUnsure) "⚠ " else "") + pr, color = if (t.proposalUnsure) MaterialTheme.colorScheme.error else ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.fileName.substringBeforeLast('.'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { if (t.proposalTaken) PhoneLink.message = "Name schon vergeben" else PhoneLink.edit("rename", listOf(t.id), pr) }) {
            Icon(Icons.Filled.Save, if (t.proposalTaken) "Name schon vergeben" else "Dateinamen übernehmen",
                tint = if (t.proposalTaken) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE)
        }
    }
}
