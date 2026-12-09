@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.app

import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Aktionen für eine ganze Gruppe von Liedern (Interpret, Playlist). */
data class GroupActions(
    val onPlay: () -> Unit,
    /** Läuft diese Gruppe gerade (gleiche Kennung)? Dann Equalizer und orange Schrift – überall gleich. */
    val isNow: () -> Boolean = { false },
    val isPlaying: () -> Boolean = { false },
    val onShuffle: () -> Unit,
    val onPlayNext: () -> Unit,
    val onAddToQueue: () -> Unit,
    val onAddToPlaylist: (() -> Unit)? = null,
    val onBlock: (() -> Unit)? = null,
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    val onStar: (() -> Unit)? = null,
    val starred: Boolean = false,
    /** Jam: diesen Interpreten / dieses Album nie teilen (an/aus). */
    val onJamHide: (() -> Unit)? = null,
    val jamHidden: Boolean = false,
    /** Genres für alle Lieder der Gruppe bearbeiten. */
    val onGenres: (() -> Unit)? = null,
    /** Schon gesperrt? Dann steht „Entsperren“ statt „Sperren“ im Menü. */
    val blocked: Boolean = false,
    val onUnblock: (() -> Unit)? = null,
    /** Album aufheben: Lieder zurück zum Interpreten. */
    val onDissolve: (() -> Unit)? = null,
    /** Interpreten-Radio (nur Lieder dieses Interpreten). */
    val onRadio: (() -> Unit)? = null
)

/** Menü für Interpret, Album oder Playlist – gleicher Aufbau wie das Lied-Menü: Schnellreihe oben, darunter Gruppen. */
@Composable
fun GroupMenu(expanded: Boolean, onDismiss: () -> Unit, a: GroupActions) {
    var more by remember(expanded) { mutableStateOf(false) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!more) {
            Row(Modifier.padding(horizontal = 4.dp)) {
                QuickAction(Icons.Filled.PlayArrow, "Abspielen") { onDismiss(); a.onPlay() }
                QuickAction(Icons.Filled.Shuffle, "Zufällig") { onDismiss(); a.onShuffle() }
                QuickAction(Icons.Filled.PlaylistPlay, "Als Nächstes") { onDismiss(); a.onPlayNext() }
                QuickAction(Icons.Filled.QueueMusic, "Warteschlange") { onDismiss(); a.onAddToQueue() }
            }
            HorizontalDivider()
            a.onAddToPlaylist?.let { add -> MenuItem("Zu Playlist hinzufügen", Icons.Filled.PlaylistAdd) { onDismiss(); add() } }
            a.onRadio?.let { r -> MenuItem("Interpreten-Radio", Icons.Filled.Radio) { onDismiss(); r() } }
            a.onStar?.let { st -> MenuItem(if (a.starred) "Aus Favoriten-Interpreten" else "Zu Favoriten-Interpreten", if (a.starred) Icons.Filled.Star else Icons.Filled.StarBorder, warn = true) { onDismiss(); st() } }
            if (Store.editMode && (a.onEdit != null || a.onGenres != null || a.onJamHide != null || a.onDissolve != null)) DropdownMenuItem(
                text = { Text("Bearbeiten", color = ORANGE) },
                leadingIcon = { Icon(Icons.Filled.Edit, null, tint = ORANGE) },
                trailingIcon = { Icon(Icons.Filled.ChevronRight, null) },
                onClick = { more = true }
            )
            if (a.onBlock != null || a.onDelete != null || a.onUnblock != null) HorizontalDivider()
            if (a.blocked && a.onUnblock != null) MenuItem("Entsperren", Icons.Filled.LockOpen) { onDismiss(); a.onUnblock.invoke() }
            else a.onBlock?.let { b -> MenuItem("Sperren", Icons.Filled.Lock, warn = true) { onDismiss(); b() } }
            a.onDelete?.let { d -> MenuItem("Löschen …", Icons.Filled.Delete, danger = true) { onDismiss(); d() } }
        } else {
            DropdownMenuItem(text = { Text("Bearbeiten", style = MaterialTheme.typography.titleSmall) }, leadingIcon = { Icon(Icons.Filled.ChevronLeft, "Zurück") }, onClick = { more = false })
            HorizontalDivider()
            a.onEdit?.let { e -> MenuItem("Album bearbeiten …", Icons.Filled.Edit, warn = true) { onDismiss(); e() } }
            a.onDissolve?.let { d -> MenuItem("Album aufheben", Icons.Filled.FolderOff, warn = true) { onDismiss(); d() } }
            a.onGenres?.let { g -> MenuItem("Genres …", Icons.Filled.Category) { onDismiss(); g() } }
            a.onJamHide?.let { h ->
                MenuItem(if (a.jamHidden) "Im Jam wieder teilen" else "Nicht im Jam teilen", if (a.jamHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff) { onDismiss(); h() }
            }
        }
    }
}

/** Kachel wie bei Spotify: Cover, Name, Anzahl. Gedrückt halten öffnet das Menü für alle Lieder der Gruppe. */
@Composable
fun GroupTile(
    name: String,
    tracks: List<Track>,
    count: Int,
    circle: Boolean,
    actions: GroupActions,
    modifier: Modifier = Modifier,
    heart: Boolean = false,
    artistCoverName: String? = null,
    onClick: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val shape = if (circle) CircleShape else RoundedCornerShape(12.dp)
            if (heart) FavCover(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape))
            else if (artistCoverName != null) ArtistCover(artistCoverName, tracks, Modifier.fillMaxWidth().aspectRatio(1f).clip(shape))
            else Cover(tracks, name, Modifier.fillMaxWidth().aspectRatio(1f).clip(shape))
            val now = actions.isNow()
            Text(
                name, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp), color = if (now) ORANGE else Color.Unspecified
            )
            if (now && actions.isPlaying()) MiniEq(ORANGE, Modifier.size(16.dp))
            Text(
                if (count == 1) "1 Titel" else "$count Titel",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GroupMenu(menu, { menu = false }, actions)
    }
}

@Composable
fun GroupRow(
    name: String,
    tracks: List<Track>,
    count: Int,
    circle: Boolean,
    actions: GroupActions,
    heart: Boolean = false,
    star: Boolean = false,
    artistCoverName: String? = null,
    onClick: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(horizontal = 16.dp, vertical = (4 + 5 * LocalRowScale.current).dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shape = if (circle) CircleShape else RoundedCornerShape(8.dp)
            if (heart) FavCover(Modifier.size(48.dp).clip(shape))
            else if (artistCoverName != null) ArtistCover(artistCoverName, tracks, Modifier.size((46 * LocalRowScale.current).dp).clip(shape), sizePx = 128)
            else Cover(tracks, name, Modifier.size((46 * LocalRowScale.current).dp).clip(shape), sizePx = 128)
            val now = actions.isNow()
            if (now && actions.isPlaying()) MiniEq(ORANGE, Modifier.padding(start = 12.dp).size(16.dp))
            Text(name, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (now) ORANGE else Color.Unspecified)
            if (star) Icon(Icons.Filled.Star, "Favoriten-Interpret", Modifier.padding(end = 8.dp).size(18.dp), tint = ORANGE)
            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GroupMenu(menu, { menu = false }, actions)
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onSubmit: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke(); focus.clearFocus() }),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Leeren") }
            // Mikrofon: „Spiel …“ spielt direkt, alles andere wird gesucht
            else MicButton { text ->
                val r = if (Voice.isPlayCommand(text)) Voice.resolve(text) else null
                val play = Voice.onPlay
                if (r != null && play != null) play(r)
                else { onChange(text.replace(Regex("^(bitte\\s+)?(spiele?|play)\\s+", RegexOption.IGNORE_CASE), "")); onSubmit?.invoke() }
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

/** Leiste oben, solange Lieder ausgewählt sind. */
@Composable
fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onPlaylist: () -> Unit,
    onQueue: () -> Unit,
    onPlayNext: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit = {},
    onAssign: () -> Unit = {},
    onCover: (() -> Unit)? = null,
    removeLabel: String? = null,
    onRemove: () -> Unit = {},
    onNormalize: (() -> Unit)? = null,
    onGenres: (() -> Unit)? = null,
    onBook: (() -> Unit)? = null
) {
    var more by remember { mutableStateOf(false) }
    val jamLocked = Jam.editLocked
    Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Auswahl beenden") }
            Text("$count ausgewählt", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onSelectAll) { Text("Alle") }
            IconButton(onClick = onPlaylist, enabled = count > 0) { Icon(Icons.Filled.PlaylistAdd, "Zu Playlist") }
            IconButton(onClick = onQueue, enabled = count > 0) { Icon(Icons.Filled.QueueMusic, "Zur Warteschlange") }
            if (removeLabel != null) IconButton(onClick = onRemove, enabled = count > 0) { Icon(Icons.Filled.RemoveCircleOutline, removeLabel) }
            else IconButton(onClick = onDelete, enabled = count > 0 && !jamLocked) { Icon(Icons.Filled.Delete, "Löschen", tint = if (jamLocked) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f) else MaterialTheme.colorScheme.error) }
            Box {
                IconButton(onClick = { more = true }, enabled = count > 0) { Icon(Icons.Filled.MoreVert, "Mehr") }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    MenuItem("Als Nächstes spielen", Icons.Filled.PlaylistPlay) { more = false; onPlayNext() }
                    // Im Jam: keine Bearbeiten-Funktionen (wie im Aktionsmenü der Lieder)
                    if (!jamLocked) {
                        MenuItem("Interpret zuordnen …", Icons.Filled.Person) { more = false; onAssign() }
                        if (onCover != null) MenuItem("Cover ändern …", Icons.Filled.Image) { more = false; onCover() }
                        if (onGenres != null) MenuItem("Genres …", Icons.Filled.Category) { more = false; onGenres() }
                        if (onNormalize != null) MenuItem("Lautstärke angleichen …", Icons.Filled.GraphicEq, warn = true) { more = false; onNormalize() }
                        if (onBook != null) MenuItem("Als Hörbuch markieren", Icons.Filled.MenuBook) { more = false; onBook() }
                        MenuItem("Sperren", Icons.Filled.Lock, warn = true) { more = false; onBlock() }
                        MenuItem(if (removeLabel != null) "Datei löschen …" else "Löschen …", Icons.Filled.Delete, danger = true) { more = false; onDelete() }
                    }
                }
            }
        }
    }
}

/** Warnung, wenn beim Hinzufügen Lieder schon in der Playlist sind. */
@Composable
fun DuplicateAddDialog(
    playlistName: String,
    dupCount: Int,
    total: Int,
    onSkip: () -> Unit,
    onAddAll: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Schon in der Playlist") },
        text = {
            Text(
                if (dupCount == total) "Alle $total Lieder sind in „$playlistName“ schon vorhanden."
                else "$dupCount von $total Liedern sind in „$playlistName“ schon vorhanden."
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                TextButton(onClick = onSkip) { Text(if (dupCount == total) "Nichts hinzufügen" else "Doppelte überspringen") }
                TextButton(onClick = onAddAll) { Text("Trotzdem alle hinzufügen") }
                TextButton(onClick = onCancel) { Text("Abbrechen") }
            }
        }
    )
}

/** Cover der Lieblingssongs: rosa Verlauf mit Herz. */
@Composable
fun FavCover(modifier: Modifier) {
    Box(
        modifier.background(Brush.linearGradient(listOf(Color(0xFF7B2FF7), Color(0xFFE5486B)))),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.5f))
    }
}

/** Buchstaben-Leiste: „Alle“, „#“, A–Z. Buchstaben ohne Einträge sind ausgegraut. */
@Composable
fun LetterBar(selected: String?, available: Set<String>, onSelect: (String?) -> Unit) {
    val letters = remember { listOf("#") + ('A'..'Z').map { it.toString() } }
    LazyRow( // ohne-Balken: Buchstabenleiste
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item { LetterChip("Alle", selected == null, true) { onSelect(null) } }
        items(letters) { l -> LetterChip(l, selected == l, l in available) { onSelect(if (selected == l) null else l) } }
    }
}

@Composable
fun LetterChip(text: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val bg = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(bg.copy(alpha = if (enabled) 1f else 0.35f))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg.copy(alpha = if (enabled) 1f else 0.4f), style = MaterialTheme.typography.labelLarge)
    }
}


/**
 * Zufall an/aus für eine Liste (wie bei Spotify): schaltet nur um, spielt nicht los – ▶ startet dann zufällig oder der Reihe nach.
 * Orange = an.
 */
@Composable
fun ShuffleToggle(vm: MusicViewModel, context: String, modifier: Modifier = Modifier) {
    val on = vm.shuffleOn(context)
    IconButton(onClick = { vm.toggleShuffleOf(context) }, modifier) {
        Icon(Icons.Filled.Shuffle, if (on) "Zufall aus" else "Zufall an", tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
