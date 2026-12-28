package de.musikplayer.app

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MusicViewModel(private val app: Application) : AndroidViewModel(app) {

    // ---------- Mediathek ----------
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    /** Suche zeigt Mediathek-Sperren weiterhin, aber vollständige Sperren bleiben ausgeblendet. */
    /**
     * Alle Lieder ohne gesperrte und Hörbücher. Zwischengespeichert: vorher wurde bei JEDEM Zugriff (in der Suche mehrmals je Tastendruck)
     * die ganze Bibliothek neu gefiltert – ein Hauptgrund, warum das Tippen am Smartphone so zäh war.
     */
    val searchableTracks: List<Track> get() {
        val k = "${System.identityHashCode(Library.allTracks)}|$blockTick|${BookFolders.tick}|${System.identityHashCode(Store.playlists)}|${System.identityHashCode(Store.bookTracks)}|${Library.version}"
        synchronized(searchLock) {
            if (k != searchKey) { searchList = Library.allTracks.filter { !Store.isBlocked(it) && !Store.isBook(it) }; searchKey = k }
            return searchList
        }
    }
    private val searchLock = Any()
    private var searchKey = ""
    private var searchList: List<Track> = emptyList()

    /** Such-Index (alles Durchsuchbare vorbereitet) – im Hintergrund, nur nach Änderungen neu. */
    suspend fun searchIndex(): List<SearchEngine.Item> {
        val src = searchableTracks; val pls = playlists
        // Schlüssel aus dem Inhalt (nicht aus Objekt-Kennungen): sonst gab jede neue Listen-Instanz einen neuen Schlüssel, der Index wurde
        // mehrfach gleichzeitig gebaut und alle Stände blieben im Speicher – bis zum Absturz (OutOfMemoryError im Log)
        val plStamp = pls.fold(0L) { acc, p -> acc * 31 + p.id.hashCode() + p.name.hashCode() * 7 + p.trackPaths.size * 13 + p.owner.hashCode() * 3 + (if (p.audio) 1 else 0) }
        return cachedCalc("search:index:${Library.version}:${src.size}:${Store.bookTracks.size}:${Genres.tick}:$plStamp") {
            val out = ArrayList<SearchEngine.Item>(src.size + 2000)
            for (t in src) out += SearchEngine.Item(SearchEngine.SONG, t.title, t.artist, t.sortKey, t.artistKey + " " + Names.fold(t.albumName),
                minOf(Store.playCounts[t.path] ?: 0, 20) / 2, t)
            for ((n, l) in Names.groupByArtist(src)) if (n != UNKNOWN_ARTIST)
                out += SearchEngine.Item(SearchEngine.ARTIST, n, "${l.size} Titel", Names.fold(n), "", minOf(l.size, 30) / 3, n to l.sortedBy { it.sortKey })
            for ((k, l) in src.filter { it.albumName.isNotBlank() }.groupBy { it.artist to it.albumName })
                out += SearchEngine.Item(SearchEngine.ALBUM, k.second, k.first, Names.fold(k.second), Names.fold(k.first), minOf(l.size, 10), Triple(k.first, k.second, l.sortedBy { it.sortKey }))
            for ((g, l) in Genres.all(src)) out += SearchEngine.Item(SearchEngine.GENRE, g, "${l.size} Titel", Names.fold(g), "", minOf(l.size, 20) / 4, g to l)
            // Hörbücher und eigene Audios: eigene Gruppe, hinter der Musik, nie gesperrte
            val books = Library.allTracks.filter { Store.isBook(it) && !Store.isBlocked(it) }
            val musicArtists = src.map { Names.fold(it.artist) }.toHashSet()
            for (t in books) out += SearchEngine.Item(SearchEngine.SONG, t.title, "Hörbuch · " + t.artist, t.sortKey, t.artistKey + " " + Names.fold(t.albumName), 0, t)
            for ((n, l) in Names.groupByArtist(books)) if (n != UNKNOWN_ARTIST && Names.fold(n) !in musicArtists)
                out += SearchEngine.Item(SearchEngine.ARTIST, n, "Hörbuch · ${l.size} Titel", Names.fold(n), "", 0, n to l.sortedBy { it.sortKey })
            for (p in pls) out += SearchEngine.Item(if (p.audio) SearchEngine.BOOK else SearchEngine.PLAYLIST, p.name, (if (p.owner.isNotBlank()) "von ${p.owner} · " else "") + "${p.trackPaths.size} Titel", Names.fold(p.name), Names.fold(p.owner) + " " + SearchEngine.related(Names.fold(p.name)), 5, p)
            out
        }
    }
    var loading by mutableStateOf(false)
        private set

    /** Lange Arbeit, bei der die Bedienung gesperrt ist (z. B. 1800 Namen übernehmen): Titel, Schritt, Fortschritt. */
    data class Busy(val title: String, val step: String, val done: Int = 0, val total: Int = 0)
    var busy by mutableStateOf<Busy?>(null)
        private set
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Fortschritt aus einem Hintergrund-Thread melden (landet im Haupt-Thread). */
    private fun busyStep(title: String, step: String, done: Int = 0, total: Int = 0) {
        mainHandler.post { if (busy != null) busy = Busy(title, step, done, total) }
    }
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var folders by mutableStateOf<List<FolderInfo>>(emptyList())
        private set
    var playlistGrid by mutableStateOf(false)
        private set
    var audiobookGrid by mutableStateOf(false)
        private set
    var sortLevel by mutableIntStateOf(0)
        private set
    var seenTick by mutableIntStateOf(0)
        private set
    var queuedCount by mutableIntStateOf(0)
        private set
    var sortBy by mutableStateOf(SortBy.Title)
        private set
    private var messageState by mutableStateOf<String?>(null)
    /** Kurze Meldung unten (steht auch im Protokoll). */
    var message: String?
        get() = messageState
        set(v) { if (v != null && v != messageState) AppLog.i("Meldung", v); messageState = v }
    /** Wenn gesetzt, zeigt die Meldung einen „Rückgängig“-Knopf. */
    var undo by mutableStateOf<(() -> Unit)?>(null)
    /** Zählt hoch, wenn sich Sperrliste/Filter/Verlauf ändern (damit Seiten neu lesen). */
    var blockTick by mutableIntStateOf(0)
        private set
    var artistGrid by mutableStateOf(true)
    var albumGrid by mutableStateOf(true)
        private set
    /** Bibliothek als Kacheln statt Liste. */
    var songGrid by mutableStateOf(false)
        private set
    /** Bibliothek: nur Lieblingssongs zeigen (Herz-Filter, wie der Stern bei Interpreten). */
    /** Festgehaltene Reihenfolgen der Listen (je Reiter), damit „Meistgehört“ & Co. nicht springen, solange man im Reiter bleibt. */
    private val frozenOrders = HashMap<String, Pair<Any, List<String>>>()

    /** Beim Wechsel des Reiters: alle festgehaltenen Reihenfolgen vergessen – beim nächsten Öffnen wird neu sortiert. */
    fun releaseOrders() { frozenOrders.clear() }

    /**
     * [fresh] = frisch sortierte Liste. Solange [inputs] (Sortierung, Suche, Filter …) gleich bleiben, behält die Liste ihre erste Reihenfolge –
     * auch wenn man einen Eintrag öffnet und zurückgeht. Neue Einträge kommen vorn dazu, verschwundene fallen weg.
     */
    fun <T> keepOrder(key: String, inputs: Any, fresh: List<T>, id: (T) -> String): List<T> {
        val c = frozenOrders[key]
        if (c != null && c.first == inputs) {
            val byId = fresh.associateBy(id)
            val known = c.second.toHashSet()
            return fresh.filter { id(it) !in known } + c.second.mapNotNull { byId[it] }
        }
        frozenOrders[key] = inputs to fresh.map(id)
        return fresh
    }

    var onlyFavSongs by mutableStateOf(false)
    var favArtists by mutableStateOf<Set<String>>(emptySet())
    var onlyFavArtists by mutableStateOf(false)
    var rowScale by mutableStateOf(1.0f)
        private set
    var favoritePaths by mutableStateOf<Set<String>>(emptySet())
        private set

    // ---------- Duplikate ----------
    var dupes by mutableStateOf<List<DupGroup>?>(null)
        private set
    var dupBusy by mutableStateOf(false)
        private set
    /** false = nur echte Duplikate; true = auch „gleiches Lied auf verschiedenen Alben“. */
    var dupAlbums by mutableStateOf(false)
    fun visibleDupes(): List<DupGroup>? = dupes?.filter { (dupAlbums || !it.albumVariant) && !DupeIgnore.ignored(it) }

    /** Gruppen eindeutig gleicher Lieder (gleicher Klang), die noch nicht aufgeräumt oder als „Passt so“ markiert sind – für die Glocke. */
    fun exactDupes(): Int = visibleDupes()?.count { it.level == 2 && !it.albumVariant } ?: 0

    /** Aus der Glocke: Duplikate öffnen, gleich nur die eindeutig gleichen. */
    var dupLevelRequest by mutableStateOf<Int?>(null)
    fun openExactDupes() { dupLevelRequest = 2; settingsPageRequest = "dupes" }
    fun dupeOk(g: DupGroup) = DupeIgnore.set(app, g, true)

    // ---------- Wiedergabe ----------
    private var controller: MediaController? = null
    var current by mutableStateOf<MediaItem?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeat by mutableStateOf(RepeatMode.Off)
        private set
    /** Zählt hoch, wenn sich gespeicherte Shuffle-/Wiederholen-Modi ändern (damit Anzeigen neu lesen). */
    var modeVersion by mutableStateOf(0)
        private set
    var queue by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var currentIndex by mutableStateOf(0)
        private set
    /** Das Lied, das als Nächstes bzw. davor käme (für die Vorschau beim Wischen); null = keins. */
    var nextItem by mutableStateOf<MediaItem?>(null)
        private set
    var prevItem by mutableStateOf<MediaItem?>(null)
        private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = syncFromPlayer()
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            prefetchNext()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            prefetchNext()
            // Jede tatsächliche Media-Transition zählt als neuer Hörvorgang, auch Repeat 1.
            val id = mediaItem?.mediaId?.substringAfterLast(':')?.toLongOrNull() ?: return
            val ctxId = mediaItem?.mediaId.orEmpty().removePrefix("t:").substringBeforeLast(':')
            if (ctxId.startsWith("p:")) Store.incPlaylistPlay(app, ctxId.removePrefix("p:"))
            tracks.firstOrNull { it.id == id }?.let { Store.incPlay(app, it.path) }
        }
    }

    init {
        Store.load(app)
        History.load(app)
        // Duplikate im Hintergrund suchen (für die Glocke): kurz nach dem Start und nach neuen Klang-IDs
        viewModelScope.launch { kotlinx.coroutines.delay(30_000); if (dupes == null) scanDupes() }
        SoundPrints.onFinished = { viewModelScope.launch { scanDupes() } }
        sortBy = Store.sortBy
        sortLevel = Store.sortLevel
        artistGrid = Store.artistGrid
        albumGrid = Store.albumGrid
        songGrid = Store.songGrid
        favArtists = Store.favArtists.toSet()
        rowScale = Store.rowScale
        playlistGrid = Store.playlistGrid
        audiobookGrid = Store.audiobookGrid
        syncPlaylists()
        Jam.onLibraryChanged = { refresh() }
        Devices.onMessage = { m -> viewModelScope.launch { message = m } }
        Devices.ensure(app)
        // Sprachsteuerung (Mikrofon im Suchfeld): Ergebnis hier abspielen
        Voice.onPlay = { r -> viewModelScope.launch { playVoice(r) } }
        // PC-App: Wiederholen-Knopf schaltet genauso weiter wie hier (inkl. „Nur dieses Lied“)
        Devices.onRepeat = { cycleRepeat() }
        Devices.onShuffle = { toggleShuffle() }
        Devices.onShuffleSet = { ctx, on ->
            viewModelScope.launch {
                kotlinx.coroutines.delay(300)   // erst wenn die neue Liste als „laufend“ gilt
                val k = modeKeyOf(ctx)
                Store.setMode(app, k, !on, Store.modeOf(k).second)
                toggleShuffle(k)                 // → an/aus, mischt die laufende Liste passend
            }
        }
        Devices.onDislike = { dislikeAuto() }
        Devices.onPlaylistsChanged = { syncPlaylists() }
        Devices.onEdit = { o -> remoteEdit(o) }
        SyncActivity.onIndex = { indexSyncFolder() }
        SyncActivity.onShared = { playlists = Store.playlists; refresh() }
        Devices.onAction = { o -> remoteAction(o) }
        Devices.onRadio = { id -> Library.tracks.firstOrNull { it.id == id }?.let { startSongRadio(it, show = false) } }
        Devices.onAutoAdd = { current?.let { Library.trackOf(it) }?.let { toggleInAutoSource(it) } ?: false }
        // Genres: Tags lesen und fehlende nach Interpret erkennen – kurz nach dem Start, im Hintergrund
        // Klang-IDs (sichere Erkennung beim Abgleich und im Jam), Genres und Schlagwörter: kurz nach dem Start, im Hintergrund –
        // mit „Im Hintergrund analysieren“ auch bei geschlossener App (Optionen › Hintergrund-Analyse)
        Analysis.attach(app)
        // Gegenprüfung des Interpreten hat etwas gefunden: Bibliothek neu zusammenstellen (Namen in der App)
        IdentityCheck.onChanged = { viewModelScope.launch { refresh() } }
        viewModelScope.launch { kotlinx.coroutines.delay(12_000); Analysis.kick(app, soundDelayMs = 18_000) }
        Jam.onRemoteState = { s -> if (s != null) syncFromJam(s) else syncFromPlayer() }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            try {
                controller = f.get().also { it.addListener(listener) }
                // erst hier: alle Felder des ViewModels sind jetzt sicher angelegt
                Jam.host = jamHost
                syncFromPlayer()
                applyMode(keyOf(playingContext))
                // App neu geöffnet, nichts geladen: zuletzt Gehörtes samt Warteschlange pausiert bereitstellen
                if (pendingExternal == null && pendingSearch == null && !QueueKeep.closed(app)) PlaybackService.instance?.resumeForCar(play = false)
                // Wurde die App über „Öffnen mit“ gestartet, bevor der Dienst verbunden war: jetzt abspielen
                pendingExternal?.let { pendingExternal = null; playExternal(it) }
                pendingSearch?.let { pendingSearch = null; playFromSearch(it) }
            } catch (e: Exception) {
                message = "Wiedergabe-Dienst nicht erreichbar"
            }
        }, MoreExecutors.directExecutor())
        viewModelScope.launch {
            while (true) {
                if (jamRemote) { if (isPlaying) positionMs = Jam.estimatedPosition() }
                // „Meine Geräte“: Musik läuft auf dem PC – Stand von dort zeigen
                else if (Devices.outIsRemote) { isPlaying = Devices.virtualPlaying; positionMs = Devices.estimatedItemPos() }
                else controller?.let {
                    if (it.isPlaying) positionMs = it.currentPosition
                }
                kotlinx.coroutines.delay(250)
            }
        }
    }

    /** Länge ohne den Player (noch nicht geladen): Schnitt (Stille) bzw. Länge aus der Bibliothek – nie 0 bei bekanntem Lied. */
    private fun knownDuration(m: MediaItem?): Long {
        m ?: return 0L
        val cc = m.clippingConfiguration
        val t = Library.trackOf(m)
        val full = t?.durationMs ?: 0L
        val end = if (cc.endPositionMs != C.TIME_END_OF_SOURCE) cc.endPositionMs else full
        return (end - cc.startPositionMs).coerceAtLeast(0L)
    }

    private var lastGenrePrio: String? = null

    private fun syncFromPlayer() {
        // Als Gast im Jam zeigt der Player, was beim Host läuft (die einzige Ausgabe ist das Host-Handy)
        if (jamRemote) { syncFromJam(Jam.state); return }
        val c = controller ?: return
        current = c.currentMediaItem
        // Läuft ein neues Lied: seine Genres gleich online nachschlagen (vor der langen Hintergrund-Liste)
        Library.trackOf(c.currentMediaItem ?: MediaItem.EMPTY)?.let { if (it.path != lastGenrePrio) { lastGenrePrio = it.path; Genres.prioritize(app, it) } }
        isPlaying = if (Devices.outIsRemote) Devices.virtualPlaying else c.isPlaying
        positionMs = if (Devices.outIsRemote) Devices.estimatedItemPos() else c.currentPosition
        durationMs = if (c.duration > 0) c.duration else knownDuration(c.currentMediaItem)
        // Handy-Player steht still (z. B. nach einem Ladefehler, während der PC spielt): wieder vorbereiten,
        // sonst kennt er Länge und Stelle der folgenden Lieder nicht mehr (Zeitleiste hing auf 0:00)
        if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0 && Devices.outIsRemote) c.prepare()
        repeat = when (c.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.All
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            else -> if (PlayOnce.on) RepeatMode.Once else RepeatMode.Off
        }
        currentIndex = c.currentMediaItemIndex
        nextItem = c.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { c.getMediaItemAt(it) }
        prevItem = c.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { c.getMediaItemAt(it) }
        queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        var n = 0
        var i = currentIndex + 1
        while (i < queue.size && isQueued(queue[i])) { n++; i++ }
        queuedCount = n
    }

    // ---------- Laden ----------

    fun load() {
        if (loading) return
        loading = true
        viewModelScope.launch {
            // Schnellstart: sofort zeigen, was da ist – die echte Ladung läuft im Hintergrund und gleicht ab.
            // Lief die App im Hintergrund weiter (z. B. Musik über Nacht), liegt die Bibliothek noch im Speicher: die sofort nehmen
            // (bisher wartete die Anzeige dann auf das komplette Neueinlesen aller Lieder).
            val t0 = System.currentTimeMillis()
            val inMemory = Library.allTracks.isNotEmpty()
            val cached = inMemory || withContext(Dispatchers.IO) { Library.loadCached(app) }
            val t1 = System.currentTimeMillis()
            val first = if (cached) Library.allTracks else null
            if (cached) refreshFromLibrary()
            val t2 = System.currentTimeMillis()
            // Suchindex & Co. schon jetzt im Hintergrund vorbereiten (nicht erst nach dem vollständigen Einlesen, das 15–20 s dauert):
            // so ist die Suche kurz nach dem Start sofort bereit
            if (cached) startWarmup()
            AppLog.i("Start", "Bibliothek sichtbar nach ${t2 - t0} ms (" + (if (inMemory) "aus dem Speicher" else if (cached) "aus dem Schnellstart, lesen ${t1 - t0} ms" else "kein Schnellstart") +
                ", aufbereiten ${t2 - t1} ms, ${Library.allTracks.size} Lieder)")
            withContext(Dispatchers.IO) {
                // Papierkorb: was älter als 30 Tage ist, endgültig löschen
                if (Trash.purgeOld(app) > 0) trashTick++
                Library.load(app, verify = false)
            }
            startWarmup()   // falls es keinen Schnellstart gab: jetzt
            Store.initKnown(app, Library.tracks.map { it.path })
            if (first == null || first != Library.allTracks) refreshFromLibrary()
            AppLog.i("Start", "Neu eingelesen und abgeglichen nach ${System.currentTimeMillis() - t0} ms")
            loading = false
            startTrimSync()
            AdjustShared.init(app)
            if (AdjustShared.autoRun) adjustMeasure(false)
        }
    }

    private var trimSyncRunning = false

    /** Misst im Hintergrund alle noch nicht untersuchten Lieder aus, damit der Schnitt beim Abspielen sofort greift. */
    /** „Stille prüfen“: zählt hoch nach Zuschneiden/Bestätigen, und wie viele Lieder schon untersucht sind. */
    var silenceTick by mutableIntStateOf(0)
    var trimProgress by mutableStateOf<Pair<Int, Int>?>(null)

    fun startTrimSync(force: Boolean = false, books: Boolean = false) {
        if (trimSyncRunning || (!Store.skipSilence && !force)) return
        trimSyncRunning = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var n = 0
                val all = AdjustShared.scope(books).toList()
                var done = all.count { Trim.known(it) }
                for (t in all) {
                    if (!Store.skipSilence && !force) break
                    if (Trim.known(t)) continue
                    Trim.ensure(app, t, lazy = true)
                    done++
                    if (++n % 10 == 0) withContext(Dispatchers.Main) { trimProgress = done to all.size; silenceTick++ }
                    if (n % 25 == 0) Store.flushTrims(app)
                    kotlinx.coroutines.yield()
                }
                if (n > 0) Store.flushTrims(app)
            } finally { trimSyncRunning = false; withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) { trimProgress = null; silenceTick++ } }
        }
    }

    private fun refreshFromLibrary() {
        Library.refilter()   // Hörbücher/Sperren können sich geändert haben (z. B. Lied in ein Hörbuch gelegt)
        tracks = Library.tracks
        syncPlaylists()
        folders = Library.folders()
        sortBy = Store.sortBy
        sortLevel = Store.sortLevel
        syncPlayerMetadata()
    }

    /** Geänderte Titel/Interpreten (z. B. nach Umbenennen) in die laufende Warteschlange übernehmen; Wiedergabe läuft weiter. */
    private fun syncPlayerMetadata() {
        val c = controller ?: return
        val byId = Library.tracks.associateBy { it.id }
        val cur = c.currentMediaItemIndex
        val pos = c.currentPosition
        var replacedCurrent = false
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            val oldId = item.mediaId.substringAfterLast(':').toLongOrNull() ?: continue
            val t = byId[Library.resolveId(oldId)] ?: continue
            // umbenannt mit neuer Kennung: Eintrag (außer dem laufenden) auf die neue Datei umstellen, damit er später noch abspielbar ist
            if (Library.resolveId(oldId) != oldId && i != cur) { c.replaceMediaItem(i, Library.mediaItem(t, contextOf(item) ?: "all")); continue }
            val md = item.mediaMetadata
            if (md.title?.toString() == t.title && md.artist?.toString() == t.artist) continue
            val nu = item.buildUpon()
                .setMediaMetadata(md.buildUpon().setTitle(t.title).setArtist(t.artist).build())
                .build()
            c.replaceMediaItem(i, nu)
            if (i == cur) replacedCurrent = true
        }
        if (replacedCurrent && c.currentMediaItemIndex == cur && c.currentPosition < pos - 2000) c.seekTo(pos)
        syncFromPlayer()
    }

    val sortedTracks: List<Track> get() = Library.sorted(tracks, sortBy, sortLevel)

    /** Mehrmals auf dieselbe Sortierung tippen: Standard → umgekehrt → keine Sortierung → wieder Standard. */
    fun cycleSort(s: SortBy) {
        val level = if (s == sortBy) (sortLevel + 1) % 3 else 0
        Store.setSort(app, s, level)
        sortBy = s
        sortLevel = level
    }

    // ---------- Neue Lieder ----------

    fun newTracks(): List<Track> = tracks.filter { it.path !in Store.knownPaths }

    fun existingArtists(): Set<String> = tracks.filter { it.path in Store.knownPaths && it.artist != UNKNOWN_ARTIST }.map { it.artist }.toSet()

    fun markSeen(list: List<Track>) {
        Store.markSeen(app, list.map { it.path })
        seenTick++
    }

    // ---------- Wiedergabe-Steuerung ----------

    /** Ursprüngliche Reihenfolge der zuletzt gestarteten Liste (um „Zufall aus“ wiederherzustellen). */
    private var baseList: List<MediaItem> = emptyList()

    /** Kontext des laufenden Titels: „p:<id>“ für Playlists/Hörbücher, sonst z. B. „all“. */
    val playContextKey: String get() = current?.mediaId?.removePrefix("t:")?.substringBeforeLast(':') ?: ""

    private fun keyOf(context: String?) = modeKeyOf(context)

    /** Vorschläge laufen (Liste zu Ende, „ähnliche Musik“): kein Zufall/Wiederholen, dafür ⊘ und „+ zur Liste“. */
    val autoMode: Boolean get() = Autoplay.isAuto(current)

    /** Die Playlist, nach der die Vorschläge kommen (null = Bibliothek, Interpret, Genre …). */
    val autoSourcePlaylist: Playlist? get() {
        val src = contextOf(current) ?: return null
        if (!src.startsWith("p:")) return null
        return playlists.firstOrNull { it.id == src.substring(2) && !it.audio }
    }

    /** Wonach die Vorschläge kommen – für die Anzeige „Ähnlich wie …“ (Playlist, Interpret, Genre, Album; null = Bibliothek). */
    val autoSourceLabel: String? get() = sourceLabel(contextOf(current))

    fun sourceLabel(src: String?): String? = sourceLabelOf(src)

    /**
     * Songradio (wie bei Spotify): erst dieses Lied, dann ähnliche aus deiner Bibliothek (Genres, Interpret, Lieblingssongs).
     * Nur vorübergehend – danach geht es mit Vorschlägen weiter.
     */
    /** Songradio-Seite öffnen (Playlists-Reiter), gesetzt beim Start eines Songradios. */
    var openHistory by mutableStateOf<String?>(null)
    /** Erzeugte Liste (Rolo-AI-Mix, Mix für heute) als Seite öffnen – Kennung aus [GenLists]. */
    var openGen by mutableStateOf<String?>(null)

    /**
     * Songradio: dieses Lied, dann ~50 passende (siehe [Suggest]). In zwei Schritten, damit es sich vom Start aus
     * stimmig weiterentwickelt. Die Liste steht danach im Verlauf („Zuletzt gehört“) und lässt sich als Seite öffnen.
     */
    fun startSongRadio(t: Track, show: Boolean = true) {
        val ctx = "radio:${t.id}"
        viewModelScope.launch {
            val list = withContext(Dispatchers.Default) {
                val first = Autoplay.pick(listOf(t), setOf(t.id), n = 15, source = ctx)
                // zweiter Schritt: Startlied doppelt gewichtet plus die ersten Treffer
                val more = Autoplay.pick(listOf(t, t) + first, setOf(t.id) + first.map { it.id }, n = 35, source = ctx)
                listOf(t) + first + more
            }
            play(list, 0, ctx)
            message = "Songradio · ${t.title}"
            if (show) openHistory = ctx
        }
    }

    /** Interpreten-Radio: nur Lieder dieses Interpreten, gemischt – oft gehörte etwas häufiger vorn. */
    fun startArtistRadio(artist: String) {
        val list = Library.tracks.filter { it.artist == artist }
        if (list.isEmpty()) return
        val rnd = java.util.Random()
        val ordered = list.map { it to (1.0 + kotlin.math.ln(1.0 + (Store.playCounts[it.path] ?: 0))) * (0.3 + rnd.nextDouble()) }.sortedByDescending { it.second }.map { it.first }
        play(ordered, 0, "aradio:$artist")
        message = "Interpreten-Radio · $artist"
    }

    /**
     * Bearbeiten vom PC (Schalter „Bearbeiten“ in der PC-App): dieselben Funktionen wie hier, ausgeführt hier –
     * Dateiänderungen bringt Syncthing bzw. der Abgleich auf den PC. null = erledigt, sonst Fehlertext.
     */
    /** Aktionen vom PC wie im Aktionsmenü am Handy (ohne Dateien zu ändern); null = ok, sonst Fehlertext. */
    fun remoteAction(o: org.json.JSONObject): String? {
        val ids = o.optJSONArray("ids")?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
        val byId = Library.tracks.associateBy { it.id }
        val list = ids.mapNotNull { byId[it] }
        when (o.optString("a")) {
            "next" -> { if (list.isEmpty()) return "Lied nicht gefunden"; playNext(list) }
            "queue" -> { if (list.isEmpty()) return "Lied nicht gefunden"; addToQueue(list) }
            "fav" -> { if (list.isEmpty()) return "Lied nicht gefunden"; list.forEach { toggleFavorite(it.path) } }
            "aradio" -> { val a = o.optString("artist"); if (a.isBlank()) return "Interpret fehlt"; startArtistRadio(a) }
            "sleep" -> startSleep(o.optInt("min", 30).coerceIn(1, 600))
            "sleepOff" -> cancelSleep()
            "fade" -> startFade(o.optInt("min", 60).coerceIn(1, 600))
            "fadeOff" -> cancelFade()
            // Playlists vom PC – gleiche Logik wie im Dialog am Handy
            "plSet" -> {
                fun strs(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
                val add = strs("add").toMutableList()
                o.optString("new").trim().takeIf { it.isNotEmpty() }?.let { n -> createPlaylist(n, audio = o.optBoolean("audio"))?.let { add += it } }
                if (list.isEmpty()) return "Lied nicht gefunden"
                addToPlaylists(add, list, strs("rem"))
            }
            "plMove" -> {
                val all = Library.allTracks.associateBy { it.id }
                val p = Store.playlists.firstOrNull { it.id == o.optString("pl") } ?: return "Playlist nicht gefunden"
                val from = p.trackPaths.indexOf(all[ids.getOrNull(0)]?.path); val to = p.trackPaths.indexOf(all[ids.getOrNull(1)]?.path)
                if (from < 0 || to < 0) return "Lied nicht gefunden"
                movePlaylistTrack(p.id, from, to)
            }
            "plNew" -> { val n = o.optString("name").trim(); if (n.isEmpty()) return "Name fehlt"; createPlaylist(n, audio = o.optBoolean("audio")) }
            "plPin" -> setPinned(o.optString("pl"), o.optBoolean("on"))
            "plRename" -> { val n = o.optString("name").trim(); if (n.isEmpty()) return "Name fehlt"; renamePlaylist(o.optString("pl"), n) }
            // Cover einer Playlist/eines Hörbuchs vom PC aus (Bild aus der Cover-Suche); leer = eigenes Cover entfernen
            "plCover" -> { val pl = o.optString("pl"); val u = o.optString("url"); if (u.isBlank()) removeCover(pl) else setCover(pl, url = u) }
            "plDelete" -> deletePlaylist(o.optString("pl"))
            "bookRestart" -> Store.playlists.firstOrNull { it.id == o.optString("pl") }?.let { restartBook(it) }
            "plAudio" -> setAudio(o.optString("pl"), o.optBoolean("on"))
            // Eingang am PC: Lied ersetzt mit anderer Endung → Playlists, Höranzahl usw. auf den neuen Pfad
            "remap" -> {
                val arr = o.optJSONArray("items") ?: return null
                val root = PlaylistFiles.root()
                val map = HashMap<String, String>()
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    map[java.io.File(root, x.optString("from")).path] = java.io.File(root, x.optString("to")).path
                }
                // im Hintergrund: der ganze Zustand wird dabei neu geschrieben (hielt den Hauptfaden mehrere Sekunden an)
                if (map.isNotEmpty()) viewModelScope.launch {
                    withContext(Dispatchers.IO) { Store.remapPaths(app, map) }
                    playlists = Store.playlists
                }
            }
            // Schnell-Sync: der PC fragt (oder antwortet auf unsere Frage)
            "fastsync" -> SyncActivity.fromPc(o)
            // Der PC hat „Synchronisieren“ gedrückt: Syncthing hier aufwecken und mitmachen
            "syncnow" -> viewModelScope.launch { SyncActivity.syncNow(peer = true) }
            // Sync mit Rückfrage: der PC fragt an / antwortet auf unsere Anfrage
            "syncask" -> SyncActivity.onAsk()
            "syncyes" -> SyncActivity.pcAnswer = true
            "syncno" -> SyncActivity.pcAnswer = false
            // Höranzahl vom PC (ohne Handy gehört): gleiche Lieder finden und dazurechnen
            "plays" -> {
                val arr = o.optJSONArray("items") ?: return null
                val all = Library.allTracks
                val byFile = all.groupBy { it.fileName.lowercase() }
                val add = HashMap<String, Int>()
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    val n = x.optInt("n"); if (n <= 0) continue
                    val cands = byFile[x.optString("f").lowercase()].orEmpty()
                    val t = cands.firstOrNull { it.size == x.optLong("s") } ?: cands.firstOrNull()
                        ?: all.firstOrNull { it.title.equals(x.optString("t"), true) && it.artist.equals(x.optString("a"), true) && kotlin.math.abs(it.durationMs - x.optLong("d")) < 4000 }
                        ?: continue
                    add[t.path] = (add[t.path] ?: 0) + n
                }
                Store.addPlays(app, add)
            }
            else -> return "Unbekannte Aktion"
        }
        return null
    }

    fun remoteEdit(o: org.json.JSONObject): String? {
        if (Jam.editLocked) return "Im Jam ist Bearbeiten gesperrt"
        val ids = o.optJSONArray("ids")?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
        val byId = Library.allTracks.associateBy { it.id }
        val list = ids.mapNotNull { byId[it] }
        if (list.isEmpty() && o.optString("op") != "artistCover") return "Lied nicht gefunden"
        val v = o.optString("value").trim()
        when (o.optString("op")) {
            "rename" -> { if (v.isEmpty()) return "Name fehlt"; quickRename(list[0], v) }
            "artist" -> { if (v.isEmpty()) return "Interpret fehlt"; assignTracks(list, v, move = o.optBoolean("move", true)) }
            "album" -> if (v.isEmpty()) dissolveAlbum(list) else renameAlbum(list, v)
            "genres" -> {
                // ohne „values“ = Automatisch (wie am Handy), leere Liste = bewusst keine Genres
                val g = o.optJSONArray("values")?.let { a -> List(a.length()) { a.optString(it) } }?.filter { it.isNotBlank() }
                Store.setTrackGenres(app, list.associate { it.path to g }); Genres.changed()
                message = "Genres gesetzt"
            }
            "block" -> blockTracks(list)
            "book" -> markBooks(list, true)
            "unbook" -> markBooks(list, false)
            "unblock" -> unblockTracks(list.map { it.path })
            "fav" -> list.forEach { toggleFavorite(it.path) }
            "cover" -> { if (v.isEmpty()) return "Bild fehlt"; setTrackCover(list, url = v) }
            else -> return "Unbekannt"
        }
        return null
    }

    /** Vorschlag gefällt nicht: kommt nach dieser Liste deutlich seltener (nicht nie) – und gleich weiter. */
    fun dislikeAuto() {
        val m = current ?: return
        if (!Autoplay.isAuto(m)) return
        val t = Library.trackOf(m) ?: return
        val src = contextOf(m) ?: "all"
        Store.setAutoDislike(app, src, t.path, true)
        next()
        message = "Kommt hier seltener"
        undo = { Store.setAutoDislike(app, src, t.path, false) }
    }

    /** Vorschlag in die Playlist übernehmen, aus der er kam (nochmal tippen = wieder raus). false = keine Playlist als Herkunft. */
    fun toggleInAutoSource(t: Track): Boolean {
        val p = autoSourcePlaylist ?: return false
        val inIt = Store.resolve(t.path) in p.trackPaths
        if (inIt) addToPlaylists(emptyList(), listOf(t), listOf(p.id)) else addToPlaylists(listOf(p.id), listOf(t))
        return true
    }

    fun shuffleFor(key: String): Boolean { modeVersion; return Store.modeOf(key).first }
    /** Zufall-Schalter einer Liste (Kontext wie beim Abspielen): an/aus – spielt NICHT los. */
    fun shuffleOn(context: String): Boolean = shuffleFor(modeKeyOf(context))
    fun toggleShuffleOf(context: String) = toggleShuffle(modeKeyOf(context))
    fun repeatFor(key: String): RepeatMode {
        modeVersion
        return repeatModeOf(Store.modeOf(key).second)
    }

    /** Gespeicherten Modus (Shuffle + Wiederholen) eines Kontexts auf den Player anwenden. */
    private fun applyMode(key: String) {
        val (s, saved) = Store.modeOf(key)
        // Hersteller-Playlist mit Vorschlägen: am Ende geht es mit Empfehlungen weiter statt von vorn
        val r = if (saved == 1 && Store.autoplay && Store.playlists.any { "p:" + it.id == key && it.owner.isNotBlank() && !it.audio }) 0 else saved
        shuffle = s
        controller?.repeatMode = when (r) { 1 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
        PlayOnce.on = r == 3
        if (r != 0) controller?.let { Autoplay.strip(it) }
    }

    /** Liste starten mit dem gespeicherten Modus ihres Kontexts (Bibliothek bzw. Playlist). */
    fun playContext(list: List<Track>, context: String) {
        applyMode(keyOf(context))
        // Hörbuch: beim Kapitel weiter, wo man aufgehört hat (die Stelle darin setzt die Wiedergabe)
        if (shuffle) playShuffled(list, context) else play(list, BookMarks.startIndex(context, list), context)
    }

    private fun isQueued(m: MediaItem) = QueueKeep.isQueued(m)

    private fun asQueued(m: MediaItem): MediaItem {
        return QueueKeep.flag(m)
    }

    /**
     * Spielt [list] ab Position [index]. Zufall wird hier selbst gemacht (nicht vom Player): bei jedem Start und
     * jedem Ein-/Ausschalten wird neu gemischt, und eingereihte Lieder bleiben immer direkt als Nächstes dran.
     */
    fun play(list: List<Track>, index: Int, context: String) {
        if (list.isEmpty()) return
        if (jamRemote) { Jam.playOwn(list, index.coerceIn(0, list.lastIndex)); return }
        History.started(context, list)
        applyMode(keyOf(context))
        startItems(list.map { Library.mediaItem(it, context) }, index.coerceIn(0, list.lastIndex))
    }

    private fun startItems(items: List<MediaItem>, index: Int) {
        val t = Library.trackOf(items[index])
        if (Store.skipSilence && t != null && !Trim.known(t)) {
            // Nur den Anfang schnell ausmessen (max. ~0,7 s), das Ende folgt im Hintergrund
            viewModelScope.launch {
                quickTrim(t)
                val fixed = items.toMutableList()
                fixed[index] = Library.reclip(items[index])
                doStart(fixed, index)
            }
        } else doStart(items, index)
    }

    /** Anfang schnell (mit Zeitlimit) bestimmen; vollständige Analyse (Ende) läuft danach im Hintergrund weiter. */
    private suspend fun quickTrim(t: Track) {
        val job = viewModelScope.async(Dispatchers.IO) { Trim.ensure(app, t, startOnly = true) }
        kotlinx.coroutines.withTimeoutOrNull(700) { job.await() }
        viewModelScope.launch(Dispatchers.IO) { job.join(); Trim.ensure(app, t) }
    }

    /** Das nächste Lied in der Warteschlange vorab ausmessen und mit Schnitt versehen. */
    private fun prefetchNext() {
        val c = controller ?: return
        if (!Store.skipSilence) return
        val i = c.nextMediaItemIndex
        if (i == C.INDEX_UNSET || i >= c.mediaItemCount) return
        val item = c.getMediaItemAt(i)
        val t = Library.trackOf(item) ?: return
        val want = Trim.clip(t)
        val have = item.clippingConfiguration
        val same = if (want == null) have.startPositionMs == 0L && have.endPositionMs == C.TIME_END_OF_SOURCE
                   else have.startPositionMs == want.first && have.endPositionMs == want.second
        if (Trim.known(t)) {
            if (!same) c.replaceMediaItem(i, Library.reclip(item))
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Trim.ensure(app, t) }
            val cc = controller ?: return@launch
            val j = cc.nextMediaItemIndex
            if (j != C.INDEX_UNSET && j < cc.mediaItemCount && cc.getMediaItemAt(j).mediaId == item.mediaId) {
                cc.replaceMediaItem(j, Library.reclip(cc.getMediaItemAt(j)))
            }
        }
    }

    private fun doStart(items: List<MediaItem>, index: Int) {
        val c = controller ?: return
        baseList = items
        c.shuffleModeEnabled = false
        if (shuffle) {
            val rest = items.filterIndexed { i, _ -> i != index }.shuffled()
            c.setMediaItems(listOf(items[index]) + QueueKeep.after(c) + rest, 0, 0L)
        } else {
            // von Hand Eingereihtes bleibt wie bei Spotify bestehen
            c.setMediaItems(QueueKeep.insert(items, index, QueueKeep.after(c)), index, 0L)
        }
        c.prepare()
        c.play()
    }

    fun playShuffled(list: List<Track>, context: String) {
        val c = controller ?: return
        if (list.isEmpty()) return
        if (jamRemote) { Jam.playOwn(list.shuffled(), 0); return }
        History.started(context, list)
        shuffle = true
        Store.setMode(app, keyOf(context), true, Store.modeOf(keyOf(context)).second); modeVersion++
        c.shuffleModeEnabled = false
        val items = list.map { Library.mediaItem(it, context) }
        baseList = items
        val sh = items.shuffled()
        val t0 = Library.trackOf(sh[0])
        if (Store.skipSilence && t0 != null && !Trim.known(t0)) {
            viewModelScope.launch {
                quickTrim(t0)
                val fixed = sh.toMutableList()
                fixed[0] = Library.reclip(sh[0])
                c.setMediaItems(listOf(fixed[0]) + QueueKeep.after(c) + fixed.drop(1), 0, 0L); c.prepare(); c.play()
            }
        } else {
            c.setMediaItems(listOf(sh[0]) + QueueKeep.after(c) + sh.drop(1), 0, 0L); c.prepare(); c.play()
        }
    }

    /** Aktuelle Abspielposition, direkt vom Player (für ruckelfreie Anzeige, jedes Bild neu abgefragt). */
    fun livePositionMs(): Long = if (jamRemote) Jam.estimatedPosition()
        else if (Devices.outIsRemote) Devices.estimatedItemPos()
        else controller?.currentPosition ?: positionMs

    fun togglePlay() {
        val c = controller ?: return
        if (jamRemote) { Jam.cmd(if (isPlaying) "pause" else "play"); isPlaying = !isPlaying; return }
        if (Devices.outIsRemote) { Devices.setPlaying(!Devices.virtualPlaying); isPlaying = Devices.virtualPlaying; return }
        if (c.isPlaying) { c.pause(); return }
        // Nach einer Unterbrechung (Anruf, Video in einer anderen App) neu anstoßen, damit es sicher weitergeht
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playWhenReady) c.pause()
        c.play()
    }

    fun next() {
        if (jamRemote) { Jam.cmd("next"); return }
        val c = controller ?: return
        if (c.mediaItemCount == 0 || c.currentMediaItemIndex < 0) return
        when (repeatFor(keyOf(playingContext))) {
            RepeatMode.One -> {
                c.seekTo(c.currentMediaItemIndex, 0L)
                c.play()
            }
            else -> {
                if (c.hasNextMediaItem()) c.seekToNextMediaItem()
                else {
                    c.pause()
                    if (c.currentMediaItemIndex >= 0) c.seekTo(c.currentMediaItemIndex, 0L)
                    positionMs = 0L
                }
            }
        }
    }
    /** Swipe ist ein echter Trackwechsel und darf nicht wie der Zurück-Button zum Songanfang springen. */
    fun previousFromSwipe() { if (jamRemote) Jam.cmd("prev") else controller?.seekToPreviousMediaItem() }
    fun previous() {
        if (jamRemote) { Jam.cmd("prev"); return }
        val c = controller ?: return
        // „Lied wiederholen“: auch Zurück spielt dasselbe Lied von vorn
        if (repeatFor(keyOf(playingContext)) == RepeatMode.One) { c.seekTo(0); c.play(); return }
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
    }

    fun seekTo(ms: Long) {
        if (jamRemote) { Jam.seekAbs(ms); positionMs = ms; return }
        controller?.seekTo(ms)
        positionMs = ms
    }

    private fun isLive(key: String): Boolean {
        val c = controller
        return c == null || c.mediaItemCount == 0 || keyOf(playingContext) == key
    }

    /** Shuffle umschalten. [key] = Kontext einer Playlist-Seite; ohne Angabe gilt das, was gerade läuft. */
    fun toggleShuffle(key: String? = null) {
        if (jamRemote && key == null) { Jam.cmd("shuffle"); return }
        // Bei Vorschlägen gibt es keinen Zufall (sie sind schon gemischt)
        if (key == null && autoMode) return
        val c = controller ?: return
        val k = key ?: keyOf(playingContext)
        val on = !Store.modeOf(k).first
        Store.setMode(app, k, on, Store.modeOf(k).second)
        modeVersion++
        message = if (on) "Shuffle an" else "Shuffle aus"
        if (!isLive(k)) return
        shuffle = on
        c.shuffleModeEnabled = false
        val cur = c.currentMediaItemIndex
        if (cur < 0 || c.mediaItemCount == 0) return
        // Das laufende Lied und direkt Eingereihtes („Als Nächstes“) bleiben immer, wo sie sind
        val count = c.mediaItemCount
        val from = (cur + 1 + queuedCount).coerceAtMost(count)
        val head = (0 until cur).map { c.getMediaItemAt(it) }
        val tail = (from until count).map { c.getMediaItemAt(it) }
        if (on) {
            // Alles andere neu mischen – auch Lieder, die in der Liste vor dem laufenden standen
            val pool = (head + tail).shuffled()
            if (pool.isEmpty()) return
            c.replaceMediaItems(from, count, pool)
            if (head.isNotEmpty()) c.removeMediaItems(0, cur)
        } else {
            // Zurück zur Reihenfolge der Liste, ausgehend vom laufenden Lied: davor, was davor stand, danach, was danach kommt
            val curId = c.currentMediaItem?.mediaId
            val pos = baseList.indexOfFirst { it.mediaId == curId }
            if (pos < 0) return
            // vorhandene Einträge nehmen (mit ihrem Stille-Schnitt); Lieder können mehrfach vorkommen
            val left = LinkedHashMap<String, ArrayDeque<MediaItem>>()
            for (m in head + tail) left.getOrPut(m.mediaId) { ArrayDeque() }.addLast(m)
            fun take(b: MediaItem): MediaItem? = left[b.mediaId]?.removeFirstOrNull()
            val before = baseList.take(pos).mapNotNull { take(it) }
            val after = baseList.drop(pos + 1).mapNotNull { take(it) }
            // Was nicht aus der Liste stammt (z. B. später eingereiht und schon gespielt), kommt hinten dran
            val rest = left.values.flatten()
            // erst hinten, dann vorne ersetzen (so verschieben sich die Positionen nicht dazwischen)
            c.replaceMediaItems(from, count, after + rest)
            c.replaceMediaItems(0, cur, before)
        }
    }

    fun cycleRepeat(key: String? = null) {
        if (jamRemote && key == null) { Jam.cmd("repeat"); return }
        // Bei Vorschlägen gibt es kein Wiederholen (an dieser Stelle steht „+ zur Liste“)
        if (key == null && autoMode) return
        val c = controller ?: return
        val k = key ?: keyOf(playingContext)
        val (s, r) = Store.modeOf(k)
        // Aus → Liste wiederholen → Lied wiederholen → Nur dieses Lied → Aus
        val next = (r + 1) % 4
        Store.setMode(app, k, s, next)
        modeVersion++
        if (isLive(k)) {
            c.repeatMode = when (next) {
                1 -> Player.REPEAT_MODE_ALL
                2 -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            PlayOnce.on = next == 3
            // Wiederholen/„Nur dieses Lied“: schon angehängte Vorschläge raus, sonst liefen sie mit (Aus → wieder anhängen macht der Dienst)
            if (next != 0) Autoplay.strip(c)
            repeat = repeatModeOf(next)
            message = when (next) { 1 -> "Liste wiederholen"; 2 -> "Lied wiederholen"; 3 -> "Nur dieses Lied – danach Stopp"; else -> "Wiederholen aus" }
        }
    }

    /** Bibliothek neu einlesen (z. B. wenn die App wieder in den Vordergrund kommt oder man nach unten zieht). */
    fun refresh() { if (!loading) { blockTick++; reindex() } }

    /** Ziehen zum Aktualisieren: alles neu – Bibliothek, neue Lieder im Sync-Ordner, Playlists vom PC, gemeinsame Daten, Stand von Sync und Eingang. */
    fun refreshAll() {
        if (loading) return
        blockTick++
        reindex()
        viewModelScope.launch {
            if (Store.syncMode == 1) {
                indexSyncFolder()
                importPlaylistFiles()
                val ch = withContext(Dispatchers.IO) { try { SharedData.sync(app) } catch (e: Exception) { false } }
                if (ch) { playlists = Store.playlists; refreshFromLibrary() }
                SyncActivity.refreshInbox()
            }
            withContext(Dispatchers.IO) { SyncActivity.checkAvail() }
            message = "Aktualisiert"
        }
    }

    /** Syncthing-Ordner: neue/gelöschte Dateien in der Medien-Datenbank nachmelden, dann Bibliothek neu laden. */
    @Volatile private var indexing = false
    fun indexSyncFolder() {
        if (Store.syncMode != 1 || indexing) return
        indexing = true
        SyncActivity.step = "Neue Lieder suchen …"
        viewModelScope.launch {
            var (n, g) = withContext(Dispatchers.IO) { Library.ensureLoaded(app); Library.indexFolder(app, PlaylistFiles.root()) { done, total -> SyncActivity.step = "Neue Lieder einlesen … $done von $total" } }
            if (n > 0 || g > 0) {
                SyncActivity.step = "Bibliothek aktualisieren …"
                withContext(Dispatchers.IO) { Library.load(app) }
                refreshFromLibrary()
                val bad = withContext(Dispatchers.IO) { Library.dropUnindexable() }
                if (bad > 0) SyncActivity.note("$bad Dateien im Sync-Ordner nicht einlesbar – verworfen, werden nicht mehr als neu gemeldet")
                n -= bad
                val msg = listOfNotNull(if (n > 0) "$n neue Lieder vom PC" else null, if (g > 0) "$g entfernt" else null).joinToString(" · ")
                // Antippen öffnet „Neue Lieder“ – dort stehen die Lieder einzeln
                if (n > 0) linked(msg, "new") else if (msg.isNotBlank()) message = msg
                importPlaylistFiles()
            }
            val s = SyncActivity.st
            SyncActivity.result = "Fertig ${SyncActivity.clock()}: " + listOfNotNull(
                if (n > 0) "$n neue Lieder" else "keine neuen Lieder",
                if (g > 0) "$g entfernt" else null,
                when { s == null -> null; !s.connected -> "PC nicht verbunden"; s.percent < 100 -> "es kommen noch Lieder (${s.percent} %)"; else -> "gleicher Stand wie der PC" }
            ).joinToString(" · ")
            SyncActivity.note(if (n > 0 || g > 0) "Bibliothek: $n neue Lieder, $g entfernt" else "Bibliothek: nichts Neues")
            SyncActivity.step = null
            indexing = false
        }
    }

    /** Syncthing-Modus: am PC geänderte Playlist-Dateien übernehmen (beim Start und wenn die App wieder nach vorn kommt). */
    fun importPlaylistFiles() {
        if (Store.syncMode != 1) return
        viewModelScope.launch {
            // erst Änderungen vom PC holen, dann eigene Playlists (auch neue) als Dateien schreiben
            val changed = withContext(Dispatchers.IO) { Library.ensureLoaded(app); val c = PlaylistFiles.importChanged(app); PlaylistFiles.exportAll(app); c }
            if (changed) { playlists = Store.playlists; favoritePaths = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.toHashSet() ?: emptySet(); message = "Playlists aktualisiert"; TransferLog.add("Playlist-Änderungen übernommen", 1) }
        }
    }

    // ---------- Warteschlange ----------

    private fun itemsOf(list: List<Track>) = list.map { asQueued(Library.mediaItem(it, "q")) }

    /** Direkt nach dem aktuellen Lied (vor schon eingereihten). */
    fun playNext(list: List<Track>) {
        if (jamRemote) { Jam.addOwn(list); return }
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(list, 0, "q"); return }
        c.addMediaItems(c.currentMediaItemIndex + 1, itemsOf(list))
        message = "Als Nächstes eingereiht"
    }

    /** Hinten an die Warteschlange: nach dem aktuellen Lied und nach allem, was schon eingereiht ist. */
    fun addToQueue(list: List<Track>) {
        if (jamRemote) { Jam.addOwn(list); return }
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(list, 0, "q"); return }
        c.addMediaItems(c.currentMediaItemIndex + 1 + queuedCount, itemsOf(list))
        message = "Zur Warteschlange hinzugefügt"
    }

    fun removeFromQueue(index: Int) {
        if (jamRemote) { Jam.queueCmd("remove", index - currentIndex, 0, queue.getOrNull(index)); return }
        controller?.removeMediaItem(index)
    }

    fun moveInQueue(from: Int, to: Int) {
        if (jamRemote) { Jam.queueCmd("move", from - currentIndex, to - currentIndex, queue.getOrNull(from)); return }
        val c = controller ?: return
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun jumpTo(index: Int) {
        if (jamRemote) { Jam.queueCmd("jump", index - currentIndex, 0, queue.getOrNull(index)); return }
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun clearQueue() {
        // Im Jam als Gast: Player wegwischen = Jam verlassen
        if (jamRemote) { if (Jam.role == Jam.Role.Guest) Jam.leave() else Jam.cmd("pause"); return }
        QueueKeep.clear(app)
        controller?.let { it.stop(); it.clearMediaItems() }
    }

    // ---------- Jam ----------

    /**
     * Im Jam ist Bearbeiten gesperrt (Dateien, Tags, Cover, Interpreten, Sperren, Löschen, Angleichen, Papierkorb),
     * damit sich nichts unvorhergesehen ändert, während andere zuhören. Ausnahme: Developer Option, die ALLE an haben.
     */
    val jamEditLocked: Boolean get() = Jam.editLocked

    private fun editLocked(): Boolean {
        if (!Jam.editLocked) return false
        message = "Im Jam ist Bearbeiten gesperrt"
        return true
    }

    /** Gast-Anzeige: Einträge je Lied zwischenspeichern, damit sich Cover und Anzeige nicht ständig neu aufbauen. */
    private val jamItems = HashMap<String, MediaItem>()
    private fun jamItem(e: JamEntry): MediaItem = jamItems.getOrPut(e.key) { Jam.displayItem(e) }

    /** Player-Anzeige aus dem Stand des Hosts (Titel, Position, Pause, Warteschlange, Shuffle/Wiederholen). */
    private fun syncFromJam(s: JamState?) {
        if (jamItems.size > 300) jamItems.clear()
        val cur = s?.current?.let { jamItem(it) }
        current = cur
        isPlaying = s?.playing == true && cur != null
        positionMs = Jam.estimatedPosition()
        durationMs = s?.current?.durationMs ?: 0L
        shuffle = s?.shuffle == true
        repeat = when (s?.repeat) { Player.REPEAT_MODE_ALL -> RepeatMode.All; Player.REPEAT_MODE_ONE -> RepeatMode.One; 3 -> RepeatMode.Once; else -> RepeatMode.Off }
        val next = s?.upcoming.orEmpty().map { jamItem(it) }
        queue = listOfNotNull(cur) + next
        currentIndex = 0
        nextItem = next.firstOrNull()
        prevItem = null
        queuedCount = 0
    }

    /**
     * Im Jam, aber dieses Handy ist nicht die gemeinsame Ausgabe: Der Player zeigt, was dort läuft,
     * und alle Bedienung geht dorthin. Ist dieses Handy die Ausgabe, läuft alles wie gewohnt hier.
     */
    private val jamRemote: Boolean get() = Jam.active && !Jam.isSpeaker

    /** Als Host: Befehle der Gäste laufen über dieselben Funktionen wie die eigene Bedienung. */
    private val jamHost = object : JamHost {
        override fun jamToggle() = togglePlay()
        override fun jamNext() = next()
        override fun jamPrevious() = previous()
        override fun jamSeek(ms: Long) = seekTo(ms)
        override fun jamPlay(items: List<MediaItem>, index: Int) {
            applyMode("all")
            startItems(items, index.coerceIn(0, items.lastIndex))
        }
        override fun jamAdd(items: List<MediaItem>) {
            val c = controller ?: return
            if (c.mediaItemCount == 0) { doStart(items, 0); return }
            c.addMediaItems(c.currentMediaItemIndex + 1 + queuedCount, items.map { asQueued(it) })
        }
        override fun jamLoad(items: List<MediaItem>, index: Int, posMs: Long, play: Boolean) {
            val c = controller ?: return
            applyMode("all")
            baseList = items
            c.shuffleModeEnabled = false
            c.setMediaItems(items, index.coerceIn(0, items.lastIndex), posMs)
            c.prepare()
            c.playWhenReady = play
        }
        override fun jamShuffle() = toggleShuffle()
        override fun jamRepeat() = cycleRepeat()
        override val jamShuffleOn: Boolean get() = shuffle
    }

    // ---------- Von außen geöffnete Dateien („Öffnen mit“) ----------

    private var pendingExternal: android.net.Uri? = null
    private var pendingSearch: String? = null
    /** true = Vollbild-Player öffnen (wird von der Oberfläche zurückgesetzt). */
    var openPlayerRequest by mutableStateOf(false)

    /**
     * Spielt genau diese eine Datei. Liegt sie in der Bibliothek, läuft der Bibliothekstitel (mit Herz, Playlist usw.),
     * sonst ein Fremdtitel, der nirgends gespeichert wird. Die bisherige Warteschlange wird ersetzt.
     */
    /** Sprachbefehl abspielen („Spiel …“). */
    fun playVoice(r: Voice.Result) {
        if (jamRemote || Jam.active) { message = "Im Jam geht Sprachsteuerung nicht"; return }
        if (r.shuffle) playShuffled(r.tracks, r.context) else play(r.tracks, r.start, r.context)
        message = "Spielt: ${r.label}"
    }

    /** „Spiele … mit Musikplayer“ von Google bzw. dem Assistant (MEDIA_PLAY_FROM_SEARCH). */
    fun playFromSearch(query: String?) {
        if (controller == null) { pendingSearch = query ?: ""; return }
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { Library.ensureLoaded(app); Voice.resolve(query) }
            if (r == null) message = "Nichts gefunden für „${query.orEmpty()}“" else playVoice(r)
        }
    }

    fun playExternal(uri: android.net.Uri) {
        if (controller == null) { pendingExternal = uri; return }
        // Eine Datei von außen lässt sich im Jam nicht mit den anderen teilen
        if (Jam.active) { message = "Während eines Jams lassen sich Dateien von außen nicht abspielen"; return }
        viewModelScope.launch {
            val item = try { withContext(Dispatchers.IO) { External.itemFor(app, uri) } } catch (e: Exception) { null }
            if (item == null) { message = "Datei kann nicht geöffnet werden"; return@launch }
            applyMode(External.CONTEXT)
            if (Library.trackOf(item) != null) startItems(listOf(item), 0) else doStart(listOf(item), 0)
            openPlayerRequest = true
        }
    }

    // ---------- Playlists (nur in der App, keine Dateikopien) ----------

    private fun syncPlaylists() {
        // Syncthing-Modus: Playlists auch als Dateien in den gemeinsamen Ordner (im Hintergrund)
        if (Store.syncMode == 1) viewModelScope.launch(Dispatchers.IO) { PlaylistFiles.exportAll(app) }
        playlists = Store.playlists
        favoritePaths = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.toHashSet() ?: emptySet()
    }

    fun isFavorite(path: String) = Store.resolve(path) in favoritePaths

    /** Herz an/aus für ein Lied (Lieblingssongs). */
    fun toggleFavorite(path: String) {
        val now = Store.toggleFavorite(app, path)
        syncPlaylists()
        linkLabel = null; linkTarget = null
        if (now) linked("Zu Lieblingssongs hinzugefügt", "pl:$FAV_ID") else message = "Aus Lieblingssongs entfernt"
    }

    // ---------- Dateinamen übernehmen / umbenennen (immer erst nach Bestätigung in der Oberfläche) ----------

    /** Aufräumen › Namen: Dateiname weicht ab, die App zeigt einen anderen Interpreten als die Datei, oder es gibt einen Interpreten-Vorschlag. */
    fun renameCandidates(): List<Track> = Library.renameCandidates().let { names ->
        val have = names.map { it.path }.toHashSet()
        names + Library.tracks.filter { it.path !in have && (it.artistProposal != null || (!it.manual && it.idNote.isNotEmpty() && it.artist != it.tagArtist)) }
    }

    /**
     * Aufräumen › Namen übernehmen: Dateinamen umbenennen und – wo die App einen anderen Interpreten erkannt hat – diesen fest zuordnen
     * (dann hängt er nicht mehr an der Erkennung). [items]: Lied, neuer Dateiname (ohne Endung), Interpret (null = unverändert).
     */
    fun acceptNames(items: List<Triple<Track, String, String?>>) { if (editLocked()) return
        if (items.isEmpty() || busy != null) return
        val withArtist = items.filter { it.third != null }
        val renames = items.filter { it.first.fileName.substringBeforeLast('.') != it.second }.map { it.first to it.second }
        // Bei vielen Liedern dauert das: Fortschritt zeigen und die Bedienung sperren, bis alles fertig ist
        val title = if (renames.isEmpty()) "Interpreten übernehmen" else "Namen übernehmen"
        busy = Busy(title, "Wird vorbereitet …", 0, items.size)
        undo = null
        val t0 = System.currentTimeMillis()
        viewModelScope.launch {
            val r = try {
                withContext(Dispatchers.IO) {
                    if (withArtist.isNotEmpty()) {
                        busyStep(title, "Interpreten werden gespeichert …", 0, withArtist.size)
                        Store.setTrackArtistsMany(app, withArtist.associate { it.first.path to it.third!! })
                        AppLog.i("Aufräumen", "${withArtist.size} Interpreten übernommen")
                    }
                    val res = if (renames.isEmpty()) null else Library.renameFiles(app, renames) { step, d, n -> busyStep(title, step, d, n) }
                    busyStep(title, "Bibliothek wird neu eingelesen …")
                    Library.load(app)
                    Store.flush(app)
                    res
                }
            } catch (e: Exception) {
                AppLog.e("Aufräumen", "Namen übernehmen fehlgeschlagen", e); null
            }
            busyStep(title, "Ansicht wird aktualisiert …")
            refreshFromLibrary()
            if (dupes != null) dupes = withContext(Dispatchers.Default) { Dupes.find(Library.tracks) }
            busy = null
            AppLog.i("Aufräumen", "${items.size} übernommen in ${(System.currentTimeMillis() - t0) / 1000} s")
            message = when {
                r == null -> if (withArtist.size == 1) "Interpret übernommen" else "${withArtist.size} Interpreten übernommen"
                else -> (if (r.renamed == 1 && r.failed == 0) "Dateiname geändert" else "${r.renamed} Dateien umbenannt") +
                    (if (withArtist.isNotEmpty()) ", ${withArtist.size} Interpreten" else "") + (if (r.failed > 0) ", ${r.failed} fehlgeschlagen" else "")
            }
        }
    }

    fun renameFiles(items: List<Pair<Track, String>>) { if (editLocked()) return;
        undo = null
        if (items.isEmpty()) return
        loading = true
        // viele auf einmal: Fortschritt zeigen und Bedienung sperren
        val big = items.size >= 30 && busy == null
        if (big) busy = Busy("Dateien umbenennen", "Wird vorbereitet …", 0, items.size)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                val res = Library.renameFiles(app, items, if (big) ({ s, d, n -> busyStep("Dateien umbenennen", s, d, n) }) else null)
                if (big) busyStep("Dateien umbenennen", "Bibliothek wird neu eingelesen …")
                Library.load(app)
                res
            }
            refreshFromLibrary()
            if (dupes != null) dupes = withContext(Dispatchers.Default) { Dupes.find(Library.tracks) }
            if (big) busy = null
            loading = false
            message = when {
                r.renamed == 0 && r.taken > 0 && r.failed == 0 -> "Name schon vergeben"
                else -> (if (r.renamed == 1 && r.failed == 0 && r.taken == 0) "Dateiname geändert" else "${r.renamed} Dateien umbenannt") +
                    (if (r.taken > 0) ", ${r.taken}× Name schon vergeben" else "") + (if (r.failed > 0) ", ${r.failed} fehlgeschlagen" else "")
            }
        }
    }

    /** Schnell-Umbenennen aus dem Player: mit Meldung und „Rückgängig“. */
    fun quickRename(t: Track, newBase: String) { if (editLocked()) return;
        val oldBase = t.fileName.substringBeforeLast('.')
        val ext = t.fileName.substringAfterLast('.', "")
        val wantMove = Store.quickMove && t.artist != UNKNOWN_ARTIST && !Library.inArtistTree(t)
        viewModelScope.launch {
            var movedTo: String? = null
            val r = withContext(Dispatchers.IO) {
                val res = Library.renameFiles(app, listOf(t to newBase))
                // tatsächlicher neuer Pfad (bei gleichem Namen im Ordner mit Hausstempel „~2“)
                val expected = res.map[t.path]
                if (expected != null && wantMove) {
                    val cur = t.copy(path = expected)
                    Library.sortIntoArtistFolders(app, listOf(cur)).map[expected]?.let { movedTo = it }
                }
                Library.load(app)
                res
            }
            refreshFromLibrary()
            if (dupes != null) dupes = withContext(Dispatchers.Default) { Dupes.find(Library.tracks) }
            if (r.renamed == 0) { message = if (r.taken > 0) "Name schon vergeben" else "Umbenennen fehlgeschlagen"; return@launch }
            val nu = Library.tracks.firstOrNull { it.path == (movedTo ?: r.map[t.path]) }
            message = if (movedTo != null) "Dateiname geändert, in Interpreten-Ordner verschoben" else "Dateiname geändert"
            // Rückgängig stellt nur den Namen wieder her (Verschieben bleibt)
            if (nu != null) undo = { renameFiles(listOf(nu to oldBase)) }
        }
    }

    fun createPlaylist(name: String, firstTracks: List<Track> = emptyList(), audio: Boolean = false): String? {
        if (name.isBlank()) return null
        val p = Store.createPlaylist(app, name, audio)
        if (firstTracks.isNotEmpty()) Store.addToPlaylist(app, p.id, firstTracks.map { it.path })
        syncPlaylists()
        return p.id
    }

    /** Reihenfolge: Lieblingssongs, fixierte, dann zuletzt Hinzugefügtes. */
    fun orderedPlaylists(): List<Playlist> = Store.ordered(playlists).filter { it.owner.isBlank() || it.saved }

    /** Playlist-Reiter: Lieblingssongs, fixierte, dann die am häufigsten gehörten. */
    fun playlistsByUse(): List<Playlist> = Store.orderedByUse(playlists).filter { it.owner.isBlank() || it.saved }

    /** Hersteller, die es schon gibt (als Vorschlag beim Festlegen). */
    fun owners(): List<String> = playlists.map { it.owner }.filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }

    /** Hersteller-Playlist: nur in der Suche zu finden. Leer = wieder eine eigene Playlist. */
    fun setOwner(id: String, owner: String) {
        Store.setOwner(app, id, owner)
        syncPlaylists()
        message = if (owner.isBlank()) "Jetzt wieder unter deinen Playlists" else "Hersteller: ${owner.trim()} – nur noch in der Suche zu finden"
    }

    /** „+“ bei einer Hersteller-Playlist: in deine Playlists übernehmen / wieder entfernen (dieselbe Playlist, keine Kopie). */
    fun setSaved(id: String, saved: Boolean) {
        Store.setSaved(app, id, saved)
        syncPlaylists()
        message = if (saved) "Zu deinen Playlists hinzugefügt" else "Aus deinen Playlists entfernt"
    }

    /** Playlist ⇄ Hörbuch/Podcast umschalten. */
    fun setAudio(id: String, audio: Boolean) {
        Store.setAudio(app, id, audio)
        syncPlaylists()
        message = if (audio) "Zu Hörbuch/Podcast umgewandelt" else "Zu Playlist umgewandelt"
    }

    fun showPlaylistsAsGrid(grid: Boolean, audio: Boolean = false) {
        Store.setPlaylistGrid(app, grid, audio)
        if (audio) audiobookGrid = grid else playlistGrid = grid
    }

    fun setPinned(id: String, pinned: Boolean) {
        Store.setPinned(app, id, pinned)
        syncPlaylists()
        message = if (pinned) "Playlist fixiert" else "Fixierung gelöst"
    }

    fun editPlaylist(id: String, name: String, description: String) {
        Store.editPlaylist(app, id, name, description)
        syncPlaylists()
    }

    /** Eigenes Bild für eine Playlist: wird verkleinert, quadratisch zugeschnitten und in der App gespeichert. */
    private fun fetchBytes(uri: android.net.Uri?, url: String?): ByteArray? = try {
        if (uri != null) app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        else if (url != null) {
            val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Musikplayer")
            try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
        } else null
    } catch (e: Exception) { null }

    /** Bild mittig quadratisch zuschneiden, auf höchstens 600 px verkleinern. */
    private fun squareBitmap(bytes: ByteArray): android.graphics.Bitmap? = try {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= 800 && o.outHeight / (sample * 2) >= 800) sample *= 2
        val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        if (bmp == null) null else {
            val side = minOf(bmp.width, bmp.height)
            val sq = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            android.graphics.Bitmap.createScaledBitmap(sq, minOf(side, 600), minOf(side, 600), true)
        }
    } catch (e: Exception) { null }

    /** Playlist-Cover aus Galerie-Bild (uri) oder Web-Bild (url). */
    fun setCover(id: String, uri: android.net.Uri? = null, url: String? = null) { if (editLocked()) return;
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val out = fetchBytes(uri, url)?.let { squareBitmap(it) } ?: return@withContext false
                try {
                    val dir = java.io.File(app.filesDir, "covers").also { it.mkdirs() }
                    java.io.File(dir, "$id.jpg").outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                    true
                } catch (e: Exception) { false }
            }
            if (ok) { Store.setCoverStamp(app, id, System.currentTimeMillis()); syncPlaylists() } else message = "Bild konnte nicht geladen werden"
        }
    }

    /** Eigenes, unabhängiges Interpret-Cover speichern oder zurücksetzen. */
    fun setArtistCover(artist: String, uri: android.net.Uri? = null, url: String? = null, reset: Boolean = false) { if (editLocked()) return;
        viewModelScope.launch {
            if (reset) {
                val old = Store.artistCovers[artist]
                old?.let { java.io.File(java.io.File(app.filesDir, "artistcovers"), it).delete() }
                Store.setArtistCover(app, artist, null)
                Art.invalidate()
                message = "Interpreten-Cover zurückgesetzt"
                return@launch
            }
            val filename = withContext(Dispatchers.IO) {
                val bmp = fetchBytes(uri, url)?.let { squareBitmap(it) } ?: return@withContext null
                try {
                    val dir = java.io.File(app.filesDir, "artistcovers").also { it.mkdirs() }
                    val n = java.util.UUID.randomUUID().toString() + ".jpg"
                    java.io.File(dir, n).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                    n
                } catch (e: Exception) { null }
            }
            if (filename != null) {
                Store.artistCovers[artist]?.let { java.io.File(java.io.File(app.filesDir, "artistcovers"), it).delete() }
                Store.setArtistCover(app, artist, filename)
                Art.invalidate()
                message = "Interpreten-Cover gesetzt"
            } else message = "Bild konnte nicht geladen werden"
        }
    }

    /** Eigenes Cover für Lieder (auch ganze Alben): Galerie-Bild, Web-Bild oder (beides null) zurücksetzen. */
    fun setTrackCover(tracks: List<Track>, uri: android.net.Uri? = null, url: String? = null) { if (editLocked()) return;
        val paths = tracks.map { it.path }
        viewModelScope.launch {
            if (uri == null && url == null) {
                Store.setTrackCover(app, paths, null)
                Art.invalidate()
                message = "Cover zurückgesetzt"
                return@launch
            }
            val name = withContext(Dispatchers.IO) {
                val out = fetchBytes(uri, url)?.let { squareBitmap(it) } ?: return@withContext null
                try {
                    val dir = java.io.File(app.filesDir, "trackcovers").also { it.mkdirs() }
                    val n = java.util.UUID.randomUUID().toString() + ".jpg"
                    java.io.File(dir, n).outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                    n
                } catch (e: Exception) { null }
            }
            if (name != null) {
                Store.setTrackCover(app, paths, name)
                Art.invalidate()
                message = "Cover gesetzt"
            } else message = "Bild konnte nicht geladen werden"
        }
    }

    fun hasOwnCover(tracks: List<Track>) = tracks.any { it.path in Store.trackCovers }

    fun removeCover(id: String) { if (editLocked()) return;
        java.io.File(java.io.File(app.filesDir, "covers"), "$id.jpg").delete()
        Store.setCoverStamp(app, id, 0L)
        syncPlaylists()
    }

    /** Kontext der laufenden Wiedergabe, z. B. „p:<Playlist-ID>“ (für die Markierung „diese Playlist läuft“). */
    val playingContext: String? get() = contextOf(current)

    /** Hörbuch von vorne (Stand vergessen). */
    fun restartBook(p: Playlist) {
        BookMarks.clear(app, p.id)
        val list = playlistTracks(p.id)
        if (list.isEmpty()) return
        play(list, 0, "p:${p.id}")
    }

    fun playPlaylist(p: Playlist) {
        val list = playlistTracks(p.id)
        if (list.isEmpty()) { message = "Die Playlist ist leer"; return }
        playContext(list, "p:${p.id}")
    }

    /** Spielt die Playlist, oder Pause/Weiter, wenn sie gerade läuft. */
    fun togglePlaylistPlay(p: Playlist) {
        if (playingContext == "p:${p.id}") togglePlay() else playPlaylist(p)
    }

    /** Fügt Lieder zu mehreren Playlists hinzu (Doppelte werden übersprungen) und meldet das Ergebnis. */
    /** Auswahl „Zu Playlist“ von außen öffnen (z. B. alle Lieder einer Playlist in eine andere). */
    var pickerRequest by mutableStateOf<List<Track>?>(null)

    /** Wird erhöht, wenn eine Aktion aus einem Dialog (Playlist, Löschen, Interpret, Cover, Angleichen) wirklich
     *  ausgeführt wurde. Offene Auswahlen heben sich erst dann auf – „Abbrechen“ lässt die Auswahl stehen. */
    var selectionDoneTick by mutableIntStateOf(0)
        private set
    fun selectionDone() { selectionDoneTick++ }

    /** Tippen auf die „hinzugefügt“-Meldung öffnet diese Playlist. */
    var linkLabel: String? = null
    /** "pl:<id>" = Playlist öffnen, "blocked" = Sperrliste in den Einstellungen. */
    var linkTarget: String? = null
    var navRequest by mutableStateOf<String?>(null)
    var settingsPageRequest by mutableStateOf<String?>(null)
    /** Reiter von außen wechseln (z. B. aus der Bibliothek zu „Neue Lieder“ und zurück). */
    var wantTab by mutableStateOf<Int?>(null)
    /** Jam-Seite öffnen (aus Optionen oder einem Aktionsmenü – Jam ist kein eigener Reiter mehr). */
    var jamRequest by mutableStateOf(false)
    /** „Neue Lieder“ wurde aus der Bibliothek geöffnet – Zurück führt wieder dorthin. */
    var newFromLibrary = false
    fun openNewSongs() { newFromLibrary = true; settingsPageRequest = "new"; wantTab = 4 }
    private fun linked(msg: String, target: String) { linkLabel = msg; linkTarget = target; message = msg }

    fun addToPlaylists(ids: List<String>, list: List<Track>, removeIds: List<String> = emptyList()) {
        val pathSet = list.map { Store.resolve(it.path) }.toHashSet()
        var removed = 0
        for (id in removeIds) {
            val p = Store.playlists.firstOrNull { it.id == id } ?: continue
            val idx = p.trackPaths.withIndex().filter { it.value in pathSet }.map { it.index }
            Store.removeFromPlaylistAt(app, id, idx); removed += idx.size
        }
        var added = 0
        for (id in ids) {
            val before = Store.playlists.firstOrNull { it.id == id }?.trackPaths?.size ?: 0
            Store.addToPlaylist(app, id, list.map { it.path }, true)
            added += (Store.playlists.firstOrNull { it.id == id }?.trackPaths?.size ?: 0) - before
        }
        syncPlaylists()
        val names = ids.mapNotNull { id -> Store.playlists.firstOrNull { it.id == id }?.name }
        linkLabel = null; linkTarget = null
        val msg = when {
            added == 0 && removed > 0 -> if (removeIds.size == 1) "Aus „${Store.playlists.firstOrNull { it.id == removeIds[0] }?.name.orEmpty()}“ entfernt" else "Aus ${removeIds.size} Playlists entfernt"
            added == 0 -> "Schon in der Playlist"
            names.size == 1 -> "Zu „${names[0]}“ hinzugefügt" + if (removed > 0) " (und woanders entfernt)" else ""
            else -> "Zu ${names.size} Playlists hinzugefügt" + if (removed > 0) " (und woanders entfernt)" else ""
        }
        val tid = ids.firstOrNull { id -> Store.playlists.any { it.id == id } }
        if (added > 0 && names.size == 1 && tid != null) linked(msg, "pl:$tid") else message = msg
    }

    fun renamePlaylist(id: String, name: String) {
        if (name.isBlank()) return
        Store.renamePlaylist(app, id, name)
        syncPlaylists()
    }

    fun deletePlaylist(id: String) {
        java.io.File(java.io.File(app.filesDir, "covers"), "$id.jpg").delete()
        // Datei mit entfernen – sonst kommt die Playlist beim nächsten Einlesen als „vom PC übernommen“ zurück
        Store.playlists.firstOrNull { it.id == id }?.let { PlaylistFiles.remove(it); if (id != FAV_ID) Store.markPlaylistDeleted(app, id, it.name) }
        Store.deletePlaylist(app, id)
        syncPlaylists()
    }

    /** Lieder aus [list], die schon in der Playlist [id] sind (für die Warnung vor Doppelten). */
    fun alreadyIn(id: String, list: List<Track>): List<Track> {
        val have = Store.playlists.firstOrNull { it.id == id }?.trackPaths?.toHashSet() ?: return emptyList()
        return list.filter { it.path in have }
    }

    fun addToPlaylist(id: String, list: List<Track>, skipDuplicates: Boolean = true) {
        val before = Store.playlists.firstOrNull { it.id == id }?.trackPaths?.size ?: 0
        Store.addToPlaylist(app, id, list.map { it.path }, skipDuplicates)
        syncPlaylists()
        val added = (Store.playlists.firstOrNull { it.id == id }?.trackPaths?.size ?: 0) - before
        message = if (added == 1) "1 Lied hinzugefügt" else "$added Lieder hinzugefügt"
    }

    fun removeFromPlaylistAt(id: String, index: Int) = removeFromPlaylistAt(id, listOf(index))

    /** Mehrere Lieder aus einer Playlist: einmal speichern, einmal Playlist-Dateien schreiben. */
    fun removeFromPlaylistAt(id: String, indices: List<Int>) {
        val t0 = System.currentTimeMillis()
        Store.removeFromPlaylistAt(app, id, indices)
        syncPlaylists()
        if (indices.size > 1) AppLog.i("Playlist", "${indices.size} Lieder entfernt (${System.currentTimeMillis() - t0} ms)")
    }

    fun playlistEntries(id: String): List<Pair<Int, Track>> = Library.playlistEntries(id)

    // ---------- Ansicht ----------

    fun changeRowScale(v: Float) { Store.setRowScale(app, v); rowScale = v }

    fun toggleFavArtist(name: String) {
        val on = Store.toggleFavArtist(app, name)
        favArtists = Store.favArtists.toSet()
        message = if (on) "„$name“ zu Favoriten-Interpreten hinzugefügt" else "„$name“ aus Favoriten-Interpreten entfernt"
    }

    /** Sortierung einer Ansicht merken (bleibt nach Neustart erhalten). */
    fun saveSort(key: String, value: Int) = Store.setSortPref(app, key, value)

    fun showSongsAsGrid(grid: Boolean) { Store.setSongGrid(app, grid); songGrid = grid }

    /** Der Reihe nach abspielen (Shuffle für diese Liste aus), ab dem ersten Lied. */
    fun playInOrder(list: List<Track>, context: String) {
        if (list.isEmpty()) return
        val key = keyOf(context)
        val (_, rep) = Store.modeOf(key)
        Store.setMode(app, key, false, rep)
        play(list, 0, context)
    }

    fun showAlbumsAsGrid(grid: Boolean) {
        Store.setAlbumGrid(app, grid)
        albumGrid = grid
    }

    fun showArtistsAsGrid(grid: Boolean) {
        Store.setArtistGrid(app, grid)
        artistGrid = grid
    }

    fun movePlaylistTrack(id: String, from: Int, to: Int) {
        Store.movePlaylistTrack(app, id, from, to)
        syncPlaylists()
    }

    fun playlistTracks(id: String): List<Track> = Library.tracksFor("p:$id")

    // ---------- Interpret-Zuordnung & Einsortieren ----------

    /** Interpret für einen ganzen Ordner festlegen (gilt für alle Lieder ohne Interpret im Tag). */
    fun assignFolder(folder: String, artist: String?) { if (editLocked()) return;
        Store.setFolderArtist(app, folder, artist)
        reindex()
    }

    /** Interpret für ein Lied; mit [move] wandert die Datei danach in den Interpreten-Ordner. */
    fun assignTrack(path: String, artist: String?, move: Boolean = false) { if (editLocked()) return;
        val t = tracks.firstOrNull { it.path == path }
        if (move && t != null && !artist.isNullOrBlank()) { assignTracks(listOf(t), artist, true); return }
        Store.setTrackArtist(app, path, artist)
        reindex()
    }

    private fun reindex() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Library.load(app) }
            refreshFromLibrary()
        }
    }

    fun sortCandidates(): List<Track> = Library.sortCandidates()

    fun sortIntoFolders(list: List<Track>) { if (editLocked()) return;
        if (list.isEmpty() || busy != null) return
        busy = Busy("Einsortieren", "Dateien werden verschoben …")
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                val res = Library.sortIntoArtistFolders(app, list)
                busyStep("Einsortieren", "Bibliothek wird neu eingelesen …")
                Library.load(app)
                res
            }
            refreshFromLibrary()
            busy = null
            message = "${r.moved} Dateien einsortiert" + if (r.failed > 0) ", ${r.failed} fehlgeschlagen" else ""
        }
    }

    // ---------- Datei bearbeiten ----------

    /** Name (Datei), Interpret und Verschieben in den Interpreten-Ordner in einem Schritt. */
    fun editTrack(t: Track, newBaseName: String, artist: String?, move: Boolean = false, coverUri: android.net.Uri? = null, coverUrl: String? = null, coverSelected: Boolean = false, coverReset: Boolean = false) { if (editLocked()) return;
        val art = artist?.takeIf { it.isNotBlank() }
        val nameChanged = newBaseName.isNotBlank() && newBaseName != t.fileName.substringBeforeLast('.')
        val artistChanged = (art ?: "") != (if (t.artist == UNKNOWN_ARTIST) "" else t.artist)
        val moveWanted = move && art != null
        if (!nameChanged && !artistChanged && !moveWanted && !coverSelected) return
        loading = true
        viewModelScope.launch {
            var failed = 0
            var nameTaken = false
            withContext(Dispatchers.IO) {
                var cur = t
                // erst Interpret (nach Pfad), dann Verschieben, dann Umbenennen (Store zieht den Pfad jeweils nach)
                if (artistChanged) Store.setTrackArtist(app, cur.path, art)
                if (moveWanted) {
                    val r = Library.sortIntoArtistFolders(app, listOf(cur.copy(artist = art!!)))
                    failed += r.failed
                    r.map[cur.path]?.let { cur = cur.copy(path = it) }
                }
                if (nameChanged) {
                    val r = Library.renameFiles(app, listOf(cur to newBaseName))
                    failed += r.failed
                    if (r.taken > 0) nameTaken = true
                    r.map[cur.path]?.let { cur = cur.copy(path = it) }
                }
                Library.load(app)
                // Cover an den neuen Pfad hängen (nach Verschieben/Umbenennen). Früher wurde hier geraten –
                // bei geändertem Namen landete das Cover am alten Pfad und war danach „weg“.
                val coverTarget = cur.path
                if (coverSelected) {
                    if (coverReset) Store.setTrackCover(app, listOf(coverTarget), null)
                    else {
                        val savedName = fetchBytes(coverUri, coverUrl)?.let { squareBitmap(it) }?.let { bitmap ->
                            try {
                                val dir = java.io.File(app.filesDir, "trackcovers").also { it.mkdirs() }
                                val n = java.util.UUID.randomUUID().toString() + ".jpg"
                                java.io.File(dir, n).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                                n
                            } catch (_: Exception) { null }
                        }
                        if (savedName != null) Store.setTrackCover(app, listOf(coverTarget), savedName) else failed++
                    }
                }
            }
            if (coverSelected) Art.invalidate()
            refreshFromLibrary()
            if (dupes != null) dupes = withContext(Dispatchers.Default) { Dupes.find(Library.tracks) }
            loading = false
            message = if (nameTaken) "Name schon vergeben – Dateiname nicht geändert" else if (failed > 0) "Teilweise fehlgeschlagen" else "Gespeichert"
        }
    }

    /** Interpret für viele Lieder auf einmal; optional gleich in den Interpreten-Ordner verschieben. */
    fun assignTracks(list: List<Track>, artist: String?, move: Boolean = false) { if (editLocked()) return;
        if (list.isEmpty()) return
        val art = artist?.takeIf { it.isNotBlank() }
        Store.setTrackArtists(app, list.map { it.path }, art)
        if (!move || art == null) {
            reindex()
            message = "Interpret für ${list.size} Lieder gesetzt"
            return
        }
        loading = true
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                val res = Library.sortIntoArtistFolders(app, list.map { it.copy(artist = art) })
                Library.load(app)
                res
            }
            refreshFromLibrary()
            loading = false
            message = "Interpret gesetzt, ${r.moved} verschoben" + if (r.failed > 0) ", ${r.failed} fehlgeschlagen" else ""
        }
    }

    /** Album aufheben: Lieder zurück in den Interpreten-Ordner, kein Album mehr (mit Rückgängig). */
    fun dissolveAlbum(list: List<Track>) { if (editLocked()) return
        if (list.isEmpty()) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { Library.dissolveAlbum(app, list) }
            val paths = list.map { r.map[it.path] ?: it.path }
            withContext(Dispatchers.IO) { Library.load(app) }
            refreshFromLibrary()
            message = "Album aufgehoben" + (if (r.moved > 0) ", ${r.moved} verschoben" else "") + (if (r.failed > 0) ", ${r.failed}× Name schon vergeben" else "")
            undo = {
                viewModelScope.launch {
                    withContext(Dispatchers.IO) { Library.undoDissolve(app, r.map, paths); Library.load(app) }
                    refreshFromLibrary()
                }
            }
        }
    }

    /** Albumname für die Lieder ändern (nur in der App, Dateien bleiben unberührt). */
    fun renameAlbum(list: List<Track>, name: String) { if (editLocked()) return;
        if (list.isEmpty() || name.isBlank()) return
        Store.setAlbum(app, list.map { it.path }, name)
        reindex()
        message = "Album umbenannt"
    }

    /** Album-Zuordnung entfernen: Lieder bleiben, nur ohne Album. */
    fun removeAlbum(list: List<Track>) { if (editLocked() || list.isEmpty()) return
        Store.setNoAlbum(app, list.map { it.path }, true)
        reindex()
        message = "Album gelöst"
    }

    // ---------- Sperrliste ----------

    private fun dropFromPlayer(pred: (Long) -> Boolean) {
        val c = controller ?: return
        fun idAt(i: Int) = c.getMediaItemAt(i).mediaId.substringAfterLast(':').toLongOrNull() ?: -1L
        if (c.mediaItemCount == 0) return
        if (pred(idAt(c.currentMediaItemIndex))) {
            if (c.hasNextMediaItem()) c.seekToNextMediaItem() else c.pause()
        }
        for (i in c.mediaItemCount - 1 downTo 0) if (i != c.currentMediaItemIndex && pred(idAt(i))) c.removeMediaItem(i)
        // war das aktuelle Lied gesperrt und ist es noch da (kein Nachfolger), entfernen
        if (c.mediaItemCount > 0 && pred(idAt(c.currentMediaItemIndex))) c.removeMediaItem(c.currentMediaItemIndex)
    }

    /** Nach rechts wischen auf der „gesperrt“-Meldung = sofort Vollsperre. */
    var promoteLabel: String? = null
    var promoteAction: (() -> Unit)? = null

    private fun afterBlock(label: String, affected: List<Track>, promote: (() -> Unit)? = null, undoAction: () -> Unit) {
        linkLabel = label; linkTarget = "blocked"
        promoteLabel = if (promote != null) label else null
        promoteAction = promote
        val ids = affected.map { it.id }.toHashSet()
        dropFromPlayer { it in ids }
        blockTick++
        reindex()
        message = label
        undo = undoAction
    }

    fun blockTracks(list: List<Track>) { if (editLocked()) return;
        if (list.isEmpty()) return
        val paths = list.map { it.path }
        Store.softBlockTracks(app, paths)
        afterBlock(
            if (list.size == 1) "Aus Mediathek gesperrt: ${list[0].title}" else "${list.size} Titel aus Mediathek gesperrt", list,
            promote = { paths.forEach { Store.promoteTrackToHard(app, it) }; blockTick++; reindex(); message = "Vollständig gesperrt" }
        ) {
            // Rückgängig hebt die Sperre ganz auf – auch nach dem Wischen zur Vollsperre (sonst blieb das Lied unsichtbar)
            Store.unblockTracks(app, paths); blockTick++; reindex()
        }
    }

    /**
     * Als Hörbuch markieren / Markierung entfernen: verschwindet aus Bibliothek, Suche, Songradio und Mixen, bleibt im Hörbuch-Bereich.
     * Unabhängig vom Sperren; über den Sync auch am PC. (Was in einem Hörbuch steckt, gilt ohnehin als Hörbuch.)
     */
    fun markBooks(list: List<Track>, on: Boolean) { if (editLocked()) return
        if (list.isEmpty()) return
        val paths = list.map { it.path }
        Store.markBooks(app, paths, on)
        blockTick++; refreshFromLibrary()
        message = if (on) (if (list.size == 1) "Als Hörbuch markiert: ${list[0].title}" else "${list.size} als Hörbuch markiert") +
            " – erscheint nur noch bei den Hörbüchern" else "Wieder Musik: ${list.size}"
        undo = { Store.markBooks(app, paths, !on); blockTick++; refreshFromLibrary() }
    }

    /**
     * Zwischenspeicher der Prüfseiten (Album prüfen, Duplikate-Zahl …): beim Zurückgehen sofort da, neu gerechnet nur,
     * wenn sich die Bibliothek geändert hat (Library.version).
     */
    private var albumCache: Triple<Long, List<AlbumCheck.Alb>, List<List<AlbumCheck.Alb>>>? = null
    private val calcCache: MutableMap<String, Pair<Long, Any?>> = java.util.Collections.synchronizedMap(LinkedHashMap<String, Pair<Long, Any?>>())
    private val calcLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
    /** Wie viele Stände je Art von Ergebnis im Speicher bleiben (der Suchindex ist groß: nur der letzte). */
    private fun keepOf(family: String) = if (family == "search:index") 1 else 6
    private fun trimCalcCache(name: String) {
        val family = name.split(':').take(2).joinToString(":")
        synchronized(calcCache) {
            val same = calcCache.keys.filter { it.split(':').take(2).joinToString(":") == family }
            // LinkedHashMap: die ältesten stehen vorn
            for (k in same.dropLast(keepOf(family))) calcCache.remove(k)
        }
    }
    /** Schon berechnet (für diesen Stand der Bibliothek)? Sonst null. */
    @Suppress("UNCHECKED_CAST")
    fun <T> cachedNow(name: String): T? = calcCache[name]?.takeIf { it.first == Library.version }?.second as T?
    /** Einmal je Stand der Bibliothek rechnen (im Hintergrund), danach sofort aus dem Speicher. */
    /**
     * Läuft ein Songradio oder Rolo-Mix: seine gerätübergreifende Kennung („radio:<Pfad des Startlieds>“, „rolo:<Mix>“), sonst null.
     */
    fun generatedCtx(): String? {
        val c = playingContext ?: return null
        return when {
            c.startsWith("rolo:") -> c
            c.startsWith("radio:") -> c.substring(6).toLongOrNull()?.let { id -> Library.allTracks.firstOrNull { it.id == id } }?.let { "radio:" + Taste.relOf(it.path).lowercase() }
            else -> null
        }
    }
    private fun isCurrent(t: Track) = current?.mediaId?.substringAfterLast(':')?.toLongOrNull() == t.id

    /** „Passt hier nicht rein“: in diesem Songradio / Mix nie mehr; läuft es gerade, gleich weiter. */
    fun notFitHere(t: Track) {
        val c = generatedCtx() ?: return
        Taste.setNotFit(c, Taste.relOf(t.path), true)
        message = "„${t.title}“ kommt hier nicht mehr"
        if (isCurrent(t)) next()
    }

    /** „Aus Geschmacksprofil ausschließen“: nie mehr in Songradio, Vorschlägen und Mixen (an/aus). */
    fun setTasteExcluded(t: Track, on: Boolean) {
        Taste.setExcluded(Taste.relOf(t.path), on)
        message = if (on) "Aus dem Geschmacksprofil ausgeschlossen – kommt in Songradio, Vorschlägen und Mixen nicht mehr" else "Wieder im Geschmacksprofil"
        if (on && isCurrent(t) && (generatedCtx() != null || autoMode)) next()
    }

    /** Aufräumen › „Prüfdaten exportieren“: alles aus Aufräumen und Erkennung als JSON in „Downloads“ (wie am PC). */
    fun exportAnalysis() {
        if (busy != null) return
        val title = "Prüfdaten exportieren"
        busy = Busy(title, "Wird vorbereitet …")
        val d0 = dupes
        viewModelScope.launch {
            val msg = withContext(Dispatchers.Default) {
                try {
                    val combos = try { Library.comboFolders(app) } catch (e: Exception) { emptyList() }
                    // Duplikate NICHT extra suchen (am Smartphone zu schwer, dauerte ewig): nur, wenn sie schon berechnet sind
                    val d = d0
                    val books = Library.allTracks.filter { Store.isBook(it) && !Store.isBlocked(it) }
                    val j = PhoneExport.build(app, Library.tracks, books, d, combos) { s -> busyStep(title, s) }
                    busyStep(title, "Datei wird gespeichert …")
                    PhoneExport.save(app, j)
                } catch (e: Exception) { AppLog.e("Export", "Prüfdaten exportieren fehlgeschlagen", e); "Prüfdaten exportieren ging nicht: ${e.message}" }
            }
            busy = null
            message = msg
        }
    }

    /** Aufräumen › „Neu prüfen“: gemeinsame Daten (z. B. Namen-Filter vom PC) holen, Bibliothek neu einlesen, alle Prüfungen neu rechnen. */
    fun refreshCleanup() {
        if (busy != null) return
        busy = Busy("Neu prüfen", "Gemeinsame Daten werden gelesen …")
        calcCache.clear(); albumCache = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try { SharedData.sync(app) } catch (e: Exception) { }
                busyStep("Neu prüfen", "Bibliothek wird neu eingelesen …")
                Library.load(app)
            }
            refreshFromLibrary()
            if (dupes != null) dupes = withContext(Dispatchers.Default) { Dupes.find(Library.tracks) }
            busy = null
        }
    }

    suspend fun <T> cachedCalc(name: String, calc: () -> T): T {
        cachedNow<T>(name)?.let { return it }
        // Eine Berechnung je Name: wer gleichzeitig dasselbe will, wartet darauf (vorher rechneten alle parallel – mehrfach 10–17 s und viel Speicher)
        val mu = calcLocks.getOrPut(name) { kotlinx.coroutines.sync.Mutex() }
        return mu.withLock {
            cachedNow<T>(name)?.let { return@withLock it }
            val v = Library.version; val t0 = System.currentTimeMillis()
            // NonCancellable: wechselt man währenddessen den Reiter, wird fertig gerechnet und gemerkt (sonst ging das Ergebnis verloren und alles fing neu an)
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { // IO statt Default: Hintergrundarbeit (Prüfen, Genres …) belegt Default und ließ das Rechnen hungern
                val r = calc()
                AppLog.i("Aufräumen", "$name berechnet in ${System.currentTimeMillis() - t0} ms")
                calcCache[name] = v to r
                trimCalcCache(name)
                r
            }
        }
    }
    suspend fun albumCheckData(): Pair<List<AlbumCheck.Alb>, List<List<AlbumCheck.Alb>>> {
        val v = Library.version
        albumCache?.takeIf { it.first == v }?.let { return it.second to it.third }
        val t0 = System.currentTimeMillis()
        val r = withContext(Dispatchers.Default) { val a = AlbumCheck.mergedAlbums(tracks); a to AlbumCheck.similarGroups(a) }
        AppLog.i("Album prüfen", "berechnet in ${System.currentTimeMillis() - t0} ms (${r.first.size} Alben)")
        albumCache = Triple(v, r.first, r.second)
        return r
    }
    fun albumCheckCached(): Pair<List<AlbumCheck.Alb>, List<List<AlbumCheck.Alb>>>? = albumCache?.takeIf { it.first == Library.version }?.let { it.second to it.third }

    // ---------- „Rolo AI“-Playlists ----------

    /** Ersteller der automatischen Playlists: Profilname + „AI“ (ohne Profilname „Rolo AI“). */
    val roloCreator: String get() = Store.profileName.trim().ifBlank { "Rolo" } + " AI"

    @Volatile private var roloItemsCache: Triple<Long, Long, List<RoloMix.Item>>? = null
    /** Die Lieder für die Mixe – bisher bei jeder Suche neu gebaut (Genres, Klang, Schlagwörter für alle Lieder). Jetzt gemerkt, bis sich etwas ändert (höchstens 10 min). */
    private val roloItemsLock = Any()
    private fun roloItems(): List<RoloMix.Item> {
        val stamp = Library.version * 1_000_003L + Genres.tick * 31L + Tags.stamp()
        fun fresh() = roloItemsCache?.takeIf { it.first == stamp && System.currentTimeMillis() - it.second < 10 * 60_000L }?.third
        fresh()?.let { return it }
        // Ein Aufruf baut, die anderen warten darauf (Aufwärmen und erste Suche rechnen nicht doppelt)
        synchronized(roloItemsLock) {
            fresh()?.let { return it }
            val list = buildRoloItems()
            roloItemsCache = Triple(stamp, System.currentTimeMillis(), list)
            return list
        }
    }
    private fun buildRoloItems(): List<RoloMix.Item> {
        val root = try { PlaylistFiles.root().path + "/" } catch (e: Exception) { "" }
        // aus dem Geschmacksprofil Ausgeschlossenes kommt in keinen Mix
        // Lange Stücke (über 20 min), Hörbücher und gesperrte Lieder kommen nie in Mixe
        return tracks.filter { !Taste.isExcluded(Taste.relOf(it.path)) && it.durationMs <= 1_200_000L && !Store.isBook(it) && !Store.isBlocked(it) }.map { t ->
            RoloMix.Item(if (root.isNotEmpty() && t.path.startsWith(root)) t.path.removePrefix(root) else t.path, t.title, t.artist, t.albumName,
                Genres.of(t), t.modified, Store.playCounts[t.path] ?: 0, SoundFeels.of(t), Tags.termsOf(t.artist, t.albumName))
        }
    }
    private fun roloResolve(m: RoloMix.Mix): List<Track> {
        val root = try { PlaylistFiles.root().path + "/" } catch (e: Exception) { "" }
        val byKey = tracks.associateBy { if (root.isNotEmpty() && it.path.startsWith(root)) it.path.removePrefix(root) else it.path }
        // „Passt hier nicht rein“ und Ausgeschlossenes weglassen
        return m.keys.filter { !Taste.isExcluded(it) && !Taste.notFit("rolo:${m.id}", it) }.mapNotNull { byKey[it] }
    }
    /** Wöchentliche Mixe (einmal je Woche und Stand der Bibliothek gerechnet). */
    // Wochen-Mixe: einmal je Woche gerechnet und auf dem Handy gespeichert – nach dem Start stehen sie sofort da (statt jedes Mal neu zu rechnen).
    // Verändert sich die Bibliothek, wird leise im Hintergrund neu gerechnet, für den nächsten Start; die Anzeige bleibt in dieser Sitzung stehen.
    @Volatile private var roloWeeklyMem: Triple<Long, Int, List<RoloMix.Mix>>? = null
    @Volatile private var roloRefreshing = false
    private var warmedUp = false
    /** Vorwärmen im Hintergrund, mit niedriger Priorität und nur einmal je App-Start (nicht bei jedem Zurückholen aus dem Hintergrund). */
    private fun startWarmup() {
        if (warmedUp) return
        warmedUp = true
        viewModelScope.launch(warmDispatcher) {
            try {
                kotlinx.coroutines.delay(300)
                searchIndex()
                Names.groupByArtist(tracks)   // Interpretenliste vorbereiten (sonst baut sie sich beim ersten Öffnen im Haupt-Thread)
                roloWeekly()
            } catch (e: Exception) { }
        }
    }
    private val warmDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "warmup").apply { priority = Thread.MIN_PRIORITY; isDaemon = true } }.asCoroutineDispatcher()

    private fun roloDiskFile() = java.io.File(app.filesDir, "rolo_weekly.json")
    private fun readRoloDisk(seed: Long): Triple<Long, Int, List<RoloMix.Mix>>? = try {
        val o = org.json.JSONObject(roloDiskFile().readText())
        if (o.optLong("seed") != seed) null else {
            val a = o.getJSONArray("mixes")
            Triple(seed, o.optInt("count"), List(a.length()) { i ->
                val m = a.getJSONObject(i); val k = m.getJSONArray("keys")
                RoloMix.Mix(m.getString("id"), m.getString("name"), m.optString("about"), List(k.length()) { k.getString(it) })
            })
        }
    } catch (e: Exception) { null }
    private fun writeRoloDisk(t: Triple<Long, Int, List<RoloMix.Mix>>) {
        try {
            val o = org.json.JSONObject().put("seed", t.first).put("count", t.second).put("mixes", org.json.JSONArray().also { arr ->
                for (m in t.third) arr.put(org.json.JSONObject().put("id", m.id).put("name", m.name).put("about", m.about).put("keys", org.json.JSONArray(m.keys)))
            })
            val f = roloDiskFile(); val tmp = java.io.File(f.path + ".tmp")
            tmp.writeText(o.toString()); tmp.renameTo(f)
        } catch (e: Exception) { }
    }

    fun roloWeeklyNow(): List<RoloMix.Mix>? = roloWeeklyMem?.takeIf { it.first == RoloMix.weekSeed() }?.third

    suspend fun roloWeekly(): List<RoloMix.Mix> {
        val seed = RoloMix.weekSeed()
        roloWeeklyMem?.takeIf { it.first == seed }?.let { return it.third }
        val disk = withContext(Dispatchers.IO) { readRoloDisk(seed) }
        if (disk != null && disk.third.isNotEmpty()) {
            roloWeeklyMem = disk
            scheduleRoloRefresh(seed, disk.second)
            return disk.third
        }
        if (tracks.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val t0 = System.currentTimeMillis(); val n = tracks.size
            val mixes = RoloMix.weekly(roloItems(), seed)
            if (mixes.isNotEmpty()) { val t = Triple(seed, n, mixes); roloWeeklyMem = t; writeRoloDisk(t) }
            AppLog.i("Aufräumen", "Rolo-Wochenmixe neu gerechnet in ${System.currentTimeMillis() - t0} ms")
            mixes
        }
    }

    /** Sind seit dem Rechnen Lieder dazugekommen oder weg: einmal leise neu rechnen und speichern (gilt ab dem nächsten Start). */
    private fun scheduleRoloRefresh(seed: Long, countThen: Int) {
        if (roloRefreshing) return
        roloRefreshing = true
        viewModelScope.launch(warmDispatcher) {
            try {
                kotlinx.coroutines.delay(45_000)
                val n = tracks.size
                if (n > 0 && n != countThen) {
                    val mixes = RoloMix.weekly(roloItems(), seed)
                    if (mixes.isNotEmpty()) writeRoloDisk(Triple(seed, n, mixes))
                }
            } catch (e: Exception) { } finally { roloRefreshing = false }
        }
    }
    suspend fun roloForQuery(q: String): List<RoloMix.Mix> = cachedCalc("rolo:q:${Names.fold(q)}:${RoloMix.weekSeed()}") { RoloMix.forQuery(roloItems(), q, roloCreator) }
    fun roloTracks(m: RoloMix.Mix): List<Track> = roloResolve(m)
    fun roloPlay(m: RoloMix.Mix, index: Int = 0, shuffle: Boolean = false) {
        val l = roloResolve(m); if (l.isEmpty()) return
        play(if (shuffle) l.shuffled() else l, index, "rolo:${m.id}")
    }
    /** „+“: als normale Playlist in die Bibliothek (bleibt dauerhaft, wird synchronisiert). */
    fun roloSave(m: RoloMix.Mix) {
        val l = roloResolve(m); if (l.isEmpty()) return
        createPlaylist(m.name, l)
        message = "„${m.name}“ zu deinen Playlists hinzugefügt"
    }

    /** Kombi-Ordner („A; B“) für „Aufräumen › Kombi-Ordner“. */
    suspend fun comboFolders(): List<Library.Combo> = withContext(Dispatchers.IO) { Library.comboFolders(app) }

    /** Kombi-Ordner auflösen (in den Ordner des ersten Interpreten), mit Rückgängig. */
    fun comboCount(): Int? = cachedNow<List<Library.Combo>>("combos")?.size
    suspend fun combosCached(): List<Library.Combo> = cachedCalc("combos") { Library.comboFolders(app) }

    fun mergeComboFolders(list: List<Library.Combo>, done: () -> Unit = {}) { if (editLocked() || list.isEmpty() || busy != null) return
        // großer Balken, Bedienung gesperrt, bis verschoben UND neu eingelesen (sonst stehen die Ordner noch kurz da)
        busy = Busy("Kombi-Ordner auflösen", "Dateien werden verschoben …")
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { val r = Library.mergeComboFolders(app, list); busyStep("Kombi-Ordner auflösen", "Bibliothek wird neu eingelesen …"); Library.load(app); r }
            refreshFromLibrary(); busy = null
            message = "${r.moved} Dateien verschoben" + if (r.failed > 0) " · ${r.failed} nicht möglich" else ""
            undo = { viewModelScope.launch { withContext(Dispatchers.IO) { Library.moveBack(app, r.map); Library.load(app) }; refreshFromLibrary(); message = "Zurückverschoben" } }
            done()
        }
    }

    /** Ordner als Hörbuch (gilt auch für später hinzukommende Dateien) bzw. wieder Musik. */
    fun markBookFolder(folder: String, on: Boolean) { if (editLocked()) return
        val root = try { PlaylistFiles.root().path + "/" } catch (e: Exception) { return }
        if (!folder.startsWith(root)) { message = "Nur im Musikordner möglich"; return }
        val rel = folder.removePrefix(root)
        BookFolders.set(rel, on)
        blockTick++; refreshFromLibrary()
        message = if (on) "Ordner ist Hörbuch: ${folder.substringAfterLast('/')} – auch neue Dateien darin" else "Ordner ist wieder Musik"
        undo = { BookFolders.set(rel, !on); blockTick++; refreshFromLibrary() }
    }
    fun isBookFolder(folder: String): Boolean {
        val root = try { PlaylistFiles.root().path + "/" } catch (e: Exception) { return false }
        return folder.startsWith(root) && BookFolders.isMarked(folder.removePrefix(root))
    }

    /** Gesperrte Dateien, die in einem Hörbuch stecken (früher nötig, damit sie nicht in der Bibliothek auftauchen). */
    fun blockedInBooks(): List<String> {
        val inBooks = Store.playlists.filter { it.audio }.flatMap { it.trackPaths }.toHashSet()
        return (Store.blockedTracks + Store.softBlockedTracks).filter { it in inBooks }
    }

    /** Diese Sperren aufheben – sie bleiben als Hörbuch aus der Bibliothek heraus. Rückgängig möglich. */
    fun unblockBooks(paths: List<String>) { if (editLocked()) return
        if (paths.isEmpty()) return
        val hard = paths.filter { it in Store.blockedTracks }; val soft = paths.filter { it in Store.softBlockedTracks }
        Store.unblockTracks(app, paths)
        blockTick++; refreshFromLibrary()
        message = "${paths.size} Dateien sind jetzt Hörbuch statt gesperrt"
        undo = { Store.blockTracks(app, hard); Store.softBlockTracks(app, soft); blockTick++; refreshFromLibrary() }
    }

    fun blockArtist(name: String) { if (editLocked()) return;
        val affected = tracks.filter { it.artist == name }
        Store.softBlockArtist(app, name)
        afterBlock("Aus Mediathek gesperrt: $name", affected, promote = { Store.promoteArtistToHard(app, name); blockTick++; reindex(); message = "Interpret vollständig gesperrt" }) { Store.unblockArtist(app, name); blockTick++; reindex() }
    }

    fun blockFolder(path: String) { if (editLocked()) return;
        val affected = tracks.filter { it.folder == path }
        Store.softBlockFolder(app, path)
        afterBlock("Ordner aus Mediathek gesperrt: ${path.substringAfterLast('/')}", affected, promote = { Store.promoteFolderToHard(app, path); blockTick++; reindex(); message = "Ordner vollständig gesperrt" }) { Store.unblockFolder(app, path); blockTick++; reindex() }
    }


    fun hardBlockTrack(path: String) { if (editLocked()) return; Store.promoteTrackToHard(app, path); blockTick++; reindex(); message = "Vollständig gesperrt" }
    fun hardBlockArtist(name: String) { if (editLocked()) return; Store.promoteArtistToHard(app, name); blockTick++; reindex(); message = "Interpret vollständig gesperrt" }
    fun hardBlockFolder(path: String) { if (editLocked()) return; Store.promoteFolderToHard(app, path); blockTick++; reindex(); message = "Ordner vollständig gesperrt" }

    /** Ist das Lied gesperrt (aus der Mediathek oder vollständig – einzeln, über den Interpreten oder den Ordner)? */
    fun isBlocked(t: Track): Boolean = Store.isBlocked(t) || Store.isSoftBlocked(t)

    /** Sperre eines Liedes aufheben – egal ob einzeln, über den Interpreten oder über den Ordner gesperrt. */
    fun unblockFor(t: Track) { if (editLocked()) return
        val viaArtist = t.artist != UNKNOWN_ARTIST && (t.artist in Store.blockedArtists || t.artist in Store.softBlockedArtists)
        val viaFolder = t.folder in Store.blockedFolders || t.folder in Store.softBlockedFolders
        Store.unblockTracks(app, listOf(t.path))
        if (viaArtist) Store.unblockArtist(app, t.artist)
        if (viaFolder) Store.unblockFolder(app, t.folder)
        blockTick++; reindex()
        message = when { viaArtist -> "Entsperrt: ${t.artist}"; viaFolder -> "Ordner entsperrt"; else -> "Entsperrt: ${t.title}" }
    }

    fun unblockTracks(paths: List<String>) { if (editLocked()) return; Store.unblockTracks(app, paths); blockTick++; reindex(); message = "Entsperrt" }
    fun unblockArtist(name: String) { if (editLocked()) return; Store.unblockArtist(app, name); blockTick++; reindex(); message = "Entsperrt: $name" }
    fun unblockFolder(path: String) { if (editLocked()) return; Store.unblockFolder(app, path); blockTick++; reindex(); message = "Ordner entsperrt" }

    // ---------- Filterliste für Namen, Suchverlauf ----------

    fun setStripStrings(list: List<String>) { if (editLocked()) return;
        Store.setStripStrings(app, list)
        blockTick++
        reindex()
    }

    fun addRecentSearch(q: String) { Store.addRecentSearch(app, q); blockTick++ }
    fun removeRecentSearch(q: String) { Store.removeRecentSearch(app, q); blockTick++ }

    fun setSkipSilence(on: Boolean) { Store.setSkipSilence(app, on); if (on) startTrimSync() }

    // ---------- Jam: nicht teilen ----------

    fun toggleJamHidden(t: Track) {
        val hide = t.path !in Store.jamHiddenTracks
        Store.setJamHiddenTracks(app, listOf(t.path), hide)
        message = if (hide) "„${t.title}“ wird im Jam nicht geteilt" else "„${t.title}“ wird im Jam wieder geteilt"
    }

    fun toggleJamHiddenArtist(artist: String) {
        val hide = artist !in Store.jamHiddenArtists
        Store.setJamHiddenArtist(app, artist, hide)
        message = if (hide) "$artist wird im Jam nicht geteilt" else "$artist wird im Jam wieder geteilt"
    }

    /** [key] = „Interpret\u0000Album“. */
    fun toggleJamHiddenAlbum(key: String) {
        val hide = key !in Store.jamHiddenAlbums
        Store.setJamHiddenAlbum(app, key, hide)
        val name = key.substringAfter('\u0000')
        message = if (hide) "Album „$name“ wird im Jam nicht geteilt" else "Album „$name“ wird im Jam wieder geteilt"
    }

    /** Lückenlos: bei diesem Lied Anfang/Ende nicht (mehr) kürzen. Gilt ab dem nächsten Start des Liedes. */
    // ---------- Stille prüfen ----------

    /** Kandidaten: untersuchte Lieder, bei denen am Anfang/Ende Stille wegfällt – mit Start und Ende in ms. */
    fun silenceCandidates(): List<Pair<Track, Pair<Long, Long>>> =
        Library.tracks.mapNotNull { t -> Trim.rawClip(t)?.let { t to it } }

    /** „So lassen“: Überspringen bestätigt (Datei bleibt unverändert, die App überspringt weiter). */
    fun silenceKeep(t: Track) {
        Store.setSilenceOk(app, t.path, true)
        if (t.path in Store.trimOff) Store.setTrimOff(app, t.path, false)
        silenceTick++
        message = "Bestätigt: ${t.title}"
        undo = { Store.setSilenceOk(app, t.path, false); silenceTick++ }
    }

    /** „Nie überspringen“: dieses Lied immer ganz spielen. */
    fun silenceNever(t: Track) {
        Store.setTrimOff(app, t.path, true)
        Store.setSilenceOk(app, t.path, true)
        silenceTick++
        message = "Wird nie gekürzt: ${t.title}"
        undo = { Store.setTrimOff(app, t.path, false); Store.setSilenceOk(app, t.path, false); silenceTick++ }
        prefetchNext()
    }

    /**
     * Datei wirklich zuschneiden (verlustfrei, nur MP3): Anfang/Ende ohne Stille. Das Original kommt in den Papierkorb
     * (30 Tage), „Rückgängig“ holt es sofort zurück. Danach wird das Lied neu untersucht – es gibt dann nichts mehr zu überspringen.
     */
    fun silenceCrop(t: Track) { if (editLocked()) return
        val clip = Trim.rawClip(t) ?: return
        if (!AudioCut.canCut(t.path)) { message = "Zuschneiden geht nur bei MP3 – hier überspringt die App weiter"; return }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val src = java.io.File(t.path)
                val tmp = java.io.File(src.parentFile, ".${src.name}.cut")
                try {
                    if (!AudioCut.cutMp3(src, tmp, clip.first, if (clip.second >= t.durationMs - 50) 0L else clip.second)) { tmp.delete(); return@withContext null }
                    val trashed = Trash.moveToTrash(app, listOf(t))
                    if (trashed.isEmpty()) { tmp.delete(); return@withContext null }
                    if (!tmp.renameTo(src)) { Trash.restore(app, trashed); tmp.delete(); return@withContext null }
                    Store.clearTrim(app, t.path)
                    Store.setSilenceOk(app, t.path, true)
                    Library.rescan(app, listOf(t.path))
                    Library.load(app)
                    trashed
                } catch (e: Exception) { tmp.delete(); null }
            }
            refreshFromLibrary()
            silenceTick++
            if (res == null) { message = "Zuschneiden fehlgeschlagen"; return@launch }
            val cut = clip.first + (t.durationMs - clip.second)
            message = "Zugeschnitten: ${t.title} (−${formatDuration(cut)})"
            undo = {
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        java.io.File(t.path).delete()
                        Trash.restore(app, res)
                        Store.clearTrim(app, t.path)
                        Store.setSilenceOk(app, t.path, false)
                        Library.load(app)
                    }
                    refreshFromLibrary(); silenceTick++
                }
            }
        }
    }

    /** Reinhören: [before] = Originaldatei ohne Schnitt, sonst wie die App spielt; [atEnd] = die letzten Sekunden. */
    fun silencePreview(t: Track, before: Boolean, atEnd: Boolean) {
        if (jamRemote || Jam.active) { message = "Im Jam nicht möglich"; return }
        val c = controller ?: return
        val clip = Trim.rawClip(t)
        val base = Library.mediaItem(t, "q")
        val item = if (before || clip == null) base.buildUpon().setClippingConfiguration(MediaItem.ClippingConfiguration.UNSET).build()
            else base.buildUpon().setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(clip.first)
                    .setEndPositionMs(if (clip.second >= t.durationMs - 50) C.TIME_END_OF_SOURCE else clip.second).build()
            ).build()
        val len = if (before || clip == null) t.durationMs else clip.second - clip.first
        val pos = if (atEnd) (len - 12_000).coerceAtLeast(0) else 0L
        baseList = listOf(item)
        c.shuffleModeEnabled = false
        c.setMediaItems(listOf(item), 0, pos)
        c.prepare(); c.play()
    }

    // ---------- Stille & Lautstärke: Hörprobe nur mit der angezeigten Liste ----------

    private fun adjItem(t: Track, after: Boolean): MediaItem {
        val base = Library.mediaItem(t, "adj").buildUpon().setClippingConfiguration(MediaItem.ClippingConfiguration.UNSET).build()
        val r = if (after) AdjustShared.silenceRow(t) else null
        if (r == null || (r.head <= 0 && r.tail <= 0)) return base
        return base.buildUpon().setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(r.head)
                .setEndPositionMs(if (r.tail <= 0) C.TIME_END_OF_SOURCE else t.durationMs - r.tail).build()
        ).build()
    }

    /** Liste ab [index] abspielen: [mode] 1 = nachher (angepasst), 2 = vorher (Original). Kein Zufall, kein Wiederholen, keine Vorschläge. */
    /** Id des Liedes, das gerade läuft (für Hörprobe-Knöpfe). */
    val playingTrackId: Long? get() = current?.mediaId?.substringAfterLast(':')?.toLongOrNull()

    /** Hörprobe in Aufräum-Listen: ein Tipp startet das Lied, der nächste hält es an. */
    fun previewToggle(t: Track) {
        if (jamRemote || Jam.active) { message = "Im Jam nicht möglich"; return }
        previewHere()
        val c = controller ?: return
        val same = playingTrackId == t.id
        if (same && isPlaying) { c.pause(); return }
        if (same) { c.play(); return }
        Normalize.previewPath = null; Normalize.previewDb = null; Normalize.comparePath = null; compareDb = null
        AdjustShared.previewMode = 0
        val item = Library.mediaItem(t, "adj")
        baseList = listOf(item)
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(listOf(item), 0, 0L)
        c.prepare(); c.play()
    }

    /**
     * Hörproben (Duplikate, Stille, Aufräumen) laufen immer am Smartphone: liegt die Ausgabe gerade am PC, wird sie dort
     * angehalten und still ans Handy geholt – ohne Rückfrage. Sie springt danach nicht von selbst zurück (das war verwirrend);
     * der PC übernimmt Hörproben auch nicht (Kennung „prev“ im Stand).
     */
    private fun previewHere() {
        if (!Devices.outIsRemote) return
        Devices.setPlaying(false)
        Devices.backToPhone(play = false)
        message = "Hörprobe am Smartphone – die Musik am PC ist angehalten"
    }

    /** Vergleichs-Hörprobe läuft: (Pfad, Änderung in dB; null = wird noch gemessen). */
    var compareDb by mutableStateOf<Pair<String, Double?>?>(null)
        private set
    /** Mini-Player „Songtext“: großer Player soll den Songtext gleich ausgeklappt zeigen (hochzählen = Wunsch). */
    var lyricsRequest by mutableStateOf(0)
    /** „Datei bearbeiten“ aus „Namen & Interpreten“ geöffnet: Namensvorschlag gleich eintragen. */
    var editWithProposal by mutableStateOf(false)

    /**
     * Hörprobe zum Vergleichen (Duplikate): gleiche Lautheit für alle Fassungen, nur für diese Hörprobe.
     * Fehlt der Messwert, startet das Lied gleich und wird angeglichen, sobald gemessen ist.
     */
    fun comparePlay(t: Track) {
        if (jamRemote || Jam.active) { message = "Im Jam nicht möglich"; return }
        previewHere()
        val c = controller ?: return
        if (playingTrackId == t.id && compareDb?.first == t.path) { if (isPlaying) c.pause() else c.play(); return }
        AdjustShared.previewMode = 0
        val db = AdjustShared.compareGain(t)
        Normalize.previewPath = null; Normalize.previewDb = null
        Normalize.comparePath = t.path; Normalize.compareDb = db ?: 0.0
        compareDb = t.path to db
        val item = Library.mediaItem(t, "adj")
        baseList = listOf(item)
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(listOf(item), 0, 0L)
        c.prepare(); c.play()
        refreshPlayGain()
        if (db == null) viewModelScope.launch(Dispatchers.IO) {
            AdjustShared.measure(app, t); AdjustShared.saveLoud(app)
            val g = AdjustShared.compareGain(t)
            withContext(Dispatchers.Main) {
                if (compareDb?.first == t.path) {
                    compareDb = t.path to (g ?: 0.0)
                    if (Normalize.comparePath == t.path) { Normalize.compareDb = g ?: 0.0; refreshPlayGain() }
                }
            }
        }
    }

    /** Vorarbeit für Vergleiche: Lautheit dieser Lieder messen, wo sie fehlt (Hintergrund, nur einmal je Lied). */
    private var compareJob: kotlinx.coroutines.Job? = null
    fun prepareCompare(tracks: List<Track>) {
        if (compareJob?.isActive == true) return
        val todo = tracks.filter { AdjustShared.lufsOf(it) == null }.take(300)
        if (todo.isEmpty()) return
        compareJob = viewModelScope.launch(Dispatchers.IO) {
            var n = 0
            for (t in todo) { if (!isActive) break; AdjustShared.measure(app, t); if (++n % 10 == 0) AdjustShared.saveLoud(app) }
            AdjustShared.saveLoud(app)
            withContext(Dispatchers.Main) { silenceTick++ }
        }
    }

    fun adjustPlay(list: List<Track>, index: Int, mode: Int) {
        if (list.isEmpty()) return
        if (jamRemote || Jam.active) { message = "Im Jam nicht möglich"; return }
        previewHere()
        val c = controller ?: return
        Normalize.previewPath = null; Normalize.previewDb = null; Normalize.comparePath = null; compareDb = null
        AdjustShared.previewMode = mode
        val items = list.map { adjItem(it, mode == 1) }
        baseList = items
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(items, index.coerceIn(0, items.lastIndex), 0L)
        c.prepare(); c.play()
        refreshPlayGain()
    }

    /** Vorher/Nachher umschalten: dasselbe Lied der Liste neu starten. */
    fun adjustSwitchMode(list: List<Track>, mode: Int) {
        val c = controller ?: return
        val idx = c.currentMediaItemIndex.coerceAtLeast(0)
        if (c.currentMediaItem?.mediaId?.startsWith("t:adj:") != true) { AdjustShared.previewMode = mode; return }
        adjustPlay(list, idx, mode)
    }

    /** Feinschnitt: ein Lied von [from] bis [to] (0 = Ende) mit [gainDb] anhören, ohne etwas zu speichern. */
    fun adjustPlayRaw(t: Track, from: Long, to: Long, gainDb: Double) {
        if (jamRemote || Jam.active) { message = "Im Jam nicht möglich"; return }
        previewHere()
        val c = controller ?: return
        AdjustShared.previewMode = 0
        Normalize.previewPath = t.path; Normalize.previewDb = gainDb
        val base = Library.mediaItem(t, "adj")
        val item = base.buildUpon().setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from.coerceAtLeast(0L))
                .setEndPositionMs(if (to <= 0L) C.TIME_END_OF_SOURCE else to).build()
        ).build()
        baseList = listOf(item)
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(listOf(item), 0, 0L)
        c.prepare(); c.play()
        refreshPlayGain()
    }

    fun adjustStop() {
        val was = Normalize.previewDb != null || AdjustShared.previewMode != 0
        Normalize.previewPath = null; Normalize.previewDb = null; AdjustShared.previewMode = 0; Normalize.comparePath = null; compareDb = null
        if (controller?.currentMediaItem?.mediaId?.startsWith("t:adj:") == true) controller?.pause()
        if (was) refreshPlayGain()
    }

    private var adjMeasureJob: kotlinx.coroutines.Job? = null
    var adjProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    /** Lautheit der Lieder ohne Messwert bestimmen (Hintergrund). */
    fun adjustMeasure(all: Boolean = false, books: Boolean = false) {
        if (adjMeasureJob?.isActive == true) return
        adjMeasureJob = viewModelScope.launch(Dispatchers.IO) {
            AdjustShared.init(app)
            val todo = AdjustShared.scope(books).filter { !AdjustShared.isBlocked(it.path) && (all || AdjustShared.lufsOf(it) == null) }
            var n = 0
            try {
                for (t in todo) {
                    if (!isActive) break
                    val t0 = System.currentTimeMillis()
                    AdjustShared.measure(app, t)
                    Analysis.pace(System.currentTimeMillis() - t0)
                    if (++n % 5 == 0) { withContext(Dispatchers.Main) { adjProgress = n to todo.size }; if (n % 25 == 0) AdjustShared.saveLoud(app) }
                }
            } finally { AdjustShared.saveLoud(app); withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) { adjProgress = null; silenceTick++ } }
        }
    }

    fun adjustStopMeasure() { adjMeasureJob?.cancel() }

    fun toggleTrimOff(t: Track) {
        val off = t.path !in Store.trimOff
        Store.setTrimOff(app, t.path, off)
        message = if (off) "„${t.title}“ wird nicht mehr gekürzt" else "„${t.title}“ wird wieder gekürzt"
        prefetchNext()
    }

    /** Öffnet den Ordner der Datei im Dateimanager (mehrere Wege nacheinander); zuletzt Ordnerauswahl am Ordner, sonst Pfad kopieren. */
    fun showInFolder(t: Track) {
        val path = t.folder
        val (vol, rel) = when {
            path.startsWith("/storage/emulated/0") -> "primary" to path.removePrefix("/storage/emulated/0").trim('/')
            path.startsWith("/storage/") -> path.removePrefix("/storage/").let { it.substringBefore('/') to it.substringAfter('/', "") }
            else -> "primary" to path.trim('/')
        }
        val auth = "com.android.externalstorage.documents"
        val docId = "$vol:$rel"
        val docUri = android.provider.DocumentsContract.buildDocumentUri(auth, docId)
        val treeDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(
            android.provider.DocumentsContract.buildTreeDocumentUri(auth, docId), docId)
        val newTask = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
        val grant = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        val view = android.content.Intent.ACTION_VIEW
        val dir = android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        val attempts = listOf(
            // Samsung „Eigene Dateien“
            android.content.Intent("samsung.myfiles.intent.action.LAUNCH_MY_FILES")
                .setClassName("com.sec.android.app.myfiles", "com.sec.android.app.myfiles.external.ui.MainActivity")
                .putExtra("samsung.myfiles.intent.extra.START_PATH", path).addFlags(newTask),
            // Standard-Dateimanager des Systems / Files
            android.content.Intent(view).setDataAndType(docUri, dir).addFlags(newTask or grant),
            android.content.Intent(view).setDataAndType(treeDocUri, dir).addFlags(newTask or grant),
            android.content.Intent(view).setDataAndType(android.net.Uri.parse("content://$auth/document/" + android.net.Uri.encode(docId)), "vnd.android.document/directory").addFlags(newTask or grant),
            // Systemauswahl, geöffnet am Ordner
            android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, docUri).addFlags(newTask)
        )
        for (i in attempts) {
            try { app.startActivity(i); return } catch (_: Exception) { }
        }
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Pfad", path))
        message = "Kein Dateimanager gefunden – Pfad kopiert: $path"
    }

    /** Wie oft ein Lied gespielt wurde. */
    fun plays(path: String): Int = Store.playCounts[path] ?: 0

    // ---------- Löschen (immer nach Bestätigung in der Oberfläche) ----------

    /**
     * Duplikate löschen: vorher Playlists, Hörbücher, Lieblingssongs und Höranzahl auf die behaltene Fassung der Gruppe übertragen
     * (bleibt keine, wird der Eintrag entfernen – nie ein toter Eintrag). „Rückgängig“ holt Dateien und Zuordnungen zurück.
     */
    fun deleteDupes(list: List<Track>, groups: List<DupGroup>) { if (editLocked()) return
        if (list.isEmpty()) return
        val gone = list.map { it.path }.toHashSet()
        val map = HashMap<String, String?>()
        for (t in list) {
            val g = groups.firstOrNull { gr -> gr.tracks.any { it.path == t.path } }
            map[t.path] = g?.tracks?.firstOrNull { it.path !in gone }?.path
        }
        val before = Store.transferAssignments(app, map)
        syncPlaylists()
        AppLog.i("Duplikate", "Zuordnungen übertragen: ${map.count { it.value != null }} auf behaltene Fassung, ${map.count { it.value == null }} ohne Ersatz entfernt")
        deleteTracks(list) { Store.restoreAssignments(app, before); syncPlaylists() }
    }

    fun deleteTracks(list: List<Track>, onUndo: (() -> Unit)? = null) { if (editLocked()) return;
        if (list.isEmpty()) return
        loading = true
        viewModelScope.launch {
            val moved = withContext(Dispatchers.IO) {
                val c = Trash.moveToTrash(app, list)
                Library.load(app)
                c
            }
            refreshFromLibrary()
            dupes = dupes?.map { g -> g.copy(tracks = g.tracks.filter { t -> tracks.any { it.path == t.path } }) }
                ?.filter { it.tracks.size >= 2 }
            loading = false
            trashTick++
            message = if (moved.size == 1) "In den Papierkorb verschoben" else "${moved.size} Dateien in den Papierkorb verschoben"
            undo = { restoreTrash(moved); onUndo?.invoke() }
        }
    }

    // ---------- Lautstärke angleichen (Normalisieren) ----------

    /** Fortschritt beim Angleichen mehrerer Lieder (null = nichts läuft). */
    var normProgress by mutableStateOf<String?>(null)
        private set
    var normTick by mutableStateOf(0)
        private set

    fun normalizedInfo(t: Track): Pair<Normalize.Method, Double>? { normTick; return Normalize.info(t.path) }

    /** Ein Lied messen (für die Vorschau im Dialog). */
    suspend fun planNormalize(t: Track): Normalize.Plan? = withContext(Dispatchers.IO) { Normalize.plan(t) }

    private fun refreshPlayGain() {
        (Jam.player as? androidx.media3.exoplayer.ExoPlayer)?.let { Normalize.onTrack(it, it.currentMediaItem, it.audioSessionId) }
    }

    /**
     * Vorhören: [t] mit [db] Änderung spielen (null = Vorhören beenden). Läuft das Lied noch nicht, wird es direkt
     * als Nächstes eingeschoben und gestartet (ab einem Drittel, damit man gleich Musik hört) – die Warteschlange bleibt.
     * Beim Umschalten läuft es an derselben Stelle weiter, nur die Lautstärke wechselt.
     */
    fun previewNormalize(t: Track, db: Double?) {
        if (db == null) {
            val was = Normalize.previewDb != null
            Normalize.previewDb = null; Normalize.previewPath = null
            if (was) refreshPlayGain()
            return
        }
        if (jamRemote) { message = "Im Jam nur auf dem Smartphone möglich, das gerade abspielt"; return }
        // Spielt der PC, hört man die Vorschau dort nicht (sie wirkt nur auf die Handy-Wiedergabe) – und der Handy-Player soll nicht anspringen
        if (Devices.outIsRemote) { message = "Vorhören geht nur, wenn das Smartphone spielt"; return }
        Normalize.previewPath = t.path
        Normalize.previewDb = db
        val c = controller ?: return
        val playingThis = Library.trackOf(c.currentMediaItem ?: MediaItem.EMPTY)?.path == t.path
        if (!playingThis) {
            val item = Library.mediaItem(t, "q")
            if (c.mediaItemCount == 0) c.setMediaItem(item) else c.addMediaItem(c.currentMediaItemIndex + 1, item)
            if (c.mediaItemCount > 1 && c.currentMediaItem?.mediaId != item.mediaId) c.seekToNextMediaItem()
            c.prepare()
            c.seekTo(t.durationMs / 3)
        }
        c.play()
        refreshPlayGain()
    }

    /** Gemessene Änderung anwenden (ein Lied). */
    fun applyNormalize(p: Normalize.Plan) { if (editLocked()) return;
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Normalize.apply(app, p) }
            normTick++
            refreshPlayGain()
            message = if (!ok) "Datei konnte nicht geändert werden" else if (kotlin.math.abs(p.gainDb) < 0.05) "Lautstärke passt schon" else "Lautstärke angeglichen (" + "%+.1f dB".format(p.gainDb) + ")"
        }
    }

    /** Mehrere Lieder nacheinander messen und angleichen (im Hintergrund, mit Fortschritt). */
    fun normalizeMany(list: List<Track>) { if (editLocked()) return;
        if (list.isEmpty() || normProgress != null) return
        viewModelScope.launch {
            var done = 0; var failed = 0
            for ((i, t) in list.withIndex()) {
                normProgress = "Lautstärke angleichen ${i + 1}/${list.size}: ${t.title}"
                val ok = withContext(Dispatchers.IO) { Normalize.plan(t)?.let { Normalize.apply(app, it) } ?: false }
                if (ok) done++ else failed++
            }
            normProgress = null
            normTick++
            refreshPlayGain()
            message = "$done Lieder angeglichen" + if (failed > 0) ", $failed nicht möglich" else ""
        }
    }

    /** Zurück zur Original-Lautstärke. */
    fun undoNormalize(t: Track) { if (editLocked()) return;
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Normalize.undo(app, t.path) }
            normTick++
            refreshPlayGain()
            message = if (ok) "Original-Lautstärke wiederhergestellt" else "Datei konnte nicht geändert werden"
        }
    }

    // ---------- Papierkorb ----------

    var trashTick by mutableStateOf(0)
        private set

    /** Inhalt des Papierkorbs, neueste zuerst. */
    fun trashItems(): List<TrashItem> { trashTick; return Store.trash.sortedByDescending { it.deletedAt } }

    fun restoreTrash(items: List<TrashItem>) { if (editLocked()) return;
        if (items.isEmpty()) return
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { val r = Trash.restore(app, items); Library.load(app); r }
            refreshFromLibrary()
            trashTick++
            message = if (n == 1) "Wiederhergestellt" else "$n Dateien wiederhergestellt"
        }
    }

    fun deleteTrashForever(items: List<TrashItem>) { if (editLocked()) return;
        if (items.isEmpty()) return
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { Trash.deleteForever(app, items) }
            trashTick++
            message = if (n == 1) "Endgültig gelöscht" else "$n Dateien endgültig gelöscht"
        }
    }

    /** Lied aus dem Papierkorb anhören (wie eine Datei von außen: einzeln, ohne Bibliothek). */
    fun playTrash(item: TrashItem) = playExternal(android.net.Uri.fromFile(java.io.File(item.file)))

    /** Aufräumen (erweitert): erst löschen, dann umbenennen (vermeidet Namenskonflikte). Nur nach Bestätigung aufrufen. */
    fun cleanup(delete: List<Track>, rename: List<Pair<Track, String>>) { if (editLocked()) return;
        if (delete.isEmpty() && rename.isEmpty()) return
        loading = true
        viewModelScope.launch {
            val (d, r) = withContext(Dispatchers.IO) {
                val d = if (delete.isNotEmpty()) Library.deleteFiles(app, delete).also { if (it > 0) trashTick++ } else 0
                val r = if (rename.isNotEmpty()) Library.renameFiles(app, rename).renamed else 0
                Library.load(app)
                d to r
            }
            refreshFromLibrary()
            dupes = withContext(Dispatchers.Default) { try { SoundPrints.load(app); DupeIgnore.load(app) } catch (e: Exception) { }; Dupes.find(Library.tracks) }
            loading = false
            message = "$d in den Papierkorb, $r umbenannt"
        }
    }

    // ---------- Duplikate ----------

    fun scanDupes() {
        if (dupBusy) return
        dupBusy = true
        viewModelScope.launch {
            dupes = withContext(Dispatchers.Default) {
                try { SoundPrints.load(app); DupeIgnore.load(app) } catch (e: Exception) { }
                try { Dupes.find(Library.tracks) } catch (e: Exception) { AppLog.e("Duplikate", "Suche fehlgeschlagen", e); emptyList() }
            }
            dupBusy = false
            val n = exactDupes()
            if (n > 0) AppLog.i("Duplikate", "$n eindeutig doppelt")
        }
    }

    // ---------- Sleep-Timer ----------

    fun startSleep(minutes: Int) {
        Store.setSleepMinutes(app, minutes)
        // Im Jam gilt der Timer für die gemeinsame Ausgabe (dort, wo gespielt wird)
        if (jamRemote) { Jam.command(org.json.JSONObject().put("cmd", "sleep").put("min", minutes)); message = "Sleep-Timer gilt für den ganzen Jam"; return }
        SleepTimer.startSleep(minutes)
    }

    fun cancelSleep() { if (jamRemote) Jam.cmd("sleepOff") else SleepTimer.cancelSleep() }

    // ---------- Ausfaden (Lautstärke sinkt linear über die eingestellte Zeit) ----------

    fun startFade(minutes: Int) {
        Store.setFadeMinutes(app, minutes)
        if (jamRemote) { Jam.command(org.json.JSONObject().put("cmd", "fade").put("min", minutes)); message = "Ausklingen gilt für den ganzen Jam"; return }
        SleepTimer.startFade(minutes)
    }

    fun cancelFade() { if (jamRemote) Jam.cmd("fadeOff") else SleepTimer.cancelFade() }

    override fun onCleared() {
        if (Jam.host === jamHost) Jam.host = null
        Jam.onLibraryChanged = null
        Jam.onRemoteState = null
        Devices.onMessage = null
        // sonst schaltet der PC-Knopf über ein beendetes ViewModel (ohne Player) – dann greift die Ersatzlogik in Devices
        Devices.onRepeat = null
        Devices.onShuffle = null
        Devices.onShuffleSet = null
        Devices.onDislike = null
        Devices.onPlaylistsChanged = null
        Devices.onEdit = null
        SyncActivity.onIndex = null
        SyncActivity.onShared = null
        Devices.onAction = null
        Devices.onRadio = null
        Devices.onAutoAdd = null
        controller?.removeListener(listener)
        controller?.release()
        super.onCleared()
    }
}
