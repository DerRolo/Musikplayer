package de.musikplayer.app

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.clickable
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Sync
import androidx.compose.foundation.layout.size

// Die Suche steckt in der Bibliothek (Suchfeld oben); dafür hat der Jam einen eigenen Reiter.
// Interne Nummern bleiben (0 Bibliothek, 1 Playlists, 2 Hörbücher, 3 Start, 4 Optionen); unten angezeigt in der Reihenfolge TAB_ORDER.
// Jam ist kein eigener Reiter mehr, sondern öffnet sich über Optionen oder „Jam starten“ in den Aktionsmenüs.
private val TAB_TITLES = listOf("Bibliothek", "Playlists", "Hörbücher", "Start", "Optionen")
private val TAB_ORDER = listOf(3, 0, 1, 2, 4)

@Composable
fun MusicApp(vm: MusicViewModel) {
    var tab by remember { mutableIntStateOf(3) }
    var showPlayer by remember { mutableStateOf(false) }
    var jamOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(vm.jamRequest) { if (vm.jamRequest) { jamOpen = true; showPlayer = false; vm.jamRequest = false } }
    androidx.compose.runtime.LaunchedEffect(tab) { jamOpen = false }
    // Songradio gestartet: dessen Liste im Playlists-Reiter zeigen
    androidx.compose.runtime.LaunchedEffect(vm.openHistory) { if (vm.openHistory != null) { tab = 1; showPlayer = false; jamOpen = false } }
    androidx.compose.runtime.LaunchedEffect(vm.wantTab) { vm.wantTab?.let { tab = it; showPlayer = false; vm.wantTab = null } }
    val sel = remember { Selection() }
    // Reiter gewechselt: Listen dürfen sich jetzt neu sortieren (innerhalb eines Reiters bleibt die Reihenfolge, auch nach Öffnen und Zurück)
    val lastTab = remember { intArrayOf(tab) }
    if (lastTab[0] != tab) { vm.releaseOrders(); lastTab[0] = tab }
    // Abgleich im Blick behalten (Zeichen am Reiter „Optionen“)
    androidx.compose.runtime.LaunchedEffect(Unit) { SyncActivity.poll() }
    // Gleich beim ersten Start nach dem echten Equalizer fragen (nicht erst, wenn man zufällig im Player draufdrückt)
    EqPermissionAsk()
    // Schnell-Sync: Frage vom PC
    FastSyncAsk()

    // Sprünge aus der Suche in die Interpreten-/Playlist-Reiter
    var artistToOpen by remember { mutableStateOf<String?>(null) }
    var playlistToOpen by remember { mutableStateOf<String?>(null) }
    var backTo by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }

    // Dialog-Zustand
    var addToPlaylist by remember { mutableStateOf<List<Track>?>(null) }
    var newPlaylistFor by remember { mutableStateOf<List<Track>?>(null) }
    var dupAdd by remember { mutableStateOf<Pair<Playlist, List<Track>>?>(null) }
    var renameList by remember { mutableStateOf<Playlist?>(null) }
    var deleteList by remember { mutableStateOf<Playlist?>(null) }
    var assign by remember { mutableStateOf<Track?>(null) }
    var delete by remember { mutableStateOf<List<Track>?>(null) }
    var renameTrack by remember { mutableStateOf<Track?>(null) }
    var assignMany by remember { mutableStateOf<List<Track>?>(null) }
    var newAudioList by remember { mutableStateOf(false) }
    var coverFor by remember { mutableStateOf<Track?>(null) }
    var coverMany by remember { mutableStateOf<List<Track>?>(null) }
    var normalizeFor by remember { mutableStateOf<List<Track>?>(null) }
    var genresFor by remember { mutableStateOf<List<Track>?>(null) }
    var coverQuery by remember { mutableStateOf<String?>(null) }
    var stagedCoverUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var stagedCoverUrl by remember { mutableStateOf<String?>(null) }
    var stagedCoverReset by remember { mutableStateOf(false) }

    val snack = remember { SnackbarHostState() }
    val holder = rememberSaveableStateHolder()
    val resets = remember { mutableStateListOf(0, 0, 0, 0, 0) }
    LaunchedEffect(Unit) { vm.load() }
    // Zurück in der App (z. B. nach einem Download): Bibliothek neu einlesen
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(vm.message) {
        vm.message?.let { m ->
            val u = vm.undo
            if (u != null) {
                val r = snack.showSnackbar(m, actionLabel = "Rückgängig", duration = SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) u()
            } else snack.showSnackbar(m)
            if (vm.message == m) { vm.message = null; vm.undo = null }
        }
    }
    LaunchedEffect(tab) { sel.clear() }
    BackHandler(enabled = showPlayer) { showPlayer = false }
    // lange Arbeit (z. B. viele Namen übernehmen): Fortschritt zeigen, Bedienung gesperrt
    vm.busy?.let { BusyDialog(it) }
    // Lied über „Öffnen mit“ gestartet: Vollbild-Player zeigen, Zurück führt in den bisherigen Reiter
    LaunchedEffect(vm.openPlayerRequest) {
        if (vm.openPlayerRequest) { vm.openPlayerRequest = false; showPlayer = true }
    }
    // Jam-Meldungen in der gewohnten Leiste unten zeigen
    LaunchedEffect(Jam.message) {
        Jam.message?.let { vm.message = it; Jam.message = null }
    }
    val openJam = { backTo = null; jamOpen = true; showPlayer = false }
    // Rolo-AI-Mix / Mix für heute geöffnet: als Seite im Playlists-Reiter, Zurück führt dorthin, wo man herkam
    var genRequest by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.openGen) { vm.openGen?.let { g -> backTo = tab to showPlayer; genRequest = g; tab = 1; showPlayer = false; jamOpen = false; vm.openGen = null } }

    val actions = TrackActions(
        onPlayNext = { vm.playNext(listOf(it)) },
        onAddToQueue = { vm.addToQueue(listOf(it)) },
        onAddToPlaylist = { addToPlaylist = listOf(it) },
        onAssignArtist = { assign = it },
        onDelete = { delete = listOf(it) },
        onAddManyToPlaylist = { addToPlaylist = it },
        onDeleteMany = { delete = it },
        onToggleFavorite = { vm.toggleFavorite(it.path) },
        isFavorite = { vm.isFavorite(it.path) },
        onRename = { stagedCoverUri = null; stagedCoverUrl = null; stagedCoverReset = false; renameTrack = it },
        onBlock = { vm.blockTracks(listOf(it)) },
        onShowFile = { vm.showInFolder(it) },
        onBlockMany = { vm.blockTracks(it) },
        onBook = { list, on -> vm.markBooks(list, on) },
        isBook = { @Suppress("UNUSED_VARIABLE") val tick = vm.blockTick; Store.isBook(it) },
        onAssignMany = { assignMany = it },
        onCover = { coverFor = it },
        onOpenArtist = { backTo = tab to showPlayer; artistToOpen = it; tab = 0; showPlayer = false },
        onCoverMany = { coverMany = it },
        onNormalize = { normalizeFor = it },
        onToggleTrim = { vm.toggleTrimOff(it) },
        onToggleJamHidden = { vm.toggleJamHidden(it) },
        onJam = { vm.jamRequest = true },
        onUnblock = { vm.unblockFor(it) },
        // liest blockTick mit, damit Schloss und Menü nach Sperren/Entsperren sofort stimmen
        isBlocked = { @Suppress("UNUSED_VARIABLE") val tick = vm.blockTick; vm.isBlocked(it) },
        onGenres = { genresFor = it },
        onRadio = { vm.startSongRadio(it) },
        generatedCtx = { vm.generatedCtx() },
        onNotFit = { vm.notFitHere(it) },
        onTasteExclude = { t, on -> vm.setTasteExcluded(t, on) }
    )

    androidx.compose.runtime.CompositionLocalProvider(LocalIsPlaying provides vm.isPlaying, LocalRowScale provides vm.rowScale, LocalPlayingId provides vm.current?.mediaId?.substringAfterLast(':')?.toLongOrNull()) {
    Scaffold(
        snackbarHost = {
            SnackbarHost(snack) { data ->
                val canPromote = vm.promoteLabel != null && data.visuals.message == vm.promoteLabel
                val isLink = vm.linkLabel != null && data.visuals.message == vm.linkLabel
                // Meldungen lassen sich nach links oder rechts wegwischen; rechts führt zusätzlich die Zusatzaktion aus („Übernehmen“)
                SwipeAwaySnack(
                    onDismiss = { data.dismiss() },
                    onRight = if (canPromote) ({ vm.promoteAction?.invoke(); vm.promoteAction = null; vm.promoteLabel = null }) else null
                ) {
                androidx.compose.material3.Snackbar(
                    action = data.visuals.actionLabel?.let { al ->
                        { androidx.compose.material3.TextButton(onClick = { data.performAction() }) { Text(al) } }
                    },
                    content = {
                        Text(
                            data.visuals.message,
                            color = if (isLink) ORANGE else androidx.compose.material3.SnackbarDefaults.contentColor,
                            textDecoration = if (isLink) androidx.compose.ui.text.style.TextDecoration.Underline else null
                        )
                    },
                    modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 68.dp).then(
                        if (isLink) Modifier.clickable {
                            val tg = vm.linkTarget
                            if (tg == "new") { vm.openNewSongs(); showPlayer = false; data.dismiss() }
                            else if (tg == "blocked") { vm.settingsPageRequest = "blocked"; tab = 4; showPlayer = false; data.dismiss() }
                            else if (tg != null && tg.startsWith("pl:")) {
                                val id = tg.removePrefix("pl:")
                                playlistToOpen = id
                                tab = if (vm.playlists.firstOrNull { it.id == id }?.audio == true) 2 else 1
                                showPlayer = false
                                data.dismiss()
                            }
                        } else Modifier
                    )
                )
                }
            }
        },
        bottomBar = {
            Column {
                vm.normProgress?.let { txt ->
                    // Fortschritt beim Angleichen mehrerer Lieder
                    androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            Text(txt, style = androidx.compose.material3.MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }
                JamBar(onOpen = openJam)
                if (!showPlayer) MiniPlayer(vm, onAddToPlaylist = { addToPlaylist = listOf(it) }, onEdit = { stagedCoverUri = null; stagedCoverUrl = null; stagedCoverReset = false; renameTrack = it }) { showPlayer = true }
                NavigationBar {
                    val icons = listOf(Icons.Filled.LibraryMusic, Icons.Filled.PlaylistPlay, Icons.Filled.Headphones, Icons.Filled.Home, Icons.Filled.Settings)
                    TAB_ORDER.forEach { i -> val title = TAB_TITLES[i]
                        NavigationBarItem(
                            selected = !showPlayer && !jamOpen && tab == i,
                            onClick = {
                                // Nochmal auf den aktuellen Reiter: zurück auf die oberste Ebene
                                if (!showPlayer && !jamOpen && tab == i) resets[i] = resets[i] + 1
                                backTo = null; jamOpen = false
                                // Optionen mit Zeichen (Eingang am PC / überträgt): gleich zu „Abgleich & Sync“
                                if (i == 4 && (SyncActivity.pending > 0 || SyncActivity.working)) SyncActivity.openSync = true
                                tab = i; showPlayer = false
                            },
                            icon = {
                                if (i == 4 && (SyncActivity.pending > 0 || SyncActivity.working)) androidx.compose.material3.BadgedBox(badge = {
                                    androidx.compose.material3.Badge(containerColor = ORANGE, contentColor = androidx.compose.ui.graphics.Color.Black) {
                                        if (SyncActivity.pending > 0) Text("${SyncActivity.pending}") else Icon(Icons.Filled.Sync, null, Modifier.size(10.dp))
                                    }
                                }) { Icon(icons[i], null) } else Icon(icons[i], null)
                            },
                            label = { Text(title, fontSize = 10.sp, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        PullRefresh(onRefresh = { StartRefresh.tick++; vm.refreshAll() }, modifier = Modifier.padding(pad)) {
        Column(Modifier.fillMaxSize()) {
            if (!showPlayer) TopStatusBar(
                onSyncSettings = { SyncActivity.openSync = true; tab = 4; showPlayer = false },
                onProfile = { vm.settingsPageRequest = "profile"; tab = 4; showPlayer = false },
                exactDupes = vm.exactDupes(),
                onDupes = { vm.openExactDupes(); tab = 4; showPlayer = false }
            )
            SyncAvailBanner()
            if (showPlayer) {
                NowPlayingScreen(
                    vm, actions, onAddToPlaylist = { addToPlaylist = listOf(it) },
                    nav = PlayerNav(
                        onArtist = { backTo = tab to showPlayer; artistToOpen = it; tab = 0; showPlayer = false },
                        onLocate = { t -> backTo = tab to showPlayer; artistToOpen = t.artist; tab = 0; showPlayer = false },
                        onPlaylist = { id -> backTo = tab to showPlayer; playlistToOpen = id; tab = if (vm.playlists.firstOrNull { it.id == id }?.audio == true) 2 else 1; showPlayer = false }
                    )
                ) { showPlayer = false }
            } else if (jamOpen) {
                BackHandler { jamOpen = false }
                JamPage(vm, onBack = { jamOpen = false })
            } else holder.SaveableStateProvider(tab) { when (tab) {
                0 -> LibraryTab(vm, actions, sel, artistToOpen, { artistToOpen = null }, resets[0],
                    originBack = backTo?.let { b -> { backTo = null; tab = b.first; showPlayer = b.second } },
                    onArtistClosed = { backTo = null },
                    // Playlist/Hörbuch aus der Suche oben in der Bibliothek: Zurück führt wieder zur Suche
                    onOpenPlaylist = { id -> backTo = tab to showPlayer; playlistToOpen = id; tab = if (vm.playlists.firstOrNull { it.id == id }?.audio == true) 2 else 1; showPlayer = false })
                1 -> PlaylistsTab(
                    vm, actions,
                    onNew = { newPlaylistFor = emptyList() },
                    onRename = { renameList = it },
                    onDeleteList = { deleteList = it },
                    openRequest = playlistToOpen,
                    onConsumed = { playlistToOpen = null },
                    reset = resets[1],
                    originBack = backTo?.let { b -> { backTo = null; tab = b.first; showPlayer = b.second } },
                    historyRequest = vm.openHistory,
                    onHistoryConsumed = { vm.openHistory = null },
                    genRequest = genRequest,
                    onGenConsumed = { genRequest = null }
                )
                2 -> PlaylistsTab(
                    vm, actions,
                    onNew = { newAudioList = true },
                    onRename = { renameList = it },
                    onDeleteList = { deleteList = it },
                    openRequest = playlistToOpen,
                    onConsumed = { playlistToOpen = null },
                    reset = resets[2],
                    audio = true,
                    originBack = backTo?.let { b -> { backTo = null; tab = b.first; showPlayer = b.second } }
                )
                3 -> StartTab(vm,
                    onOpenPlaylist = { id -> backTo = tab to showPlayer; playlistToOpen = id; tab = if (vm.playlists.firstOrNull { it.id == id }?.audio == true) 2 else 1; showPlayer = false },
                    onOpenArtist = { backTo = tab to showPlayer; artistToOpen = it; tab = 0; showPlayer = false },
                    reset = resets[3])
                else -> SettingsTab(vm, actions, sel, resets[4])
            } }
        }
        }
    }
    }

    // ---------- Dialoge ----------
    normalizeFor?.let { list -> NormalizeDialog(vm, list) { normalizeFor = null } }
    genresFor?.let { list -> GenreDialog(vm, list) { genresFor = null } }
    JamDialogs(onOpenJam = openJam)
    UpdateDialog()
    UpdateConfirmHost()
    RestoreOnFirstStart()
    vm.pickerRequest?.let { list -> AddToPlaylistDialog(vm, list, onDismiss = { vm.pickerRequest = null }) }
    addToPlaylist?.let { list ->
        AddToPlaylistDialog(vm, list, onDismiss = { addToPlaylist = null })
    }
    newPlaylistFor?.let { first ->
        TextInputDialog(
            title = "Neue Playlist", label = "Name", confirmText = "Erstellen",
            onDismiss = { newPlaylistFor = null },
            onConfirm = { vm.createPlaylist(it, first); newPlaylistFor = null }
        )
    }
    renameList?.let { p ->
        EditPlaylistDialog(vm, p.id, onDismiss = { renameList = null })
    }
    deleteList?.let { p ->
        ConfirmDialog(
            title = "Playlist löschen?",
            text = "„${p.name}“ wird gelöscht. Die Lieder bleiben erhalten.",
            confirmText = "Löschen",
            onDismiss = { deleteList = null },
            onConfirm = { vm.deletePlaylist(p.id); deleteList = null }
        )
    }
    assign?.let { t ->
        AssignArtistDialog(
            1, remember(vm.tracks) { vm.existingArtists().sortedBy { Names.fold(it) } },
            onDismiss = { assign = null },
            onConfirm = { a, mv -> vm.assignTrack(t.path, a, mv); assign = null }
        )
    }
    renameTrack?.let { t0 ->
        // immer den aktuellen Stand nehmen (nach Speichern ändern sich Name, Pfad und Interpret)
        val t = vm.tracks.firstOrNull { it.id == t0.id } ?: vm.tracks.firstOrNull { it.path == Store.resolve(t0.path) } ?: t0
        EditTrackDialog(
            t, remember(vm.tracks) { vm.existingArtists().sortedBy { Names.fold(it) } },
            onDismiss = { renameTrack = null; stagedCoverUri = null; stagedCoverUrl = null; stagedCoverReset = false; vm.editWithProposal = false },
            onConfirm = { n, a, mv ->
                vm.editTrack(t, n, a, mv, stagedCoverUri, stagedCoverUrl, coverSelected = stagedCoverReset || stagedCoverUri != null || stagedCoverUrl != null, coverReset = stagedCoverReset)
                renameTrack = null; stagedCoverUri = null; stagedCoverUrl = null; stagedCoverReset = false; vm.editWithProposal = false
            },
            startWithProposal = vm.editWithProposal,
            onCover = { q -> coverQuery = q; coverFor = t }, coverUri = stagedCoverUri, coverUrl = stagedCoverUrl, coverResetPending = stagedCoverReset,
            onAlbum = { al -> if (al.isEmpty()) vm.removeAlbum(listOf(t)) else vm.renameAlbum(listOf(t), al) },
            onGenres = { genresFor = listOf(t) }
        )
    }
    coverFor?.let { t ->
        CoverPickerDialog(
            initialQuery = coverQuery ?: listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" "),
            onDismiss = { coverFor = null; coverQuery = null },
            suggestions = run {
                val a = t.artist.takeIf { it != UNKNOWN_ARTIST }.orEmpty()
                listOf("$a ${t.albumName}", a, t.title, t.albumName, "$a ${t.title}").map { it.trim() }
            },
            onUri = { if (renameTrack != null) { stagedCoverUri = it; stagedCoverUrl = null; stagedCoverReset = false } else vm.setTrackCover(listOf(t), uri = it) },
            onUrl = { if (renameTrack != null) { stagedCoverUrl = it; stagedCoverUri = null; stagedCoverReset = false } else vm.setTrackCover(listOf(t), url = it) },
            onReset = if (vm.hasOwnCover(listOf(t)) || stagedCoverUri != null || stagedCoverUrl != null) ({ if (renameTrack != null) { stagedCoverUri = null; stagedCoverUrl = null; stagedCoverReset = true } else vm.setTrackCover(listOf(t)) }) else null
        )
    }
    coverMany?.let { list ->
        CoverPickerDialog(
            initialQuery = list.firstOrNull()?.let { listOf(it.artist.takeIf { a -> a != UNKNOWN_ARTIST } ?: "", it.albumName).filter { s -> s.isNotBlank() }.joinToString(" ") }.orEmpty(),
            onDismiss = { coverMany = null },
            suggestions = list.firstOrNull()?.let { listOf(it.artist.takeIf { a -> a != UNKNOWN_ARTIST }.orEmpty(), it.albumName, it.title) }.orEmpty(),
            onUri = { vm.setTrackCover(list, uri = it); vm.selectionDone() },
            onUrl = { vm.setTrackCover(list, url = it); vm.selectionDone() },
            onReset = if (vm.hasOwnCover(list)) ({ vm.setTrackCover(list); vm.selectionDone() }) else null
        )
    }
    assignMany?.let { list ->
        AssignArtistDialog(
            list.size, remember(vm.tracks) { vm.existingArtists().sortedBy { Names.fold(it) } },
            onDismiss = { assignMany = null },
            onConfirm = { a, mv -> vm.assignTracks(list, a, mv); vm.selectionDone(); assignMany = null }
        )
    }
    if (newAudioList) {
        TextInputDialog(
            title = "Neue Hörbuch-/Podcast-Liste", label = "Name", confirmText = "Erstellen",
            onDismiss = { newAudioList = false },
            onConfirm = { vm.createPlaylist(it, audio = true); newAudioList = false }
        )
    }
    delete?.let { list ->
        DeleteDialog(list, onDismiss = { delete = null }, onConfirm = { vm.deleteTracks(list); vm.selectionDone(); delete = null })
    }
}


/** Einmalige Frage nach „Audio aufnehmen“ für den echten Equalizer – mit Erklärung, beim ersten Start. */
@Composable
private fun EqPermissionAsk() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val has = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
    var show by remember { mutableStateOf(!has && !Store.eqAsked) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    if (!show) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { },
        title = { Text("Echter Equalizer") },
        text = {
            Text(
                "Damit sich der Equalizer im Player wirklich zur Musik bewegt, verlangt Android die Berechtigung „Audio aufnehmen“. " +
                    "Er hört aber nur auf die Musik, die diese App selbst abspielt – nicht auf das Mikrofon und nicht auf andere Apps. " +
                    "Es wird nichts aufgenommen, gespeichert oder verschickt."
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { Store.setEqAsked(ctx); show = false; launcher.launch(android.Manifest.permission.RECORD_AUDIO) }) { Text("Erlauben") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { Store.setEqAsked(ctx); show = false }) { Text("Nein, nur Animation") } }
    )
}

/**
 * Meldung (Snackbar) mit dem Finger nach links oder rechts wegwischen: sie rutscht aus dem Bild und verblasst.
 * [onRight] läuft zusätzlich beim Wischen nach rechts (z. B. „Übernehmen“).
 */
@Composable
private fun SwipeAwaySnack(onDismiss: () -> Unit, onRight: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val off = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val limit = with(androidx.compose.ui.platform.LocalDensity.current) { 80.dp.toPx() }
    var widthPx by remember { androidx.compose.runtime.mutableStateOf(1f) }
    val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val right by androidx.compose.runtime.rememberUpdatedState(onRight)
    Box(
        Modifier.fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { translationX = off.value; alpha = (1f - kotlin.math.abs(off.value) / (widthPx * 0.7f)).coerceIn(0f, 1f) }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            val v = off.value
                            if (kotlin.math.abs(v) > limit) {
                                off.animateTo(if (v > 0) widthPx else -widthPx, androidx.compose.animation.core.tween(150))
                                if (v > 0) right?.invoke()
                                dismiss()
                            } else off.animateTo(0f)
                        }
                    },
                    onDragCancel = { scope.launch { off.animateTo(0f) } },
                    onHorizontalDrag = { change, dx -> change.consume(); scope.launch { off.snapTo(off.value + dx) } }
                )
            }
    ) { content() }
}
