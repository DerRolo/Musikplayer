@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.desktop

import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.KeyboardTab
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Page { Home, Library, Playlists, Audio, New, Sync, Settings, Inbox, Import }

fun main() {
    Prefs.load()
    AppLog.start()
    // Windows fährt herunter, ohne das Fenster zu schließen: Ausgabe trotzdem ans Handy zurückgeben
    Runtime.getRuntime().addShutdownHook(Thread { try { Local.saveSession() } catch (e: Throwable) { }; try { PhoneLink.goodbye() } catch (e: Throwable) { } })
    application {
        val win = rememberWindowState(placement = WindowPlacement.Maximized, width = 1400.dp, height = 900.dp)
        // Vollbild ohne Titelleiste (F11 oder Profilmenü)
        var firstRun by remember { mutableStateOf(true) }
        LaunchedEffect(Nav.fullscreen) {
            if (firstRun) { firstRun = false; return@LaunchedEffect }   // beim Start groß (maximiert) öffnen
            win.placement = if (Nav.fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Maximized
        }
        Window(
            onCloseRequest = { PhoneLink.goodbye(); PhoneLink.engine.stop(); Pairing.close(); PcSync.stopServer(); exitApplication() },
            title = "Rolofy", state = win,
            // gleiches Symbol wie die Handy-App
            icon = androidx.compose.ui.res.painterResource("icon.png"),
            onPreviewKeyEvent = {
                if (it.type != KeyEventType.KeyDown) false
                else if (it.key == Key.F11) { Nav.fullscreen = !Nav.fullscreen; true }
                // Alt + ← / Alt + →: Verlauf zurück / vor (wie im Browser und bei Spotify)
                else if (it.isAltPressed && it.key == Key.DirectionLeft) { Nav.goBack(); true }
                else if (it.isAltPressed && it.key == Key.DirectionRight) { Nav.goForward(); true }
                else false
            }
        ) {
            val d = LocalDensity.current
            // Anzeige-Größe (Optionen › Anzeige): skaliert alles gleichmäßig
            CompositionLocalProvider(LocalDensity provides Density(d.density * Prefs.uiScale, d.fontScale)) {
                AppTheme { App() }
            }
            LaunchedEffect(Unit) { TaskbarButtons.install(window, { PhoneLink.prev() }, { PhoneLink.togglePlay() }, { PhoneLink.next() }) }
            LaunchedEffect(PhoneLink.state?.playing) { TaskbarButtons.update(PhoneLink.state?.playing == true) }
        }
    }
}

@Composable
fun App() {
    // Seite und großer Player liegen in [Nav], damit z. B. „Interpret anklicken“ von überall dorthin springen kann
    var pairOpen by remember { mutableStateOf(Prefs.phones.isEmpty()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        PhoneLink.start()
        PcSync.startServer()
        PcLibrary.start()
        if (Prefs.autoUpdate) { delay(3000); Updater.check(manual = false) }
    }
    // Meldungen nach ein paar Sekunden ausblenden
    LaunchedEffect(PhoneLink.message) { if (PhoneLink.message != null) { delay(5000); PhoneLink.message = null } }

    // Auswahl gilt nur auf der Seite, auf der sie gemacht wurde
    LaunchedEffect(Nav.page, Nav.playerOpen, Nav.artist) { Pick.clear() }
    // Zuletzt Gehörtes wieder in den Mini-Player (sobald der Musikordner eingelesen ist)
    LaunchedEffect(PcLibrary.tracks) { Local.restoreSession() }
    // erzeugte Liste (Mix) offen und woanders hin gewechselt: beim Zurückkommen wieder die Playlist-Übersicht
    LaunchedEffect(Nav.page) { if (Nav.page != Page.Playlists) Nav.gen = null }
    // Verlauf für ‹ ›: jede neue Ansicht merken (kurz abwarten, bis Seite und offene Playlist sich eingestellt haben)
    LaunchedEffect(Unit) { snapshotFlow { Nav.current() }.collectLatest { v -> delay(80); Nav.record(v) } }
    Surface(
        Modifier.fillMaxSize()
            // Maus-Seitentasten: zurück / vor
            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { ev ->
                if (ev.buttons.isBackPressed) { Nav.goBack(); ev.changes.forEach { it.consume() } }
                else if (ev.buttons.isForwardPressed) { Nav.goForward(); ev.changes.forEach { it.consume() } }
            }
            // Strg + Mausrad: Anzeige-Größe (überall, optional)
            .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { ev ->
                if (ev.keyboardModifiers.isCtrlPressed) {
                    val dy = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                    if (dy != 0f) { Prefs.uiScale = (Prefs.uiScale + if (dy < 0) 0.05f else -0.05f).coerceIn(0.8f, 2f); Prefs.save() }
                    ev.changes.forEach { it.consume() }
                }
            },
        color = MaterialTheme.colorScheme.background
    ) {
      Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(onPair = { pairOpen = true })
            ActivityStrip()
            Updater.available?.takeIf { it.number != Prefs.dismissedUpdate }?.let { rel ->
                val later = { Prefs.dismissedUpdate = rel.number; Prefs.save() }
                val loading = Updater.progress >= 0f
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { if (!loading) later() },
                    title = { Text("Update verfügbar") },
                    text = { Text(if (loading) "Wird geladen … ${(Updater.progress * 100).toInt()} %" else "Neue PC-Version ${rel.name} ist da.") },
                    confirmButton = { TextButton(onClick = { scope.launch { Updater.install(rel) } }, enabled = !loading) { Text("Installieren") } },
                    dismissButton = { TextButton(onClick = later, enabled = !loading) { Text("Später") } }
                )
            }
            Row(Modifier.weight(1f)) {
                if (!(Nav.playerOpen && Nav.playerFull)) Sidebar()
                val gate = PhoneLink.versionMismatch()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                // Versionen passen nicht: Hinweis oben, der PC spielt solange ohne Handy seine eigene Musik
                if (gate != null) VersionBanner(gate.first, gate.second)
                SyncFolderBanner()
                PickBar()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (Nav.playerOpen) BigPlayer(onClose = { Nav.playerOpen = false }) else when (Nav.page) {
                        Page.Home -> StartScreen()
                        Page.Library -> LibraryScreen()
                        Page.Playlists -> PlaylistsScreen(audio = false)
                        Page.Audio -> PlaylistsScreen(audio = true)
                        Page.Inbox -> InboxScreen()
                        Page.Import -> ImportScreen()
                        Page.New -> NewSongsScreen()
                        Page.Sync -> SyncPage()
                        Page.Settings -> SettingsPage(onPair = { pairOpen = true })
                    }
                }
                }
                // rechte Leiste: laufendes Lied und Warteschlange – nicht im großen Player
                if (!Nav.playerOpen) RightPanel()
            }

            // Bearbeiten-Dialoge (Name, Interpret, Album, Genres, Cover)
            EditDialogHost()
            // Schnell-Sync: Frage vom Handy
            FastSyncHost()
            InboxAskHost()
            // Untere Leiste nur bei zugeklapptem Player – sonst stünden Steuerung und Lautstärke doppelt da
            // Hörprobe in eigenem Player: immer sichtbar (auch bei aufgeklapptem Player), mit Stopp
            PreviewNotice()
            androidx.compose.animation.AnimatedVisibility(!Nav.playerOpen) {
                Column {
                    HorizontalDivider()
                    PlayerBar(onOpen = { Nav.playerOpen = true })
                }
            }
        }
        // Meldungen schweben über allem (verschieben nichts), knapp über der Player-Leiste – mit Knöpfen wie „Rückgängig“
        MessageToast(Modifier.align(Alignment.BottomCenter).padding(bottom = if (Nav.playerOpen) 150.dp else 104.dp))
        // längere Arbeiten (Aufräumen): großer Balken über allem, Bedienung gesperrt bis fertig und neu eingelesen
        PcBusyOverlay()
      }
    }
    if (pairOpen) PairDialog(onClose = { pairOpen = false })
}

/** Kurze Meldung als schwebende Einblendung (statt eigener Zeile); optional mit Knöpfen (z. B. „Öffnen“, „Rückgängig“). */
@Composable
private fun MessageToast(modifier: Modifier) {
    val msg = PhoneLink.message
    androidx.compose.animation.AnimatedVisibility(
        msg != null, modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
        exit = androidx.compose.animation.fadeOut()
    ) {
        val text = msg ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 8.dp,
            modifier = Modifier.widthIn(max = 640.dp)
        ) {
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text, Modifier.weight(1f, fill = false).padding(vertical = 6.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.bodyMedium)
                for ((label, act) in PhoneLink.messageActions) TextButton(onClick = { PhoneLink.message = null; act() }) { Text(label, color = ORANGE) }
            }
        }
    }
}

/** Runder Pfeil oben links: zurück bzw. vor; grau, wenn es dorthin nichts gibt. */
@Composable
private fun NavArrow(left: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Tip(if (left) "Zurück (Alt + ←)" else "Vor (Alt + →)") {
        Box(
            Modifier.padding(end = 6.dp).size(36.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 1f else 0.4f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (left) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight, if (left) "Zurück" else "Vor",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f))
        }
    }
}

@Composable
private fun TopBar(onPair: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
        // links: Handy-Status
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            // Zurück / Vor durch die zuletzt besuchten Ansichten (wie bei Spotify)
            NavArrow(true, Nav.canBack) { Nav.goBack() }
            NavArrow(false, Nav.canForward) { Nav.goForward() }
            Spacer(Modifier.width(12.dp))
            // Zwei getrennte Aussagen: Verbindung (grün = verbunden) und Synchronisation (bereit nur mit Verbindung)
            val phone = PhoneLink.phone()?.name ?: "Smartphone"
            val tip = if (PhoneLink.connected)
                "Verbunden – „$phone“ antwortet\nWiedergabe: gemeinsam steuerbar\nSynchronisation: " + (PhoneLink.syncBlock()?.let { "nicht möglich – $it" } ?: "bereit")
            else "Nicht verbunden\nSynchronisation: erst nach dem Verbinden möglich"
            Tip(tip) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (PhoneLink.connected) Color(0xFF22C55E) else Color(0xFF9CA3AF)))
                    Text("  " + (PhoneLink.phone()?.name ?: "Kein Smartphone"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        // Mitte: Suche – springt zur Bibliothek (Titel, Interpreten, Alben); in Playlists und Hörbüchern filtert sie dort
        // mit Vorschlagsliste beim Tippen (wie Spotify): Suchbegriffe und Top-Treffer – gleiche Regeln wie am Smartphone
        // Haus links neben der Suche (wie bei Spotify): zur Startseite
        val home = Nav.page == Page.Home && !Nav.playerOpen
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tip("Start") {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { if (Nav.page == Page.Home && !Nav.playerOpen) Nav.startRefresh++; Nav.page = Page.Home; Nav.playerOpen = false; Nav.artist = null; Nav.search = "" },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Home, "Start", tint = if (home) ORANGE else MaterialTheme.colorScheme.onSurface) }
        }
        SearchBox(
            Modifier.width(520.dp),
            when (Nav.page) { Page.Playlists -> "Playlists suchen"; Page.Audio -> "Hörbücher & Podcasts suchen"; Page.New -> "Neue Lieder suchen"; else -> "Alles suchen: Titel, Interpreten, Alben, Playlists, Hörbücher" }
        ) { Nav.search = it; if (it.isNotBlank()) { Nav.playerOpen = false; if (Nav.page != Page.Library && Nav.page != Page.Playlists && Nav.page != Page.Audio && Nav.page != Page.New) Nav.page = Page.Library } }
        }
        // rechts: Glocke (was läuft; Zahl = offene Entscheidungen), Sync, Profil
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tip(if (Edit.on) "Bearbeitungsmodus (aktiv)" else "Bearbeitungsmodus") {
                IconButton(onClick = {
                    Edit.set(!Edit.on)
                    PhoneLink.message = if (Edit.on) "Bearbeitungsmodus aktiviert" else "Bearbeitungsmodus deaktiviert"
                }) { Icon(Icons.Filled.Edit, "Bearbeitungsmodus", tint = if (Edit.on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Tip("Benachrichtigungen") { ActivityBell() }
            Tip("Synchronisation") { SyncTopButton() }
            Tip("Profil") { ProfileButton(onPair) }
        }
    }
}

/** Profilbild oben rechts (vom Handy übernommen); Klick öffnet das Menü. */
@Composable
private fun ProfileButton(onPair: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val pscope = rememberCoroutineScope()
    val name = PhoneLink.profileName.ifBlank { PhoneLink.phone()?.name ?: Prefs.pcName }
    val url = PhoneLink.profilePicUrl()
    Box {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(ORANGE).clickable { open = true },
            contentAlignment = Alignment.Center
        ) {
            if (url != null) WebImage(url, Modifier.fillMaxSize())
            else Text(name.take(1).uppercase(), color = Color.Black, style = MaterialTheme.typography.titleMedium)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(name, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            HorizontalDivider()
            if (Prefs.phones.size > 1) {
                for (ph in Prefs.phones) DropdownMenuItem(
                    text = { Text(ph.name) }, leadingIcon = { Icon(Icons.Filled.Smartphone, null) },
                    trailingIcon = { if (ph.id == Prefs.activePhone) Icon(Icons.Filled.Check, null, tint = ORANGE) },
                    onClick = { open = false; Prefs.activePhone = ph.id; Prefs.save(); PhoneLink.reset() }
                )
                HorizontalDivider()
            }
            DropdownMenuItem(text = { Text("Smartphone koppeln") }, leadingIcon = { Icon(Icons.Filled.QrCode, null) }, onClick = { open = false; onPair() })
            DropdownMenuItem(text = { Text("Synchronisation") }, leadingIcon = { Icon(Icons.Filled.SwapHoriz, null) }, onClick = { open = false; Nav.page = Page.Sync; Nav.playerOpen = false })
            DropdownMenuItem(text = { Text("Update") }, leadingIcon = { Icon(Icons.Filled.SystemUpdate, null) }, onClick = { open = false; pscope.launch { PhoneLink.message = "Suche Update …"; Updater.check(manual = true); val r = Updater.available; if (r != null) { PhoneLink.message = "Installiere Version ${r.name} …"; Updater.install(r) } else PhoneLink.message = Updater.status } })
            DropdownMenuItem(text = { Text("Einstellungen") }, leadingIcon = { Icon(Icons.Filled.Settings, null) }, onClick = { open = false; Nav.page = Page.Settings; Nav.playerOpen = false })
            DropdownMenuItem(
                text = { Text(if (Nav.fullscreen) "Vollbild beenden (F11)" else "Vollbild (F11)") },
                leadingIcon = { Icon(if (Nav.fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, null) },
                onClick = { open = false; Nav.fullscreen = !Nav.fullscreen }
            )
        }
    }
}

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Untere Leiste: Lied, Steuerung, Fortschritt, Ausgabe (Handy / dieser PC), Lautstärke am PC. */
@Composable
private fun PreviewNotice() {
    // Hörprobe läuft (eigener Player): immer sichtbar machen, mit Stopp – egal auf welcher Seite man ist
    val what = Previews.label ?: return
    Row(
        Modifier.fillMaxWidth().background(ORANGE.copy(alpha = 0.18f)).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RealEq(ORANGE); Spacer(Modifier.width(8.dp))
        Text("Hörprobe läuft: $what", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = { Previews.stopAll() }) { Text("Stopp", color = ORANGE) }
    }
}

@Composable
private fun PlayerBar(onOpen: () -> Unit) {
    val s = PhoneLink.state
    val t = s?.track
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(250); tick = System.currentTimeMillis() } }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val enabled = PhoneLink.ready && s?.ready == true
    var addTo by remember { mutableStateOf(false) }
    if (addTo && t != null) AddToPlaylistDialog(listOf(t)) { addTo = false }

    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).topEdge().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Lied
        // Antippen öffnet den großen Player
        Row(Modifier.width(300.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            VideoOrCover(t?.let { PhoneLink.library?.byId?.get(it.id) ?: it }, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))) { Cover(t?.id, 56) }
            Column(Modifier.padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s?.playing == true && t != null) { RealEq(ORANGE); Spacer(Modifier.width(8.dp)) }
                    Text(t?.title ?: "Nichts läuft", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(t?.artist ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s?.auto == true) Text(s?.autoFrom?.let { "✨ Ähnlich wie „$it“" } ?: "✨ Ähnliche Musik", style = MaterialTheme.typography.labelSmall, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Herz und „Zu Playlist“ direkt im Mini-Player (wie am Handy)
        if (t != null) {
            IconButton(onClick = { PhoneLink.toggleFavorite() }, enabled = enabled) {
                SwapIcon(if (s?.fav == true) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Lieblingssong", tint = if (s?.fav == true) HEART else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { addTo = true }, enabled = enabled) { Icon(Icons.Filled.PlaylistAdd, "Zu Playlist / Hörbuch") }
        }
        // Steuerung + Fortschritt
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Vorschläge laufen: wie am Handy „Gefällt mir nicht“ statt Zufall, „+ zur Playlist“ statt Wiederholen
                if (s?.auto == true) IconButton(onClick = { PhoneLink.dislike() }, enabled = enabled) {
                    Icon(Icons.Filled.Block, "Gefällt mir nicht", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                } else IconButton(onClick = { PhoneLink.shuffle() }, enabled = enabled) {
                    Icon(Icons.Filled.Shuffle, "Zufall", tint = if (s?.shuffle == true) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { PhoneLink.prev() }, enabled = enabled) { Icon(Icons.Filled.SkipPrevious, "Zurück") }
                FilledIconButton(
                    onClick = { PhoneLink.togglePlay() }, enabled = enabled,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ORANGE)
                ) { SwapIcon(if (s?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Abspielen/Pause") }
                IconButton(onClick = { PhoneLink.next() }, enabled = enabled) { Icon(Icons.Filled.SkipNext, "Weiter") }
                if (s?.auto == true) IconButton(onClick = { PhoneLink.autoAdd() }, enabled = enabled && s?.autoPl != null) {
                    Icon(if (s?.autoIn == true) Icons.Filled.PlaylistAddCheck else Icons.Filled.PlaylistAdd, s?.autoPl?.let { "Zu „$it“" } ?: "Zu Playlist", tint = if (s?.autoIn == true) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                } else IconButton(onClick = { PhoneLink.repeat() }, enabled = enabled) {
                    val r = s?.repeat ?: 0
                    // Handy: 0 aus, 1 Lied wiederholen, 2 Liste wiederholen, 3 nur dieses Lied
                    Icon(
                        when (r) { 1 -> Icons.Filled.RepeatOne; 3 -> Icons.Filled.KeyboardTab; else -> Icons.Filled.Repeat },
                        "Wiederholen", tint = if (r == 0) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE
                    )
                }
            }
            val dur = t?.durationMs?.takeIf { it > 0 } ?: 1L
            @Suppress("UNUSED_VARIABLE") val now = tick
            val pos = PhoneLink.displayPos().coerceIn(0, dur)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(0.9f)) {
                Text(fmt(dragging?.let { (it * dur).toLong() } ?: pos), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = dragging ?: (pos.toFloat() / dur), onValueChange = { dragging = it },
                    onValueChangeFinished = { dragging?.let { PhoneLink.seek((it * dur).toLong()) }; dragging = null },
                    enabled = enabled && t != null, modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(24.dp)
                )
                Text(fmt(t?.durationMs ?: 0), style = MaterialTheme.typography.labelSmall)
            }
        }
        // Ausgabe + Lautstärke
        Column(Modifier.width(260.dp), horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Songtext: großen Player öffnen und den Songtext gleich ausklappen
                TextButton(onClick = { Nav.lyricsRequest++; Nav.playerOpen = true }, enabled = t != null, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Filled.MusicNote, null, Modifier.size(16.dp), tint = ORANGE)
                    Text(" Songtext", style = MaterialTheme.typography.labelMedium, color = ORANGE)
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp), tint = ORANGE)
                }
                OutputButton(enabled)
            }
            VolumeControl(Modifier.width(170.dp))
        }
    }
}

@Composable
internal fun OutputButton(enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    val s = PhoneLink.state
    val onPc = PhoneLink.outputIsPc
    val phoneName = PhoneLink.phoneRaw?.name?.ifBlank { null } ?: PhoneLink.phone()?.name ?: "Smartphone"
    Box {
        Surface(
            shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = enabled) { open = true }
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (onPc) Icons.Filled.Computer else Icons.Filled.Smartphone, null, Modifier.size(18.dp), tint = ORANGE)
                Text(
                    "  Ausgabe: " + when {
                        s == null -> "–"
                        onPc -> "Dieser PC"
                        s.out == "phone" -> phoneName
                        else -> s.outName
                    },
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Dieser PC (${Prefs.pcName})") }, leadingIcon = { Icon(Icons.Filled.Computer, null) },
                trailingIcon = { if (onPc) Icon(Icons.Filled.Check, null, tint = ORANGE) },
                onClick = { open = false; if (!onPc) PhoneLink.outputToPc() }
            )
            DropdownMenuItem(
                text = { Text(phoneName + if (PhoneLink.connected) "" else " (nicht verbunden)") }, leadingIcon = { Icon(Icons.Filled.Smartphone, null) },
                trailingIcon = { if (Local.remote && s?.out == "phone") Icon(Icons.Filled.Check, null, tint = ORANGE) },
                enabled = PhoneLink.connected && PhoneLink.versionMismatch() == null,
                onClick = { open = false; if (!(Local.remote && s?.out == "phone")) PhoneLink.outputToPhone() }
            )
            if (s?.jam == true) Text(
                "Auf dem Smartphone läuft ein Jam – Ausgabe am PC geht dann nicht.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).width(260.dp)
            )
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(text) }
}

/** Lautstärke der aktuellen Ausgabe – am Handy die Medienlautstärke, am PC die eigene. Gleich wie die Lautstärketasten am Handy. */
@Composable
fun VolumeControl(modifier: Modifier = Modifier) {
    val v = PhoneLink.volume()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when { v <= 0.001f -> Icons.Filled.VolumeOff; v < 0.5f -> Icons.Filled.VolumeDown; else -> Icons.Filled.VolumeUp },
            "Lautstärke", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(v, { PhoneLink.setVolume(it) }, Modifier.weight(1f).height(24.dp))
    }
}

/**
 * Warnung, wenn der mit dem Smartphone geteilte Ordner fehlt (z. B. aus Versehen gelöscht oder Laufwerk nicht da).
 * Syncthing hält den Abgleich dann von selbst an (die Kennzeichnung „.stfolder“ fehlt) – auf dem Smartphone wird nichts gelöscht.
 */
@Composable
private fun SyncFolderBanner() {
    val missing by androidx.compose.runtime.produceState<String?>(null) {
        var logged = false
        while (true) {
            val p = Prefs.syncthingDir
            value = if (Prefs.syncMode == 1 && p.isNotBlank() && !java.io.File(p).isDirectory) p else null
            if (value != null && !logged) { AppLog.w("Sync", "Geteilter Ordner fehlt: $p"); logged = true }
            if (value == null) logged = false
            kotlinx.coroutines.delay(10_000)
        }
    }
    val p = missing ?: return
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Warning, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        Text(
            "  Der geteilte Ordner fehlt: $p – der Abgleich ist angehalten, auf dem Smartphone wird nichts gelöscht. " +
                "Aus dem Papierkorb wiederherstellen oder unter Optionen › Sync neu einrichten.",
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall
        )
    }
}

/**
 * Handy und PC haben unterschiedliche Versionen: Sperre mit „aktualisieren“ (wer älter ist) und „Trotzdem nutzen“
 * (mit Warnung, gilt nur für genau dieses Versionspaar – hier oder am Handy gewählt).
 */
@Composable
private fun VersionBanner(phone: String, pc: String) {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    val pcOlder = PhoneLink.older(pc, phone)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.SystemUpdate, null, Modifier.size(20.dp), tint = ORANGE)
        Text(
            "  Smartphone ${phone.ifEmpty { "älter" }} · PC $pc passen nicht zusammen – der PC spielt solange seine eigene Musik. " +
                if (pcOlder) "" else "Smartphone aktualisieren: Optionen › Update.",
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodySmall
        )
        if (pcOlder) {
            if (Updater.progress >= 0f) Text("${(Updater.progress * 100).toInt()} %  ")
            TextButton(onClick = { scope.launch { Updater.check(manual = true); Updater.available?.let { Updater.install(it) } } }, enabled = Updater.progress < 0f) { Text("PC aktualisieren", color = ORANGE) }
        }
        TextButton(onClick = { ask = true }) { Text("Trotzdem verbinden …") }
    }
    if (ask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Trotzdem mit dem Smartphone verbinden?") },
        text = { Text("Mit unterschiedlichen Versionen kann Komisches passieren: falsche Anzeige, der Abgleich findet Lieder nicht, die Wiedergabe hakt. Besser beide auf dieselbe Version bringen.") },
        confirmButton = { TextButton(onClick = { Prefs.versionOverride = "$phone|$pc"; Prefs.save(); ask = false }) { Text("Trotzdem nutzen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Abbrechen") } }
    )
}

/** Kurzer Hinweis beim Darüberfahren (nach kurzer Pause, klappt leicht aus). */
@Composable
fun Tip(text: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 4.dp) {
                Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
            }
        },
        delayMillis = 500,
        tooltipPlacement = androidx.compose.foundation.TooltipPlacement.CursorPoint(offset = androidx.compose.ui.unit.DpOffset(0.dp, 18.dp)),
        content = content
    )
}
