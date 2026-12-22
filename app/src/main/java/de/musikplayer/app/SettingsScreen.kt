@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.app

import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Album
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class Page { Menu, CleanupHub, Combos, New, Folders, Sort, Names, Dupes, Cleanup, Silence, Strip, Albums, Blocked, Developer, DeveloperPreview, Genres, Playback, Trash, Profile, Update, Backup, Theme, Download, Devices, Sync, Analysis }
private val HUB_CHILDREN: Set<Page> = setOf(Page.Folders, Page.Sort, Page.Names, Page.Dupes, Page.Albums, Page.Cleanup)

@Composable
fun SettingsTab(vm: MusicViewModel, actions: TrackActions, sel: Selection, reset: Int) {
    var page by rememberSaveable { mutableStateOf(Page.Menu) }
    val menuScroll = androidx.compose.foundation.rememberScrollState()
    // In den Optionen bremst Bedienen die Hintergrund-Analyse nicht (nur Bibliothek, Player, Playlists)
    androidx.compose.runtime.DisposableEffect(Unit) { Analysis.inOptions = true; onDispose { Analysis.inOptions = false } }
    // Zeichen am Reiter „Optionen“ angetippt: gleich zu „Abgleich & Sync“
    androidx.compose.runtime.LaunchedEffect(SyncActivity.openSync) { if (SyncActivity.openSync) { page = Page.Sync; SyncActivity.openSync = false } }
    OnReset(reset) { page = Page.Menu }
    LaunchedEffect(vm.settingsPageRequest) {
        if (vm.settingsPageRequest == "blocked") { page = Page.Blocked; vm.settingsPageRequest = null }
        if (vm.settingsPageRequest == "trash") { page = Page.Trash; vm.settingsPageRequest = null }
        if (vm.settingsPageRequest == "devices") { page = Page.Devices; vm.settingsPageRequest = null }
        if (vm.settingsPageRequest == "new") { page = Page.New; vm.settingsPageRequest = null }
        if (vm.settingsPageRequest == "profile") { page = Page.Profile; vm.settingsPageRequest = null }
        if (vm.settingsPageRequest == "dupes") { page = Page.Dupes; vm.settingsPageRequest = null }
    }
    val leaveNew = { if (vm.newFromLibrary) { vm.newFromLibrary = false; vm.wantTab = 0 }; page = Page.Menu }
    BackHandler(enabled = page != Page.Menu) { if (page == Page.New) leaveNew() else page = if (page == Page.DeveloperPreview) Page.Theme else if (page in HUB_CHILDREN) Page.CleanupHub else Page.Menu }
    when (page) {
        Page.Menu -> ScrollPage(Modifier.fillMaxSize(), state = menuScroll) {
            val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
            MenuEntry(Icons.Filled.AccountCircle, "Profil", "Name und Bild", iconContent = { ProfileIcon(28.dp) }) { page = Page.Profile }
            MenuEntry(Icons.Filled.Groups, "Jam", if (Jam.active) "Läuft gerade – öffnen" else "Zusammen hören mit anderen Geräten") { vm.jamRequest = true }
            // Einmal tippen: gleich nach Updates suchen und fragen; zweimal tippen: ausführliche Update-Seite
            var updDialog by remember { mutableStateOf(false) }
            val updScope = androidx.compose.runtime.rememberCoroutineScope()
            val updCtx = LocalContext.current
            MenuEntry(Icons.Filled.SystemUpdate, "Update", "Version ${Updater.installedName(updCtx)}" + if (Updater.available != null) " · neu verfügbar" else "",
                onDoubleClick = { page = Page.Update }) {
                updScope.launch { Updater.check(updCtx.applicationContext, manual = true); updDialog = true }
            }
            if (updDialog) {
                val rel = Updater.available
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { updDialog = false },
                    title = { Text(if (rel != null) "Version ${rel.label(Updater.installedName(updCtx))} ist da" else "Auf dem neuesten Stand") },
                    text = { if (rel == null) Text(Updater.status ?: "Keine neue Version gefunden.") },
                    confirmButton = {
                        if (rel != null) TextButton(onClick = { updDialog = false; Updater.ask(rel) }) { Text("Installieren") }
                        else TextButton(onClick = { updDialog = false }) { Text("OK") }
                    },
                    dismissButton = { if (rel != null) TextButton(onClick = { updDialog = false }) { Text("Nicht installieren") } }
                )
            }
            MenuEntry(Icons.Filled.Computer, "Meine Geräte", if (Store.pairedDevices.isEmpty()) "PC koppeln" else "${Store.pairedDevices.size} gekoppelt") { page = Page.Devices }
            MenuEntry(Icons.Filled.Palette, "Design", "Hell, dunkel, Farben, Anzeige, Songtext") { page = Page.Theme }
            MenuEntry(Icons.Filled.AllInclusive, "Wiedergabe", "Danach ähnliche Musik") { page = Page.Playback }
            // Im Jam sind die Bearbeiten-Werkzeuge gesperrt (außer alle erlauben es in den Developer Options)
            val locked = Jam.editLocked
            if (locked) Text(
                "Bearbeiten ist im Jam gesperrt",
                style = MaterialTheme.typography.bodySmall, color = ORANGE, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            MenuEntry(Icons.Filled.Download, "Musik herunterladen", "Legale Seiten, Torrent") { page = Page.Download }
            MenuSection("Musik ordnen")
            val newCount = remember(vm.tracks, vm.seenTick) { vm.newTracks().size }
            MenuEntry(Icons.Filled.FiberNew, "Neue Lieder", "Zuordnen und einsortieren", badge = newCount) { page = Page.New }
            val editCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
            var editOn by remember { mutableStateOf(Store.editMode) }
            var editOffAsk by remember { mutableStateOf(false) }
            SettingRow(
                Icons.Filled.Edit, "Bearbeiten",
                info = "An: Dateinamen, Interpret, Album, Genres und Cover lassen sich ändern, die App macht Namensvorschläge und Aufräumen ist verfügbar.\n\n" +
                    "Aus: Keine Vorschläge und keine Bearbeiten-Einträge, Aufräumen ist ausgeblendet. Sperren bleibt jederzeit möglich.",
                onClick = { if (editOn) editOffAsk = true else { editOn = true; Store.setEditMode(editCtx, true) } }
            ) {
                androidx.compose.material3.Switch(checked = editOn, onCheckedChange = { if (editOn) editOffAsk = true else { editOn = true; Store.setEditMode(editCtx, true) } })
            }
            if (editOffAsk) AlertDialog(
                onDismissRequest = { editOffAsk = false },
                title = { Text("Bearbeiten ausschalten?") },
                text = { Text("Danach gibt es keine Namensvorschläge mehr, die Bearbeiten-Einträge in den Menüs und Aufräumen sind ausgeblendet. Sperren bleibt verfügbar. Du kannst Bearbeiten jederzeit wieder einschalten.") },
                confirmButton = { Button(onClick = { editOffAsk = false; editOn = false; Store.setEditMode(editCtx, false) }) { Text("Ausschalten") } },
                dismissButton = { TextButton(onClick = { editOffAsk = false }) { Text("Abbrechen") } }
            )
            MenuEntry(Icons.Filled.Build, "Aufräumen", if (Store.editMode) "Interpreten, Einsortieren, Namen, Alben, Duplikate" else "Bearbeiten ist aus", enabled = !locked && Store.editMode) { page = Page.CleanupHub }
            MenuEntry(Icons.Filled.ContentCut, "Stille & Lautstärke", "Lückenlos abspielen, Lautstärke angleichen, Feinschnitt, Hörprobe", enabled = !locked) { page = Page.Silence }
            MenuEntry(Icons.Filled.Category, "Genres", Genres.info ?: if (Store.autoGenres) "Automatisch erkennen: an" else "Automatisch erkennen: aus") { page = Page.Genres }
            MenuEntry(Icons.Filled.Insights, "Hintergrund-Analyse", analysisSubtitle()) { page = Page.Analysis }
            MenuEntry(Icons.Filled.FilterAlt, "Namen-Filter", "z. B. „Official Video“ entfernen", enabled = !locked) { page = Page.Strip }
            MenuSection("Verwalten")
            MenuEntry(Icons.Filled.DeleteOutline, "Papierkorb", "${Trash.DAYS} Tage wiederherstellbar") { page = Page.Trash }
            MenuEntry(Icons.Filled.Lock, "Gesperrt", "Ansehen und entsperren") { page = Page.Blocked }
            MenuEntry(Icons.Filled.Tune, "Entwickleroptionen", "Bearbeiten im Jam") { page = Page.Developer }
            // Ganz unten: Sicherung für eine Neuinstallation
            val lastBackup = remember(Backup.tick) { Backup.list().firstOrNull()?.let { Backup.label(it) } }
            MenuEntry(
                Icons.Filled.SettingsBackupRestore, "Sicherung",
                lastBackup?.let { "Zuletzt $it" } ?: "Noch keine Sicherung"
            ) { page = Page.Backup }
        }
        Page.Folders -> FoldersPage(vm, actions) { page = Page.CleanupHub }
        Page.Sort -> SortPage(vm) { page = Page.CleanupHub }
        Page.New -> NewSongsPage(vm, actions, onDownload = { page = Page.Download }) { leaveNew() }
        Page.Names -> NamesPage(vm, onEdit = { t -> vm.editWithProposal = true; actions.onRename(t) }) { page = Page.CleanupHub }
        Page.Dupes -> DupesPage(vm) { page = Page.CleanupHub }
        Page.Albums -> AlbumCheckPage(vm) { page = Page.CleanupHub }
        Page.Combos -> ComboFoldersPage(vm) { page = Page.CleanupHub }
        Page.CleanupHub -> CleanupHubPage(vm, locked = Jam.editLocked || !Store.editMode, onOpen = { page = it }, onBack = { page = Page.Menu })
        Page.Cleanup -> CleanupPage(vm) { page = Page.CleanupHub }
        Page.Silence -> AdjustPage(vm) { page = Page.Menu }
        Page.Strip -> StripPage(vm) { page = Page.Menu }
        Page.Blocked -> BlockedPage(vm) { page = Page.Menu }
        Page.Developer -> DeveloperOptionsPage(vm) { page = Page.Menu }
        Page.DeveloperPreview -> DeveloperPreviewPage(vm) { page = Page.Theme }
        Page.Trash -> TrashPage(vm) { page = Page.Menu }
        Page.Profile -> ProfilePage { page = Page.Menu }
        Page.Devices -> DevicesPage { page = Page.Menu }
        Page.Sync -> SyncSettingsPage(vm) { page = Page.Menu }
        Page.Update -> UpdatePage { page = Page.Menu }
        Page.Backup -> BackupPage { page = Page.Menu }
        Page.Theme -> ThemePage(onBack = { page = Page.Menu }) { DesignExtras(vm, onOpenPreview = { page = Page.DeveloperPreview }) }
        Page.Genres -> GenresPage { page = Page.Menu }
        Page.Analysis -> AnalysisPage { page = Page.Menu }
        Page.Playback -> PlaybackPage { page = Page.Menu }
        Page.Download -> DownloadPage(onBack = { page = Page.Menu }, onOpenNew = { page = Page.New })
    }
}

/** Kopfzeile eines Liedes in den Aufräum-Listen: Cover, Titel, Interpret · Album, Playlists und Hörprobe (Start/Stopp). */
@Composable
fun CleanupTrackHead(vm: MusicViewModel, t: Track, modifier: Modifier = Modifier) {
    val lists = remember(vm.playlists, t.path) { vm.playlists.filter { t.path in it.trackPaths }.map { it.name } }
    val playing = vm.isPlaying && vm.playingTrackId == t.id
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Cover(listOf(t), t.title, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(t.artist, t.albumName).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (lists.isNotEmpty()) Text("In: " + lists.take(2).joinToString(", ") + if (lists.size > 2) " +${lists.size - 2}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { vm.previewToggle(t) }) {
            SwapIcon(if (playing) androidx.compose.material.icons.Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Stopp" else "Hörprobe", tint = ORANGE, modifier = Modifier.size(32.dp))
        }
    }
}

/** Sammelmenü „Aufräumen“: alle Ordnungs-Werkzeuge an einer Stelle, mit Einschätzung, wie viel jeweils zu tun ist. */
@Composable
private fun CleanupHubPage(vm: MusicViewModel, locked: Boolean, onOpen: (Page) -> Unit, onBack: () -> Unit) {
    LaunchedEffect(Unit) { if (vm.dupes == null) vm.scanDupes() }
    val noArtist = remember(vm.tracks) { vm.tracks.count { it.artist == UNKNOWN_ARTIST } }
    // Die Prüfungen laufen im Hintergrund und erscheinen einzeln, sobald sie fertig sind (kein Einfrieren der Seite)
    // Zwischengespeichert je Stand der Bibliothek: beim Zurückgehen sofort da, neu gerechnet nur nach Änderungen
    val sortV by androidx.compose.runtime.produceState(vm.cachedNow<List<Track>>("sort")?.size, vm.tracks) { value = vm.cachedCalc("sort") { vm.sortCandidates() }.size }
    val namesV by androidx.compose.runtime.produceState(vm.cachedNow<List<Track>>("names")?.size, vm.tracks) { value = vm.cachedCalc("names") { vm.renameCandidates() }.size }
    val combosV by androidx.compose.runtime.produceState(vm.comboCount(), vm.tracks) { value = vm.combosCached().size }
    val albumsV by androidx.compose.runtime.produceState<Int?>(vm.albumCheckCached()?.second?.count { g -> !AlbumOk.isOk(AlbumOk.group(g.map { it.artist to it.name })) }, vm.tracks, AlbumOk.tick) {
        value = vm.albumCheckData().second.count { g -> !AlbumOk.isOk(AlbumOk.group(g.map { it.artist to it.name })) } }
    val sortN = sortV ?: 0; val namesN = namesV ?: 0; val albumsN = albumsV ?: 0
    val loading = sortV == null || namesV == null || albumsV == null || vm.dupes == null
    val dupes = vm.visibleDupes()
    val sure = dupes?.count { it.level == 2 } ?: 0
    val maybe = dupes?.count { it.level < 2 } ?: 0
    val total = noArtist.coerceAtMost(1) + sortN.coerceAtMost(1) + namesN.coerceAtMost(1) + albumsN.coerceAtMost(1) + (if (sure + maybe > 0) 1 else 0)
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader("Aufräumen", onBack, info = "Alle Werkzeuge zum Ordnen deiner Musik an einer Stelle. Die Zahl zeigt, wie viel dort zu prüfen ist. Die Prüfung läuft nur, solange diese Seite offen ist, und ändert nichts. Es wird nichts ohne deine Bestätigung geändert; Gelöschtes landet im Papierkorb.\n\n↻ Neu prüfen: holt die gemeinsamen Daten (z. B. neue Wörter im Namen-Filter vom PC), liest die Bibliothek neu ein und rechnet alles neu.") {
            IconButton(onClick = { vm.refreshCleanup() }) { Icon(Icons.Filled.Refresh, "Neu prüfen", tint = ORANGE) }
        }
        Text(
            if (loading) "Bibliothek wird geprüft – Ergebnisse erscheinen nach und nach …" else if (total == 0) "Alles aufgeräumt – nichts zu tun." else "Einschätzung: In $total Bereichen gibt es etwas zu prüfen.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = if (total == 0 && dupes != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = ORANGE)
        MenuEntry(Icons.Filled.Build, "Gesamtpaket", "Duplikate und Dateinamen in einem Durchgang", enabled = !locked, badge = (dupes?.size ?: 0) + namesN) { onOpen(Page.Cleanup) }
        MenuEntry(Icons.Filled.Person, "Interpreten & Ordner", if (noArtist == 0) "Alle Lieder haben einen Interpreten" else "$noArtist Lieder ohne Interpret – Ordner prüfen", enabled = !locked, badge = noArtist) { onOpen(Page.Folders) }
        MenuEntry(Icons.Filled.DriveFileMove, "Nach Interpret einsortieren", if (sortV == null) "Wird berechnet …" else if (sortN == 0) "Nichts einzusortieren" else "$sortN Lieder in Musik/<Interpret> verschieben", enabled = !locked, badge = sortN) { onOpen(Page.Sort) }
        MenuEntry(Icons.Filled.Edit, "Namen & Interpreten übernehmen", if (namesV == null) "Wird berechnet …" else if (namesN == 0) "Alle Namen passen" else "$namesN Lieder – mit Sicherheit in %", enabled = !locked, badge = namesN) { onOpen(Page.Names) }
        MenuEntry(Icons.Filled.FolderCopy, "Kombi-Ordner aufräumen", when (combosV) { null -> "Wird berechnet …"; 0 -> "Keine Ordner wie „A; B“"; else -> "$combosV Ordner mit mehreren Interpreten" },
            enabled = !locked, badge = combosV ?: 0) { onOpen(Page.Combos) }
        MenuEntry(Icons.Filled.Album, "Alben prüfen", if (albumsV == null) "Wird berechnet …" else if (albumsN == 0) "Keine auffälligen Alben" else "$albumsN ähnliche Alben zum Vergleichen", enabled = !locked, badge = albumsN) { onOpen(Page.Albums) }
        MenuEntry(
            Icons.Filled.ContentCopy, "Duplikate",
            if (dupes == null) "Wird gesucht …" else if (dupes.isEmpty()) "Keine Duplikate" else "$sure eindeutig gleich · $maybe ähnlich (nach Klang-ID und Daten)",
            enabled = !locked, badge = dupes?.size ?: 0
        ) { onOpen(Page.Dupes) }
        val hubCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
        var quickMove by remember { mutableStateOf(Store.quickMove) }
        SettingRow(
            Icons.Filled.FolderOpen, "Schnell-Speichern verschiebt",
            info = "Der orange Speichern-Knopf im Player (Dateinamen übernehmen) schiebt das Lied zusätzlich in den Interpreten-Ordner. " +
                "Lieder, die schon im Interpreten-Ordner oder einem Unterordner (Album) liegen, bleiben, wo sie sind.",
            onClick = { quickMove = !quickMove; Store.setQuickMove(hubCtx, quickMove) }
        ) {
            androidx.compose.material3.Switch(checked = quickMove, onCheckedChange = { quickMove = it; Store.setQuickMove(hubCtx, it) })
        }
        SettingRow(
            Icons.Filled.Download, "Prüfdaten exportieren",
            sub = "Alles aus dem Aufräumen als eine Datei in „Downloads“",
            info = "Legt eine Datei (JSON) in „Downloads“ ab mit allem, was die App beim Aufräumen und Erkennen herausfindet: Namensvorschläge und erkannte " +
                "Interpreten mit Sicherheit und Grund, Interpret prüfen (MusicBrainz), Ordner ohne Interpret, Einsortieren, Kombi-Ordner, ähnliche Alben, " +
                "Duplikate, Namen-Filter, Genres und die Wörter der erweiterten Textsuche – je Lied mit den Original-Angaben.\n\n" +
                "Gedacht zum Weitergeben (z. B. an Claude), um zu prüfen, wie genau die Erkennung ist, und sie zu verbessern. " +
                "Enthält Pfade und Namen deiner Musik, keine Audiodaten. Am PC gibt es dasselbe (Optionen › Aufräumen bzw. Optionen › Update).\n\n" +
                "Duplikate kommen nur mit, wenn sie schon gesucht sind (die Suche ist am Smartphone aufwendig) – sonst steht in der Datei „nicht berechnet“.",
            onClick = { vm.exportAnalysis() }
        ) { }
    }
}

@Composable
private fun DeveloperOptionsPage(vm: MusicViewModel, onBack: () -> Unit) {
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader("Entwickleroptionen", onBack)
        var jamEdit by remember { mutableStateOf(Store.devJamEdit) }
        SettingRow(
            Icons.Filled.Groups, "Bearbeiten im Jam erlauben",
            info = "Dateien, Angaben, Cover, Sperren und Löschen auch während eines Jams. Wirkt nur, wenn alle im Jam das eingeschaltet haben. Standard: aus.",
            onClick = { jamEdit = !jamEdit; Store.setDevJamEdit(appContext, jamEdit) }
        ) { androidx.compose.material3.Switch(checked = jamEdit, onCheckedChange = { jamEdit = it; Store.setDevJamEdit(appContext, it) }) }
        SettingRow(
            Icons.Filled.Tune, "Volle Last (Analyse ohne Bremse)",
            info = "Klang-IDs und Klangprofile rechnen ohne Pausen, auch bei geschlossener App und ohne Laden – gut für die Nacht am Ladekabel. " +
                "Gilt nur, bis die App ganz beendet wird. Musik abspielen geht weiter; solange du die App bedienst, pausiert die Analyse wie sonst. " +
                "Aus (Standard): absichtlich gedrosselt, jeder Schritt wird von einer gleich langen Pause gefolgt – dauert länger, schont Akku und Wärme.",
            onClick = { Analysis.fullLoad = !Analysis.fullLoad; Analysis.kick(appContext) }
        ) { androidx.compose.material3.Switch(checked = Analysis.fullLoad, onCheckedChange = { Analysis.fullLoad = it; Analysis.kick(appContext) }) }
    }
}

/** Unten auf der Design-Seite: Anzeige (Größe, Album, Vorschau) und Songtext im Player. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DesignExtras(vm: MusicViewModel, onOpenPreview: () -> Unit) {
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    MenuSection("Anzeige")
    Column(Modifier.padding(16.dp)) {
        Text("Größe der Liederliste", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Klein" to 0.85f, "Mittel" to 1.0f, "Groß" to 1.25f).forEach { (label, value) ->
                LetterChip(label, kotlin.math.abs(vm.rowScale - value) < 0.05f, true) { vm.changeRowScale(value) }
            }
        }
    }
    var showAlbum by remember { mutableStateOf(Store.showAlbum) }
    SettingRow(
        Icons.Filled.Album, "Album anzeigen", info = "Den Albumnamen in den Liederlisten zeigen.",
        onClick = { showAlbum = !showAlbum; Store.setShowAlbum(appCtx, showAlbum) }
    ) { androidx.compose.material3.Switch(checked = showAlbum, onCheckedChange = { showAlbum = it; Store.setShowAlbum(appCtx, it) }) }
    SettingRow(Icons.Filled.Tune, "Vorschau der Liederzeile", info = "Zeigt die echte Liederzeile mit Schnellaktionen in allen drei Größen.", onClick = onOpenPreview)
    MenuSection("Player")
    var lyrMode by remember { mutableStateOf(Store.lyricsMode) }
    var lyrPick by remember { mutableStateOf(false) }
    SettingRow(
        Icons.Filled.MusicNote, "Songtext im Player", sub = LYRICS_MODES[lyrMode],
        info = "Songtext zum Mitlesen: Die gesungene Zeile leuchtet orange, Antippen einer Zeile springt dorthin.\n\n" +
            "Woher: eine .lrc-Datei neben dem Lied (gleicher Name), der Songtext in der Datei (MP3) oder online von LRCLIB " +
            "(frei; dabei werden Interpret, Titel und Länge dorthin geschickt). Gefundenes wird gespeichert. " +
            "Gibt es keine Zeiten, wird der Text ohne Karaoke-Hervorhebung gezeigt.\n\n" +
            "Cover antippen: Der Text erscheint an Stelle des Covers. Karte: Im großen Player nach unten scrollen, ⤢ öffnet den ganzen Text.",
        onClick = { lyrPick = true }
    )
    if (lyrPick) AlertDialog(
        onDismissRequest = { lyrPick = false },
        title = { Text("Songtext im Player") },
        text = {
            ScrollPage {
                LYRICS_MODES.indices.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { m ->
                            Column(
                                Modifier.clip(RoundedCornerShape(16.dp))
                                    .border(if (m == lyrMode) 2.dp else 0.dp, if (m == lyrMode) ORANGE else Color.Transparent, RoundedCornerShape(16.dp))
                                    .clickable { lyrMode = m; Store.setLyricsMode(appCtx, m); lyrPick = false }.padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                LyricsModePreview(m)
                                Text(LYRICS_MODES[m], style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                                    color = if (m == lyrMode) ORANGE else MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(120.dp).padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { lyrPick = false }) { Text("Schließen") } }
    )
}

@Composable
private fun PlaybackPage(onBack: () -> Unit) {
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader("Wiedergabe", onBack)
        var autoP by remember { mutableStateOf(Store.autoplay) }
        SettingRow(
            Icons.Filled.AllInclusive, "Danach ähnliche Musik",
            info = "Ist eine Playlist, ein Album oder deine Auswahl zu Ende, geht es mit passenden Liedern aus deiner Bibliothek weiter – " +
                "ausgesucht nach Genre, Interpret, Favoriten und wie oft du sie hörst. In der Warteschlange tragen sie ein ✦. " +
                "Nicht bei „Wiederholen“, „Nur dieses Lied“ und im Jam.",
            onClick = { autoP = !autoP; Store.setAutoplay(appCtx, autoP) }
        ) { androidx.compose.material3.Switch(checked = autoP, onCheckedChange = { autoP = it; Store.setAutoplay(appCtx, it) }) }
        var carOn by remember { mutableStateOf(CarStart.enabled(appCtx)) }
        fun setCar(on: Boolean) { carOn = on; CarStart.set(appCtx, on) }
        val askBt = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { ok -> setCar(ok) }
        fun toggleCar(on: Boolean) {
            if (on && !CarStart.allowed(appCtx)) askBt.launch(android.Manifest.permission.BLUETOOTH_CONNECT) else setCar(on)
        }
        SettingRow(
            Icons.Filled.DirectionsCar, "Im Auto automatisch abspielen",
            info = "Verbindet sich das Smartphone mit Android Auto, startet die Wiedergabe beim letzten Lied – auch wenn die App zu ist. " +
                "Dafür muss das Auto auch per Bluetooth verbunden sein.",
            onClick = { toggleCar(!carOn) }
        ) { androidx.compose.material3.Switch(checked = carOn, onCheckedChange = { toggleCar(it) }) }
        CarStart.last(appCtx)?.let {
            Text("Letzter Versuch: $it", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "„Lückenlos abspielen“ und „Lautstärke angleichen“ stehen unter Stille & Lautstärke.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GenresPage(onBack: () -> Unit) {
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader("Genres", onBack)
        var autoG by remember { mutableStateOf(Store.autoGenres) }
        fun setAutoG(on: Boolean) { autoG = on; Store.setAutoGenres(appCtx, on); if (on) Genres.detect(appCtx) else Genres.stop(); Genres.changed() }
        SettingRow(
            Icons.Filled.Category, "Genres automatisch erkennen", sub = Genres.info,
            info = "Liest das Genre aus den Dateien und holt dazu pro Lied weitere Genres aus MusicBrainz (online, von Hörern vergeben) – " +
                "so bekommt ein Lied auch „Rock, Folk, Pop“ statt nur eines (höchstens 3). Das läuft langsam im Hintergrund " +
                "(1 Lied pro Sekunde, so verlangt es MusicBrainz). Findet sich gar nichts, gilt das Genre des Interpreten (iTunes). " +
                "Automatische Genres sind vorläufig – erkennbar am ✦. Ändern kannst du es jederzeit im Menü eines Liedes, Albums oder Interpreten " +
                "(Bearbeiten › Genres) oder für mehrere Lieder in der Auswahl. Deine Wahl wird nie überschrieben.",
            onClick = { setAutoG(!autoG) }
        ) { androidx.compose.material3.Switch(checked = autoG, onCheckedChange = { setAutoG(it) }) }
        if (autoG) SettingRow(
            Icons.Filled.Refresh, "Genres neu suchen", sub = Genres.info ?: Genres.result,
            info = "Holt die Online-Genres (MusicBrainz, iTunes) für alle Lieder neu. Genres aus den Dateien bleiben und werden ergänzt, " +
                "selbst gesetzte bleiben unverändert. Das laufende Lied kommt immer zuerst dran.",
            onClick = { Genres.searchAgain(appCtx) }
        ) { if (Genres.running) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        if (autoG && Genres.running && Genres.total > 0) androidx.compose.material3.LinearProgressIndicator(
            progress = { Genres.done.toFloat() / Genres.total }, color = ORANGE,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        )
        TagsSection()
    }
}

@Composable
private fun DeveloperPreviewPage(vm: MusicViewModel, onBack: () -> Unit) {
    val sample = remember {
        Track(-999L, "/preview/sample.mp3", "A Very Long Song Title for UI Preview", "Sample Artist", "Sample Artist", "Sample Album", 0L, 272000L, 0L, 0L, albumName = "Sample Album")
    }
    val inert = remember {
        TrackActions(
            onPlayNext = {}, onAddToQueue = {}, onAddToPlaylist = {}, onAssignArtist = {}, onDelete = {},
            onAddManyToPlaylist = {}, onDeleteMany = {}, onToggleFavorite = {}, isFavorite = { false }, onBlock = {}
        )
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Vorschau der Liederzeile", onBack, info = "Die echte Liederzeile in allen Größen. Gleiche Darstellung wie in den Listen; die Aktionen tun nichts.")
        listOf("Klein" to 0.85f, "Mittel" to 1.0f, "Groß" to 1.25f).forEach { (label, v) ->
            Text(label + if (kotlin.math.abs(vm.rowScale - v) < 0.05f) " (aktuell)" else "", style = MaterialTheme.typography.labelMedium, color = ORANGE, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            androidx.compose.runtime.CompositionLocalProvider(LocalRowScale provides v) {
                TrackRow(sample, inert, compact = false, swipe = false, onClick = {})
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/** Überschrift über einer Gruppe von Einträgen im Optionen-Menü. */
@Composable
private fun MenuSection(title: String) {
    Text(title, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = ORANGE)
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun MenuEntry(icon: ImageVector, title: String, sub: String, enabled: Boolean = true, badge: Int = 0, onDoubleClick: (() -> Unit)? = null, iconContent: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    // Ausgegraut, wenn gerade nicht verfügbar (z. B. Bearbeiten im Jam); Zahl = noch zu erledigen
    Row(Modifier.fillMaxWidth().combinedClickable(enabled = enabled, onClick = onClick, onDoubleClick = onDoubleClick).padding(16.dp).then(if (enabled) Modifier else Modifier.alpha(0.4f)), verticalAlignment = Alignment.CenterVertically) {
        if (iconContent != null) Box(Modifier.padding(end = 16.dp)) { iconContent() } else Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (badge > 0) CountBadge(badge)
    }
}

/** Kleine rote Zahl: so viele Dinge warten noch auf dich. */
@Composable
internal fun CountBadge(n: Int, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color(0xFFE53935)).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(if (n > 999) "999+" else "$n", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
internal fun PageHeader(title: String, onBack: () -> Unit, info: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("‹ Zurück") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Erklärung der Seite hinter ⓘ statt als Text auf der Seite
        if (info != null) InfoButton(title, info)
        trailing()
    }
}

// ---------- Einsortieren ----------

@Composable
private fun SortPage(vm: MusicViewModel, onBack: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    // zwischengespeichert (wurde bisher bei jedem Neuzeichnen neu gerechnet)
    val cands = androidx.compose.runtime.produceState(vm.cachedNow<List<Track>>("sort") ?: emptyList(), vm.tracks) { value = vm.cachedCalc("sort") { vm.sortCandidates() } }.value
    Column(Modifier.fillMaxSize()) {
        PageHeader("Nach Interpret einsortieren", onBack, info = "Verschiebt Lieder mit zugeordnetem Interpret nach „<Speicher>/Music/<Interpret>“. " + 
                "Liegt ein Lied auf der SD-Karte, bleibt es auf der SD-Karte. Playlists bleiben erhalten.")
        if (vm.loading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Button(onClick = { confirm = true }, enabled = cands.isNotEmpty(), modifier = Modifier.padding(16.dp)) {
                Text(if (cands.isEmpty()) "Nichts einzusortieren" else "${cands.size} Lieder einsortieren")
            }
        }
        ScrollColumn(Modifier.fillMaxSize()) {
            items(cands, key = { it.path }) { t ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(t.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("→ ${t.artist}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = "Dateien verschieben?",
            text = "${cands.size} Dateien werden in Interpretenordner verschoben.",
            confirmText = "Verschieben",
            onDismiss = { confirm = false },
            onConfirm = { confirm = false; vm.sortIntoFolders(cands) }
        )
    }
}

// ---------- Duplikate ----------

@Composable
private fun DupesPage(vm: MusicViewModel, onBack: () -> Unit) {
    val marked: SnapshotStateList<String> = remember { mutableStateListOf() }
    var showDelete by remember { mutableStateOf(false) }
    var renameConfirm by remember { mutableStateOf<List<Pair<Track, String>>?>(null) }
    var lvl by remember { mutableStateOf(-1) }   // -1 alle, 2 eindeutig, 0 ähnlich (inkl. wahrscheinlich)
    // aus der Glocke geöffnet: gleich nur die eindeutig gleichen
    LaunchedEffect(vm.dupLevelRequest) { vm.dupLevelRequest?.let { lvl = it; vm.dupLevelRequest = null } }
    val groups = vm.visibleDupes()?.filter { lvl == -1 || (lvl == 2 && it.level == 2) || (lvl == 0 && it.level < 2) }
    val byPath = vm.tracks.associateBy { it.path }
    val toDelete = marked.mapNotNull { byPath[it] }
    // Vorarbeit fürs Anhören: Lautheit der Lieder in den Gruppen messen, damit alle Fassungen gleich laut verglichen werden
    LaunchedEffect(vm.dupes) { vm.visibleDupes()?.let { gs -> vm.prepareCompare(gs.flatMap { it.tracks }) } }

    Column(Modifier.fillMaxSize()) {
        PageHeader("Duplikate", onBack, info = "Erkennt gleiche Lieder an der Klang-ID (gleicher Ton, egal wie die Datei heißt oder welches Format sie hat) und an Name, Größe, Länge und Titel. " +
                "Stufen: „Eindeutig gleich“ (sicher), „Sehr wahrscheinlich“ und „Ähnlich“ (bitte prüfen). Sortiert nach Sicherheit. " +
                "Das erste Lied jeder Gruppe wird zum Behalten empfohlen (bessere Qualität bzw. sauberere Angaben). Auf ein Lied tippen = anhören (alle Fassungen gleich laut, damit man fair vergleicht – nur für die Hörprobe), Kästchen = zum Löschen markieren. „Passt so“ blendet die Gruppe dauerhaft aus. Haben die Versionen verschiedene Remix-/Live-Vermerke oder weicht die Klang-ID ab, werden sie nicht als Duplikat gezeigt.")
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { marked.clear(); vm.scanDupes() }, enabled = !vm.dupBusy) { Text(if (groups == null) "Suchen" else "Neu suchen") }
            if (groups != null && groups.isNotEmpty()) {
                TextButton(onClick = {
                    marked.clear()
                    groups.forEach { g -> marked.addAll(g.tracks.drop(1).map { it.path }) }
                }) { Text("Alle Reste markieren (${groups.size})") }
            }
            if (vm.dupBusy) CircularProgressIndicator(Modifier.padding(start = 4.dp))
        }
        if (vm.dupes?.any { it.albumVariant } == true) {
            Row(Modifier.clickable { vm.dupAlbums = !vm.dupAlbums }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = vm.dupAlbums, onCheckedChange = { vm.dupAlbums = it })
                Text("Auch gleiche Lieder auf verschiedenen Alben zeigen (${vm.dupes?.count { it.albumVariant }})", style = MaterialTheme.typography.bodySmall)
            }
        }
        val all0 = vm.visibleDupes()
        if (all0 != null && all0.isNotEmpty()) Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LetterChip("Alle · ${all0.size}", lvl == -1, true) { lvl = -1 }
            LetterChip("Eindeutig gleich · ${all0.count { it.level == 2 }}", lvl == 2, true) { lvl = 2 }
            LetterChip("Ähnlich · ${all0.count { it.level < 2 }}", lvl == 0, true) { lvl = 0 }
        }
        if (toDelete.isNotEmpty()) {
            Button(
                onClick = { showDelete = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.Delete, null, Modifier.size(18.dp))
                Text("  ${toDelete.size} markierte löschen …")
            }
        }
        if (groups != null && groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Keine Duplikate gefunden") }
        }
        // Eine Karte je Gruppe (wie am PC): Stufe + Sicherheit, empfohlene Version orange umrandet, kurze Angaben statt Textblöcken
        ScrollColumn(Modifier.fillMaxSize()) {
            groups?.forEachIndexed { gi, g ->
                item(key = "g$gi") { DupeCard(vm, g, marked, onRename = { t, n -> renameConfirm = listOf(t to n) }) }
            }
        }
    }
    renameConfirm?.let { list ->
        RenameConfirmDialog(list, onDismiss = { renameConfirm = null }, onConfirm = { renameConfirm = null; vm.renameFiles(list) })
    }
    if (showDelete) {
        DeleteDialog(
            tracks = toDelete,
            onDismiss = { showDelete = false },
            onConfirm = { showDelete = false; vm.deleteDupes(toDelete, vm.visibleDupes().orEmpty()); marked.clear() }
        )
    }
}

/** Duplikat-Gruppe als Karte: Kopf (Stufe, Sicherheit, Grund), Versionen mit Cover und kurzen Angaben, unten die Knöpfe. */
@Composable
private fun DupeCard(vm: MusicViewModel, g: DupGroup, marked: SnapshotStateList<String>, onRename: (Track, String) -> Unit) {
    val best = g.tracks[0]
    val levelColor = if (g.level == 2) androidx.compose.ui.graphics.Color(0xFF66BB6A) else if (g.level == 1) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                when (g.level) { 2 -> "Eindeutig gleich"; 1 -> "Sehr wahrscheinlich"; else -> "Ähnlich" } + if (g.confidence > 0) " · ${g.confidence} %" else "",
                Modifier.clip(RoundedCornerShape(50)).background(levelColor.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium, color = levelColor
            )
            Text("${g.tracks.size} Versionen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (g.reason.isNotEmpty()) Text(g.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        for (t in g.tracks) {
            val rec = t == best
            val checked = t.path in marked
            val playing = vm.playingTrackId == t.id && vm.compareDb?.first == t.path
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .then(if (rec) Modifier.border(1.5.dp, ORANGE, RoundedCornerShape(12.dp)) else Modifier)
                    .background(if (checked) MaterialTheme.colorScheme.error.copy(alpha = 0.10f) else MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                    .clickable { vm.comparePlay(t) }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))) {
                    Cover(listOf(t), t.title, Modifier.fillMaxSize(), sizePx = 128)
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = if (playing) 0.45f else 0.2f)), contentAlignment = Alignment.Center) {
                        SwapIcon(if (playing && vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Anhören", tint = androidx.compose.ui.graphics.Color.White)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (rec) Text(" Empfohlen", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                    }
                    Text(
                        listOf(t.fileName.substringAfterLast('.', "").uppercase(), formatSize(t.size), formatDuration(t.durationMs)).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                    )
                    // kurzer Hinweis (Bitrate/Klang) oder, während der Hörprobe, die Angleichung
                    val db = vm.compareDb?.takeIf { playing }?.second
                    val hint = if (playing) (if (db == null) "Lautstärke wird gemessen …" else "gleich laut: " + String.format(java.util.Locale.GERMANY, "%+.1f dB", db))
                        else g.notes[t.path]?.takeIf { it.isNotBlank() } ?: t.folder.substringAfterLast('/')
                    Text(hint, style = MaterialTheme.typography.labelSmall, color = if (playing || rec) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val proposed = Library.proposedFileName(t)
                    if (proposed != t.fileName && !Library.proposalUnsure(t)) Text("Name übernehmen", Modifier.clickable { onRename(t, proposed.substringBeforeLast('.')) },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                }
                Checkbox(checked = checked, onCheckedChange = { if (it) marked.add(t.path) else marked.remove(t.path) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                for (t in g.tracks.drop(1)) if (t.path !in marked) marked.add(t.path)
                marked.remove(best.path)
            }) { Text("Empfohlene behalten") }
            TextButton(onClick = { g.tracks.forEach { marked.remove(it.path) }; vm.dupeOk(g) }) { Text("Passt so") }
        }
    }
}

// ---------- Dateinamen übernehmen ----------

/** Zeigt vor dem Umbenennen alt → neu (die ersten Einträge) und verlangt eine Bestätigung. */
@Composable
private fun RenameConfirmDialog(entries: List<Pair<Track, String>>, onDismiss: () -> Unit, onConfirm: () -> Unit, artists: Int = 0) {
    val renames = entries.filter { it.first.fileName.substringBeforeLast('.') != it.second }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (entries.size == 1) "Übernehmen?" else "${entries.size} Lieder übernehmen?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (renames.isNotEmpty()) Text("${renames.size} Dateien werden umbenannt. Playlists und Favoriten bleiben erhalten.", style = MaterialTheme.typography.bodySmall)
                if (artists > 0) Text("$artists× wird der erkannte Interpret fest zugeordnet.", style = MaterialTheme.typography.bodySmall)
                ScrollColumn(Modifier.padding(vertical = 4.dp)) {
                    items(renames.take(6)) { (t, base) ->
                        Column(Modifier.padding(vertical = 3.dp)) {
                            Text(t.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "→ " + Names.fileBaseName(base) + t.fileName.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (renames.size > 6) item { Text("… und ${renames.size - 6} weitere", style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Übernehmen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

/** Sicherheit eines Namens-Vorschlags (0–100): Erkennung des Interpreten und wie ungewöhnlich der neue Dateiname aussieht. */
internal fun nameScore(t: Track): Int = minOf(t.idScore, if (Names.unstamp(java.io.File(t.path).name) != Library.proposedFileName(t) && Library.proposalUnsure(t)) 50 else 97)

/**
 * Neuer Dateiname (ohne Endung). Gibt es nur einen Interpreten-Vorschlag (z. B. Tag „7clouds Christmas Music“, im Namen „Frank Sinatra - …“),
 * wird der Name schon passend zu diesem Interpreten gebildet – sonst bliebe „Frank Sinatra - “ vorn stehen.
 */
internal fun proposedBase(t: Track): String =
    t.artistProposal?.let { a -> val b = t.fileName.substringBeforeLast('.'); Names.fileBaseName(Names.clean(t.proposalTitle ?: Identity.titleFor(b, a) ?: b, a, false)).takeIf { it.isNotBlank() } }
        ?: Library.proposedFileName(t).substringBeforeLast('.')

/** Interpret, der beim Übernehmen fest zugeordnet wird (null = bleibt). */
internal fun newArtistOf(t: Track): String? =
    t.artistProposal ?: t.artist.takeIf { !t.manual && t.idNote.isNotEmpty() && it != t.tagArtist && it != UNKNOWN_ARTIST }

/** Kleines Etikett „97 %“: grün ab 90 (sicher), orange ab 70, sonst rot. */

/** Was sich bei einem Lied ändert: Dateiname und ggf. Interpret, mit Sicherheit und Grund. */
@Composable
private fun NameChange(t: Track, score: Int, clash: Boolean, centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val proposed = proposedBase(t)
    val cur = t.fileName.substringBeforeLast('.')
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScoreChip(score, Identity.SURE)
        if (t.idNote.isNotEmpty()) Text(t.idNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (proposed != cur) {
        Text("Dateiname jetzt", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        Text(cur, style = MaterialTheme.typography.bodyMedium, textAlign = align)
        Text("Neu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
        Text(proposed, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = align)
    }
    newArtistOf(t)?.let { a ->
        Text("Interpret", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        Text((t.tagArtist.ifBlank { "unbekannt" }) + "  →  " + a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = align)
    }
    if (clash) Text("Name gibt es schon – wird intern unterschieden", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Aufräumen › Namen übernehmen: Dateiname (wie in der App) und erkannter Interpret, jeweils mit Sicherheit.
 * Filter „Sicher“ (ab 90 %) / „Prüfen“ / „Alle“, sortierbar nach Interpret oder Sicherheit; „Alle sicheren übernehmen“.
 */
@Composable
private fun NamesPage(vm: MusicViewModel, onEdit: (Track) -> Unit, onBack: () -> Unit) {
    var letter by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<List<Triple<Track, String, String?>>?>(null) }
    var manual by remember { mutableStateOf<Track?>(null) }
    var single by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(0) }       // 0 sicher, 1 prüfen, 2 alle
    var byScore by remember { mutableStateOf(false) }

    val cands = androidx.compose.runtime.produceState(vm.cachedNow<List<Track>>("names") ?: emptyList(), vm.tracks) { value = vm.cachedCalc("names") { vm.renameCandidates() } }.value
    val scores = remember(cands) { cands.associate { it.path to nameScore(it) } }
    val sureCount = remember(scores) { scores.values.count { it >= Identity.SURE } }
    val filtered = remember(cands, filter) {
        cands.filter { val s = scores[it.path] ?: 0; when (filter) { 0 -> s >= Identity.SURE; 1 -> s < Identity.SURE; else -> true } }
    }
    val groups = remember(filtered) { filtered.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    val available = remember(groups) { groups.keys.map { Names.letterOf(it) }.toSet() }
    val active = letter?.takeIf { it in available }
    val shownGroups = remember(groups, active) { groups.filterKeys { active == null || Names.letterOf(it) == active } }
    val flatShown = remember(shownGroups, byScore) {
        val l = shownGroups.values.flatten()
        if (byScore) l.sortedByDescending { scores[it.path] ?: 0 } else l
    }
    val existing = remember(vm.tracks) { vm.tracks.map { it.folder + "/" + it.fileName }.toHashSet() }

    fun proposals(list: List<Track>) = list.map { Triple(it, proposedBase(it), newArtistOf(it)) }
    fun sure(list: List<Track>) = list.filter { (scores[it.path] ?: 0) >= Identity.SURE }
    val shownSure = flatShown.count { (scores[it.path] ?: 0) >= Identity.SURE }

    Column(Modifier.fillMaxSize()) {
        PageHeader("Namen & Interpreten", onBack, info = "Wie die App Lieder nennt – Dateiname ohne Nummern, Unterstriche usw. und der erkannte Interpret " +
                "(Kanal-Namen wie „…VEVO“, „Interpret - Titel“, Schreibweisen, Gegenprüfung bei MusicBrainz). In der App gilt das schon; " +
                "die Datei ändert sich erst, wenn du übernimmst.\n\nDie Prozentzahl sagt, wie sicher das ist. Ab 90 % gilt ein Vorschlag als sicher – " +
                "„Alle sicheren übernehmen“ nimmt nur diese. Darunter lieber kurz ansehen.\n\n↻ Neu prüfen: z. B. nach neuen Wörtern im Namen-Filter – holt die gemeinsamen Daten, liest neu ein und rechnet neu.") {
            IconButton(onClick = { vm.refreshCleanup() }) { Icon(Icons.Filled.Refresh, "Neu prüfen", tint = ORANGE) }
            ViewToggle(listOf(VIEW_SINGLE, VIEW_LIST), if (single) 0 else 1) { single = it == 0 }
        }
        if (vm.loading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        if (cands.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Alle Namen passen schon") }
            return@Column
        }
        // Filter nach Sicherheit und Sortierung
        ScoreBar(
            listOf(ScoreSeg(Icons.Filled.Verified, "Sicher", sureCount), ScoreSeg(Icons.Filled.Visibility, "Prüfen", cands.size - sureCount), ScoreSeg(Icons.Filled.DoneAll, "Alle", cands.size)),
            filter, { filter = it; letter = null }, byScore, { byScore = !byScore }
        )
        Text(
            when (filter) { 0 -> "Sicher"; 1 -> "Prüfen"; else -> "Alle" } + (if (byScore) " · nach Sicherheit" else ""),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)
        )
        if (!byScore) LetterBar(active, available) { letter = it }
        Button(
            onClick = { confirm = proposals(sure(flatShown)) },
            enabled = shownSure > 0 && !vm.loading,
            colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = androidx.compose.ui.graphics.Color.Black),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        ) { Text(if (active == null) "Alle $shownSure sicheren übernehmen …" else "Sichere mit $active ($shownSure) übernehmen …") }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (filter == 0) "Keine sicheren Vorschläge" else "Nichts zu prüfen") }
        } else if (single) {
            val pager = rememberPagerState { flatShown.size }
            Text(
                "Lied ${(pager.currentPage + 1).coerceAtMost(flatShown.size)} von ${flatShown.size}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { flatShown[it].path }) { page ->
                val t = flatShown[page]
                val clash = (t.folder + "/" + Library.proposedFileName(t)) in existing
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(16.dp)
                            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CleanupTrackHead(vm, t)
                        NameChange(t, scores[t.path] ?: 0, clash, centered = true)
                        Button(
                            onClick = { confirm = proposals(listOf(t)) },
                            colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = androidx.compose.ui.graphics.Color.Black),
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                        ) { Text("Übernehmen") }
                        OutlinedButton(onClick = { onEdit(t) }, Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = ORANGE)) { Text("Ändern …") }
                    }
                }
            }
        } else ScrollColumn(Modifier.fillMaxSize()) {
            // nach Sicherheit: eine Liste; sonst nach Interpret gruppiert
            val sections: List<Pair<String?, List<Track>>> = if (byScore) listOf(null to flatShown) else shownGroups.map { it.key to it.value }
            for ((artist, list) in sections) {
                if (artist != null) item(key = "h$artist") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$artist  (${list.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val ok = list.count { (scores[it.path] ?: 0) >= Identity.SURE }
                        if (ok > 0) TextButton(onClick = { confirm = proposals(sure(list)) }) { Text(if (ok < list.size) "$ok sichere übernehmen" else "Alle übernehmen", color = ORANGE) }
                    }
                }
                items(list, key = { "n${it.path}" }) { t ->
                    val clash = (t.folder + "/" + Library.proposedFileName(t)) in existing
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp)) {
                        CleanupTrackHead(vm, t)
                        NameChange(t, scores[t.path] ?: 0, clash, centered = false)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onEdit(t) }) { Text("Ändern …", color = ORANGE) }
                            TextButton(onClick = { confirm = proposals(listOf(t)) }) { Text("Übernehmen", color = ORANGE) }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { list ->
        RenameConfirmDialog(list.map { it.first to it.second }, artists = list.count { it.third != null },
            onDismiss = { confirm = null }, onConfirm = { confirm = null; vm.acceptNames(list) })
    }
    manual?.let { t ->
        TextInputDialog(
            title = "Datei umbenennen", label = "Name (ohne Endung)",
            initial = Library.proposedFileName(t).substringBeforeLast('.'),
            confirmText = "Umbenennen",
            onDismiss = { manual = null },
            onConfirm = { vm.renameFiles(listOf(t to it)); manual = null }
        )
    }
}

/** Erklärung zu „Lückenlos abspielen“ (hinter ⓘ). */
internal const val SILENCE_INFO =
    "Lässt stumme Stellen am Anfang und Ende eines Liedes weg, damit zwischen zwei Liedern keine lange Pause entsteht. " +
        "Pausen mitten im Lied bleiben, Hall am Ende bleibt stehen, deine Dateien werden nicht verändert.\n\n" +
        "Als still gilt nur, was wirklich still ist (Stufe „Normal“: leiser als −60 dB) – das wird aber immer gekürzt, egal wie kurz. " +
        "Einblenden, leise Intros und Ausklingen bleiben stehen: leise Töne, die ohne Pause von mehr als 1 s an die Musik anschließen, zählen zum Lied.\n\n" +
        "Wird ein Lied trotzdem angeschnitten: im Drei-Punkte-Menü des Liedes „Anfang/Ende nicht kürzen“."

/** Stufen für „Was gilt als still?“: Name → dB. */
private val SILENCE_LEVELS = listOf("Nur echte Stille" to -70f, "Normal" to -60f, "Mehr kürzen" to -48f)

/** Feineinstellung „Lückenlos abspielen“: wie streng, und wie viel vor dem ersten / nach dem letzten Ton stehen bleibt. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SilenceDialog(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun toDb(thr: Int) = (20.0 * Math.log10(thr.coerceAtLeast(1) / 32768.0)).toFloat()
    fun fromDb(db: Float) = (32768.0 * Math.pow(10.0, db / 20.0)).toInt().coerceIn(5, 3000)
    var db by remember { mutableStateOf(toDb(Store.silenceThr)) }
    var lead by remember { mutableStateOf(Store.silenceKeepMs.toFloat()) }
    var tail by remember { mutableStateOf(Store.silenceTailMs.toFloat()) }
    var fine by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lückenlos abspielen", Modifier.weight(1f))
                InfoButton("Lückenlos abspielen", SILENCE_INFO)
            }
        },
        text = {
            ScrollPage {
                // Bild statt Text: grau = wird weggelassen, hell = bleibt stehen, voll = Lied
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.weight(1f).height(24.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)))
                    Box(Modifier.weight(0.4f + lead / 4000f).height(24.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(4.dp)))
                    Box(Modifier.weight(2f).height(24.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
                    Box(Modifier.weight(0.4f + tail / 4000f).height(24.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(4.dp)))
                    Box(Modifier.weight(1f).height(24.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)))
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("weg", style = MaterialTheme.typography.labelSmall)
                    Text("Vorlauf", style = MaterialTheme.typography.labelSmall)
                    Text("Lied", style = MaterialTheme.typography.labelSmall)
                    Text("Hall", style = MaterialTheme.typography.labelSmall)
                    Text("weg", style = MaterialTheme.typography.labelSmall)
                }
                Text("Was gilt als still?", Modifier.padding(top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SILENCE_LEVELS.forEachIndexed { i, (label, v) ->
                        SegmentedButton(
                            selected = kotlin.math.abs(db - v) < 1f, onClick = { db = v },
                            shape = SegmentedButtonDefaults.itemShape(i, SILENCE_LEVELS.size)
                        ) { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Text("Vorlauf ${"%.1f".format(lead / 1000f)} s", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Slider(lead, { lead = it }, valueRange = 0f..3000f, steps = 29)
                Text("Hall am Ende ${"%.1f".format(tail / 1000f)} s", style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Slider(tail, { tail = it }, valueRange = 0f..4000f, steps = 39)
                TextButton(onClick = { fine = !fine }) { Text(if (fine) "Weniger" else "Genauer: ${db.toInt()} dB") }
                if (fine) androidx.compose.material3.Slider(db, { db = it }, valueRange = -80f..-40f)
            }
        },
        confirmButton = {
            TextButton(onClick = { Store.setSilence(ctx, fromDb(db), lead.toInt(), tail.toInt()); onDismiss() }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { db = -60f; lead = 300f; tail = 1000f }) { Text("Standard") }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        }
    )
}
