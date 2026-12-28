@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package de.musikplayer.app

import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.KeyboardTab
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Aktionen, die ein Titel-Menü auslösen kann. */
data class TrackActions(
    val onPlayNext: (Track) -> Unit,
    val onAddToQueue: (Track) -> Unit,
    val onAddToPlaylist: (Track) -> Unit,
    val onAssignArtist: (Track) -> Unit,
    val onDelete: (Track) -> Unit,
    /** Mehrere Lieder auf einmal (Auswahl, ganzer Interpret). */
    val onAddManyToPlaylist: (List<Track>) -> Unit,
    val onDeleteMany: (List<Track>) -> Unit,
    /** Nur in Playlists: Titel aus der Playlist entfernen (Datei bleibt). */
    val onRemoveFromPlaylist: ((Track) -> Unit)? = null,
    val removeLabel: String = "Aus Playlist entfernen",
    /** Herz (Lieblingssongs) und Datei umbenennen. */
    val onToggleFavorite: (Track) -> Unit = {},
    val isFavorite: (Track) -> Boolean = { false },
    val onRename: (Track) -> Unit = {},
    /** Sperrliste: bleibt auf dem Handy, wird aber von der App ignoriert. */
    val onBlock: (Track) -> Unit = {},
    /** Gesperrtes Lied wieder freigeben (im Menü statt „Sperren“). */
    val onUnblock: (Track) -> Unit = {},
    val isBlocked: (Track) -> Boolean = { false },
    /** Hörbuch statt Musik markieren (true) bzw. Markierung entfernen (false); null = nicht anbieten. */
    val onBook: ((List<Track>, Boolean) -> Unit)? = null,
    val isBook: (Track) -> Boolean = { false },
    val onShowFile: (Track) -> Unit = {},
    val onBlockMany: (List<Track>) -> Unit = {},
    val onAssignMany: (List<Track>) -> Unit = {},
    val onCover: (Track) -> Unit = {},
    /** Tippen auf den Interpreten-Namen in einer Zeile: zur Interpreten-Seite springen. */
    val onOpenArtist: ((String) -> Unit)? = null,
    /** Ein gemeinsames Cover für alle ausgewählten Lieder. */
    val onCoverMany: (List<Track>) -> Unit = {},
    /** Lautstärke angleichen (ein oder mehrere Lieder); null = in dieser Ansicht nicht angeboten. */
    val onNormalize: ((List<Track>) -> Unit)? = null,
    /** Lückenlos: bei diesem Lied Anfang/Ende nie kürzen (an/aus). */
    val onToggleTrim: ((Track) -> Unit)? = null,
    /** Jam: dieses Lied nie teilen (an/aus). */
    val onToggleJamHidden: ((Track) -> Unit)? = null,
    /** Genres bearbeiten (ein oder mehrere Lieder); null = nicht angeboten. */
    val onGenres: ((List<Track>) -> Unit)? = null,
    /** Songradio: dieses Lied + ähnliche (wie bei Spotify). */
    val onRadio: ((Track) -> Unit)? = null,
    /** Läuft gerade ein Songradio oder Rolo-Mix: seine Kennung (für „Passt hier nicht rein“), sonst null. */
    val generatedCtx: () -> String? = { null },
    /** „Passt hier nicht rein“ (nur für das laufende Songradio / den laufenden Mix). */
    val onNotFit: ((Track) -> Unit)? = null,
    /** „Aus Geschmacksprofil ausschließen“ an/aus. */
    val onTasteExclude: ((Track, Boolean) -> Unit)? = null,
    /** „Jam starten“ (wie bei Spotify): öffnet die Jam-Seite – Jam ist kein eigener Reiter mehr. */
    val onJam: ((Track) -> Unit)? = null
)

/** Ein Symbol mit kleiner Beschriftung – für die Schnellreihe oben in Menüs. */
@Composable
fun QuickAction(icon: ImageVector, label: String, tint: Color = LocalContentColor.current, onClick: () -> Unit) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Zeile, die eine Gruppe im Menü aufklappt (›). */
@Composable
private fun MenuGroup(text: String, open: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        trailingIcon = { Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
        onClick = onClick
    )
}

/**
 * Das Aktionsmenü eines Liedes – überall gleich (Liste, Kacheln, Player):
 * oben eine Schnellreihe mit Symbolen, darunter Gruppen („Bearbeiten ›“, „Dieses Lied ›“), unten Sperren/Löschen.
 */
@Composable
fun TrackActionMenu(expanded: Boolean, onDismiss: () -> Unit, track: Track, actions: TrackActions, onAddToPlaylist: ((Track) -> Unit)? = null) {
    var section by remember(expanded) { mutableStateOf(0) } // ausgeklappt: 1 = Bewerten, 2 = Datei
    val locked = Jam.editLocked
    val close = onDismiss
    var feel by remember { mutableStateOf(false) }
    if (feel) FeelDialog(track) { feel = false }
    @Suppress("UNUSED_VARIABLE") val tt = Taste.tick
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
                val fav = actions.isFavorite(track)
                Row(Modifier.padding(horizontal = 4.dp)) {
                    QuickAction(Icons.Filled.PlaylistPlay, "Als Nächstes") { close(); actions.onPlayNext(track) }
                    QuickAction(Icons.Filled.QueueMusic, "Warteschlange") { close(); actions.onAddToQueue(track) }
                    QuickAction(Icons.Filled.PlaylistAdd, "Playlist") { close(); (onAddToPlaylist ?: actions.onAddToPlaylist)(track) }
                    QuickAction(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorit", if (fav) HEART_PINK else LocalContentColor.current) {
                        close(); actions.onToggleFavorite(track)
                    }
                }
                HorizontalDivider()
                actions.onRadio?.let { r -> MenuItem("Songradio", Icons.Filled.Radio) { close(); r(track) } }
                actions.onJam?.let { j -> MenuItem(if (Jam.active) "Jam öffnen" else "Jam starten", Icons.Filled.Groups) { close(); j(track) } }
                // Songradio / Rolo-Mix läuft: dieses Lied passt nicht hinein → kommt dort nicht mehr
                if (actions.onNotFit != null && actions.generatedCtx() != null) MenuItem("Passt hier nicht rein", Icons.Filled.DoNotDisturbOn) { close(); actions.onNotFit.invoke(track) }
                actions.onRemoveFromPlaylist?.let { rm -> MenuItem(actions.removeLabel, Icons.Filled.RemoveCircleOutline) { close(); rm(track) } }
                // Bearbeiten = eine Ansicht mit allem (Cover, Name, Interpret, Album, Genres, Schlagwörter) – keine Einzelpunkte mehr
                if (!locked && Store.editMode) MenuItem("Bearbeiten …", Icons.Filled.Edit, warn = true) { close(); actions.onRename(track) }
                MenuGroup("Bewerten und anpassen", section == 1) { section = if (section == 1) 0 else 1 }
                if (section == 1) {
                MenuItem("Wie fühlt sich das an? …", Icons.Filled.Mood) { close(); feel = true }
                actions.onTasteExclude?.let { ex ->
                    val off = Taste.isExcluded(Taste.relOf(track.path))
                    MenuItem(if (off) "Wieder ins Geschmacksprofil" else "Aus Geschmacksprofil ausschließen", if (off) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown) { close(); ex(track, !off) }
                }
                if (!locked && Store.editMode) actions.onNormalize?.let { nz -> MenuItem("Lautstärke angleichen …", Icons.Filled.GraphicEq, warn = true) { close(); nz(listOf(track)) } }
                TrimMenuItem(track, actions, close)
                JamHideMenuItem(track, actions, close)
                }
                HorizontalDivider()
                MenuGroup("Datei und Sperren", section == 2) { section = if (section == 2) 0 else 2 }
                if (section == 2) MenuItem("Datei im Ordner zeigen", Icons.Filled.FolderOpen) { close(); actions.onShowFile(track) }
                if (section == 2 && !locked) {
                    // Schon gesperrt (z. B. aus der Suche geöffnet): Entsperren statt nochmal Sperren
                    actions.onBook?.let { b ->
                        if (actions.isBook(track)) MenuItem("Kein Hörbuch (wieder Musik)", Icons.Filled.MusicNote) { close(); b(listOf(track), false) }
                        else MenuItem("Als Hörbuch markieren", Icons.Filled.MenuBook) { close(); b(listOf(track), true) }
                    }
                    if (actions.isBlocked(track)) MenuItem("Entsperren", Icons.Filled.LockOpen) { close(); actions.onUnblock(track) }
                    else MenuItem("Sperren", Icons.Filled.Lock, warn = true) { close(); actions.onBlock(track) }
                    MenuItem("Datei überall löschen …", Icons.Filled.Delete, danger = true) { close(); actions.onDelete(track) }
                } else if (section == 2) Text(
                    "Bearbeiten ist im Jam aus", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
    }
}

@Composable
private fun MenuBack(title: String, onBack: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title, style = MaterialTheme.typography.titleSmall) },
        leadingIcon = { Icon(Icons.Filled.ChevronLeft, "Zurück") },
        onClick = onBack
    )
    HorizontalDivider()
}

/** Menüpunkt „Nicht im Jam teilen“ – in allen Lied-Menüs gleich. Über Interpret/Album/Ordner verborgen: nur Hinweis. */
@Composable
fun JamHideMenuItem(track: Track, actions: TrackActions, close: () -> Unit) {
    val toggle = actions.onToggleJamHidden ?: return
    val own = track.path in Store.jamHiddenTracks
    if (!own && Store.isJamHidden(track)) {
        MenuItem("Im Jam verborgen (Interpret/Album/Ordner)", Icons.Filled.VisibilityOff) { close() }
        return
    }
    MenuItem(if (own) "Im Jam wieder teilen" else "Nicht im Jam teilen", if (own) Icons.Filled.Visibility else Icons.Filled.VisibilityOff) { close(); toggle(track) }
}

/** Menüpunkt „Anfang/Ende nicht kürzen“ – in allen Lied-Menüs gleich; nur sichtbar, wenn „Lückenlos“ an ist. */
@Composable
fun TrimMenuItem(track: Track, actions: TrackActions, close: () -> Unit) {
    val toggle = actions.onToggleTrim ?: return
    if (!Store.skipSilence) return
    val off = track.path in Store.trimOff
    MenuItem(if (off) "Anfang/Ende wieder kürzen" else "Anfang/Ende nicht kürzen", Icons.Filled.ContentCut) { close(); toggle(track) }
}

/** Orange = ändert Dateien auf dem Handy (Umbenennen, Verschieben); Rot ist nur für Löschen. */
val ORANGE = Color(0xFFF59E0B)

/** Id des gerade laufenden Titels – damit jede Liste (Bibliothek, Playlist, Hörbuch …) ihn gleich markiert. */
val LocalRowScale = androidx.compose.runtime.compositionLocalOf { 1.0f }

val LocalPlayingId = androidx.compose.runtime.compositionLocalOf<Long?> { null }

/** Menüeintrag mit Symbol. [danger] = rot (Löschen). */
@Composable
fun MenuItem(text: String, icon: ImageVector, danger: Boolean = false, warn: Boolean = false, onClick: () -> Unit) {
    val c = if (danger) MaterialTheme.colorScheme.error else if (warn) ORANGE else Color.Unspecified
    DropdownMenuItem(
        text = { Text(text, color = c) },
        leadingIcon = { Icon(icon, null, tint = if (c == Color.Unspecified) LocalContentColor.current else c) },
        onClick = onClick
    )
}

/** Herz-Farbe für Lieblingssongs (überall gleich). */
val HEART_PINK = Color(0xFFE5486B)

/** Läuft gerade Musik? (für die kleinen Equalizer-Balken in Listenzeilen) */
val LocalIsPlaying = androidx.compose.runtime.compositionLocalOf { false }

/** Drei kleine Equalizer-Balken, in der Farbe des Titels; stehen still, solange pausiert ist. */
@Composable
fun MiniEq(color: Color, active: Boolean) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val specs = listOf(420, 560, 480)
    val hs = specs.mapIndexed { i, ms ->
        t.animateFloat(
            0.25f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse,
                androidx.compose.animation.core.StartOffset(i * 130)
            ), label = "b$i"
        )
    }
    Row(Modifier.size(width = 16.dp, height = 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        hs.forEachIndexed { i, h ->
            val f = if (active) h.value else listOf(0.5f, 0.8f, 0.35f)[i]
            Box(Modifier.width(4.dp).fillMaxHeight(f).clip(RoundedCornerShape(1.dp)).background(color))
        }
    }
}

/** Nach rechts wischen = Herz, nach links wischen = Warteschlange. Die Zeile springt danach zurück. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackRow(
    track: Track,
    actions: TrackActions,
    playing: Boolean = false,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    /** Ohne Herz/„+“ in der Zeile (steht dann im Menü), z. B. in Playlists mit Pfeilen. */
    compact: Boolean = false,
    swipe: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val playing = playing || LocalPlayingId.current == track.id
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { total -> total * 0.25f }, confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.EndToStart -> actions.onAddToQueue(track)
            SwipeToDismissBoxValue.StartToEnd -> actions.onToggleFavorite(track)
            else -> {}
        }
        false
    })
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = !selectionMode && swipe && LocalSwipeAllowed.current,
        enableDismissFromEndToStart = !selectionMode && swipe && LocalSwipeAllowed.current,
        backgroundContent = {
            when (state.dismissDirection) {
                SwipeToDismissBoxValue.StartToEnd -> Box(Modifier.fillMaxSize().background(HEART_PINK).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Filled.Favorite, "Lieblingssong", tint = Color.White)
                }
                SwipeToDismissBoxValue.EndToStart -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterEnd) {
                    Icon(Icons.Filled.QueueMusic, "Zur Warteschlange", tint = MaterialTheme.colorScheme.onPrimary)
                }
                else -> {}
            }
        }
    ) {
        val sc = LocalRowScale.current
        val lv = if (sc < 0.95f) 0 else if (sc < 1.12f) 1 else 2 // 0 Klein, 1 Mittel, 2 Groß
        val coverDp = listOf(40, 48, 58)[lv].dp
        val vPad = listOf(4, 5, 8)[lv].dp
        val titleSp = listOf(14, 16, 18)[lv].sp
        val subSp = listOf(11, 13, 14)[lv].sp
        val btnW = listOf(32, 34, 40)[lv].dp
        val btnH = listOf(32, 32, 38)[lv].dp
        val iconDp = listOf(18, 19, 22)[lv].dp
        val moreDp = listOf(32, 34, 40)[lv].dp
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val titleColor = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        val openArtist = actions.onOpenArtist
        // Beim Markieren führt ein Tipp auf Interpret/Album nicht weg, sondern (de)markiert die Zeile
        val canOpen = openArtist != null && track.artist != UNKNOWN_ARTIST && !selectionMode
        val fav = actions.isFavorite(track)
        val jamLocked = Jam.editLocked
        val plays = Store.playCounts[track.path] ?: 0
        val showAlbum = Store.showAlbum && track.albumName.isNotBlank()
        val subStyle = MaterialTheme.typography.bodySmall.copy(fontSize = subSp)
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(start = 12.dp, top = vPad, bottom = vPad),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
            Cover(listOf(track), track.title, Modifier.size(coverDp).clip(RoundedCornerShape(6.dp)), sizePx = 128)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                // Zeile 1: Titel (Klein: mit Dauer)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (playing) { MiniEq(titleColor, LocalIsPlaying.current); Spacer(Modifier.width(8.dp)) }
                    // Schloss: Lied ist gesperrt (nicht in der Mediathek, nicht im Jam, nicht im Abgleich)
                    if (actions.isBlocked(track)) Icon(Icons.Filled.Lock, "Gesperrt", Modifier.padding(end = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        track.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).basicMarquee(iterations = 1, initialDelayMillis = 1000, velocity = 40.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = titleSp),
                        color = titleColor
                    )
                    if (lv == 0) Text(formatDuration(track.durationMs), maxLines = 1, softWrap = false, style = subStyle, color = muted, modifier = Modifier.padding(start = 6.dp, end = 4.dp))
                }
                if (lv == 0) {
                    // Klein: zwei Ebenen – Interpret · Album
                    Row {
                        // mehrere Interpreten: jeder einzeln antippbar
                        ArtistLinks(track.artist, subStyle, if (canOpen) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f) else muted,
                            Modifier.weight(1f, fill = false), onOpen = if (canOpen) { a -> openArtist?.invoke(a) } else null)
                        if (showAlbum) {
                            Text("  ·  ", maxLines = 1, softWrap = false, style = subStyle, color = muted)
                            AlbumText(track.albumName, subStyle, muted, canOpen, Modifier.weight(1f, fill = false)) { openArtist?.invoke(Names.artistParts(track.artist).first() + "\u0000" + track.albumName) }
                        }
                    }
                } else {
                    // Zeile 2: Album (nur wenn „Show Album“ an)
                    // Der Name wird ganz gezeigt, antippbar sind nur die ersten Buchstaben – sonst landet man bei langen Namen ständig im Album statt beim Lied
                    if (showAlbum) AlbumText(track.albumName, subStyle, muted, canOpen, Modifier.fillMaxWidth()) { openArtist?.invoke(Names.artistParts(track.artist).first() + "\u0000" + track.albumName) }
                    // Zeile 3: Interpret · Dauer links (Dauer wird nie abgeschnitten), Schnellsymbole rechts
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            ArtistLinks(track.artist, subStyle, if (canOpen) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f) else muted,
                                Modifier.weight(1f, fill = false), onOpen = if (canOpen) { a -> openArtist?.invoke(a) } else null)
                            Text("  ·  " + formatDuration(track.durationMs), maxLines = 1, softWrap = false, style = subStyle, color = muted)
                        }
                        if (!selectionMode) {
                            Row(Modifier.height(btnH), verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.width(btnW), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                    Icon(Icons.Filled.Headphones, "Wiedergaben", Modifier.size(subSp.value.dp), tint = muted)
                                    Text(plays.toString(), style = MaterialTheme.typography.labelSmall.copy(fontSize = (subSp.value - 2).sp), color = muted, maxLines = 1)
                                }
                                IconButton(onClick = { actions.onToggleFavorite(track) }, modifier = Modifier.size(btnW, btnH)) {
                                    SwapIcon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Lieblingssong", Modifier.size(iconDp), tint = if (fav) HEART_PINK else muted)
                                }
                                if (!compact) IconButton(onClick = { actions.onAddToPlaylist(track) }, modifier = Modifier.size(btnW, btnH)) {
                                    Icon(Icons.Filled.Add, "Zu Playlist", Modifier.size(iconDp), tint = muted)
                                }
                                IconButton(onClick = { actions.onBlock(track) }, enabled = !jamLocked, modifier = Modifier.size(btnW, btnH)) {
                                    Icon(Icons.Filled.Lock, "Sperren", Modifier.size(iconDp), tint = if (jamLocked) muted.copy(alpha = 0.35f) else ORANGE)
                                }
                            }
                        }
                    }
                }
            }
            if (!selectionMode) {
                if (lv == 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.width(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(Icons.Filled.Headphones, "Wiedergaben", Modifier.size(11.dp), tint = muted)
                        Text(plays.toString(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = muted, maxLines = 1)
                    }
                    IconButton(onClick = { actions.onToggleFavorite(track) }, modifier = Modifier.size(btnW, btnH)) {
                        SwapIcon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Lieblingssong", Modifier.size(iconDp), tint = if (fav) HEART_PINK else muted)
                    }
                    IconButton(onClick = { actions.onBlock(track) }, enabled = !jamLocked, modifier = Modifier.size(btnW, btnH)) {
                        Icon(Icons.Filled.Lock, "Sperren", Modifier.size(iconDp), tint = if (jamLocked) muted.copy(alpha = 0.35f) else ORANGE)
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(moreDp)) { Icon(Icons.Filled.MoreVert, "Aktionsmenü") }
                    TrackActionMenu(menu, { menu = false }, track, actions)
                }
            }
        }
    }
}

// ---------- Dialoge ----------

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    suggestions: List<String> = emptyList(),
    confirmText: String = "OK",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text(label) }, singleLine = true)
                for (s in suggestions.distinct().take(4)) {
                    TextButton(onClick = { text = s }) { Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

/**
 * Löschen mit Bestätigung: Liste der Dateien anzeigen. Gelöschtes kommt in den Papierkorb
 * (Optionen → Papierkorb) und ist dort 30 Tage wiederherstellbar.
 */
@Composable
fun DeleteDialog(tracks: List<Track>, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (tracks.size == 1) "Datei löschen?" else "${tracks.size} Dateien löschen?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Die Dateien kommen in den Papierkorb (Optionen → Papierkorb). Dort kannst du sie ${Trash.DAYS} Tage lang wiederherstellen, danach werden sie endgültig gelöscht.")
                ScrollColumn(Modifier.padding(vertical = 4.dp)) {
                    items(tracks.take(8)) { t ->
                        Text(
                            t.fileName + "  (" + formatSize(t.size) + ")",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (tracks.size > 8) item { Text("… und ${tracks.size - 8} weitere", style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
fun PlaylistPickerDialog(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit,
    onNew: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zu Playlist hinzufügen") },
        text = {
            LazyColumn {
                item { TextButton(onClick = onNew) { Text("+ Neue Playlist") } }
                items(playlists) { p ->
                    Text(
                        p.name + "  (" + p.trackPaths.size + ")",
                        modifier = Modifier.fillMaxWidth().clickable { onPick(p) }.padding(vertical = 12.dp, horizontal = 8.dp)
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

/** Eingabefeld für einen Interpreten mit Vorschlägen aus den vorhandenen Interpreten (filtert beim Tippen). */
@Composable
fun ArtistField(value: String, onChange: (String) -> Unit, artists: List<String>, label: String = "Interpret") {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val q = Names.fold(value.trim())
        val hits = if (q.isEmpty()) emptyList() else artists.flatMap { Names.artistParts(it) }.distinct().filter { Names.fold(it).contains(q) && it != value }.take(4)
        for (a in hits) {
            Row(
                Modifier.fillMaxWidth().clickable { onChange(a) }.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Person, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * „Bearbeiten“: alles zu einem Lied in einer Ansicht – Cover, Dateiname (mit Vorschlag), Interpret, Album, Genres und Schlagwörter.
 * Deine Eingabe gilt immer. Album nur, wenn [onAlbum] gesetzt ist; Genres öffnen [onGenres].
 */
@Composable
fun EditTrackDialog(
    track: Track, artists: List<String>, onDismiss: () -> Unit, onConfirm: (name: String, artist: String, move: Boolean) -> Unit,
    onCover: ((String) -> Unit)? = null, coverUri: android.net.Uri? = null, coverUrl: String? = null, coverResetPending: Boolean = false,
    onAlbum: ((String) -> Unit)? = null, onGenres: (() -> Unit)? = null,
    /** aus „Namen & Interpreten“: Namensvorschlag schon eingetragen (du kannst ihn ändern oder den alten Namen zurückholen) */
    startWithProposal: Boolean = false
) {
    val current = track.fileName.substringBeforeLast('.')
    var album by remember(track.path) { mutableStateOf(track.albumName) }
    var tagDlg by remember(track.path) { mutableStateOf(false) }
    if (tagDlg) TagsEditDialog(track) { tagDlg = false }
    var name by remember(track.path) { mutableStateOf(if (startWithProposal) Library.proposedFileName(track).substringBeforeLast('.') else current) }
    var artist by remember(track.path) { mutableStateOf(if (track.artist == UNKNOWN_ARTIST) "" else track.artist) }
    val proposal = Library.proposedFileName(track).substringBeforeLast('.')
    var move by remember { mutableStateOf(Store.moveOnAssign) }
    val appCtx = LocalContext.current.applicationContext
    val guess = remember(track.path) { if (track.artist == UNKNOWN_ARTIST) Library.guessArtistFromName(track) else null }
    // Gleicher Name im selben Ordner (z. B. Cover-Version eines anderen Interpreten): Hausstempel „~2“, in der App unsichtbar
    val taken = remember(track.path, name) { name.isNotBlank() && name.trim() != current && Library.nameTaken(track, name.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Datei bearbeiten") },
        text = {
            ScrollPage(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Cover groß, mit Bearbeiten-Symbol mittendrin (wie der Play-Knopf auf Playlist-Covern)
                Box(Modifier.align(Alignment.CenterHorizontally).size(132.dp).clip(RoundedCornerShape(12.dp))) {
                    EditCoverPreview(track, coverUri, coverUrl, coverResetPending, Modifier.fillMaxSize())
                    if (onCover != null) Box(
                        Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                            .clickable { onCover(listOf(artist.trim(), name.trim()).filter { it.isNotEmpty() }.joinToString(" ")) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Edit, "Cover ändern", tint = Color.White) }
                }
                Text("Aktueller Dateiname", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(current, style = MaterialTheme.typography.bodySmall)
                if (proposal != current) {
                    Text("Vorschlag der App", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(proposal, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { name = proposal }) { Text("Übernehmen") }
                    }
                }
                OutlinedTextField(
                    name, { name = it }, label = { Text("Neuer Dateiname (ohne Endung)") }, modifier = Modifier.fillMaxWidth(),
                    supportingText = if (taken) ({ Text("Name gibt es schon – wird intern unterschieden") }) else null
                )
                if (guess != null && guess != artist) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Interpret im Namen: $guess", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        TextButton(onClick = { artist = guess }) { Text("Übernehmen") }
                    }
                }
                ArtistField(artist, { artist = it }, artists)
                if (onAlbum != null) OutlinedTextField(album, { album = it }, label = { Text("Album (leer = ohne Album)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                MoveCheckRow(move) { move = it }
                // Genres und Schlagwörter: hier sehen, mit „Ändern“ anpassen (wirken sofort)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                if (onGenres != null) {
                    val g = Genres.of(track)
                    EditInfoRow("Genres", g.joinToString(" · ").ifBlank { "keine" } + if (g.isNotEmpty() && !Genres.isManual(track)) " ✦" else "", onGenres)
                }
                EditInfoRow("Schlagwörter", remember(track.path, tagDlg) { Tags.manualOf(track.artist, track.albumName).joinToString(", ") }.ifBlank { "keine eigenen" }) { tagDlg = true }
            }
        },
        confirmButton = { TextButton(onClick = {
            Store.setMoveOnAssign(appCtx, move)
            // Album zuerst (gehört zum jetzigen Pfad), danach Name/Interpret/Verschieben
            if (onAlbum != null && album.trim() != track.albumName) onAlbum(album.trim())
            onConfirm(name.trim(), artist.trim(), move)
        }, enabled = name.isNotBlank()) { Text("Speichern", color = ORANGE) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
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

/** Kleine Checkbox „In Interpreten-Ordner verschieben“ – merkt sich den letzten Zustand (Store.moveOnAssign). */
@Composable
fun MoveCheckRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("In Interpreten-Ordner verschieben", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** Interpret für mehrere Lieder auf einmal. */
@Composable
fun AssignArtistDialog(count: Int, artists: List<String>, onDismiss: () -> Unit, showMove: Boolean = true, onConfirm: (String, Boolean) -> Unit) {
    var artist by remember { mutableStateOf("") }
    var move by remember { mutableStateOf(Store.moveOnAssign) }
    val appCtx = LocalContext.current.applicationContext
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Interpret zuordnen" else "Interpret für $count Lieder") },
        text = {
            Column {
                ArtistField(artist, { artist = it }, artists)
                if (showMove) MoveCheckRow(move) { move = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (showMove) Store.setMoveOnAssign(appCtx, move)
                onConfirm(artist.trim(), showMove && move)
            }, enabled = artist.isNotBlank()) { Text("Zuordnen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

/** Beim Scrollen (und kurz danach) sind die Wisch-Aktionen der Zeilen gesperrt, damit nichts versehentlich ausgelöst wird. */
val LocalSwipeAllowed = androidx.compose.runtime.compositionLocalOf { true }

@Composable
fun rememberSwipeAllowed(state: androidx.compose.foundation.lazy.LazyListState): Boolean {
    var locked by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (scrolling) locked = true else { kotlinx.coroutines.delay(450); locked = false }
    }
    return !locked && !scrolling
}


/**
 * Wiederholen-Knopf überall gleich: ⟳ Liste, ⟳1 Lied, →| nur dieses Lied (danach Stopp), grau = aus.
 */
@Composable
fun RepeatIcon(mode: RepeatMode, modifier: Modifier = Modifier, offTint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val (icon, label) = when (mode) {
        RepeatMode.One -> Icons.Filled.RepeatOne to "Lied wiederholen"
        RepeatMode.Once -> Icons.Filled.KeyboardTab to "Nur dieses Lied, danach Stopp"
        RepeatMode.All -> Icons.Filled.Repeat to "Liste wiederholen"
        RepeatMode.Off -> Icons.Filled.Repeat to "Wiederholen aus"
    }
    Icon(icon, label, modifier, tint = if (mode == RepeatMode.Off) offTint else MaterialTheme.colorScheme.primary)
}

/** Albumname in voller Länge; nur die ersten ~44 dp öffnen das Album. */
@Composable
private fun AlbumText(text: String, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color, canOpen: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    Box(modifier) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style, color = color)
        if (canOpen) Box(Modifier.matchParentSize()) { Box(Modifier.width(44.dp).fillMaxHeight().clickable(onClick = onOpen)) }
    }
}


/**
 * „Wie fühlt sich das an?“: deine Einschätzung, mehrere Stimmungen möglich – nur ein Richtwert neben der Klang-Analyse.
 * Gespeichert und mit dem PC geteilt ([Taste]); die Suche findet das Lied auch über diese Wörter, Songradio und Vorschläge
 * bevorzugen Lieder mit ähnlicher Stimmung (und meiden Gegensätze wie ruhig ↔ kraftvoll).
 */
@Composable
fun FeelDialog(t: Track, onClose: () -> Unit) {
    val rel = Taste.relOf(t.path)
    var sel by remember(t.path) { mutableStateOf(Taste.moods(rel)) }
    val auto = remember(t.path) { SoundFeels.of(t)?.let { f -> MoodWords.MOODS.filter { it.test(f) }.map { it.label } }.orEmpty() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Wie fühlt sich das an?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.title + " · " + t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                Text("Kreuze an, was für dich passt (mehrere möglich). Das ist nur ein Richtwert neben der Klang-Analyse.", style = MaterialTheme.typography.bodySmall)
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in MoodWords.MOODS) {
                        val on = m.label in sel
                        androidx.compose.material3.FilterChip(on, { sel = if (on) sel - m.label else sel + m.label }, { Text(m.label) })
                    }
                }
                if (auto.isNotEmpty()) Text("Klang-Analyse meint: " + auto.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { Taste.setMoods(rel, sel); onClose() }) { Text("Speichern", color = ORANGE) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Abbrechen") } }
    )
}
