@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.app

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.ui.zIndex
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.offset
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.exp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun formatMinutes(m: Int): String =
    if (m >= 60) "${m / 60} Std." + if (m % 60 != 0) " ${m % 60} Min." else "" else "$m Min."

private val HEART = Color(0xFFE5486B)

private fun trackOf(item: MediaItem?): Track? =
    item?.let { Library.trackOf(it) }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(vm: MusicViewModel, onAddToPlaylist: (Track) -> Unit, onEdit: (Track) -> Unit, onOpen: () -> Unit) {
    val item = vm.current ?: return
    val track = remember(item.mediaId, vm.tracks) { trackOf(item) }
    // Video zum Lied läuft auch klein, anstelle des Covers
    val video = remember(track?.path, SongVideos.tick) { track?.let { t -> SongVideos.file(t)?.let { it to SongVideos.meta(t) } } }
    // Nach rechts wischen = Datei bearbeiten, nach links wischen = Player wegwischen (Wiedergabe endet)
    val trackNow by androidx.compose.runtime.rememberUpdatedState(track)
    val onEditNow by androidx.compose.runtime.rememberUpdatedState(onEdit)
    val swipe = androidx.compose.material3.rememberSwipeToDismissBoxState(
        positionalThreshold = { total -> total * 0.25f },
        confirmValueChange = { v ->
            when (v) {
                // im Jam kein Bearbeiten per Wischen
                androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> if (!Jam.editLocked) trackNow?.let(onEditNow)
                androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> vm.clearQueue()
                else -> {}
            }
            false
        }
    )
    val fav = track != null && vm.isFavorite(track.path)
    val title = item.mediaMetadata.title?.toString().orEmpty()
    val frac = if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f
    androidx.compose.material3.SwipeToDismissBox(
        state = swipe,
        backgroundContent = {
            val right = swipe.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier.fillMaxWidth().height(96.dp).background(if (right) ORANGE else MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 20.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(if (right) Icons.Filled.Edit else Icons.Filled.Close, null, tint = if (right) Color.Black else LocalContentColor.current)
            }
        }
    ) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        // dunkles Design: feine helle Kante oben statt Schatten (zwischen den runden Ecken)
        modifier = Modifier.fillMaxWidth().topEdge(16.dp).clickable(onClick = onOpen)
    ) {
        // Equalizer-Welle als Hintergrund über die ganze Höhe: wabert, solange Musik läuft (dezent, Text bleibt lesbar)
        val ctxMini = LocalContext.current
        // jedes Mal prüfen: wurde die Berechtigung gerade beim Start erteilt, wird der Equalizer sofort echt
        val micMini = ContextCompat.checkSelfPermission(ctxMini, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        Box {
        EqBars(vm.isPlaying, micMini, frac, Modifier.matchParentSize().padding(top = 10.dp), strength = 0.45f)
        Column {
            Row(Modifier.padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Nicht in der Bibliothek (Datei von außen oder Jam-Lied eines anderen): Cover aus der Datei bzw. vom Besitzer
                val foreignArt = if (track == null) rememberForeignArt(item, 200) else null
                if (video != null) SongVideoBox(video.first, video.second, { vm.livePositionMs() }, vm.isPlaying, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)))
                else if (foreignArt != null) androidx.compose.foundation.Image(
                    foreignArt, null, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                ) else Cover(listOfNotNull(track), title, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)), sizePx = 120)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    MarqueeText(title, MaterialTheme.typography.titleSmall, Modifier.fillMaxWidth(), align = TextAlign.Start)
                    MarqueeText(
                        item.mediaMetadata.artist?.toString().orEmpty(), MaterialTheme.typography.bodySmall, Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f), align = TextAlign.Start
                    )
                    // Vorschläge: wonach sie kommen (dorthin legt „+“ das Lied)
                    if (vm.autoMode) MarqueeText(
                        vm.autoSourceLabel?.let { "✨ Ähnlich wie „$it“" } ?: "✨ Ähnliche Musik", MaterialTheme.typography.labelSmall, Modifier.fillMaxWidth(),
                        color = ORANGE, align = TextAlign.Start
                    )
                }
                if (track != null) {
                    if (!Jam.editLocked) IconButton(onClick = { vm.blockTracks(listOf(track)) }, Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Lock, "Sperren", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.error)
                    }
                    IconButton(onClick = { vm.toggleFavorite(track.path) }, Modifier.size(36.dp)) {
                        SwapIcon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Lieblingssong", tint = if (fav) HEART else LocalContentColor.current)
                    }
                    IconButton(onClick = { onAddToPlaylist(track) }, Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "Zu Playlist") }
                    // Songtext: großen Player öffnen und den Songtext gleich ausklappen (wie am PC)
                    IconButton(onClick = { vm.lyricsRequest++; onOpen() }, Modifier.size(36.dp)) { Icon(Icons.Filled.MusicNote, "Songtext", tint = ORANGE) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                // Vorschläge laufen: statt Zufall „Gefällt mir nicht“, statt Wiederholen „+ zur Liste“ (wie bei Spotify)
                if (vm.autoMode && track != null) IconButton(onClick = { vm.dislikeAuto() }, Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Block, "Gefällt mir nicht", tint = LocalContentColor.current.copy(alpha = 0.6f))
                } else IconButton(onClick = { vm.toggleShuffle() }, Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (vm.shuffle) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.6f))
                }
                IconButton(onClick = { vm.previous() }, Modifier.size(44.dp)) { Icon(Icons.Filled.SkipPrevious, "Zurück", Modifier.size(30.dp)) }
                IconButton(onClick = { vm.togglePlay() }, Modifier.size(48.dp)) {
                    SwapIcon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.isPlaying) "Pause" else "Abspielen", Modifier.size(36.dp))
                }
                IconButton(onClick = { vm.next() }, Modifier.size(44.dp)) { Icon(Icons.Filled.SkipNext, "Weiter", Modifier.size(30.dp)) }
                if (vm.autoMode && track != null) AutoAddButton(vm, track, onAddToPlaylist, 40.dp, 24.dp, LocalContentColor.current.copy(alpha = 0.6f))
                else IconButton(onClick = { vm.cycleRepeat() }, Modifier.size(40.dp)) {
                    RepeatIcon(vm.repeat, offTint = LocalContentColor.current.copy(alpha = 0.6f))
                }
            }
            androidx.compose.material3.Slider(
                value = if (vm.durationMs > 0) vm.positionMs.toFloat().coerceIn(0f, vm.durationMs.toFloat()) else 0f,
                onValueChange = { vm.seekTo(it.toLong()) },
                valueRange = 0f..vm.durationMs.coerceAtLeast(1L).toFloat(),
                modifier = Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 4.dp),
            )
        }
        }
    }
    }
}

/** Eine „Seite“ des Players: Platte, Titel, Interpret. Beim Wischen sind drei davon nebeneinander zu sehen. */
@Composable
private fun PlayerPage(
    item: MediaItem?, t: Track?, spinning: Boolean, modifier: Modifier, onTitle: (() -> Unit)? = null, onArtist: (() -> Unit)? = null,
    onCover: (() -> Unit)? = null, onGenre: (() -> Unit)? = null,
    lyrics: (@Composable () -> Unit)? = null, onCoverTap: (() -> Unit)? = null
) {
    val title = item?.mediaMetadata?.title?.toString() ?: "Nichts ausgewählt"
    val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Lied kommt frisch von außen (nicht mit remember auf mediaId festhalten): nach Umbenennen/Verschieben
    // bleibt die ID gleich, der Pfad ändert sich – sonst fehlten Genre und Cover bis zum Liedwechsel.
    val ver = Art.version
    val coverTag = t?.let { Store.trackCovers[it.path] }
    val art by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = t?.let { Art.peekLarge(it)?.asImageBitmap() }, item?.mediaId, t?.path, ver, coverTag
    ) {
        // altes Bild bleibt stehen, bis das neue geladen ist (kein Aufblitzen/Leerlauf)
        t?.let { Art.large(ctx, it)?.asImageBitmap() }?.let { value = it } ?: run { if (t == null) value = null }
    }
    // Nicht in der Bibliothek (Datei von außen oder Jam-Lied): Cover aus der Datei bzw. vom Besitzer
    val foreign = if (t == null) rememberForeignArt(item) else null
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val a = art ?: foreign
        // Cover/Platte nimmt nur den Platz, der übrig ist (Steuerung unten bleibt immer sichtbar)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Songtext bekommt die ganze Fläche (volle Breite und Höhe), das Cover bleibt quadratisch
            val side = minOf(maxWidth * (if (lyrics != null) 1f else 0.86f), maxHeight)
            Box(if (lyrics != null) Modifier.fillMaxSize() else Modifier.size(side)) {
            // Songtext statt Cover (Optionen › Songtext: „Cover antippen“); Antippen des Covers schaltet um
            val tapCover = if (onCoverTap != null && lyrics == null) Modifier.clickable(onClick = onCoverTap) else Modifier
            if (lyrics != null) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) { lyrics() }
            else if (a == null) Vinyl(spinning, Modifier.size(side).then(tapCover))
            else Box(Modifier.size(side).then(tapCover)) {
                androidx.compose.foundation.Image(
                    a, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
                Vinyl(spinning, Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.3f).padding(4.dp))
            }
            // Umschalter Cover ↔ Songtext unten links
            if (onCoverTap != null) Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onCoverTap).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (lyrics != null) Icons.Filled.Image else Icons.Filled.MusicNote, null, Modifier.size(16.dp), tint = Color.White)
                Text(if (lyrics != null) " Cover" else " Songtext", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
            // Bearbeiten: orangefarbenes Symbol direkt am Cover
            if (onCover != null && lyrics == null) Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(44.dp).clip(CircleShape)
                    .background(ORANGE).clickable(onClick = onCover),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Edit, "Bearbeiten", tint = Color.Black) }
            }
        }
        Spacer(Modifier.height(12.dp))
        MarqueeText(title, MaterialTheme.typography.titleLarge, Modifier.fillMaxWidth().then(if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier))
        MarqueeText(
            artist.ifBlank { " " }, MaterialTheme.typography.titleMedium.copy(textDecoration = if (onArtist != null && artist.isNotBlank()) androidx.compose.ui.text.style.TextDecoration.Underline else null),
            Modifier.fillMaxWidth().padding(top = 2.dp).then(if (onArtist != null && artist.isNotBlank()) Modifier.clickable(onClick = onArtist) else Modifier),
            color = if (onArtist != null && artist.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Genre als kleiner Zusatz; Antippen = Genres bearbeiten
        GenreLine(t, Modifier.padding(top = 2.dp), onGenre)
    }
}


@Composable
private fun PlayerFullPage(
    item: MediaItem?, track: Track?, favorite: Boolean, vm: MusicViewModel, actions: TrackActions,
    onAddToPlaylist: (Track) -> Unit, modifier: Modifier, nav: PlayerNav? = null,
    coverLyrics: (@Composable () -> Unit)? = null, onCoverTap: (() -> Unit)? = null
) {
    val base = track?.fileName?.substringBeforeLast('.')
    val proposed = track?.let { Names.fileBaseName(it.title) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        key(item?.mediaId) {
            PlayerPage(
                item, track, vm.isPlaying, Modifier.weight(1f).fillMaxWidth(),
                onTitle = if (track != null && nav != null) ({ nav.onLocate(track) }) else null,
                onArtist = if (track != null && nav != null && track.artist != UNKNOWN_ARTIST) ({ nav.onArtist(track.artist) }) else null,
                // Bearbeiten-Knopf am Cover und Tippen aufs Genre öffnen dieselbe Ansicht wie „Bearbeiten …“ im Menü
                onCover = if (track != null && !Jam.editLocked && Store.editMode) ({ actions.onRename(track) }) else null,
                onGenre = if (track != null && !Jam.editLocked && Store.editMode) ({ actions.onRename(track) }) else null,
                lyrics = coverLyrics, onCoverTap = onCoverTap
            )
        }
        if (track != null) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                // Im Jam sind Bearbeiten-Funktionen aus dem großen Player herausgenommen
                if (!Jam.editLocked) {
                    IconButton(onClick = { actions.onBlock(track) }) { Icon(Icons.Filled.Lock, "Sperren", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(26.dp)) }
                    Spacer(Modifier.size(24.dp))
                }
                IconButton(onClick = { vm.toggleFavorite(track.path) }) { SwapIcon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Lieblingssong", tint = if (favorite) HEART else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp)) }
                Spacer(Modifier.size(24.dp))
                IconButton(onClick = { onAddToPlaylist(track) }) { Icon(Icons.Filled.Add, "Zu Playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp)) }
            }
            // Namensvorschlag liegt jetzt über dem Equalizer (RenameOverlay) – nichts verschiebt sich
        } else if (Jam.isJamItem(item)) {
            // Jam-Lied von einem anderen Handy: Herkunft zeigen und direkt übernehmen können
            val e = Jam.entryOfItem(item)
            Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("Im Jam · von ${e?.let { Jam.memberName(it.owner) } ?: "…"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e != null) TextButton(onClick = { Jam.importEntry(e) }) { Text("Übernehmen", color = ORANGE) }
            }
        } else if (External.isExternal(item) && Trash.isInTrash(item?.localConfiguration?.uri?.path ?: item?.requestMetadata?.mediaUri?.path)) {
            // Lied aus dem Papierkorb: direkt wiederherstellen können
            val path = item?.localConfiguration?.uri?.path ?: item?.requestMetadata?.mediaUri?.path
            Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("Im Papierkorb", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { vm.clearQueue(); vm.restoreTrash(Store.trash.filter { it.file == path }) }) { Text("Wiederherstellen", color = ORANGE) }
            }
        } else if (External.isExternal(item)) {
            // Fremdtitel: Bibliotheksaktionen (Herz, Playlist, Sperren, Umbenennen) gibt es hier bewusst nicht
            Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
                Text("Nicht in deiner Bibliothek", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else Spacer(Modifier.height(42.dp))
    }
}

/** Sprünge aus dem Player in die Bibliothek. */
class PlayerNav(val onArtist: (String) -> Unit, val onLocate: (Track) -> Unit, val onPlaylist: (String) -> Unit)

@Composable
fun NowPlayingScreen(vm: MusicViewModel, actions: TrackActions, onAddToPlaylist: (Track) -> Unit, nav: PlayerNav? = null, onClose: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showFade by remember { mutableStateOf(false) }
    val sleepLeft by SleepTimer.sleepRemainingMs.collectAsState()
    val fadeLeft by SleepTimer.fadeRemainingMs.collectAsState()
    val volume by SleepTimer.volumePercent.collectAsState()
    val item = vm.current
    val track = remember(item?.mediaId, vm.tracks) { trackOf(item) }
    val title = item?.mediaMetadata?.title?.toString() ?: "Nichts ausgewählt"
    val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
    val fav = track != null && vm.isFavorite(track.path)
    var videoDialog by remember { mutableStateOf(false) }
    val video = remember(track?.path, SongVideos.tick) { track?.let { t -> SongVideos.file(t)?.let { it to SongVideos.meta(t) } } }
    if (videoDialog && track != null) SongVideoDialog(vm, track) { videoDialog = false }

    // Regler: beim Ziehen nur lokal anzeigen, erst beim Loslassen springen; sonst in jedem Bild nachgeführt (ruckelfrei)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var smooth by remember { mutableFloatStateOf(0f) }
    val dur = vm.durationMs.coerceAtLeast(1L)
    LaunchedEffect(vm.isPlaying, dragging) {
        if (dragging) return@LaunchedEffect
        smooth = vm.livePositionMs().toFloat()
        if (vm.isPlaying) while (true) {
            withFrameNanos { }
            smooth = vm.livePositionMs().toFloat()
        }
    }
    LaunchedEffect(vm.positionMs) { if (!vm.isPlaying && !dragging) smooth = vm.positionMs.toFloat() }
    val shown = if (dragging) dragValue else smooth.coerceIn(0f, dur.toFloat())

    // Wischen wie in einem Pager: links = nächstes Lied, rechts = voriges Lied, Nachbar schiebt sich live herein
    val offset = remember { Animatable(0f) }
    var pageW by remember { mutableFloatStateOf(1f) }
    val scope = rememberCoroutineScope()

    // Equalizer: Berechtigung „Audio aufnehmen“ nur für die Visualizer-Schnittstelle, einmalig mit Erklärung
    val ctx = LocalContext.current
    var micOk by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micOk = it }
    var showEqInfo by remember { mutableStateOf(!micOk && !Store.eqAsked) }

    // Songtext (Optionen › Songtext im Player): 1 Cover antippen, 2 Karte unter dem Player, 3 beides
    val lmode = Store.lyricsMode
    var lyrRetry by remember { mutableIntStateOf(0) }
    var lyricsFull by remember { mutableStateOf(false) }
    // aus dem Mini-Player „Songtext“ geöffnet: gleich ausklappen (auch wenn der Songtext im Player sonst aus ist)
    LaunchedEffect(vm.lyricsRequest) { if (vm.lyricsRequest > 0) { lyricsFull = true; vm.lyricsRequest = 0 } }
    val lyr = rememberLyrics(if (lmode != 0 || lyricsFull) track else null, lyrRetry)
    var lyricsOnCover by remember { mutableStateOf(false) }
    val clipStart = item?.clippingConfiguration?.startPositionMs ?: 0L
    // Zeitversatz je Lied (Text zu schnell/langsam): + = Text später
    val lyrKey = track?.let { Lyrics.keyOf(it) }
    var lyrOffset by remember(lyrKey) { mutableLongStateOf(lyrKey?.let { Store.lyricsOffsets[it] } ?: 0L) }
    val setOffset: (Long) -> Unit = { v -> lyrOffset = v; lyrKey?.let { Store.setLyricsOffset(ctx, it, v) } }
    val posAbs: () -> Long = { vm.livePositionMs() + clipStart - lyrOffset }
    val seekAbs: (Long) -> Unit = { ms -> vm.seekTo((ms + lyrOffset - clipStart).coerceAtLeast(0L)) }
    val retryLyrics: () -> Unit = { track?.let { Lyrics.forget(ctx, it) }; lyrRetry++ }
    val coverOn = (lmode == 1 || lmode == 3) && track != null
    val cardOn = (lmode == 2 || lmode == 3) && track != null && !showQueue

    // Wisch-Geste für alles oberhalb der Abspielleiste (Cover, Texte, Equalizer): Strecke ODER schnelles Wischen genügt
    val swipeMod = Modifier.pointerInput(Unit) {
        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
        detectHorizontalDragGestures(
            onDragStart = { tracker.resetTracking() },
            onDragEnd = {
                val w = pageW
                val o = offset.value
                val vx = tracker.calculateVelocity().x
                scope.launch {
                    val far = w * 0.22f
                    val fling = 900.dp.toPx()
                    val goNext = (o < -far || (vx < -fling && o < -12.dp.toPx())) && vm.nextItem != null
                    val goPrev = (o > far || (vx > fling && o > 12.dp.toPx())) && vm.prevItem != null
                    if (goNext || goPrev) {
                        val before = vm.currentIndex to vm.current?.mediaId
                        offset.animateTo(if (goNext) -w else w, tween(160))
                        if (goNext) vm.next() else vm.previousFromSwipe()
                        withTimeoutOrNull(700) { snapshotFlow { vm.currentIndex to vm.current?.mediaId }.first { it != before } }
                        offset.snapTo(0f)
                    } else offset.animateTo(0f, tween(180))
                }
            },
            onDragCancel = { scope.launch { offset.animateTo(0f, tween(180)) } },
            onHorizontalDrag = { change, dx ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                val o = offset.value
                val blocked = (dx + o < 0 && vm.nextItem == null) || (dx + o > 0 && vm.prevItem == null)
                scope.launch { offset.snapTo(o + if (blocked) dx * 0.3f else dx) }
            }
        )
    }

    // Mit „Karte unter dem Player“: die ganze Seite scrollt, unten schaut die Songtext-Karte heraus (wie bei Spotify)
    Box(Modifier.fillMaxSize()) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val pageH = maxHeight
    val pageScroll = androidx.compose.foundation.rememberScrollState()
    Column(Modifier.fillMaxSize().then(if (cardOn) Modifier.verticalScroll(pageScroll) else Modifier)) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
    Column(Modifier.fillMaxWidth().height(if (cardOn) pageH - 28.dp else pageH).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (cardOn) 0.dp else 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Schließen") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showSleep = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.Filled.Bedtime, null, Modifier.size(18.dp))
                Text(
                    if (sleepLeft > 0) "  " + formatDuration(sleepLeft) else "  Sleep-Timer",
                    color = if (sleepLeft > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(onClick = { showFade = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.Filled.VolumeDown, null, Modifier.size(18.dp))
                Text(
                    if (fadeLeft > 0) "  $volume % · " + formatDuration(fadeLeft) else "  Ausklingen",
                    color = if (fadeLeft > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = { videoDialog = true }, enabled = track != null) { Icon(Icons.Filled.Videocam, "Video zum Lied") }
            Box {
                IconButton(onClick = { menu = true }, enabled = track != null) { Icon(Icons.Filled.MoreVert, "Menü") }
                if (track != null) TrackActionMenu(menu, { menu = false }, track, actions, onAddToPlaylist)
            }
        }

        val ctxKey = vm.playContextKey
        val fromList = if (ctxKey.startsWith("p:")) vm.playlists.firstOrNull { it.id == ctxKey.removePrefix("p:") } else null
        if (vm.autoMode && !showQueue) {
            // Vorschläge: zeigen, wonach sie kommen – und in welche Playlist „+“ das Lied legt
            val src = vm.autoSourcePlaylist
            TextButton(onClick = { if (src != null && nav != null) nav.onPlaylist(src.id) }, Modifier.align(Alignment.CenterHorizontally), enabled = src != null && nav != null) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
                Text(if (vm.autoSourceLabel != null) "  Ähnlich wie " else "  Ähnliche Musik", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                vm.autoSourceLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (src != null) androidx.compose.ui.text.style.TextDecoration.Underline else null)
                }
            }
        } else if (!showQueue) {
            // „Spielt aus …“ für jede Quelle (Playlist, Rolo-AI-Mix, Mix für heute, Songradio, Interpret, Album, Genre) – antippen öffnet sie
            val gen = GenLists.get(ctxKey)
            val label: String? = when {
                fromList != null -> fromList.name
                gen != null -> gen.name
                ctxKey.startsWith("radio:") -> "Songradio · " + (Library.tracks.firstOrNull { it.id == ctxKey.substring(6).toLongOrNull() }?.title ?: "")
                ctxKey.startsWith("aradio:") -> "Interpreten-Radio · " + ctxKey.substring(7)
                ctxKey.startsWith("album:") -> ctxKey.substringAfterLast(':')
                ctxKey.startsWith("a:") -> ctxKey.substring(2)
                ctxKey.startsWith("g:") -> ctxKey.substring(2)
                else -> null
            }
            val open: (() -> Unit)? = when {
                fromList != null && nav != null -> ({ nav.onPlaylist(fromList.id) })
                gen != null -> ({ vm.openGen = ctxKey })
                ctxKey.startsWith("radio:") || ctxKey.startsWith("aradio:") -> ({ vm.openHistory = ctxKey })
                ctxKey.startsWith("album:") && nav != null -> ({ val r = ctxKey.removePrefix("album:"); nav.onArtist(Names.artistParts(r.substringBefore(':')).first() + "\u0000album:" + r.substringAfter(':')) })
                ctxKey.startsWith("a:") && nav != null -> ({ nav.onArtist(ctxKey.substring(2)) })
                ctxKey.startsWith("g:") && nav != null -> ({ nav.onArtist(GENRE_REQ + ctxKey.substring(2)) })
                else -> null
            }
            if (label != null) TextButton(onClick = { open?.invoke() }, Modifier.align(Alignment.CenterHorizontally), enabled = open != null) {
                if (ctxKey.startsWith("radio:") || ctxKey.startsWith("aradio:")) Icon(Icons.Filled.Radio, null, Modifier.size(16.dp).padding(end = 4.dp), tint = ORANGE)
                else if (gen != null) Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp).padding(end = 4.dp), tint = ORANGE)
                Text("Spielt aus ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (open != null) androidx.compose.ui.text.style.TextDecoration.Underline else null)
            }
        }
        if (showQueue) {
            // Warteschlangen-Ansicht: links das laufende Lied, rechts die Wahl des Ausgabegeräts (nur verbundene Geräte)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                OutputChip(Modifier.padding(start = 8.dp))
            }
            QueueList(vm, Modifier.weight(1f))
        } else {
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .onSizeChanged { pageW = it.width.toFloat().coerceAtLeast(1f) }
                    .then(swipeMod)
            ) {
                PlayerFullPage(
                    item, track, fav, vm, actions, onAddToPlaylist, Modifier.fillMaxSize().graphicsLayer { translationX = offset.value }, nav,
                    coverLyrics = if (coverOn && lyricsOnCover) ({ LyricsView(lyr, vm.isPlaying, posAbs, seekAbs, Modifier.fillMaxSize(), onRetry = retryLyrics, offsetMs = lyrOffset, onOffset = setOffset) })
                        else if (video != null) ({ SongVideoBox(video.first, video.second, { vm.livePositionMs() }, vm.isPlaying && !videoDialog, Modifier.fillMaxSize()) }) else null,
                    onCoverTap = if (coverOn) ({ lyricsOnCover = !lyricsOnCover }) else null
                )
                if (offset.value > 0f) vm.prevItem?.let { adjacent ->
                    PlayerFullPage(adjacent, trackOf(adjacent), trackOf(adjacent)?.let { vm.isFavorite(it.path) } ?: false, vm, actions, onAddToPlaylist, Modifier.fillMaxSize().graphicsLayer { translationX = offset.value - pageW })
                }
                if (offset.value < 0f) vm.nextItem?.let { adjacent ->
                    PlayerFullPage(adjacent, trackOf(adjacent), trackOf(adjacent)?.let { vm.isFavorite(it.path) } ?: false, vm, actions, onAddToPlaylist, Modifier.fillMaxSize().graphicsLayer { translationX = offset.value + pageW })
                }
            }
        }
            // Equalizer sitzt direkt auf der Abspielleiste und wächst von ihr nach oben
            // Fuß der Welle genau auf der Spur des Reglers (Mitte der 48 dp hohen Leiste, 10 dp Einzug wie die Spur)
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                EqBars(
                    vm.isPlaying, micOk, shown / dur.toFloat(),
                    Modifier.fillMaxSize().offset(y = 24.dp).padding(horizontal = 10.dp)
                        .clickable(enabled = !micOk) { showEqInfo = true }
                        .then(swipeMod)
                        .graphicsLayer { translationX = offset.value }
                )
                // Namensvorschlag schwebt über der Welle; nach dem Speichern ist er weg, die Welle läuft einfach weiter
                if (!showQueue && track != null) RenameOverlay(vm, track, Modifier.align(Alignment.TopCenter))
            }

        Slider(
            value = shown,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { val v = dragValue; vm.seekTo(v.toLong()); smooth = v; dragging = false },
            valueRange = 0f..dur.toFloat()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(shown.toLong()), style = MaterialTheme.typography.bodySmall)
            Text(formatDuration(vm.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = if (cardOn) 0.dp else 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            // Vorschläge laufen: statt Zufall „Gefällt mir nicht“, statt Wiederholen „+ zur Liste“ (wie bei Spotify)
            if (vm.autoMode && track != null) IconButton(onClick = { vm.dislikeAuto() }, Modifier.size(56.dp)) {
                Icon(Icons.Filled.Block, "Gefällt mir nicht", Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else IconButton(onClick = { vm.toggleShuffle() }, Modifier.size(56.dp)) {
                Icon(Icons.Filled.Shuffle, "Shuffle", Modifier.size(30.dp), tint = if (vm.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.previous() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipPrevious, "Zurück", Modifier.size(44.dp)) }
            IconButton(onClick = { vm.togglePlay() }, Modifier.size(84.dp)) {
                SwapIcon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Abspielen/Pause", Modifier.size(64.dp))
            }
            IconButton(onClick = { vm.next() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipNext, "Weiter", Modifier.size(44.dp)) }
            if (vm.autoMode && track != null) AutoAddButton(vm, track, onAddToPlaylist, 56.dp, 30.dp, MaterialTheme.colorScheme.onSurfaceVariant)
            else IconButton(onClick = { vm.cycleRepeat() }, Modifier.size(56.dp)) {
                RepeatIcon(vm.repeat, Modifier.size(30.dp))
            }
            IconButton(onClick = { showQueue = !showQueue }, Modifier.size(56.dp)) {
                Icon(Icons.Filled.QueueMusic, "Warteschlange", Modifier.size(30.dp), tint = if (showQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (cardOn) {
        // Griff, der unten herausschaut, darunter die Karte
        Row(Modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(" Songtext", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LyricsCard(lyr, vm.isPlaying, posAbs, { lyricsFull = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Spacer(Modifier.height(24.dp))
    }
    }
    }
    if (lyricsFull) LyricsFullScreen(lyr, title, artist, vm.isPlaying, posAbs, seekAbs, { lyricsFull = false }, retryLyrics, lyrOffset, setOffset)
    }

    if (showEqInfo) {
        AlertDialog(
            onDismissRequest = { Store.setEqAsked(ctx); showEqInfo = false },
            title = { Text("Echter Equalizer") },
            text = {
                Text(
                    "Android verlangt dafür die Berechtigung „Audio aufnehmen“. Der Equalizer hört aber nur auf die Musik, " +
                        "die diese App selbst abspielt – nicht auf das Mikrofon und nicht auf andere Apps. " +
                        "Es wird nichts aufgenommen, gespeichert oder verschickt."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Store.setEqAsked(ctx); showEqInfo = false
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Erlauben") }
            },
            dismissButton = {
                TextButton(onClick = { Store.setEqAsked(ctx); showEqInfo = false }) { Text("Nein, nur Animation") }
            }
        )
    }
    if (showSleep) SleepDialog(vm, sleepLeft > 0) { showSleep = false }
    if (showFade) FadeDialog(vm, fadeLeft > 0) { showFade = false }
}

// ---------- Schallplatte ----------

/**
 * Drehende Schallplatte wie auf dem Foto: schwarzes Vinyl mit Rillen, ockerfarbenes Etikett, kleines Loch,
 * weiße Handschrift auf dem schwarzen Ring. Dreht nur, solange Musik läuft.
 */
@Composable
private fun Vinyl(spinning: Boolean, modifier: Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                angle = (angle + (now - last) / 1_000_000_000f * 36f) % 360f // 36 Grad pro Sekunde
                last = now
            }
        }
    }
    val hole = MaterialTheme.colorScheme.background
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(235, 255, 255, 255)
            typeface = android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL)
        }
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            // Platte
            drawCircle(Color(0xFF0B0C10), r, c)
            // Rillen: außen dicht, innen ein paar feine Ringe um das Etikett
            for (k in 0..26) drawCircle(Color.White.copy(alpha = if (k % 3 == 0) 0.075f else 0.04f), r * (0.72f + 0.0105f * k), c, style = Stroke(0.8.dp.toPx()))
            for (k in 0..5) drawCircle(Color.White.copy(alpha = 0.05f), r * (0.385f + 0.012f * k), c, style = Stroke(0.8.dp.toPx()))
            // Glanz (dreht mit, wirkt wie feine Struktur)
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
                    c
                ), r, c
            )
            drawCircle(Color(0xFF2A2B30), r - 1.5.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
            // Etikett
            drawCircle(Color(0xFFB97A3E), r * 0.36f, c)
            drawCircle(Color(0xFF9A6230), r * 0.36f, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0xFFC98A4B), r * 0.27f, c, style = Stroke(1.dp.toPx()))
            drawCircle(hole, r * 0.03f, c)
            // Handschrift auf dem schwarzen Ring
            val textR = r * 0.56f
            val size1 = r * 0.15f
            paint.textSize = size1
            val rect = android.graphics.RectF(c.x - textR, c.y - textR, c.x + textR, c.y + textR)
            val arc = (Math.PI * textR).toFloat()
            drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                // oben: im Uhrzeigersinn, Buchstaben stehen nach außen
                val top = "If it's nice"
                val pTop = android.graphics.Path().apply { addArc(rect, 180f, 180f) }
                n.drawTextOnPath(top, pTop, (arc - paint.measureText(top)) / 2f, -size1 * 0.35f, paint)
                // unten: gegen den Uhrzeigersinn, damit die Schrift unten lesbar ist
                val bottom = "PLAY it twice!"
                val pBot = android.graphics.Path().apply { addArc(rect, 180f, -180f) }
                n.drawTextOnPath(bottom, pBot, (arc - paint.measureText(bottom)) / 2f, size1 * 0.9f, paint)
            }
        }
        // Lichtreflex steht still, während sich die Platte dreht
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val tl = Offset(size.width / 2f - r, size.height / 2f - r)
            val sz = Size(r * 2f, r * 2f)
            drawArc(Color.White.copy(alpha = 0.07f), -50f, 30f, true, tl, sz)
            drawArc(Color.White.copy(alpha = 0.07f), 130f, 30f, true, tl, sz)
        }
    }
}

// ---------- Equalizer-Balken ----------

/**
 * Mit Berechtigung ([live]) zeigen die Balken das echte Spektrum der abgespielten Musik (siehe [Spectrum]).
 * Ohne Berechtigung oder wenn das Gerät keine Daten liefert, läuft stattdessen eine Zier-Animation.
 * Die Balken werden in jedem Bild nachgeführt: schnell hoch, sanft runter – dadurch kein Ruckeln.
 */
@Composable
internal fun EqBars(playing: Boolean, live: Boolean, fraction: Float, modifier: Modifier, strength: Float = 1f) {
    val n = Spectrum.BANDS
    var liveOk by remember { mutableStateOf(false) }
    DisposableEffect(playing, live) {
        val got = live && playing && Spectrum.acquire()
        liveOk = got
        onDispose { if (got) Spectrum.release() }
    }
    val levels = remember { FloatArray(n) { 0.04f } }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing, liveOk) {
        val rnd = java.util.Random()
        val fakeTarget = FloatArray(n) { 0.04f }
        var last = withFrameNanos { it }
        var nextFake = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
            last = now
            if (playing && !liveOk && now >= nextFake) {
                for (i in 0 until n) {
                    val envelope = 1f - 0.55f * (i.toFloat() / n) // tiefe Töne links höher
                    fakeTarget[i] = (0.15f + rnd.nextFloat() * 0.85f) * envelope
                }
                nextFake = now + 110_000_000L
            }
            // Echte Analyse hängt? (z. B. nach Liedwechsel) – neu anhängen, damit die Welle der Musik folgt
            if (playing && liveOk && frame % 30 == 0L) Spectrum.keepAlive()
            val real = Spectrum.bands.value
            val up = 1f - exp(-dt / 0.045f)
            val down = 1f - exp(-dt / 0.22f)
            var any = false
            for (i in 0 until n) {
                val target = when {
                    !playing -> 0.04f
                    liveOk -> real.getOrElse(i) { 0f }
                    else -> fakeTarget[i]
                }
                levels[i] += (target - levels[i]) * (if (target > levels[i]) up else down)
                if (levels[i] > 0.05f) any = true
            }
            frame++
            if (!playing && !any) break
        }
    }
    val color = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier) {
        @Suppress("UNUSED_VARIABLE") val tick = frame // Neuzeichnen bei jedem Bild
        // Fließende Welle statt Balken: wächst direkt aus der Abspielleiste, in Ruhe ist nichts zu sehen
        if (levels.none { it > 0.05f }) return@Canvas
        val base = size.height
        val step = size.width / (n - 1)
        val path = androidx.compose.ui.graphics.Path()
        path.moveTo(0f, base)
        var px = 0f
        var py = base - levels[0] * size.height
        path.lineTo(px, py)
        for (i in 1 until n) {
            val x = i * step
            val y = base - levels[i] * size.height
            path.quadraticBezierTo(px, py, (px + x) / 2f, (py + y) / 2f)
            px = x; py = y
        }
        path.lineTo(size.width, py); path.lineTo(size.width, base); path.close()
        val fx = fraction.coerceIn(0f, 1f) * size.width
        clipRect(right = fx) {
            drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color.copy(alpha = 0.15f * strength), color.copy(alpha = 0.8f * strength)), startY = 0f, endY = base))
        }
        clipRect(left = fx) { drawPath(path, rest.copy(alpha = 0.2f * strength)) }
    }
}

/** Einzeilig; ist der Text zu lang, läuft er nach ein paar Sekunden einmal nach links durch. */
@Composable
internal fun MarqueeText(
    text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier,
    color: Color = Color.Unspecified, align: TextAlign = TextAlign.Center
) {
    androidx.compose.runtime.key(text) {
        Text(
            text, modifier.basicMarquee(iterations = 1, initialDelayMillis = 1500, velocity = 40.dp),
            style = style, color = color, maxLines = 1, softWrap = false, textAlign = align
        )
    }
}

// ---------- Warteschlange ----------

/**
 * Warteschlange wie eine Liedliste: Cover, Titel, Interpret · Album · Länge. Gedrückt halten und schieben
 * ändert die Reihenfolge (wie beim Bearbeiten von Playlists), Tippen springt zum Lied, das Drei-Punkte-Menü
 * bietet „Jetzt abspielen“, „Aus der Warteschlange entfernen“ und im Jam „Übernehmen“.
 * Im Jam steht zusätzlich, wer das Lied eingereiht hat. Eingereihte Lieder („Als Nächstes“) sind markiert.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QueueList(vm: MusicViewModel, modifier: Modifier) {
    val start = (vm.currentIndex + 1).coerceAtMost(vm.queue.size)
    val queued = vm.queuedCount
    // Lokale Reihenfolge während des Ziehens: (Position in der Warteschlange, Eintrag)
    // Vorschläge (ähnliche Musik) bleiben eine Überraschung: nicht einzeln zeigen, nur eine Zeile am Ende.
    // Sie stehen immer hinten, daher stimmen die Positionen der übrigen Einträge weiter.
    val order = remember(vm.queue, start) { vm.queue.drop(start).mapIndexed { i, m -> (start + i) to m }.filterNot { Autoplay.isAuto(it.second) }.toMutableStateList() }
    val autoAfter = remember(vm.queue, start) { vm.queue.drop(start).any { Autoplay.isAuto(it) } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val rs = remember(listState) { ReorderState(listState) { from, to -> order.add(to, order.removeAt(from)) } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    ReorderEffects(rs)
    Column(modifier) {
        val autoLine: @Composable () -> Unit = {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = ORANGE)
                Text("  Danach: ähnliche Musik", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (order.isEmpty()) {
            if (autoAfter) autoLine()
            else Text("Danach kommt nichts mehr.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            return@Column
        }
        Text(
            "Gedrückt halten und schieben zum Sortieren" + if (queued > 0) " · ● = von dir/euch eingereiht, kommt zuerst" else "",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp)
        )
        ScrollColumn(Modifier.fillMaxWidth().weight(1f), state = listState) {
            itemsIndexed(order, key = { _, e -> "${e.first}:${e.second.mediaId}" }) { i, (qi, m) ->
                val pos by androidx.compose.runtime.rememberUpdatedState(i)
                val isDrag = rs.dragging == i
                Box(
                    Modifier.fillMaxWidth()
                        .then(
                            if (isDrag) Modifier.zIndex(1f).graphicsLayer { translationY = rs.delta; shadowElevation = 16f }
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                            else Modifier.animateItemPlacement()
                        )
                        .pointerInput(qi) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); rs.start(pos) },
                                onDrag = { change, offset -> change.consume(); rs.drag(offset.y) },
                                onDragEnd = { rs.end(scope) { from, to -> vm.moveInQueue(start + from, start + to) } },
                                onDragCancel = { rs.end(scope) { from, to -> vm.moveInQueue(start + from, start + to) } }
                            )
                        }
                ) {
                    QueueRow(vm, m, isQueued = qi < start + queued, onJump = { vm.jumpTo(qi) }, onRemove = { vm.removeFromQueue(qi) })
                }
            }
            if (autoAfter) item(key = "auto") { autoLine() }
        }
    }
}

/**
 * Namensvorschlag (Dateiname ≠ Name in der App) als schwebende Leiste über dem Equalizer.
 * Speichern → die Leiste verschwindet, nichts darunter verschiebt sich.
 */
@Composable
private fun RenameOverlay(vm: MusicViewModel, track: Track, modifier: Modifier) {
    val base = track.fileName.substringBeforeLast('.')
    val proposed = Names.fileBaseName(track.title)
    if (proposed == base || proposed == Names.unstamp(base) || Jam.editLocked || !Store.editMode) return
    // nach dem Tippen auf Speichern sofort ausblenden (das Umbenennen läuft im Hintergrund; klappt es nicht, kommt eine Meldung)
    var saved by remember(track.path, proposed) { mutableStateOf(false) }
    if (saved) return
    val unsure = remember(track.path, proposed) { Library.proposalUnsure(track) }
    var unsureInfo by remember { mutableStateOf(false) }
    if (unsureInfo) UnsureDialog { unsureInfo = false }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            // Ungewöhnlicher Vorschlag (offene Klammer, viel Text weg): rot mit ⚠ – erst prüfen
            MarqueeText(if (unsure) "⚠ $proposed" else proposed, MaterialTheme.typography.labelLarge, Modifier.fillMaxWidth().then(if (unsure) Modifier.clickable { unsureInfo = true } else Modifier), color = if (unsure) MaterialTheme.colorScheme.error else ORANGE, align = TextAlign.Start)
            MarqueeText(base, MaterialTheme.typography.labelSmall, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, align = TextAlign.Start)
        }
        // Name schon vergeben? Dann bekommt die Datei den Hausstempel „~2“ – in der App unsichtbar
        IconButton(onClick = { saved = true; vm.quickRename(track, proposed) }) {
            Icon(Icons.Filled.Save, "Dateinamen übernehmen", tint = ORANGE)
        }
    }
}

/** Bei Vorschlägen: Lied in die Playlist übernehmen, nach der die Vorschläge kommen (✓ = schon drin, nochmal = raus). Sonst Playlist wählen. */
@Composable
private fun AutoAddButton(vm: MusicViewModel, track: Track, onAddToPlaylist: (Track) -> Unit, size: androidx.compose.ui.unit.Dp, iconSize: androidx.compose.ui.unit.Dp, offTint: Color) {
    val src = vm.autoSourcePlaylist
    val inIt = src != null && (track.path in src.trackPaths || Store.resolve(track.path) in src.trackPaths)
    IconButton(onClick = { if (!vm.toggleInAutoSource(track)) onAddToPlaylist(track) }, Modifier.size(size)) {
        Icon(
            if (inIt) Icons.Filled.PlaylistAddCheck else Icons.Filled.PlaylistAdd,
            if (src != null) "Zu „${src.name}“" else "Zu Playlist", Modifier.size(iconSize), tint = if (inIt) ORANGE else offTint
        )
    }
}

@Composable
private fun QueueRow(vm: MusicViewModel, m: MediaItem, isQueued: Boolean, onJump: () -> Unit, onRemove: () -> Unit) {
    val t = remember(m.mediaId, vm.tracks) { trackOf(m) }
    val e = remember(m.mediaId) { Jam.entryInfo(m) }
    val title = m.mediaMetadata.title?.toString().orEmpty()
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onJump).padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val coverMod = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))
        when {
            t != null -> Cover(listOf(t), title, coverMod, sizePx = 120)
            e != null && e.owner != Jam.myId -> RemoteCover(e.owner, e.trackId, title, coverMod)
            else -> {
                val art = rememberForeignArt(m, 120)
                if (art != null) androidx.compose.foundation.Image(art, null, coverMod, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Cover(emptyList(), title, coverMod, sizePx = 120)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isQueued) Text("● ", color = ORANGE, style = MaterialTheme.typography.bodyMedium)
                // ✦ = von „Danach ähnliche Musik“ angehängt
                if (Autoplay.isAuto(m)) Icon(Icons.Filled.AutoAwesome, "Ähnliche Musik", Modifier.padding(end = 4.dp).size(14.dp), tint = ORANGE)
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            val album = t?.albumName?.takeIf { it.isNotBlank() } ?: e?.album?.takeIf { it.isNotBlank() }
            val dur = t?.durationMs ?: e?.durationMs ?: 0L
            Text(
                listOfNotNull(m.mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }, album, if (dur > 0) formatDuration(dur) else null).joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Im Jam: wer es eingereiht hat (und von wessen Handy das Lied kommt, wenn das jemand anderes ist)
            if (Jam.active && e != null && e.by.isNotBlank()) Text(
                "eingereiht von ${Jam.memberName(e.by)}" + if (e.owner != e.by) " · Lied von ${Jam.memberName(e.owner)}" else "",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Aktionsmenü") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuItem("Jetzt abspielen", Icons.Filled.PlayArrow) { menu = false; onJump() }
                MenuItem("Aus der Warteschlange entfernen", Icons.Filled.RemoveCircleOutline) { menu = false; onRemove() }
                // Lied eines anderen im Jam: schon vor dem Hören übernehmen können
                if (e != null && e.owner != Jam.myId && Jam.active) MenuItem("Übernehmen", Icons.Filled.Download, warn = true) { menu = false; Jam.importEntry(e) }
            }
        }
    }
}

// ---------- Timer-Dialoge (getrennt) ----------

/** Titel mit ⓘ für die beiden Timer-Dialoge. */
@Composable
private fun TimerTitle(title: String, info: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        InfoButton(title, info)
    }
}

/** Schnellwahl unter dem Regler – in beiden Timer-Dialogen gleich. */
@Composable
private fun MinuteChips(values: List<Int>, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        for (m in values) TextButton(onClick = { onPick(m) }) { Text(formatMinutes(m)) }
    }
}

@Composable
private fun SleepDialog(vm: MusicViewModel, running: Boolean, onDismiss: () -> Unit) {
    var minutes by remember { mutableFloatStateOf(Store.sleepMinutes.toFloat().coerceIn(5f, 240f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            TimerTitle(
                "Sleep-Timer",
                "Die Musik stoppt nach der eingestellten Zeit. Die letzten ${SleepTimer.END_FADE_MS / 1000} Sekunden wird sie leiser, damit sie nicht abrupt endet."
            )
        },
        text = {
            Column {
                Text("Stoppt in ${formatMinutes(minutes.toInt())}", style = MaterialTheme.typography.titleMedium)
                Slider(minutes, { minutes = it }, valueRange = 5f..240f, steps = 46)
                MinuteChips(listOf(15, 30, 45, 60)) { minutes = it.toFloat() }
            }
        },
        confirmButton = { TextButton(onClick = { vm.startSleep(minutes.toInt()); onDismiss() }) { Text("Starten") } },
        dismissButton = {
            if (running) TextButton(onClick = { vm.cancelSleep(); onDismiss() }) { Text("Timer aus") }
            else TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

/** „Sanft ausklingen“ (früher „Ausfaden“): Lautstärke sinkt über die eingestellte Zeit langsam auf 0. */
@Composable
private fun FadeDialog(vm: MusicViewModel, running: Boolean, onDismiss: () -> Unit) {
    var minutes by remember { mutableFloatStateOf(Store.fadeMinutes.toFloat().coerceIn(5f, 480f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            TimerTitle(
                "Sanft ausklingen",
                "Die Musik wird über die eingestellte Zeit ganz langsam leiser – über alle Lieder hinweg, nicht nur das aktuelle. " +
                    "Bei 0 % stoppt sie. Die Zeit läuft nur, solange Musik spielt."
            )
        },
        text = {
            Column {
                Text("Leise über ${formatMinutes(minutes.toInt())}", style = MaterialTheme.typography.titleMedium)
                Slider(minutes, { minutes = it }, valueRange = 5f..480f, steps = 94)
                MinuteChips(listOf(30, 60, 120, 240)) { minutes = it.toFloat() }
            }
        },
        confirmButton = { TextButton(onClick = { vm.startFade(minutes.toInt()); onDismiss() }) { Text("Starten") } },
        dismissButton = {
            if (running) TextButton(onClick = { vm.cancelFade(); onDismiss() }) { Text("Beenden") }
            else TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
