package de.musikplayer.app

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import android.os.Bundle

// Android Auto: Darstellung und Hörbuch-Fortschritt (Schlüssel aus androidx.media.utils.MediaConstants)
private const val STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
private const val STYLE_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
private const val STYLE_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
private const val SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
private const val COMPLETION_STATUS = "android.media.extra.PLAYBACK_STATUS"
private const val COMPLETION_PCT = "androidx.media.MediaItem.Extras.COMPLETION_PERCENTAGE"

/**
 * Wiedergabe-Dienst: Hintergrundwiedergabe, Benachrichtigung, Sperrbildschirm
 * und Android Auto (Reiter Bibliothek / Playlists / Hörbücher, eigene Tasten, Suche und Sprachbefehle).
 */
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var silenceTick: Runnable? = null

    companion object {
        var instance: PlaybackService? = null
            private set
    }

    /** Zuletzt hat eine andere App (z. B. Audible) den Ton übernommen. */
    @Volatile private var focusTaken = false

    /** Kurz nach dem Autostart: Hat eine andere App den Ton übernommen, noch einmal abspielen. Eigene Pause bleibt Pause. */
    fun retryAfterFocusLoss() {
        val p = session?.player ?: return
        if (!focusTaken || p.playWhenReady || Devices.outIsRemote) return
        CarStart.note(this, "Andere App hat den Ton übernommen – spiele erneut ab")
        p.play()
    }

    /** Car connected: load the last track so the car has something to show; [play] also starts it. */
    fun resumeForCar(play: Boolean) {
        if (Devices.outIsRemote) {
            if (!play) return
            // Im Auto spielt immer das Handy: eine noch gemerkte Ausgabe auf den PC zurückholen
            CarStart.note(this, "Ausgabe lag auf dem PC – zurück auf das Handy")
            Devices.backToPhone(play = false)
        }
        val p = session?.player ?: return
        if (p.mediaItemCount > 0) {
            if (play) { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
            return
        }
        exec.execute {
            val r = try { resumeItems(forPlay = true) } catch (e: Exception) { AppLog.e("Android Auto", "Fortsetzen", e); null }
                ?: run { if (play) CarStart.note(this, "Kein letztes Lied gespeichert"); return@execute }
            handler.post {
                val player = session?.player ?: return@post
                if (player.mediaItemCount == 0) {
                    val path = Store.resumePath
                    val ctx = Store.resumeContext
                    val pos = Store.resumePosMs
                    player.setMediaItems(r.mediaItems, r.startIndex, r.startPositionMs)
                    player.prepare()
                    // loading fires a track change that would save position 0
                    Store.setResume(this, path, ctx, pos)
                }
                if (play) player.play()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLog.init(this, "Wiedergabe-Dienst")
        Store.load(this)
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        SleepTimer.player = player
        player.addListener(resumeSaver)
        // Hörbücher: Stand merken und beim nächsten Start dort weitermachen
        BookMarks.load(this)
        attachBooks(player)
        Jam.player = player
        PlayOnce.player = player
        player.pauseAtEndOfMediaItems = PlayOnce.on
        player.addListener(Jam.errorSkipper)
        // Am Ende der Liste ähnliche Musik anhängen (Optionen › „Danach ähnliche Musik“)
        Autoplay.attach(this, player)
        // Verlauf: jedes Lied, das zu spielen beginnt (auch bei geschlossener App) – für „Zuletzt gehört“ und die Vorschläge
        History.load(this)
        val appCtx = applicationContext
        Thread { try { Tags.init(appCtx) } catch (e: Exception) { } }.apply { isDaemon = true; start() }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (mediaItem == null || !mediaItem.mediaId.startsWith("t:") || mediaItem.mediaId.startsWith("t:adj:")) return
                val t = Library.trackOf(mediaItem) ?: return
                History.played(t.path, contextOf(mediaItem) ?: "", reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            }
        })
        Output.start(this)
        // Lautstärke-Angleichung beim Abspielen (für Formate, die nicht in der Datei geändert werden können)
        // „Meine Geräte“: Liegt die Ausgabe auf dem PC, spielt dieses Handy nicht selbst. „Abspielen“ (Benachrichtigung,
        // Kopfhörer, App) geht dann an den PC.
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && Devices.outIsRemote) { player.playWhenReady = false; Devices.onPlayRequested() }
            }
        })
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Normalize.onTrack(player, mediaItem, player.audioSessionId)
                Spectrum.onTrackChanged()
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) = Normalize.onTrack(player, player.currentMediaItem, audioSessionId)
        })
        Spectrum.sessionIdProvider = { player.audioSessionId }
        // Tippen auf die Benachrichtigung / Mediensteuerung öffnet die App
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // spielt der PC: Lautstärketasten am Handy (auch gesperrt) steuern den PC
        session = MediaLibrarySession.Builder(this, RemoteVolumePlayer(this, player), LibraryCallback())
            .setSessionActivity(open)
            .build()
        refreshAuto()
        // Android Auto: Tasten (Herz, Zufall, Wiederholen …) bei jedem Wechsel auf den neuen Stand bringen
        player.addListener(object : Player.Listener {
            // Neue Liste im Player: gespeicherter Wiederholen-Stand dieser Liste gilt (Auto, Kopfhörer, nach Neustart)
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val k = pendingMode ?: return
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && player.mediaItemCount > 0) {
                    pendingMode = null
                    applySavedMode(player, k)
                }
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refreshAuto()
            override fun onRepeatModeChanged(repeatMode: Int) {
                refreshAuto()
                // Umschalten über Benachrichtigung, Sperrbildschirm oder Auto: als Stand der laufenden Liste merken
                if (RepeatGuard.active()) return
                val item = player.currentMediaItem ?: return
                if (repeatMode != Player.REPEAT_MODE_OFF) PlayOnce.on = false
                val v = if (PlayOnce.on) 3 else when (repeatMode) { Player.REPEAT_MODE_ALL -> 1; Player.REPEAT_MODE_ONE -> 2; else -> 0 }
                val key = modeKeyOf(contextOf(item))
                Store.setMode(this@PlaybackService, key, Store.modeOf(key).first, v)
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                focusTaken = !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshAuto()
            override fun onIsPlayingChanged(isPlaying: Boolean) = refreshAuto()
        })
        // Android Auto setzt die Wiedergabe nur fort, wenn die Sitzung beim Verbinden schon einen Zustand hat (letztes Lied, pausiert)
        if (!QueueKeep.closed(this)) resumeForCar(play = false)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Läuft die Musik gerade auf dem PC, soll Wegwischen der App sie dort nicht beenden
        if (Devices.outIsRemote) return
        // App aus der Übersicht weggewischt = Programm beenden, auch die Wiedergabe (und ein laufender Jam)
        Jam.shutdown()
        session?.player?.let { it.pause(); it.stop(); it.clearMediaItems() }
        stopSelf()
    }

    override fun onDestroy() {
        instance = null
        silenceTick?.let { handler.removeCallbacks(it) }
        bookTick?.let { handler.removeCallbacks(it) }
        session?.player?.removeListener(resumeSaver)
        session?.player?.removeListener(Jam.errorSkipper)
        if (Jam.player === session?.player) Jam.player = null
        if (PlayOnce.player === session?.player) PlayOnce.player = null
        SleepTimer.cancel()
        Normalize.release()
        SleepTimer.player = null
        Spectrum.stop()
        Spectrum.sessionIdProvider = null
        session?.let {
            it.player.release()
            it.release()
        }
        session = null
        exec.shutdown()
        super.onDestroy()
    }

    // ---------- Hilfen ----------

    private fun folderItem(id: String, title: String, extras: Bundle? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .apply { if (extras != null) setExtras(extras) }
                .build()
        )
        .build()

    // ---------- Android Auto: Darstellung ----------

    /** Darstellung im Auto: 1 = Liste, 2 = Kacheln (für die Einträge darunter). */
    private fun style(browsable: Int, playable: Int = 1) = Bundle().apply {
        putInt(STYLE_BROWSABLE, browsable); putInt(STYLE_PLAYABLE, playable)
    }

    /** Playlist bzw. Hörbuch als Kachel mit Bild; Hörbücher mit Fortschritt und „Weiterhören“. */
    private fun playlistItem(p: Playlist): MediaItem {
        val ex = Bundle()
        var sub: String? = null
        if (p.audio) {
            val m = BookMarks.of(p.id)
            val tracks = Library.tracksFor("p:${p.id}")
            val i = m?.let { mk -> tracks.indexOfFirst { it.path == Store.resolve(mk.path) } } ?: -1
            when {
                m != null && m.done -> ex.putInt(COMPLETION_STATUS, 2)
                m != null && i >= 0 -> {
                    val total = tracks.sumOf { it.durationMs }.coerceAtLeast(1L)
                    val heard = tracks.take(i).sumOf { it.durationMs } + m.posMs
                    ex.putInt(COMPLETION_STATUS, 1)
                    ex.putDouble(COMPLETION_PCT, (heard.toDouble() / total).coerceIn(0.0, 1.0))
                    sub = "Weiterhören · Kapitel ${i + 1}/${tracks.size} · ${formatDuration(m.posMs)}"
                }
                else -> ex.putInt(COMPLETION_STATUS, 0)
            }
        }
        return MediaItem.Builder()
            .setMediaId("p:${p.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(p.name)
                    .setSubtitle(sub ?: "${p.trackPaths.size} ${if (p.audio) "Kapitel" else "Lieder"}")
                    .setArtworkUri(android.net.Uri.parse("content://de.musikplayer.app.art/pl/${p.id}?c=${p.coverStamp}"))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(if (p.audio) MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS else MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                    .setExtras(ex)
                    .build()
            )
            .build()
    }

    /** Playlists (oder Hörbücher) wie in der App: Lieblingssongs, fixierte, dann zuletzt gehört. */
    private fun sortedPlaylists(audio: Boolean): List<Playlist> = Store.playlists.filter { it.audio == audio }
        .sortedWith(compareByDescending<Playlist> { it.id == FAV_ID }.thenByDescending { it.pinned }
            .thenByDescending { maxOf(History.lastOfPlaylist(it.id), if (audio) BookMarks.of(it.id)?.t ?: 0L else 0L) }
            .thenBy { it.name.lowercase() })

    /** Hörbuch mit Stand: oben ein Eintrag „Weiterhören“, der genau dort weitermacht. */
    private fun resumeItem(context: String): MediaItem? {
        val id = BookMarks.bookOf(context) ?: return null
        val m = BookMarks.resumable(id) ?: return null
        val tracks = Library.tracksFor(context)
        val i = tracks.indexOfFirst { it.path == Store.resolve(m.path) }
        if (i < 0) return null
        return MediaItem.Builder()
            .setMediaId("resume:$id")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Weiterhören")
                    .setSubtitle("Kapitel ${i + 1}/${tracks.size} · ${tracks[i].title} · ${formatDuration(m.posMs)}")
                    .setArtworkUri(android.net.Uri.parse("content://de.musikplayer.app.art/pl/$id?c=0"))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    /** „Weiterhören“ angetippt: ganzes Hörbuch ab dem gemerkten Kapitel (die Stelle setzt die Wiedergabe). */
    private fun resumeList(mediaId: String): MediaSession.MediaItemsWithStartPosition? {
        if (!mediaId.startsWith("resume:")) return null
        val ctx = "p:" + mediaId.removePrefix("resume:")
        val list = Library.tracksFor(ctx)
        if (list.isEmpty()) return null
        History.started(ctx, list)
        val key = modeKeyOf(ctx)
        pendingMode = key
        val (l, idx) = shuffledIfSaved(list, BookMarks.startIndex(ctx, list), key)
        return MediaSession.MediaItemsWithStartPosition(l.map { Library.mediaItem(it, ctx) }, idx, 0L)
    }

    /**
     * Eigene Tasten (Herz, Zufall, Wiederholen, Songradio …) auf den jetzigen Stand bringen.
     * Android Auto liest sie aus der System-Mediensitzung – die gibt es nur einmal für alle, deshalb gelten sie
     * für die ganze Sitzung (also auch für die Mediensteuerung am Smartphone). Nur an Auto direkt geschickt kamen sie dort nie an.
     */
    private fun refreshAuto() {
        val s = session ?: return
        try { s.setCustomLayout(AutoControls.layout(s.player)) } catch (e: Exception) { AppLog.e("Android Auto", "Tasten", e) }
    }

    /** Fertige Liste abspielen (Songradio aus dem Auto, wenn die App zu ist). */
    private fun startList(list: List<Track>, ctx: String) {
        val p = session?.player ?: return
        if (list.isEmpty()) return
        History.started(ctx, list)
        p.setMediaItems(list.map { Library.mediaItem(it, ctx) }, 0, 0L)
        p.prepare(); p.play()
    }

    /** "t:<Kontext>:<Titel-ID>" -> (Kontext, Titel-ID). Der Kontext darf selbst Doppelpunkte enthalten. */
    private fun parseId(id: String): Pair<String, Long>? {
        if (!id.startsWith("t:")) return null
        val last = id.lastIndexOf(':')
        if (last <= 1) return null
        val tid = id.substring(last + 1).toLongOrNull() ?: return null
        return id.substring(2, last) to tid
    }

    private fun resolve(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        // Fremdtitel („Öffnen mit“): Abspiel-URI steckt in den Anfrage-Daten
        if (External.isExternal(item)) {
            val uri = item.requestMetadata.mediaUri ?: return item
            return item.buildUpon().setUri(uri).build()
        }
        val (ctx, tid) = parseId(item.mediaId) ?: return item
        val t = Library.tracks.firstOrNull { it.id == tid } ?: return item
        return Library.mediaItem(t, ctx)
    }

    // ---------- Hörbücher: weiterhören, wo man aufgehört hat ----------

    private var bookTick: Runnable? = null

    private fun attachBooks(player: ExoPlayer) {
        fun bookNow(): Triple<String, Track, Long>? {
            val item = player.currentMediaItem ?: return null
            val (ctx, tid) = parseId(item.mediaId) ?: return null
            val id = BookMarks.bookOf(ctx) ?: return null
            val t = Library.tracks.firstOrNull { it.id == tid } ?: Library.allTracks.firstOrNull { it.id == tid } ?: return null
            return Triple(id, t, player.currentPosition.coerceAtLeast(0L))
        }
        fun save() { bookNow()?.let { (id, t, pos) -> BookMarks.save(this, id, t.path, pos) } }
        val tick = object : Runnable {
            override fun run() {
                save()
                if (player.isPlaying) handler.postDelayed(this, 10_000)
            }
        }
        bookTick = tick
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val now = bookNow() ?: return
                val (id, t, pos) = now
                // neu gestartet oder Kapitel angetippt: ist das das Kapitel, bei dem man aufgehört hat? Dann an die Stelle springen
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    val m = BookMarks.resumable(id)
                    if (m != null && Store.resolve(m.path) == t.path && m.posMs > 3000 && pos < 3000 &&
                        (t.durationMs <= 0 || m.posMs < t.durationMs - 3000)) {
                        player.seekTo(m.posMs)
                        AppLog.i("Hörbücher", "Weiter bei ${m.posMs / 1000} s")
                        return
                    }
                }
                BookMarks.save(this@PlaybackService, id, t.path, pos)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(tick)
                save()
                if (isPlaying) handler.postDelayed(tick, 10_000)
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // Vor-/Zurückspulen gleich merken
                if (reason == Player.DISCONTINUITY_REASON_SEEK) save()
            }
            override fun onPlaybackStateChanged(state: Int) {
                // letztes Kapitel zu Ende gehört: nächstes Mal von vorne
                if (state == Player.STATE_ENDED) bookNow()?.let { (id, _, _) -> BookMarks.finish(this@PlaybackService, id) }
            }
        })
    }

    // ---------- Wiedergabe fortsetzen (Kopfhörer-/Bluetooth-Taste, System-Mediensteuerung) ----------

    /** Speichert Lied, Kontext und Position bei jedem Liedwechsel und jeder Pause. Fremdtitel werden übersprungen. */
    private val resumeSaver = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { save(0L); queueSave() }
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = queueSave()
        private fun queueSave() { session?.player?.let { QueueKeep.save(this@PlaybackService, it) } }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) save(session?.player?.currentPosition ?: 0L)
        }
        private fun save(pos: Long) {
            val item = session?.player?.currentMediaItem ?: return
            val (ctx, tid) = parseId(item.mediaId) ?: return
            val t = Library.allTracks.firstOrNull { it.id == tid } ?: return
            Store.setResume(this@PlaybackService, t.path, ctx, pos.coerceAtLeast(0L))
        }
    }

    /** Liste, deren gespeicherter Zufall/Wiederholen beim nächsten Setzen der Liste im Player gilt. */
    @Volatile private var pendingMode: String? = null

    /** Gespeicherter Zufall eines Kontexts: das gewählte Lied bleibt vorn, der Rest wird gemischt. */
    private fun shuffledIfSaved(list: List<Track>, idx: Int, key: String): Pair<List<Track>, Int> {
        if (list.isEmpty() || idx !in list.indices || !Store.modeOf(key).first) return list to idx
        return (listOf(list[idx]) + list.filterIndexed { i, _ -> i != idx }.shuffled()) to 0
    }

    /** Gespeicherten Wiederholen-Stand eines Kontexts auf den Player legen. */
    private fun applySavedMode(p: Player, key: String) {
        val rep = repeatFor(key, Store.modeOf(key).second)
        RepeatGuard.quiet()
        p.repeatMode = when (rep) { 1 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
        PlayOnce.on = rep == 3
    }

    /** Zuletzt gespieltes Lied samt seiner Liste; ohne gespeicherten Stand: alle Titel ab dem ersten. [forPlay]: wirklich abspielen (nicht nur anzeigen). */
    private fun resumeItems(forPlay: Boolean = false): MediaSession.MediaItemsWithStartPosition? {
        Library.ensureLoaded(applicationContext)
        val path = Store.resolve(Store.resumePath)
        val ctx = Store.resumeContext
        val track = Library.allTracks.firstOrNull { it.path == path }
        // a book or blocked song is only resumed inside its own list
        val own = if (track != null) Library.tracksFor(ctx).takeIf { l -> l.any { it.id == track.id } } else null
        if (track != null && (own != null || Library.tracks.any { it.id == track.id })) {
            val list = own ?: listOf(track)
            val idx0 = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            val useCtx = ctx.ifEmpty { "all" }
            val key = modeKeyOf(useCtx)
            if (forPlay) pendingMode = key
            val (l, idx) = shuffledIfSaved(list, idx0, key)
            val items = QueueKeep.insert(l.map { Library.mediaItem(it, useCtx) }, idx, QueueKeep.restored(applicationContext))
            return MediaSession.MediaItemsWithStartPosition(items, idx, Store.resumePosMs)
        }
        val all = Library.tracksFor("all")
        if (all.isEmpty()) return null
        if (forPlay) pendingMode = "all"
        val (la, ia) = if (forPlay) shuffledIfSaved(all, 0, "all") else all to 0
        return MediaSession.MediaItemsWithStartPosition(la.map { Library.mediaItem(it, "all") }, ia, 0L)
    }

    // ---------- Browsing (Android Auto) ----------

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        /** Eigene Tasten (Android Auto) erlauben. */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            if (!base.isAccepted) return base
            val cmds = base.availableSessionCommands.buildUpon().apply {
                for (a in AutoControls.ALL) add(androidx.media3.session.SessionCommand(a, Bundle.EMPTY))
            }.build()
            return MediaSession.ConnectionResult.accept(cmds, base.availablePlayerCommands)
        }

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (AutoControls.isAuto(controller)) {
                AppLog.i("Android Auto", "verbunden: ${controller.packageName}")
                resumeForCar(play = false)
            }
            refreshAuto()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: Bundle
        ): ListenableFuture<androidx.media3.session.SessionResult> {
            val ok = try {
                AutoControls.handle(this@PlaybackService, session.player, customCommand.customAction) { l, c -> startList(l, c) }
            } catch (e: Exception) { AppLog.e("Android Auto", "Taste ${customCommand.customAction}", e); false }
            refreshAuto()
            // Änderungen über die App (Zufall, Wiederholen) kommen einen Moment später an
            handler.postDelayed({ refreshAuto() }, 400)
            return Futures.immediateFuture(androidx.media3.session.SessionResult(
                if (ok) androidx.media3.session.SessionResult.RESULT_SUCCESS else androidx.media3.session.SessionResult.RESULT_ERROR_BAD_VALUE))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            // System-Mediensteuerung fragt beim Fortsetzen nach dem „zuletzt gespielt“-Stamm
            if (params?.isRecent == true) Futures.immediateFuture(LibraryResult.ofItem(folderItem("recent", "Zuletzt gespielt"), params))
            else Futures.immediateFuture(LibraryResult.ofItem(folderItem("root", "Musik"), LibraryParams.Builder().setExtras(Bundle().apply {
                // Suche erlaubt; Standard: Ordner als Kacheln, Lieder als Liste
                putBoolean(SEARCH_SUPPORTED, true)
                putBoolean(STYLE_SUPPORTED, true)
                putInt(STYLE_BROWSABLE, 2); putInt(STYLE_PLAYABLE, 1)
            }).build()))

        /** Play-Taste am Kopfhörer/Auto oder in der System-Mediensteuerung, obwohl nichts geladen ist. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            exec.submit(Callable<MediaSession.MediaItemsWithStartPosition> {
                resumeItems(forPlay = true) ?: throw UnsupportedOperationException("Keine Lieder zum Fortsetzen")
            })

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            exec.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
                val items: List<MediaItem> = try {
                Library.ensureLoaded(applicationContext)
                when {
                    // Reiter oben im Auto (höchstens 4): Bibliothek, Playlists, Hörbücher
                    parentId == "root" -> listOf(
                        folderItem("songs", "Bibliothek", style(1, 1)),
                        folderItem("playlists", "Playlists", style(2, 1)),
                        folderItem("books", "Hörbücher", style(2, 1))
                    )
                    parentId == "songs" -> Library.tracksFor("all").map { Library.mediaItem(it, "all") }
                    parentId == "books" -> sortedPlaylists(true).map { playlistItem(it) }
                    parentId == "recent" -> resumeItems()?.let { r -> listOfNotNull(r.mediaItems.getOrNull(r.startIndex)) }.orEmpty()
                    parentId == "artists" -> Library.byArtist().keys.map { folderItem("a:$it", it) }
                    parentId == "playlists" -> sortedPlaylists(false).map { playlistItem(it) }
                    parentId.startsWith("a:") || parentId.startsWith("p:") ->
                        resumeItem(parentId).let { r -> listOfNotNull(r) + Library.tracksFor(parentId).map { Library.mediaItem(it, parentId) } }
                    else -> emptyList()
                }
                } catch (e: Exception) { emptyList() }
                val from = (page.toLong() * pageSize).coerceAtMost(items.size.toLong()).toInt()
                LibraryResult.ofItemList(ImmutableList.copyOf(items.drop(from).take(pageSize)), params)
            })

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> =
            exec.submit(Callable<LibraryResult<MediaItem>> {
                Library.ensureLoaded(applicationContext)
                val parsed = parseId(mediaId)
                val track = parsed?.let { (_, tid) -> Library.tracks.firstOrNull { it.id == tid } }
                when {
                    parsed != null && track != null -> LibraryResult.ofItem(Library.mediaItem(track, parsed.first), null)
                    mediaId == "root" -> LibraryResult.ofItem(folderItem("root", "Musik"), null)
                    mediaId == "recent" -> LibraryResult.ofItem(folderItem("recent", "Zuletzt gespielt"), null)
                    mediaId == "songs" -> LibraryResult.ofItem(folderItem("songs", "Bibliothek"), null)
                    mediaId == "books" -> LibraryResult.ofItem(folderItem("books", "Hörbücher"), null)
                    mediaId == "artists" -> LibraryResult.ofItem(folderItem("artists", "Interpreten"), null)
                    mediaId == "playlists" -> LibraryResult.ofItem(folderItem("playlists", "Playlists"), null)
                    mediaId.startsWith("a:") -> LibraryResult.ofItem(folderItem(mediaId, mediaId.substring(2)), null)
                    mediaId.startsWith("p:") -> LibraryResult.ofItem(
                        Store.playlists.firstOrNull { it.id == mediaId.substring(2) }?.let { playlistItem(it) } ?: folderItem(mediaId, "Playlist"),
                        null
                    )
                    else -> LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                }
            })

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            exec.submit(Callable<MutableList<MediaItem>> {
                Library.ensureLoaded(applicationContext)
                mediaItems.flatMap { m ->
                    val q = m.requestMetadata.searchQuery
                    if (q != null) Voice.resolve(q)?.tracks?.map { Library.mediaItem(it, "s") }.orEmpty()
                    else resumeList(m.mediaId)?.let { r -> r.mediaItems.drop(r.startIndex) } ?: listOf(resolve(m))
                }.toMutableList()
            })

        // Suche in Android Auto (Lupe bzw. Sprachsuche im Auto)
        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            exec.submit {
                Library.ensureLoaded(applicationContext)
                val n = Voice.resolve(query)?.tracks?.size ?: 0
                session.notifySearchResultChanged(browser, query, n, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            exec.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
                Library.ensureLoaded(applicationContext)
                val items = Voice.resolve(query)?.tracks.orEmpty().map { Library.mediaItem(it, "s") }
                val from = (page.toLong() * pageSize).coerceAtMost(items.size.toLong()).toInt()
                LibraryResult.ofItemList(ImmutableList.copyOf(items.drop(from).take(pageSize)), params)
            })

        /** Tippt man im Auto auf ein einzelnes Lied, wird die ganze Liste (Interpret, Playlist, Alle) in die Warteschlange gelegt. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            exec.submit(Callable<MediaSession.MediaItemsWithStartPosition> {
                Library.ensureLoaded(applicationContext)
                // Sprachbefehl über Android Auto / Assistant („Spiele Interstellar“): in der Bibliothek suchen
                val spoken = mediaItems.singleOrNull()?.requestMetadata?.searchQuery
                if (spoken != null) {
                    val r = Voice.resolve(spoken) ?: Voice.resolve(null)
                    if (r != null) {
                        AppLog.i("Sprachbefehl", "„$spoken“ → ${r.label}")
                        val list = if (r.shuffle) r.tracks.shuffled() else r.tracks
                        return@Callable MediaSession.MediaItemsWithStartPosition(list.map { Library.mediaItem(it, r.context) }, if (r.shuffle) 0 else r.start, 0L)
                    }
                }
                if (mediaItems.size == 1) {
                    val resumed = resumeList(mediaItems[0].mediaId)
                    if (resumed != null) return@Callable resumed
                    val parsed = parseId(mediaItems[0].mediaId)
                    if (parsed != null) {
                        val list = Library.tracksFor(parsed.first)
                        History.started(parsed.first, list)
                        val idx0 = list.indexOfFirst { it.id == parsed.second }
                        if (idx0 >= 0) {
                            val key = modeKeyOf(parsed.first)
                            pendingMode = key
                            val (l, idx) = shuffledIfSaved(list, idx0, key)
                            return@Callable MediaSession.MediaItemsWithStartPosition(
                                l.map { Library.mediaItem(it, parsed.first) }, idx, startPositionMs
                            )
                        }
                    }
                }
                MediaSession.MediaItemsWithStartPosition(mediaItems.map { resolve(it) }, startIndex, startPositionMs)
            })
    }
}
