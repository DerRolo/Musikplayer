package de.musikplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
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
import androidx.compose.material3.Button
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
 * Bearbeiten am PC – wenn der Schalter „Bearbeiten“ an ist, auch ganz ohne Handy: Dateinamen direkt am PC,
 * Interpret/Album/Genres/Sperren/Cover in den gemeinsamen Daten im Sync-Ordner (das Handy übernimmt sie von dort).
 */
object Edit {
    var on by mutableStateOf(Prefs.editMode)
        private set
    fun set(v: Boolean) { on = v; Prefs.editMode = v; Prefs.save() }
    val usable: Boolean get() = on

    /** Offener Dialog (einer zur Zeit, angezeigt von [EditDialogHost]). */
    sealed class Dialog {
        class Text(val op: String, val title: String, val initial: String, val ids: List<Long>, val hint: String) : Dialog()
        class Genres(val t: RTrack) : Dialog()
        class Cover(val t: RTrack) : Dialog()
        class Tags(val t: RTrack) : Dialog()
        /** Großer Dialog „Lied bearbeiten“: Cover, Name, Interpret, Alben, Verschieben, Bestätigung. */
        class Track(val t: RTrack) : Dialog()
    }
    var dialog by mutableStateOf<Dialog?>(null)
}

/** Schalter Bearbeiten: nur der Stift (orange = an), oben rechts in Bibliothek und großem Player. */
@Composable
fun EditToggle() {
    androidx.compose.material3.IconButton(onClick = { Edit.set(!Edit.on) }) {
        Icon(Icons.Filled.Edit, if (Edit.on) "Bearbeiten aus" else "Bearbeiten an",
            tint = if (Edit.on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Genre-Zeile wie am Handy: „✦ Pop · Soundtrack“ (✦ = automatisch erkannt); anklicken = Genres bearbeiten. */
@Composable
fun GenreLine(t: RTrack?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val g = t?.genres?.ifEmpty { t?.genre?.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty() }.orEmpty()
    if (g.isEmpty() && onClick == null) return
    Row(modifier.then(if (onClick != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        if (g.isEmpty()) { Text("+ Genre", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return@Row }
        if (t?.genresManual != true) Icon(Icons.Filled.AutoAwesome, "automatisch erkannt", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(" " + g.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Alle Bearbeiten-Dialoge an einer Stelle (im Hauptfenster eingehängt). */
@Composable
fun EditDialogHost() {
    when (val d = Edit.dialog) {
        null -> {}
        is Edit.Dialog.Text -> TextEditDialog(d)
        is Edit.Dialog.Genres -> GenresEditDialog(d.t)
        is Edit.Dialog.Cover -> CoverEditDialog(d.t)
        is Edit.Dialog.Tags -> TagsEditDialog(d.t)
        is Edit.Dialog.Track -> TrackEditDialog(d.t)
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
            "artist" -> lib?.tracks?.flatMap { Names.artistParts(it.artist) }?.distinct()?.filter { q in it.lowercase() && !it.equals(v.trim(), true) }?.take(6).orEmpty()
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

/** Genres wie am Handy: alle bekannten als Chips, eigenes hinzufügen, „Automatisch“ setzt zurück. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenresEditDialog(t: RTrack, onClose: () -> Unit = { Edit.dialog = null }) {
    val chosen = remember(t) { mutableStateListOf<String>().also { it.addAll(t.genres) } }
    var input by remember { mutableStateOf("") }
    val known = remember(PhoneLink.library) {
        // häufigste zuerst
        PhoneLink.library?.tracks.orEmpty().flatMap { it.genres }.groupBy { it.lowercase() }.values.sortedByDescending { it.size }.map { it.first() }
    }
    var showAll by remember { mutableStateOf(false) }
    val all = (known + chosen).distinctBy { it.lowercase() }
    fun has(g: String) = chosen.any { it.equals(g, true) }
    fun toggle(g: String) { if (has(g)) chosen.removeAll { it.equals(g, true) } else chosen += g }
    fun addInput() { input.trim().takeIf { it.isNotEmpty() }?.let { g -> if (!has(g)) chosen += (all.firstOrNull { it.equals(g, true) } ?: g) }; input = "" }
    AlertDialog(
        onDismissRequest = { onClose() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Genres", Modifier.weight(1f))
                InfoButton(
                    "Genres",
                    "Anklicken setzt ein Genre, nochmal anklicken entfernt es.\n\n" +
                        "Genres kommen automatisch aus der Datei oder werden nach Interpret erkannt (✦). Sobald du hier etwas änderst, gilt deine Wahl. " +
                        "„Automatisch“ setzt wieder auf die Erkennung zurück."
                )
            }
        },
        text = {
            ScrollPage(Modifier.width(520.dp).heightIn(max = 460.dp), padding = 0.dp, spacing = 0.dp) {
                if (!t.genresManual && t.genres.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
                    Text("  automatisch erkannt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth().padding(bottom = 6.dp), singleLine = true, label = { Text("Genre suchen oder neu") })
                val q = input.trim()
                val (mine, others) = all.filter { it.contains(q, true) }.partition { has(it) }
                val list = mine + if (q.isEmpty() && !showAll) others.take(30) else others
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (g in list) FilterChip(has(g), { toggle(g) }, label = { Text(g) })
                }
                if (q.isNotEmpty() && all.none { it.equals(q, true) }) TextButton(onClick = { addInput() }) { Text("„$q“ neu anlegen", color = ORANGE) }
                if (q.isEmpty() && others.size > 30) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Weniger anzeigen" else "Alle ${all.size} Genres anzeigen") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onClose()
                val same = chosen.map { it.lowercase() }.toSet() == t.genres.map { it.lowercase() }.toSet()
                if (!same) PhoneLink.edit("genres", listOf(t.id), values = chosen.toList())
            }) { Text("Speichern", color = ORANGE) }
        },
        dismissButton = {
            Row {
                if (t.genresManual) TextButton(onClick = { onClose(); PhoneLink.edit("genres", listOf(t.id)) }) { Text("Automatisch") }
                TextButton(onClick = { onClose() }) { Text("Abbrechen") }
            }
        }
    )
}

/** Cover suchen (am PC, gleiche Quellen wie am Handy) und eins anklicken. */
@Composable
private fun CoverEditDialog(t: RTrack, onClose: () -> Unit = { Edit.dialog = null }) {
    var q by remember(t) { mutableStateOf(listOf(t.artist, t.album.ifBlank { t.title }).filter { it.isNotBlank() }.joinToString(" ")) }
    var search by remember(t) { mutableStateOf(q) }
    var results by remember { mutableStateOf<List<Triple<String, String, String>>?>(null) }
    LaunchedEffect(search) {
        results = null
        delay(250)
        results = withContext(Dispatchers.IO) { PhoneLink.coverSearch(search) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Cover · ${t.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                    trailingIcon = { TextButton(onClick = { search = q }) { Text("Suchen") } })
                val r = results
                if (r == null) Text("Suche …", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (r.isEmpty()) Text("Nichts gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else ScrollGridDesktop(r) { (thumb, full, label) ->
                    Column(Modifier.width(140.dp).clickable { onClose(); PhoneLink.edit("cover", listOf(t.id), full) }.padding(4.dp)) {
                        WebImage(thumb, Modifier.size(132.dp).clip(RoundedCornerShape(8.dp)))
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } }
    )
}

/** Kachelraster mit Scrollbalken für die Cover-Treffer (ohne Lazy-Liste – im Dialog sicher). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ScrollGridDesktop(list: List<T>, cell: @Composable (T) -> Unit) {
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
 * Namensvorschlag im großen Player: schwebt, Speichern → weg, nichts verschiebt sich. Nur sichtbar, wenn „Bearbeiten“ an ist.
 */
@Composable
fun RenameChip(t: RTrack, modifier: Modifier) {
    if (!Edit.on) return   // Bearbeiten aus: keine Namensvorschläge
    val pr = t.proposal ?: return
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text((if (t.proposalUnsure) "⚠ " else "") + pr, color = if (t.proposalUnsure) MaterialTheme.colorScheme.error else ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.fileName.substringBeforeLast('.'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { PhoneLink.edit("rename", listOf(t.id), pr) }) {
            Icon(Icons.Filled.Save, "Dateinamen übernehmen", tint = ORANGE)
        }
    }
}

/**
 * „Lied bearbeiten“ – der große Dialog: Cover (antippen zum Ändern), aktueller Name, Vorschlag der App zum Übernehmen,
 * neuer Name, Interpret, ein oder mehrere Alben („+“), Verschieben in den Interpreten-Ordner und zum Schluss eine Bestätigung.
 */
@Composable
private fun TrackEditDialog(t: RTrack) {
    val current = remember(t.id) { t.fileName.substringBeforeLast('.').ifEmpty { t.title } }
    var name by remember(t.id) { mutableStateOf(current) }
    var artist by remember(t.id) { mutableStateOf(t.artist) }
    val oldAlbums = remember(t.id) { (listOf(t.album) + t.moreAlbums).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() } }
    val albums = remember(t.id) { mutableStateListOf<String>().apply { addAll(oldAlbums); if (isEmpty()) add("") } }
    var sugRow by remember(t.id) { mutableStateOf(-1) }
    var move by remember { mutableStateOf(Prefs.moveOnAssign) }
    var confirm by remember(t.id) { mutableStateOf(false) }
    var coverOpen by remember(t.id) { mutableStateOf(false) }
    var genresOpen by remember(t.id) { mutableStateOf(false) }
    var tagsOpen by remember(t.id) { mutableStateOf(false) }
    val lib = PhoneLink.library
    val file = remember(t.id) { PcLibrary.byId(t.id)?.let { PcLibrary.fileOf(it) } }
    val taken = file != null && name.isNotBlank() && !name.trim().equals(current, true) &&
        java.io.File(file.parentFile, name.trim() + (if (file.extension.isEmpty()) "" else "." + file.extension)).exists()
    val artistSugg = remember(artist) {
        val q = artist.trim().lowercase()
        if (q.length < 2) emptyList() else lib?.tracks?.flatMap { Names.artistParts(it.artist) }?.distinct()?.filter { q in it.lowercase() && !it.equals(artist.trim(), true) }?.take(5).orEmpty()
    }
    val newAlbums = albums.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    val changed = name.trim() != current || artist.trim() != t.artist || newAlbums != oldAlbums || move
    AlertDialog(
        onDismissRequest = { Edit.dialog = null },
        title = { Text(if (confirm) "So übernehmen?" else "Lied bearbeiten") },
        text = {
            ScrollBox(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (confirm) {
                    Text("Diese Änderungen werden gespeichert:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (name.trim() != current) Text("Dateiname: $current  →  ${name.trim()}")
                    if (artist.trim() != t.artist) Text("Interpret: ${t.artist.ifBlank { "–" }}  →  ${artist.trim()}")
                    if (newAlbums != oldAlbums) Text("Alben: ${oldAlbums.joinToString(" · ").ifBlank { "–" }}  →  ${newAlbums.joinToString(" · ").ifBlank { "kein Album" }}")
                    if (move) Text("Die Datei wird in den Ordner „${artist.trim().ifBlank { t.artist }}“ verschoben.")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(132.dp).clip(RoundedCornerShape(12.dp)).clickable { coverOpen = true }) {
                            Cover(t.id, 132)
                            Box(
                                Modifier.align(Alignment.Center).size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Filled.Edit, "Cover ändern", tint = androidx.compose.ui.graphics.Color.White) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Aktueller Dateiname", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                            Text(current, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val pr = t.proposal
                    if (pr != null && pr != current) Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Vorschlag der App", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text((if (t.proposalUnsure) "⚠ " else "") + pr, style = MaterialTheme.typography.bodySmall, color = ORANGE)
                        }
                        TextButton(onClick = { name = pr }) { Text("Übernehmen") }
                    }
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Neuer Dateiname (ohne Endung)") },
                        supportingText = if (taken) ({ Text("Name gibt es schon – wird intern unterschieden") }) else null)
                    OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Interpret") })
                    for (s in artistSugg) Text(s, Modifier.fillMaxWidth().clickable { artist = s }.padding(4.dp), color = ORANGE)
                    for (i in albums.indices) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(albums[i], { albums[i] = it; sugRow = i }, Modifier.weight(1f), singleLine = true,
                                label = { Text(if (albums.size == 1) "Album" else "Album ${i + 1}") })
                            if (albums.size > 1) androidx.compose.material3.IconButton(onClick = { albums.removeAt(i); sugRow = -1 }) { Icon(Icons.Filled.Close, "Album entfernen") }
                        }
                        if (sugRow == i) {
                            val q = albums[i].trim().lowercase()
                            val sugg = if (q.length < 2) emptyList() else lib?.tracks?.flatMap { listOf(it.album) + it.moreAlbums }?.filter { it.isNotBlank() }?.distinct()
                                ?.filter { q in it.lowercase() && !it.equals(albums[i].trim(), true) }?.take(5).orEmpty()
                            for (s in sugg) Text(s, Modifier.fillMaxWidth().clickable { albums[i] = s; sugRow = -1 }.padding(4.dp), color = ORANGE)
                        }
                    }
                    TextButton(onClick = { albums.add("") }) { Icon(Icons.Filled.Add, null); Text("  Weiteres Album") }
                    Row(Modifier.fillMaxWidth().clickable { move = !move }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(move, { move = it })
                        Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("  In Interpreten-Ordner verschieben", style = MaterialTheme.typography.bodySmall)
                    }
                    // Genres und Schlagwörter: hier sehen, mit „Ändern“ anpassen (wirken sofort, unabhängig von „Weiter“)
                    HorizontalDivider()
                    EditInfoRow("Genres", t.genres.joinToString(" · ").ifBlank { "keine" } + if (t.genres.isNotEmpty() && !t.genresManual) " ✦" else "") { genresOpen = true }
                    val tagAlbum = t.album.takeIf { it.isNotBlank() && !it.equals(t.artist, true) } ?: ""
                    EditInfoRow("Schlagwörter", PcTags.manualOf(t.artist, tagAlbum).joinToString(", ").ifBlank { "keine eigenen" }) { tagsOpen = true }
                }
            }
        },
        confirmButton = {
            if (confirm) TextButton(onClick = {
                Prefs.moveOnAssign = move; Prefs.save()
                Edit.dialog = null
                val ids = listOf(t.id)
                // erst die gemeinsamen Daten, zuletzt die Datei (danach hat das Lied eine neue Kennung)
                if (artist.isNotBlank() && artist.trim() != t.artist) PhoneLink.edit("artist", ids, artist.trim())
                if (newAlbums != oldAlbums) PhoneLink.edit("albums", ids, "", newAlbums)
                if (name.trim() != current || move) PhoneLink.edit("renamemove", ids, name.trim().ifBlank { current }, listOf(if (move) artist.trim().ifBlank { t.artist } else ""))
            }) { Text("Ja, übernehmen", color = ORANGE) }
            else TextButton(onClick = { confirm = true }, enabled = name.isNotBlank() && changed) { Text("Weiter", color = ORANGE) }
        },
        dismissButton = { TextButton(onClick = { if (confirm) confirm = false else Edit.dialog = null }) { Text(if (confirm) "Zurück" else "Abbrechen") } }
    )
    if (coverOpen) CoverEditDialog(t) { coverOpen = false }
    if (genresOpen) GenresEditDialog(t) { genresOpen = false }
    if (tagsOpen) TagsEditDialog(t) { tagsOpen = false }
}

/** Eine Angabe im Bearbeiten-Dialog: Name, aktueller Wert, „Ändern“. */
@Composable
private fun EditInfoRow(label: String, value: String, onChange: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onChange) { Text("Ändern", color = ORANGE) }
    }
}

/** Eigene Schlagwörter für das Album (bzw. den Interpreten) – nur für die Suche, nirgends sichtbar; geht auch ans Handy. */
@Composable
private fun TagsEditDialog(t: RTrack, onClose: () -> Unit = { Edit.dialog = null }) {
    val album = t.album.takeIf { it.isNotBlank() && !it.equals(t.artist, true) } ?: ""
    var v by remember(t) { mutableStateOf(PcTags.manualOf(t.artist, album).joinToString(", ")) }
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text("Schlagwörter") },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (album.isNotEmpty()) "Für das Album „$album“ – alle Lieder darin werden damit gefunden." else "Für den Interpreten „${t.artist}“ – alle seine Lieder werden damit gefunden.")
                OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), label = { Text("z. B. Ip Man, Kampfsport, Film (mit Komma getrennt)") })
            }
        },
        confirmButton = { Button(onClick = { PcTags.setManual(t.artist, album, v.split(',', ';')); Thread { PcTags.syncShared() }.start(); onClose() }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = { onClose() }) { Text("Abbrechen") } }
    )
}
