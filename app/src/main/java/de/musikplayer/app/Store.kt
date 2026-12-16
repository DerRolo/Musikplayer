package de.musikplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Die feste Playlist „Lieblingssongs“ (Herz-Button). Kann nicht gelöscht oder umbenannt werden. */
const val FAV_ID = "fav"
const val FAV_NAME = "Lieblingssongs"

/**
 * Alles, was nur in der App lebt (keine Dateien werden kopiert):
 * Playlists, Interpret-Zuordnungen, Einstellungen. Gespeichert als JSON in der App.
 */
/** Lückenlos: Standard-Schwelle −60 dBFS – darunter ist es wirklich still (leise Intros bleiben). */
const val SILENCE_DEFAULT_THR = 33

private fun JSONArray?.toStringSet(): Set<String> =
    if (this == null) emptySet() else List(length()) { getString(it) }.toHashSet()

object Store {
    private const val FILE = "musikplayer.json"

    var playlists: List<Playlist> = emptyList()
        private set
    var folderArtists: Map<String, String> = emptyMap()
        private set
    var trackArtists: Map<String, String> = emptyMap()
        private set
    var sleepMinutes: Int = 30
        private set
    var fadeMinutes: Int = 30
        private set
    var albumGrid: Boolean = true
        private set
    var songGrid: Boolean = false
        private set
    /** Design: 0 = wie System, 1 = hell, 2 = dunkel; Farbvorlage (siehe Theme.kt). */
    var themeMode: Int = 0
        private set
    var themeId: String = "musikplayer"
        private set
    /** Zuletzt gewählte Sortierung je Ansicht (Interpreten, Alben, Playlists, Hörbücher, Jam-Reiter …). */
    var sortPrefs: Map<String, Int> = emptyMap()
        private set
    /** Sicherung: schon nach einer Wiederherstellung gefragt? (false nur bei frischer Installation) */
    var restoreOffered: Boolean = true
        private set
    /** Automatisch sichern (Standard an). */
    var autoBackup: Boolean = true
        private set
    /** App-Updates: beim Start automatisch auf GitHub nach einer neuen Version suchen. */
    var autoUpdate: Boolean = true
    /** Klang-IDs, Genres und Schlagwörter auch bei geschlossener App weiterrechnen (eigener Dienst, siehe [Analysis]). */
    var bgAnalysis: Boolean = true
        private set
    /** … bei geschlossener App nur, wenn das Handy lädt. */
    var bgOnlyCharging: Boolean = false
        private set
    /** „Danach ähnliche Musik“: am Ende einer Liste passende Lieder anhängen (siehe Autoplay). */
    var autoplay: Boolean = true
    /** Build-Nummer, deren Installation zuletzt gestartet wurde (0 = keine) – erkennt abgebrochene Installationen. */
    var updateTried: Int = 0
    /** „Trotzdem nutzen“ trotz unterschiedlicher Versionen von Handy und PC: gilt nur für genau dieses Paar („Handy|PC“). */
    var versionOverride: String = ""
    /** Download: nur geprüfte, legale Seiten anbieten (freie Websuche gesperrt). */
    var dlVerifiedOnly: Boolean = true
    /** Genres: von dir gesetzt (Pfad → Genres; leere Liste = bewusst keins). */
    var trackGenres: Map<String, List<String>> = emptyMap()
    /** Frühere Dateinamen (ohne Endung) je Lied – damit der Abgleich umbenannte Lieder wiedererkennt. */
    var oldNames: Map<String, List<String>> = emptyMap()
    /** Vorschläge (Autoplay): „Gefällt mir nicht“ je Herkunft (z. B. „p:<Playlist>“) → diese Lieder kommen danach seltener. */
    var autoDislike: Map<String, Set<String>> = emptyMap()
    /** Abgleich: Einträge, die nicht mehr vorgeschlagen werden sollen („ausblenden“). */
    var syncIgnore: Set<String> = emptySet()
    /** „Stille prüfen“: Lieder, bei denen das Überspringen bestätigt wurde („so lassen“). */
    var silenceOk: Set<String> = emptySet()
        private set
    /** Genres: Genre-Tag aus der Datei (Pfad → Rohtext, "" = keins). */
    var tagGenres: Map<String, String> = emptyMap()
        private set
    /** Genres: pro Lied aus MusicBrainz (Pfad → „Rock;Folk;Pop“, "" = nichts gefunden). Mehrere Genres je Lied. */
    var webGenres: Map<String, String> = emptyMap()
        private set
    /** Genres: automatisch erkannt pro Interpret (iTunes; "" = nicht gefunden). */
    var artistGenres: Map<String, String> = emptyMap()
        private set
    /** Genres automatisch erkennen (Tags lesen, Interpreten nachschlagen). */
    var autoGenres: Boolean = true
        private set
    /** Jam: Übernehmen meiner Lieder nur nach meiner Bestätigung. Wird beim Starten/Beitreten festgelegt. */
    var jamAskDownload: Boolean = false
        private set
    /** Jam: nie teilen (für andere unsichtbar) – einzelne Lieder (Pfad), Interpreten, Alben („Interpret\u0000Album“), Ordner. */
    var jamHiddenTracks: Set<String> = emptySet()
        private set
    var jamHiddenArtists: Set<String> = emptySet()
        private set
    var jamHiddenAlbums: Set<String> = emptySet()
        private set
    var jamHiddenFolders: Set<String> = emptySet()
        private set
    /** „Meine Geräte“: im Hintergrund für gekoppelte Geräte (PC-App) erreichbar sein. */
    var devReachable: Boolean = false
    /** „Meine Geräte“: Lautstärke des PCs (0–1), wenn er die Ausgabe hat. */
    var pcVolume: Float = 0.8f
    /** „Meine Geräte“: gekoppelte Geräte mit ihrem Schlüssel. */
    var pairedDevices: List<PairedDevice> = emptyList()
    /** Download: Zeitpunkt der letzten Suche nach neuen Dateien im Download-Ordner (ms). */
    var dlLastScan: Long = 0L
        private set
    var artistGrid: Boolean = true
        private set
    /** Wurde die Equalizer-Berechtigung schon einmal abgefragt? (Nicht bei jedem Öffnen erneut fragen.) */
    var eqAsked: Boolean = false
        private set
    var sortBy: SortBy = SortBy.Title
        private set
    /** 0 = Standardrichtung, 1 = umgekehrt, 2 = keine Sortierung (Reihenfolge der Bibliothek). */
    var sortLevel: Int = 0
        private set
    /** Lieder, die du schon gesehen hast (für „Neue Lieder“). */
    var knownPaths: Set<String> = emptySet()
        private set
    private var knownInit = false
    var playlistGrid: Boolean = false
        private set
    var audiobookGrid: Boolean = false
        private set
    var showAlbum: Boolean = false
        private set
    var blockedTracks: Set<String> = emptySet()
    /** Von Hand als Hörbuch markierte Dateien (zusätzlich gilt automatisch alles, was in einem Hörbuch steckt). */
    var bookTracks: Set<String> = emptySet()
        private set
    var blockedArtists: Set<String> = emptySet()
        private set
    var blockedFolders: Set<String> = emptySet()
        private set
    // Soft block: exclude from library and library shuffle, but keep searchable and available in playlists.
    var softBlockedTracks: Set<String> = emptySet()
        private set
    var softBlockedArtists: Set<String> = emptySet()
        private set
    var softBlockedFolders: Set<String> = emptySet()
        private set
    /** Wie oft ein Lied gestartet wurde (für „Meistgehört“). */
    var playCounts: Map<String, Int> = emptyMap()
        private set
    /** Von dir vergebene Albumnamen (nur in der App), je Dateipfad. */
    var trackAlbums: Map<String, String> = emptyMap()
    /** Eigene Lied-Cover: Dateipfad -> Dateiname in filesDir/trackcovers. */
    var trackCovers: Map<String, String> = emptyMap()
        private set
    /** Eigene Interpreten-Cover, Interpretname -> Dateiname in filesDir/artistcovers. */
    var artistCovers: Map<String, String> = emptyMap()
        private set
    /** Dateien, deren Namen du selbst festgelegt hast: der Dateiname ist dann der Titel in der App. */
    var userNamed: Set<String> = emptySet()
        private set
    /** „Lückenlos“: stumme Stellen am Anfang/Ende eines Liedes weglassen. */
    var skipSilence: Boolean = true
        private set
    /** Lieder, bei denen Anfang und Ende nie gekürzt werden (z. B. sehr leise Intros). */
    var trimOff: Set<String> = emptySet()
        private set
    /** Shuffle/Wiederholen pro Kontext: Schlüssel "all" (Bibliothek) oder "p:<Playlist-ID>", Wert "shuffle:repeat" (0/1 : 0/1/2). */
    var modes: Map<String, String> = emptyMap()
        private set
    /** Stille-Überspringen-Feineinstellung. */
    var silenceThr: Int = SILENCE_DEFAULT_THR // Amplitude (0–32767) unter der etwas als Stille gilt
        private set
    var silenceMinMs: Int = 1500       // erst Stille ab dieser Länge wird gekürzt
        private set
    var moveOnAssign: Boolean = true
    /** Schnell-Button „Dateinamen übernehmen“ im Player verschiebt auch in den Interpreten-Ordner. */
    var quickMove: Boolean = true
    /** Bearbeiten an/aus: aus = keine Namensvorschläge, keine Bearbeiten-Einträge, kein Aufräumen. Sperren bleibt. */
    var editMode: Boolean = true
    /** Songtext im großen Player: 0 aus, 1 Cover antippen, 2 Karte unter dem Player, 3 beides. */
    var lyricsMode: Int = 3
        private set
    /** Wie Handy und PC gleich bleiben: 0 = Abgleich (selbst starten), 1 = Syncthing (Ordner automatisch). */
    var syncMode: Int = 0
        private set
    /** Syncthing-Ordner am Handy ("" = <Speicher>/Music). */
    var syncFolder: String = ""
        private set
    /** Playlist-Dateien (Syncthing): je Playlist der Zeitstempel der zuletzt geschriebenen/gelesenen Datei. */
    var plStamps: Map<String, Long> = emptyMap()
        private set
    /**
     * Löschmarken: in der App gelöschte Playlists (Kennung → Name, Zeitpunkt). Über den Sync-Ordner an die anderen Geräte;
     * eine Datei, die älter ist als die Löschung, kommt so nicht zurück. Nach 180 Tagen vergessen.
     */
    var plDeleted: Map<String, Pair<String, Long>> = emptyMap()
        private set
    fun markPlaylistDeleted(ctx: Context, id: String, name: String, t: Long = System.currentTimeMillis()) {
        val keep = System.currentTimeMillis() - 180L * 24 * 3600 * 1000
        plDeleted = (plDeleted + (id to (name to t))).filterValues { it.second > keep }
        save(ctx)
    }
    fun clearPlaylistDeleted(ctx: Context, id: String) {
        if (id !in plDeleted) return
        plDeleted = plDeleted - id
        save(ctx)
    }
    /** Eingebautes Syncthing: Schlüssel für seine Schnittstelle, Bedingungen (nur WLAN, nur beim Laden), selbst pausiert. */
    private var stKey: String = ""
    var stWifiOnly: Boolean = true
        private set
    var stChargingOnly: Boolean = false
        private set
    var stUserPaused: Boolean = false
        private set
    /** Schnell-Sync (gilt am Handy und PC gleich): neue Lieder gehen ohne vorherige Klang-ID rüber. [fastSyncUnsent] = dem PC noch nicht gemeldet. */
    var fastSync: Boolean = false
        private set
    var fastSyncUnsent: Boolean = false
        private set
    /** „Automatisch synchronisieren“: aus = Syncthing ruht, bis man „Jetzt synchronisieren“ drückt. [lastSyncSig] = Stand des Ordners beim letzten Abgleich, [availDismissed] = weggewischter Hinweis. */
    var autoSync: Boolean = true
        private set
    /** Zuletzt gemeldeter Schalter „Automatisch synchronisieren“ des verbundenen PCs (bleibt auch ohne Verbindung gemerkt). */
    var peerAutoSync: Boolean = true
        private set
    /** Automatisch wird nur synchronisiert, wenn der Schalter auf BEIDEN Geräten an ist. */
    val autoSyncBoth: Boolean get() = autoSync && peerAutoSync
    var lastSyncSig: String = ""
        private set
    var availDismissed: String = ""
        private set
    /** Songtext-Zeitversatz je Lied (Schlüssel aus [Lyrics.keyOf]) in ms; + = Text kommt später. */
    var lyricsOffsets: Map<String, Long> = emptyMap()
        private set
    var silenceKeepMs: Int = 500       // so viel Stille bleibt stehen (Hall)
        private set
    var silenceTailMs: Int = 1000      // so viel Stille bleibt nach dem letzten Ton
        private set
    /** Ergebnis der Ton-Suche je Lied: "Größe:Schwelle:ersterTonMs:letzterTonMs". */
    var trims: Map<String, String> = emptyMap()
        private set
    var silenceStartSec: Int = 3       // nur in den ersten Sekunden des Liedes
        private set
    var silenceEndSec: Int = 6         // nur in den letzten Sekunden des Liedes
        private set
    var stripStrings: List<String> = emptyList()
    /** Wann der Namen-Filter zuletzt geändert wurde (hier oder übernommen) – die neuere Liste gilt auf allen Geräten. */
    var stripStamp: Long = 0L
        private set
    var recentSearches: List<String> = emptyList()
    /** Favorisierte Interpreten (Stern). */
    var favArtists: List<String> = emptyList()
    /** Höhe/Größe der Listenzeilen. */
    var rowScale: Float = 1.0f
        private set
    /** Zuletzt gespieltes Bibliothekslied (für „Wiedergabe fortsetzen“ per Kopfhörer-/System-Taste). */
    var resumePath: String = ""
        private set
    var resumeContext: String = ""
        private set
    var resumePosMs: Long = 0L
        private set
    /** Eigene Geräte-Kennung für den Jam (zufällig, bleibt erhalten). */
    var deviceId: String = ""
        private set
    /** Lautstärke angeglichen: Pfad → „Methode:dB“ (Gesamtänderung gegenüber dem Original, für das Zurücknehmen). */
    var normInfo: Map<String, String> = emptyMap()
        private set
    /** Papierkorb: gelöschte Lieder (30 Tage wiederherstellbar). */
    var trash: List<TrashItem> = emptyList()
        private set
    /** Profil: eigener Name (leer = Gerätename) und Profilbild (0 = keins, sonst Zeitstempel). */
    var profileName: String = ""
        private set
    var profileStamp: Long = 0L
        private set
    /** Developer Option: Bearbeiten im Jam erlauben (Standard aus; wirkt nur, wenn alle im Jam es an haben). */
    var devJamEdit: Boolean = false
        private set
    /** Für andere im WLAN sichtbar (Jam-Einladungen). */
    var jamVisible: Boolean = true
        private set

    private var loaded = false

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.filesDir, FILE)
        // Frische Installation: noch keine Daten → beim Start nach einer Sicherung fragen
        if (!f.exists()) { ensureFavorites(); restoreOffered = false; return }
        try {
            val o = JSONObject(f.readText())
            // Schalter zuerst lesen: scheitert weiter unten ein anderer Eintrag, dürfen sie nicht auf Standard zurückfallen
            // (sonst würde der nächste Speichervorgang sie überschreiben)
            autoSync = o.optBoolean("autoSyncOn", true); peerAutoSync = o.optBoolean("peerAutoSync", true)
            syncMode = o.optInt("syncMode", 0).coerceIn(0, 1); stUserPaused = o.optBoolean("stUserPaused", false)
            playlists = o.optJSONArray("playlists").mapObjects { p ->
                Playlist(
                    p.getString("id"), p.getString("name"), p.optJSONArray("tracks").strings(),
                    p.optBoolean("pinned", false), p.optString("desc", ""), p.optLong("cover", 0L),
                    p.optLong("lastAdded", 0L), p.optBoolean("audio", false), p.optString("owner", ""), p.optString("followOf", "")
                )
            }
            folderArtists = o.optJSONObject("folderArtists").toMap()
            trackArtists = o.optJSONObject("trackArtists").toMap()
            sleepMinutes = o.optInt("sleepMinutes", 30)
            fadeMinutes = o.optInt("fadeMinutes", 30)
            artistGrid = o.optBoolean("artistGrid", true)
            albumGrid = o.optBoolean("albumGrid", true)
            songGrid = o.optBoolean("songGrid", false)
            themeMode = o.optInt("themeMode", 0)
            themeId = o.optString("themeId", "musikplayer")
            sortPrefs = o.optJSONObject("sortPrefs")?.let { j -> j.keys().asSequence().associateWith { j.optInt(it) } }.orEmpty()
            autoUpdate = o.optBoolean("autoUpdate", true)
            bgAnalysis = o.optBoolean("bgAnalysis", true)
            bgOnlyCharging = o.optBoolean("bgOnlyCharging", false)
            autoplay = o.optBoolean("autoplay", true)
            updateTried = o.optInt("updateTried", 0)
            versionOverride = o.optString("versionOverride")
            dlVerifiedOnly = o.optBoolean("dlVerifiedOnly", true)
            devReachable = o.optBoolean("devReachable", false)
            pcVolume = o.optDouble("pcVolume", 0.8).toFloat().coerceIn(0f, 1f)
            jamAskDownload = o.optBoolean("jamAskDownload", false)
            autoGenres = o.optBoolean("autoGenres", true)
            syncIgnore = o.optJSONArray("syncIgnore").strings().toHashSet()
            silenceOk = o.optJSONArray("silenceOk").strings().toHashSet()
            autoDislike = o.optJSONObject("autoDislike")?.let { j ->
                j.keys().asSequence().associateWith { k -> j.optJSONArray(k).strings().toSet() }
            } ?: emptyMap()
            oldNames = o.optJSONObject("oldNames")?.let { j ->
                j.keys().asSequence().associateWith { k -> j.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty() }
            } ?: emptyMap()
            trackGenres = o.optJSONObject("trackGenres")?.let { j ->
                j.keys().asSequence().associateWith { k -> j.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty() }
            }.orEmpty()
            tagGenres = o.optJSONObject("tagGenres")?.let { j -> j.keys().asSequence().associateWith { j.optString(it) } }.orEmpty()
            webGenres = o.optJSONObject("webGenres")?.let { j -> j.keys().asSequence().associateWith { j.optString(it) } }.orEmpty()
            artistGenres = o.optJSONObject("artistGenres")?.let { j -> j.keys().asSequence().associateWith { j.optString(it) } }.orEmpty()
            jamHiddenTracks = o.optJSONArray("jamHiddenTracks").toStringSet()
            jamHiddenArtists = o.optJSONArray("jamHiddenArtists").toStringSet()
            jamHiddenAlbums = o.optJSONArray("jamHiddenAlbums").toStringSet()
            jamHiddenFolders = o.optJSONArray("jamHiddenFolders").toStringSet()
            pairedDevices = o.optJSONArray("pairedDevices")?.let { a -> List(a.length()) { PairedDevice.from(a.getJSONObject(it)) } }.orEmpty()
            dlLastScan = o.optLong("dlLastScan", 0L)
            restoreOffered = o.optBoolean("restoreOffered", true)
            autoBackup = o.optBoolean("autoBackup", true)
            eqAsked = o.optBoolean("eqAsked", false)
            sortBy = try { SortBy.valueOf(o.optString("sortBy", "Title")) } catch (e: Exception) { SortBy.Title }
            sortLevel = o.optInt("sortLevel", 0)
            knownInit = o.optBoolean("knownInit", false)
            playlistGrid = o.optBoolean("playlistGrid", false)
            audiobookGrid = o.optBoolean("audiobookGrid", false)
            showAlbum = o.optBoolean("showAlbum", false)
            blockedTracks = o.optJSONArray("blockedTracks").strings().toHashSet()
            bookTracks = o.optJSONArray("bookTracks").strings().toHashSet()
            blockedArtists = o.optJSONArray("blockedArtists").strings().toHashSet()
            blockedFolders = o.optJSONArray("blockedFolders").strings().toHashSet()
            softBlockedTracks = o.optJSONArray("softBlockedTracks").strings().toHashSet()
            softBlockedArtists = o.optJSONArray("softBlockedArtists").strings().toHashSet()
            softBlockedFolders = o.optJSONArray("softBlockedFolders").strings().toHashSet()
            playCounts = o.optJSONObject("playCounts").toMap().mapValues { it.value.toIntOrNull() ?: 0 }
            stripStrings = o.optJSONArray("stripStrings").strings()
            stripStamp = o.optLong("stripStamp", 0L)
            recentSearches = o.optJSONArray("recent").strings()
            favArtists = o.optJSONArray("favArtists").strings()
            rowScale = o.optDouble("rowScale2", 1.0).toFloat()
            resumePath = o.optString("resumePath", "")
            resumeContext = o.optString("resumeCtx", "")
            resumePosMs = o.optLong("resumePos", 0L)
            deviceId = o.optString("deviceId", "")
            jamVisible = o.optBoolean("jamVisible", true)
            profileName = o.optString("profileName", "")
            profileStamp = o.optLong("profileStamp", 0L)
            devJamEdit = o.optBoolean("devJamEdit", false)
            normInfo = o.optJSONObject("normInfo").toMap()
            trash = o.optJSONArray("trash")?.let { a -> List(a.length()) { TrashItem.from(a.getJSONObject(it)) } }.orEmpty()
            Names.extraStrip = stripStrings
            skipSilence = o.optBoolean("skipSilence", true)
            modes = o.optJSONObject("modes").toMap()
            // Update 24: viel strenger (−60 dB statt −44 dB) – leise Intros wurden sonst angeschnitten
            val strict = o.has("silenceThr2")
            silenceThr = if (strict) o.optInt("silenceThr2", SILENCE_DEFAULT_THR) else SILENCE_DEFAULT_THR
            silenceMinMs = o.optInt("silenceMinMs", 1500)
            trimOff = o.optJSONArray("trimOff")?.let { a -> List(a.length()) { a.getString(it) }.toHashSet() } ?: emptySet()
            moveOnAssign = o.optBoolean("moveOnAssign", true)
            quickMove = o.optBoolean("quickMove", true)
            editMode = o.optBoolean("editMode", true)
            lyricsMode = o.optInt("lyricsMode", 3).coerceIn(0, 3)
            syncMode = o.optInt("syncMode", 0).coerceIn(0, 1)
            syncFolder = o.optString("syncFolder")
            stKey = o.optString("stKey"); stWifiOnly = o.optBoolean("stWifiOnly", true); stChargingOnly = o.optBoolean("stChargingOnly", false)
            stUserPaused = o.optBoolean("stUserPaused", false)
            fastSync = o.optBoolean("fastSync", false); fastSyncUnsent = o.optBoolean("fastSyncUnsent", false)
            autoSync = o.optBoolean("autoSyncOn", true); peerAutoSync = o.optBoolean("peerAutoSync", true); lastSyncSig = o.optString("lastSyncSig"); availDismissed = o.optString("availDismissed")
            plStamps = o.optJSONObject("plStamps")?.let { j -> j.keys().asSequence().associateWith { j.optLong(it) } }.orEmpty()
            plDeleted = o.optJSONObject("plDeleted")?.let { j -> j.keys().asSequence().mapNotNull { k -> j.optJSONObject(k)?.let { x -> k to (x.optString("n") to x.optLong("t")) } }.toMap() }.orEmpty()
            lyricsOffsets = o.optJSONObject("lyricsOffsets")?.let { j -> j.keys().asSequence().associateWith { j.optLong(it) } }.orEmpty()
            silenceKeepMs = o.optInt("silenceKeepMs", 300)
            silenceTailMs = o.optInt("silenceTailMs", 1000)
            trims = o.optJSONObject("trims").toMap()
            silenceStartSec = o.optInt("silenceStartSec", 3)
            silenceEndSec = o.optInt("silenceEndSec", 6)
            userNamed = o.optJSONArray("userNamed").strings().toHashSet()
            trackAlbums = o.optJSONObject("trackAlbums").toMap()
            trackCovers = o.optJSONObject("trackCovers").toMap()
            artistCovers = o.optJSONObject("artistCovers").toMap()
            playlistPlays = o.optJSONObject("playlistPlays").toMap().mapValues { it.value.toIntOrNull() ?: 0 }
            knownPaths = o.optJSONArray("known").strings().toHashSet()
        } catch (e: Exception) {
            // kaputte Datei ignorieren, mit leeren Daten weitermachen
        }
        ensureFavorites()
    }

    private fun ensureFavorites() {
        if (playlists.none { it.id == FAV_ID }) playlists = listOf(Playlist(FAV_ID, FAV_NAME, emptyList())) + playlists
    }

    /** Herz an/aus. Neue Favoriten kommen nach vorn. Gibt zurück, ob das Lied jetzt ein Favorit ist. */
    private val aliases = HashMap<String, String>()
    @Synchronized fun resolve(path: String): String = aliases[path] ?: path

    @Synchronized
    fun toggleFavorite(ctx: Context, rawPath: String): Boolean {
        val path = resolve(rawPath)
        val fav = playlists.firstOrNull { it.id == FAV_ID } ?: return false
        val now = path !in fav.trackPaths
        playlists = playlists.map { p ->
            if (p.id != FAV_ID) p
            else p.copy(trackPaths = if (now) listOf(path) + p.trackPaths else p.trackPaths.filter { it != path })
        }
        save(ctx)
        return now
    }

    // Schreiben läuft absichtlich NICHT unter der Store-Sperre: sonst müssten Änderungen in der App aufs Speichern warten
    private val saveExec = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "StoreSave").apply { isDaemon = true } }
    private val saveLock = Any()
    private var saveQueued = false
    /** Dauer des letzten Schreibens: bei großer Datenbank / ausgelastetem Handy seltener schreiben (sonst schrieb die App fast ununterbrochen). */
    @Volatile private var lastWriteMs = 0L

    /**
     * Speichern im Hintergrund, gebündelt: Mehrere Änderungen kurz hintereinander (Herz, Playlist, Genres …) = ein Schreiben.
     * Vorher wurde bei jeder Kleinigkeit die ganze Datei auf dem Haupt-Thread neu geschrieben – bei 5.000 Liedern spürbar.
     * Die Daten selbst werden nur ersetzt, nie verändert; das Schreiben liest also immer einen gültigen Stand.
     */
    private fun save(ctx: Context) {
        val app = ctx.applicationContext
        synchronized(saveLock) { if (saveQueued) return; saveQueued = true }
        try { saveExec.schedule({ writeNow(app) }, (lastWriteMs * 5).coerceIn(400L, 15_000L), java.util.concurrent.TimeUnit.MILLISECONDS) }
        catch (e: Exception) { synchronized(saveLock) { saveQueued = false }; writeNow(app) }
    }

    /** Offene Änderungen sofort schreiben (beim Verlassen der App, vor einer Sicherung). Wartet höchstens 5 s. */
    fun flush(ctx: Context) {
        val app = ctx.applicationContext
        val pending = synchronized(saveLock) { saveQueued }
        if (!pending) return
        try { saveExec.submit { writeNow(app) }.get(5, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { }
    }

    private fun writeNow(ctx: Context) {
        synchronized(saveLock) { saveQueued = false }
        val t0 = System.currentTimeMillis()
        try { writeFile(ctx) } catch (e: Exception) {
            // z. B. gleichzeitig geänderte Daten: gleich noch einmal
            AppLog.w("Speichern", "Speichern fehlgeschlagen, neuer Versuch", e)
            save(ctx)
            return
        }
        val ms = System.currentTimeMillis() - t0
        lastWriteMs = ms
        if (ms > 300) AppLog.i("Speichern", "Datenbank gespeichert in $ms ms")
    }

    private fun writeFile(ctx: Context) {
        val o = JSONObject()
        o.put("playlists", JSONArray().also { arr ->
            for (p in playlists) arr.put(
                JSONObject().put("id", p.id).put("name", p.name)
                    .put("pinned", p.pinned).put("desc", p.description).put("cover", p.coverStamp)
                    .put("lastAdded", p.lastAdded).put("audio", p.audio).put("owner", p.owner).put("followOf", p.followOf)
                    .put("tracks", JSONArray().also { t -> p.trackPaths.forEach { t.put(it) } })
            )
        })
        o.put("folderArtists", JSONObject(folderArtists))
        o.put("trackArtists", JSONObject(trackArtists))
        o.put("sleepMinutes", sleepMinutes)
        o.put("fadeMinutes", fadeMinutes)
        o.put("artistGrid", artistGrid)
        o.put("albumGrid", albumGrid)
        o.put("songGrid", songGrid)
        o.put("themeMode", themeMode)
        o.put("themeId", themeId)
        o.put("sortPrefs", JSONObject(sortPrefs))
        o.put("autoUpdate", autoUpdate)
        o.put("bgAnalysis", bgAnalysis)
        o.put("bgOnlyCharging", bgOnlyCharging)
        o.put("autoplay", autoplay)
        o.put("updateTried", updateTried)
        o.put("versionOverride", versionOverride)
        o.put("dlVerifiedOnly", dlVerifiedOnly)
        o.put("devReachable", devReachable)
        o.put("pcVolume", pcVolume.toDouble())
        o.put("jamAskDownload", jamAskDownload)
        o.put("autoGenres", autoGenres)
        o.put("trackGenres", JSONObject().also { j -> trackGenres.forEach { (k, v) -> j.put(k, JSONArray(v)) } })
        o.put("syncIgnore", JSONArray(syncIgnore.toList()))
        o.put("silenceOk", JSONArray(silenceOk.toList()))
        o.put("autoDislike", JSONObject().also { j -> autoDislike.forEach { (k, v) -> j.put(k, JSONArray(v.toList())) } })
        o.put("oldNames", JSONObject().also { j -> oldNames.forEach { (k, v) -> j.put(k, JSONArray(v)) } })
        o.put("tagGenres", JSONObject(tagGenres))
        o.put("webGenres", JSONObject(webGenres))
        o.put("artistGenres", JSONObject(artistGenres))
        o.put("jamHiddenTracks", JSONArray(jamHiddenTracks.toList()))
        o.put("jamHiddenArtists", JSONArray(jamHiddenArtists.toList()))
        o.put("jamHiddenAlbums", JSONArray(jamHiddenAlbums.toList()))
        o.put("jamHiddenFolders", JSONArray(jamHiddenFolders.toList()))
        o.put("pairedDevices", JSONArray().also { a -> pairedDevices.forEach { a.put(it.toJson()) } })
        o.put("dlLastScan", dlLastScan)
        o.put("restoreOffered", restoreOffered)
        o.put("autoBackup", autoBackup)
        o.put("eqAsked", eqAsked)
        o.put("sortBy", sortBy.name)
        o.put("sortLevel", sortLevel)
        o.put("knownInit", knownInit)
        o.put("playlistGrid", playlistGrid)
        o.put("audiobookGrid", audiobookGrid)
        o.put("showAlbum", showAlbum)
        o.put("blockedTracks", JSONArray(blockedTracks.toList()))
        o.put("bookTracks", JSONArray(bookTracks.toList()))
        o.put("blockedArtists", JSONArray(blockedArtists.toList()))
        o.put("blockedFolders", JSONArray(blockedFolders.toList()))
        o.put("softBlockedTracks", JSONArray(softBlockedTracks.toList()))
        o.put("softBlockedArtists", JSONArray(softBlockedArtists.toList()))
        o.put("softBlockedFolders", JSONArray(softBlockedFolders.toList()))
        o.put("playCounts", JSONObject(playCounts.mapValues { it.value.toString() }))
        o.put("stripStrings", JSONArray(stripStrings))
        o.put("stripStamp", stripStamp)
        o.put("skipSilence", skipSilence)
        o.put("modes", JSONObject(modes))
        o.put("silenceThr2", silenceThr)
        o.put("trimOff", JSONArray(trimOff.toList()))
        o.put("silenceTailMs", silenceTailMs)
        o.put("trims", JSONObject(trims))
        o.put("silenceMinMs", silenceMinMs)
        o.put("moveOnAssign", moveOnAssign)
        o.put("quickMove", quickMove)
        o.put("editMode", editMode)
        o.put("lyricsMode", lyricsMode)
        o.put("syncMode", syncMode).put("syncFolder", syncFolder).put("plStamps", JSONObject(plStamps))
        o.put("plDeleted", JSONObject().also { j -> for ((k, v) in plDeleted) j.put(k, JSONObject().put("n", v.first).put("t", v.second)) })
        o.put("stKey", stKey).put("stWifiOnly", stWifiOnly).put("stChargingOnly", stChargingOnly).put("stUserPaused", stUserPaused)
        o.put("fastSync", fastSync).put("fastSyncUnsent", fastSyncUnsent)
        o.put("autoSyncOn", autoSync).put("peerAutoSync", peerAutoSync).put("lastSyncSig", lastSyncSig).put("availDismissed", availDismissed)
        o.put("lyricsOffsets", JSONObject(lyricsOffsets))
        o.put("silenceKeepMs", silenceKeepMs)
        o.put("silenceStartSec", silenceStartSec)
        o.put("silenceEndSec", silenceEndSec)
        o.put("userNamed", JSONArray(userNamed.toList()))
        o.put("trackAlbums", JSONObject(trackAlbums))
        o.put("trackCovers", JSONObject(trackCovers))
        o.put("artistCovers", JSONObject(artistCovers))
        o.put("playlistPlays", JSONObject(playlistPlays.mapValues { it.value.toString() }))
        o.put("recent", JSONArray(recentSearches))
        o.put("favArtists", JSONArray(favArtists))
        o.put("rowScale2", rowScale.toDouble())
        o.put("resumePath", resumePath)
        o.put("resumeCtx", resumeContext)
        o.put("resumePos", resumePosMs)
        o.put("deviceId", deviceId)
        o.put("jamVisible", jamVisible)
        o.put("profileName", profileName)
        o.put("profileStamp", profileStamp)
        o.put("devJamEdit", devJamEdit)
        o.put("normInfo", JSONObject(normInfo))
        o.put("trash", JSONArray().also { a -> trash.forEach { a.put(it.toJson()) } })
        o.put("known", JSONArray().also { a -> knownPaths.forEach { a.put(it) } })
        val tmp = File(ctx.filesDir, "$FILE.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(File(ctx.filesDir, FILE))
        // Automatische Sicherung anstoßen (gebündelt, nicht bei jeder Kleinigkeit sofort)
        Backup.changed(ctx)
    }

    fun setRestoreOffered(ctx: Context) { restoreOffered = true; save(ctx) }
    fun setAutoBackup(ctx: Context, on: Boolean) { autoBackup = on; save(ctx) }

    /** Nach dem Wiederherstellen einer Sicherung alles neu einlesen. */
    @Synchronized
    fun reload(ctx: Context) { loaded = false; load(ctx) }

    // ---------- Playlists ----------

    /** Reihenfolge in Auswahl und Übersicht: Lieblingssongs, dann fixierte, dann nach zuletzt Hinzugefügtem. */
    fun ordered(list: List<Playlist>): List<Playlist> {
        val rest = list.filter { it.id != FAV_ID }
        return list.filter { it.id == FAV_ID } +
            rest.filter { it.pinned } +
            rest.filter { !it.pinned }.sortedByDescending { maxOf(it.lastAdded, it.id.toLongOrNull() ?: 0L) }
    }

    /** Wie oft ein Lied aus dieser Playlist gestartet wurde. */
    var playlistPlays: Map<String, Int> = emptyMap()
        private set

    fun incPlaylistPlay(ctx: Context, id: String) {
        playlistPlays = playlistPlays + (id to ((playlistPlays[id] ?: 0) + 1))
        save(ctx)
    }

    /** Für den Playlist-Reiter: Lieblingssongs, fixierte, dann nach Häufigkeit des Hörens. */
    fun orderedByUse(list: List<Playlist>): List<Playlist> {
        val rest = list.filter { it.id != FAV_ID }
        return list.filter { it.id == FAV_ID } +
            rest.filter { it.pinned } +
            rest.filter { !it.pinned }.sortedWith(
                compareByDescending<Playlist> { playlistPlays[it.id] ?: 0 }.thenByDescending { maxOf(it.lastAdded, it.id.toLongOrNull() ?: 0L) }
            )
    }

    fun setPinned(ctx: Context, id: String, pinned: Boolean) {
        playlists = playlists.map { if (it.id == id) it.copy(pinned = pinned) else it }
        save(ctx)
    }

    fun editPlaylist(ctx: Context, id: String, name: String, description: String) {
        playlists = playlists.map {
            if (it.id == id) it.copy(name = if (id == FAV_ID || name.isBlank()) it.name else name.trim(), description = description.trim()) else it
        }
        save(ctx)
    }

    fun setCoverStamp(ctx: Context, id: String, stamp: Long) {
        playlists = playlists.map { if (it.id == id) it.copy(coverStamp = stamp) else it }
        save(ctx)
    }

    /** Hersteller setzen (leer = wieder eine eigene Playlist). Lieblingssongs bleiben immer eigene. */
    fun setOwner(ctx: Context, id: String, owner: String) {
        val o = owner.trim().replace(Regex("[\\r\\n]+"), " ")
        playlists = playlists.map { if (it.id == id && id != FAV_ID) it.copy(owner = o) else it }
        save(ctx)
    }

    /**
     * Folgen: Kopie in die eigenen Playlists. Der Name bekommt „ (Kopie)“, weil Playlists über ihren Namen als Datei abgeglichen werden –
     * gleicher Name hieße, dass Original und Kopie sich überschreiben.
     */
    fun followPlaylist(ctx: Context, id: String): Playlist? {
        val src = playlists.firstOrNull { it.id == id } ?: return null
        var name = src.name + " (Kopie)"
        var n = 2
        while (playlists.any { it.name.equals(name, ignoreCase = true) }) { name = src.name + " (Kopie $n)"; n++ }
        val now = System.currentTimeMillis()
        val p = Playlist(now.toString(), name, src.trackPaths, description = src.description, lastAdded = now, audio = src.audio, followOf = src.name)
        playlists = playlists + p
        copyCover(ctx, src.id, p.id)
        save(ctx)
        return playlists.firstOrNull { it.id == p.id } ?: p
    }

    /** Eigenes Bild einer Playlist für eine andere Playlist übernehmen (Datei kopieren, Stempel setzen). */
    private fun copyCover(ctx: Context, fromId: String, toId: String) {
        val src = playlists.firstOrNull { it.id == fromId } ?: return
        if (src.coverStamp <= 0L) return
        try {
            val dir = java.io.File(ctx.filesDir, "covers")
            val from = java.io.File(dir, "$fromId.jpg")
            if (!from.isFile) return
            from.copyTo(java.io.File(dir, "$toId.jpg"), overwrite = true)
            playlists = playlists.map { if (it.id == toId) it.copy(coverStamp = System.currentTimeMillis()) else it }
        } catch (e: Exception) { }
    }

    /**
     * Diese Playlist ist eine Kopie („Folgen“, z. B. am PC angelegt): Original merken und – solange noch kein eigenes Bild da ist –
     * dessen Bild übernehmen.
     */
    fun setFollowOf(ctx: Context, id: String, from: String) {
        val f = from.trim()
        val me = playlists.firstOrNull { it.id == id } ?: return
        if (me.followOf == f) return
        playlists = playlists.map { if (it.id == id) it.copy(followOf = f) else it }
        if (f.isNotEmpty() && me.coverStamp == 0L) playlists.firstOrNull { it.id != id && it.name.equals(f, ignoreCase = true) }?.let { copyCover(ctx, it.id, id) }
        save(ctx)
    }

    fun setAudio(ctx: Context, id: String, audio: Boolean) {
        playlists = playlists.map { if (it.id == id) it.copy(audio = audio) else it }
        save(ctx)
    }

    // ---------- Sperrliste ----------

    fun isBlocked(t: Track): Boolean =
        t.path in blockedTracks || t.folder in blockedFolders || (t.artist != UNKNOWN_ARTIST && t.artist in blockedArtists)

    /**
     * Hörbuch statt Musik: von Hand markiert oder steckt in einem Hörbuch. Erscheint nicht in Bibliothek, Suche, Playlists-Vorschlägen,
     * Songradio und Mixen – nur im Hörbuch-Bereich (mit gemerkter Stelle). Unabhängig vom Sperren.
     */
    fun isBook(t: Track): Boolean = t.path in bookTracks || t.path in audioPaths() || BookFolders.covers(relOf(t.path))
    private fun relOf(path: String): String = try { val r = PlaylistFiles.root().path + "/"; if (path.startsWith(r)) path.removePrefix(r) else path } catch (e: Exception) { path }
    private var audioSrc: List<Playlist>? = null
    private var audioSet: Set<String> = emptySet()
    @Synchronized private fun audioPaths(): Set<String> {
        val p = playlists
        if (p !== audioSrc) { audioSet = p.filter { it.audio }.flatMap { it.trackPaths }.toHashSet(); audioSrc = p }
        return audioSet
    }
    fun markBooks(ctx: Context, paths: Collection<String>, on: Boolean) {
        bookTracks = if (on) bookTracks + paths else bookTracks - paths.toSet()
        save(ctx)
    }

    fun isSoftBlocked(t: Track): Boolean =
        t.path in softBlockedTracks || t.folder in softBlockedFolders || (t.artist != UNKNOWN_ARTIST && t.artist in softBlockedArtists)

    fun softBlockTracks(ctx: Context, paths: Collection<String>) { softBlockedTracks = softBlockedTracks + paths; save(ctx) }
    fun softUnblockTracks(ctx: Context, paths: Collection<String>) { softBlockedTracks = softBlockedTracks - paths.toSet(); save(ctx) }
    fun softBlockArtist(ctx: Context, name: String) { softBlockedArtists = softBlockedArtists + name; save(ctx) }
    fun softUnblockArtist(ctx: Context, name: String) { softBlockedArtists = softBlockedArtists - name; save(ctx) }
    fun softBlockFolder(ctx: Context, path: String) { softBlockedFolders = softBlockedFolders + path; save(ctx) }
    fun softUnblockFolder(ctx: Context, path: String) { softBlockedFolders = softBlockedFolders - path; save(ctx) }

    fun promoteTrackToHard(ctx: Context, path: String) { softBlockedTracks = softBlockedTracks - path; blockedTracks = blockedTracks + path; save(ctx) }
    fun promoteArtistToHard(ctx: Context, name: String) { softBlockedArtists = softBlockedArtists - name; blockedArtists = blockedArtists + name; save(ctx) }
    fun promoteFolderToHard(ctx: Context, path: String) { softBlockedFolders = softBlockedFolders - path; blockedFolders = blockedFolders + path; save(ctx) }

    fun blockTracks(ctx: Context, paths: Collection<String>) { blockedTracks = blockedTracks + paths; save(ctx) }
    fun unblockTracks(ctx: Context, paths: Collection<String>) { blockedTracks = blockedTracks - paths.toSet(); softBlockedTracks = softBlockedTracks - paths.toSet(); save(ctx) }
    fun blockArtist(ctx: Context, name: String) { blockedArtists = blockedArtists + name; save(ctx) }
    fun unblockArtist(ctx: Context, name: String) { blockedArtists = blockedArtists - name; softBlockedArtists = softBlockedArtists - name; save(ctx) }
    fun blockFolder(ctx: Context, path: String) { blockedFolders = blockedFolders + path; save(ctx) }
    fun unblockFolder(ctx: Context, path: String) { blockedFolders = blockedFolders - path; softBlockedFolders = softBlockedFolders - path; save(ctx) }

    // ---------- Zähler, Filter, Suchverlauf ----------

    @Synchronized
    fun setArtistCover(ctx: Context, artist: String, file: String?) {
        artistCovers = if (file.isNullOrBlank()) artistCovers - artist else artistCovers + (artist to file)
        save(ctx)
    }

    @Synchronized
    fun setTrackCover(ctx: Context, paths: List<String>, file: String?) {
        // alte Pfade (z. B. aus einer noch nicht aktualisierten Liste) auf den aktuellen Pfad umlenken
        val cur = paths.map { resolve(it) }
        trackCovers = if (file == null) trackCovers - cur.toSet() - paths.toSet() else trackCovers + cur.associateWith { file }
        save(ctx)
    }

    fun setSilenceOk(ctx: Context, path: String, ok: Boolean) { silenceOk = if (ok) silenceOk + path else silenceOk - path; save(ctx) }
    fun addSyncIgnore(ctx: Context, keys: Collection<String>) { if (keys.isNotEmpty()) { syncIgnore = syncIgnore + keys; save(ctx) } }
    fun clearSyncIgnore(ctx: Context) { syncIgnore = emptySet(); save(ctx) }

    /** Kein Album (auch nicht aus dem Tag) – für „Album aufheben“. [on] = false nimmt das wieder zurück. */
    fun setNoAlbum(ctx: Context, paths: List<String>, on: Boolean) {
        trackAlbums = if (on) trackAlbums + paths.associateWith { "" } else trackAlbums - paths.filter { trackAlbums[it] == "" }.toSet()
        save(ctx)
    }

    fun setAlbum(ctx: Context, paths: List<String>, album: String?) {
        trackAlbums = if (album.isNullOrBlank()) trackAlbums - paths.toSet() else trackAlbums + paths.associateWith { album.trim() }
        save(ctx)
    }

    fun setQuickMove(ctx: Context, on: Boolean) { quickMove = on; save(ctx) }
    fun setEditMode(ctx: Context, on: Boolean) { editMode = on; save(ctx) }
    @Synchronized
    fun stApiKey(ctx: Context): String {
        if (stKey.isEmpty()) { stKey = java.util.UUID.randomUUID().toString().replace("-", ""); save(ctx) }
        return stKey
    }
    fun stApiKeyOrEmpty(): String = stKey
    fun setStWifiOnly(ctx: Context, on: Boolean) { stWifiOnly = on; save(ctx) }
    fun setStChargingOnly(ctx: Context, on: Boolean) { stChargingOnly = on; save(ctx) }
    fun setStUserPaused(ctx: Context, on: Boolean) { stUserPaused = on; save(ctx) }
    fun setFastSync(ctx: Context, on: Boolean, unsent: Boolean) { fastSync = on; fastSyncUnsent = unsent; save(ctx) }
    fun clearFastSyncUnsent(ctx: Context) { fastSyncUnsent = false; save(ctx) }
    fun setAutoSync(ctx: Context, on: Boolean) { autoSync = on; save(ctx) }
    fun setPeerAutoSync(ctx: Context, on: Boolean) { if (peerAutoSync == on) return; peerAutoSync = on; save(ctx) }
    fun setLastSyncSig(ctx: Context, sig: String) { lastSyncSig = sig; availDismissed = ""; save(ctx) }
    fun setAvailDismissed(ctx: Context, key: String) { availDismissed = key; save(ctx) }

    fun setSyncMode(ctx: Context, m: Int) { syncMode = m.coerceIn(0, 1); save(ctx) }
    fun setSyncFolder(ctx: Context, path: String) { syncFolder = path; save(ctx) }
    fun setPlStamp(ctx: Context, id: String, t: Long) { plStamps = plStamps + (id to t); save(ctx) }

    /** Playlist-Inhalt ersetzen (aus einer Playlist-Datei, die am PC geändert wurde). */
    @Synchronized
    fun setPlaylistPaths(ctx: Context, id: String, paths: List<String>) {
        playlists = playlists.map { p -> if (p.id == id) p.copy(trackPaths = paths.map { resolve(it) }) else p }
        save(ctx)
    }

    fun setLyricsMode(ctx: Context, m: Int) { lyricsMode = m.coerceIn(0, 3); save(ctx) }
    fun setLyricsOffset(ctx: Context, key: String, ms: Long) { lyricsOffsets = if (ms == 0L) lyricsOffsets - key else lyricsOffsets + (key to ms); save(ctx) }
    /** Genres: Online-Ergebnisse vergessen, damit neu gesucht wird (deine eigenen bleiben). */
    @Synchronized
    fun clearWebGenres(ctx: Context) { webGenres = emptyMap(); artistGenres = artistGenres.filterValues { it.isNotBlank() }; save(ctx) }
    fun setMoveOnAssign(ctx: Context, on: Boolean) { moveOnAssign = on; save(ctx) }
    fun setSkipSilence(ctx: Context, on: Boolean) { skipSilence = on; save(ctx) }
    fun setTrimOff(ctx: Context, path: String, off: Boolean) { trimOff = if (off) trimOff + path else trimOff - path; save(ctx) }

    fun setSilence(ctx: Context, thr: Int, leadMs: Int, tailMs: Int) {
        silenceThr = thr; silenceKeepMs = leadMs; silenceTailMs = tailMs
        save(ctx)
    }

    /** Ohne sofortiges Speichern (für den Hintergrund-Abgleich); danach [flushTrims] aufrufen. */
    fun setTrimLazy(path: String, value: String) { trims = trims + (path to value) }
    fun flushTrims(ctx: Context) = save(ctx)

    /** Stille-Messung eines Liedes verwerfen (z. B. nach Lautstärkeänderung der Datei). */
    fun clearTrim(ctx: Context, path: String) { if (path in trims) { trims = trims - path; save(ctx) } }

    fun setNormInfo(ctx: Context, path: String, value: String?) {
        normInfo = if (value == null) normInfo - path else normInfo + (path to value)
        save(ctx)
    }

    fun setTrim(ctx: Context, path: String, value: String) {
        trims = trims + (path to value)
        save(ctx)
    }

    /** Gespeicherter Modus eines Kontexts: (Shuffle, Wiederholen 0=aus 1=alle 2=eins). */
    fun modeOf(key: String): Pair<Boolean, Int> {
        val p = modes[key]?.split(":") ?: return false to 0
        return (p.getOrNull(0) == "1") to (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    /** Geräte-Kennung für den Jam; wird beim ersten Mal erzeugt und gespeichert. */
    @Synchronized
    fun ensureDeviceId(ctx: Context): String {
        load(ctx)
        if (deviceId.isBlank()) { deviceId = java.util.UUID.randomUUID().toString().replace("-", "").take(16); save(ctx) }
        return deviceId
    }

    fun setJamVisible(ctx: Context, on: Boolean) { jamVisible = on; save(ctx) }
    fun setProfileName(ctx: Context, name: String) { profileName = name.trim().take(40); save(ctx) }
    fun setProfileStamp(ctx: Context, stamp: Long) { profileStamp = stamp; save(ctx) }
    fun setDevJamEdit(ctx: Context, on: Boolean) { devJamEdit = on; save(ctx) }

    @Synchronized
    fun addTrash(ctx: Context, items: List<TrashItem>) { trash = items + trash; save(ctx) }

    @Synchronized
    fun removeTrash(ctx: Context, ids: Set<String>) { trash = trash.filter { it.id !in ids }; save(ctx) }

    /** Merkt sich, wo die Wiedergabe zuletzt stand. Fremdtitel (nicht in der Bibliothek) werden nie gespeichert. */
    fun setResume(ctx: Context, path: String, context: String, posMs: Long) {
        if (path == resumePath && context == resumeContext && kotlin.math.abs(posMs - resumePosMs) < 1000) return
        resumePath = path
        resumeContext = context
        resumePosMs = posMs
        save(ctx)
    }

    fun setAutoDislike(ctx: Context, source: String, path: String, on: Boolean) {
        val cur = autoDislike[source].orEmpty()
        val nu = if (on) cur + path else cur - path
        autoDislike = if (nu.isEmpty()) autoDislike - source else autoDislike + (source to nu)
        save(ctx)
    }

    fun setMode(ctx: Context, key: String, shuffle: Boolean, repeat: Int) {
        modes = modes + (key to "${if (shuffle) 1 else 0}:$repeat")
        save(ctx)
    }

    /**
     * Duplikat gelöscht: eigene Zuordnungen auf das behaltene Lied übertragen – Playlists und Hörbücher (an derselben Stelle;
     * steht es dort schon, fällt nur der alte Eintrag weg), Lieblingssongs (sind eine Playlist), Höranzahl.
     * [map] gelöscht → behalten (null = nichts behalten: Eintrag entfernen, damit kein toter Eintrag bleibt).
     * Rückgabe: alter Stand (Playlists, Höranzahl) für „Rückgängig“.
     */
    fun transferAssignments(ctx: Context, map: Map<String, String?>): Pair<List<Playlist>, Map<String, Int>> {
        val before = playlists to playCounts
        if (map.isEmpty()) return before
        playlists = playlists.map { p ->
            if (p.trackPaths.none { it in map }) p else {
                val out = ArrayList<String>(p.trackPaths.size)
                val have = p.trackPaths.filter { it !in map }.toHashSet()
                for (x in p.trackPaths) {
                    if (x !in map) { out += x; continue }
                    val k = map[x] ?: continue            // nichts behalten → Eintrag weg
                    if (have.add(k)) out += k              // behaltenes Lied an dieselbe Stelle (nur einmal)
                }
                p.copy(trackPaths = out)
            }
        }
        val m = playCounts.toMutableMap()
        for ((from, to) in map) { val n = m.remove(from) ?: 0; if (to != null && n > 0) m[to] = (m[to] ?: 0) + n }
        playCounts = m
        save(ctx)
        return before
    }

    /** „Rückgängig“ zu [transferAssignments]. */
    fun restoreAssignments(ctx: Context, before: Pair<List<Playlist>, Map<String, Int>>) {
        playlists = before.first; playCounts = before.second
        save(ctx)
    }

    /** Höranzahl vom PC dazurechnen (dort ohne Handy gehört). */
    fun addPlays(ctx: Context, add: Map<String, Int>) {
        if (add.isEmpty()) return
        val m = playCounts.toMutableMap()
        for ((p, n) in add) if (n > 0) m[p] = (m[p] ?: 0) + n
        playCounts = m
        save(ctx)
    }

    fun incPlay(ctx: Context, path: String) {
        playCounts = playCounts + (path to ((playCounts[path] ?: 0) + 1))
        save(ctx)
    }

    fun setStripStrings(ctx: Context, list: List<String>, stamp: Long = System.currentTimeMillis()) {
        stripStrings = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        stripStamp = stamp
        Names.extraStrip = stripStrings
        save(ctx)
    }

    fun addRecentSearch(ctx: Context, q: String) {
        val t = q.trim()
        if (t.length < 2) return
        recentSearches = (listOf(t) + recentSearches.filter { !it.equals(t, true) }).take(5)
        save(ctx)
    }

    fun removeRecentSearch(ctx: Context, q: String) {
        recentSearches = recentSearches.filter { it != q }
        save(ctx)
    }

    fun setPlaylistGrid(ctx: Context, grid: Boolean, audio: Boolean = false) {
        if (audio) audiobookGrid = grid else playlistGrid = grid
        save(ctx)
    }

    fun setShowAlbum(ctx: Context, enabled: Boolean) {
        showAlbum = enabled
        save(ctx)
    }

    fun createPlaylist(ctx: Context, name: String, audio: Boolean = false): Playlist {
        val p = Playlist(System.currentTimeMillis().toString(), name.trim(), emptyList(), audio = audio)
        playlists = playlists + p
        save(ctx)
        return p
    }

    fun renamePlaylist(ctx: Context, id: String, name: String) {
        if (id == FAV_ID) return
        playlists = playlists.map { if (it.id == id) it.copy(name = name.trim()) else it }
        save(ctx)
    }

    fun deletePlaylist(ctx: Context, id: String) {
        if (id == FAV_ID) return
        playlists = playlists.filter { it.id != id }
        save(ctx)
    }

    /** Fügt Pfade hinzu. Mit [skipDuplicates] werden Lieder übersprungen, die schon in der Playlist sind. */
    @Synchronized
    fun addToPlaylist(ctx: Context, id: String, rawPaths: List<String>, skipDuplicates: Boolean = true) {
        val paths = rawPaths.map { resolve(it) }
        playlists = playlists.map { p ->
            if (p.id != id) p
            else if (skipDuplicates) {
                val have = p.trackPaths.toHashSet()
                val add = paths.filter { have.add(it) }
                if (add.isEmpty()) p else p.copy(trackPaths = p.trackPaths + add, lastAdded = System.currentTimeMillis())
            } else p.copy(trackPaths = p.trackPaths + paths, lastAdded = System.currentTimeMillis())
        }
        save(ctx)
    }

    /** Entfernt den Eintrag an Position [index] (ein Lied kann mehrfach vorkommen). */
    fun removeFromPlaylistAt(ctx: Context, id: String, index: Int) = removeFromPlaylistAt(ctx, id, listOf(index))

    /** Mehrere Einträge auf einmal entfernen – einmal speichern statt je Lied (100 Lieder = 1× statt 100×). */
    fun removeFromPlaylistAt(ctx: Context, id: String, indices: Collection<Int>) {
        if (indices.isEmpty()) return
        val drop = indices.toHashSet()
        playlists = playlists.map { p ->
            if (p.id == id) p.copy(trackPaths = p.trackPaths.filterIndexed { i, _ -> i !in drop }) else p
        }
        save(ctx)
    }

    fun movePlaylistTrack(ctx: Context, id: String, from: Int, to: Int) {
        playlists = playlists.map { p ->
            if (p.id == id && from in p.trackPaths.indices && to in p.trackPaths.indices) {
                val l = p.trackPaths.toMutableList()
                l.add(to, l.removeAt(from))
                p.copy(trackPaths = l)
            } else p
        }
        save(ctx)
    }

    /** Umbenennungen/Verschiebungen im Sync-Ordner für die anderen Geräte (JSON-Objekte {from,to,t}, höchstens 500). */
    var sharedMoves: List<JSONObject> = emptyList()

    /** Nach Verschieben/Umbenennen von Dateien: Pfade in Playlists und Zuordnungen nachziehen. */
    @Synchronized
    fun remapPaths(ctx: Context, map: Map<String, String>, record: Boolean = true) {
        if (map.isEmpty()) return
        val root = PlaylistFiles.root().path + "/"
        val now = System.currentTimeMillis()
        val mv = if (!record) emptyList() else map.filter { (a, b) -> a.startsWith(root) && b.startsWith(root) }
            .map { (a, b) -> JSONObject().put("from", a.removePrefix(root)).put("to", b.removePrefix(root)).put("t", now) }
        if (mv.isNotEmpty()) sharedMoves = (sharedMoves + mv).takeLast(500)
        // alte Pfade merken, damit schnelle Aktionen (z. B. Herz direkt nach „Name übernehmen“) nicht ins Leere laufen
        for ((k, v) in map) { aliases[k] = v }
        for (k in aliases.keys.toList()) { aliases[k] = map[aliases[k]] ?: aliases[k]!! }
        playlists = playlists.map { p -> p.copy(trackPaths = p.trackPaths.map { map[it] ?: it }) }
        trackArtists = trackArtists.mapKeys { map[it.key] ?: it.key }
        knownPaths = knownPaths.map { map[it] ?: it }.toHashSet()
        blockedTracks = blockedTracks.map { map[it] ?: it }.toHashSet()
        bookTracks = bookTracks.map { map[it] ?: it }.toHashSet()
        softBlockedTracks = softBlockedTracks.map { map[it] ?: it }.toHashSet()
        trackAlbums = trackAlbums.mapKeys { map[it.key] ?: it.key }
        trackCovers = trackCovers.mapKeys { map[it.key] ?: it.key }
        trims = trims.mapKeys { map[it.key] ?: it.key }
        trimOff = trimOff.map { map[it] ?: it }.toHashSet()
        jamHiddenTracks = jamHiddenTracks.map { map[it] ?: it }.toHashSet()
        trackGenres = trackGenres.mapKeys { map[it.key] ?: it.key }
        silenceOk = silenceOk.map { map[it] ?: it }.toHashSet()
        // Umbenannt? Alten Dateinamen merken (für den Abgleich mit dem PC: „das ist dasselbe Lied“)
        autoDislike = autoDislike.mapValues { (_, v) -> v.map { map[it] ?: it }.toHashSet() }
        oldNames = oldNames.mapKeys { map[it.key] ?: it.key }.toMutableMap().also { m ->
            for ((from, to) in map) {
                val a = java.io.File(from).nameWithoutExtension; val b = java.io.File(to).nameWithoutExtension
                if (a != b) m[to] = ((m[to] ?: emptyList()) + a).distinct().takeLast(8)
            }
        }
        SoundPrints.remap(map)
        SoundFeels.remap(map)
        // Stille & Lautstärke: Entscheidungen und Messwerte mitnehmen
        try { AdjustShared.remap(ctx, map) } catch (e: Exception) { }
        IdentityCheck.remap(map)
        History.remap(map)
        tagGenres = tagGenres.mapKeys { map[it.key] ?: it.key }
        webGenres = webGenres.mapKeys { map[it.key] ?: it.key }
        normInfo = normInfo.mapKeys { map[it.key] ?: it.key }
        userNamed = userNamed.map { map[it] ?: it }.toHashSet() + map.values
        playCounts = playCounts.mapKeys { map[it.key] ?: it.key }
        save(ctx)
    }

    // ---------- Interpret-Zuordnung ----------

    fun setFolderArtist(ctx: Context, folder: String, artist: String?) {
        folderArtists = if (artist.isNullOrBlank()) folderArtists - folder else folderArtists + (folder to artist.trim())
        save(ctx)
    }

    fun setTrackArtist(ctx: Context, path: String, artist: String?) {
        trackArtists = if (artist.isNullOrBlank()) trackArtists - path else trackArtists + (path to artist.trim())
        save(ctx)
    }

    /** Viele Zuordnungen auf einmal (Pfad → Interpret), ein einziges Speichern. */
    fun setTrackArtistsMany(ctx: Context, map: Map<String, String>) {
        if (map.isEmpty()) return
        trackArtists = trackArtists + map.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }
        save(ctx)
    }

    fun setTrackArtists(ctx: Context, paths: List<String>, artist: String?) {
        trackArtists = if (artist.isNullOrBlank()) trackArtists - paths.toSet() else trackArtists + paths.associateWith { artist.trim() }
        save(ctx)
    }

    // ---------- Einstellungen ----------

    fun setSleepMinutes(ctx: Context, minutes: Int) {
        sleepMinutes = minutes
        save(ctx)
    }

    fun setFadeMinutes(ctx: Context, minutes: Int) {
        fadeMinutes = minutes
        save(ctx)
    }

    fun setEqAsked(ctx: Context) {
        eqAsked = true
        save(ctx)
    }

    fun setRowScale(ctx: Context, v: Float) { rowScale = v; save(ctx) }

    fun toggleFavArtist(ctx: Context, name: String): Boolean {
        val on = name !in favArtists
        favArtists = if (on) favArtists + name else favArtists - name
        save(ctx)
        return on
    }

    fun setAlbumGrid(ctx: Context, grid: Boolean) { albumGrid = grid; save(ctx) }
    fun setSongGrid(ctx: Context, grid: Boolean) { songGrid = grid; save(ctx) }
    fun setTheme(ctx: Context, mode: Int, id: String) { themeMode = mode; themeId = id; save(ctx) }
    fun sortPref(key: String, default: Int): Int = sortPrefs[key] ?: default
    fun setSortPref(ctx: Context, key: String, value: Int) { if (sortPrefs[key] != value) { sortPrefs = sortPrefs + (key to value); save(ctx) } }
    fun setAutoUpdate(ctx: Context, on: Boolean) { autoUpdate = on; save(ctx) }
    fun setBgAnalysis(ctx: Context, on: Boolean) { bgAnalysis = on; save(ctx) }
    fun setBgOnlyCharging(ctx: Context, on: Boolean) { bgOnlyCharging = on; save(ctx) }
    fun setAutoplay(ctx: Context, on: Boolean) { autoplay = on; save(ctx) }
    fun setVersionOverride(ctx: Context, v: String) { versionOverride = v; save(ctx) }
    fun setUpdateTried(ctx: Context, n: Int) { if (updateTried != n) { updateTried = n; save(ctx) } }
    fun setDlVerifiedOnly(ctx: Context, on: Boolean) { dlVerifiedOnly = on; save(ctx) }
    fun setDevReachable(ctx: Context, on: Boolean) { devReachable = on; save(ctx) }
    fun setPcVolume(ctx: Context, v: Float) { pcVolume = v.coerceIn(0f, 1f); save(ctx) }
    fun setJamAskDownload(ctx: Context, on: Boolean) { jamAskDownload = on; save(ctx) }
    fun setAutoGenres(ctx: Context, on: Boolean) { autoGenres = on; save(ctx) }
    /** Genres von Hand setzen; null = wieder automatisch. */
    @Synchronized
    fun setTrackGenres(ctx: Context, changes: Map<String, List<String>?>) {
        val m = trackGenres.toMutableMap()
        for ((p, g) in changes) if (g == null) m.remove(p) else m[p] = g
        trackGenres = m; save(ctx)
    }
    @Synchronized
    fun addTagGenres(ctx: Context, found: Map<String, String>) { tagGenres = tagGenres + found; save(ctx) }
    @Synchronized
    fun addWebGenres(ctx: Context, found: Map<String, String>) { webGenres = webGenres + found; save(ctx) }
    /** „Gesucht, nichts gefunden“ vergessen (diese Lieder werden wieder gesucht). */
    fun dropBlankWebGenres(ctx: Context) { webGenres = webGenres.filterValues { it.isNotBlank() }; save(ctx) }
    @Synchronized
    fun setArtistGenre(ctx: Context, artist: String, genre: String) { artistGenres = artistGenres + (artist to genre); save(ctx) }
    fun setJamHiddenTracks(ctx: Context, paths: Collection<String>, hidden: Boolean) {
        jamHiddenTracks = if (hidden) jamHiddenTracks + paths else jamHiddenTracks - paths.toSet(); save(ctx)
    }
    fun setJamHiddenArtist(ctx: Context, artist: String, hidden: Boolean) {
        jamHiddenArtists = if (hidden) jamHiddenArtists + artist else jamHiddenArtists - artist; save(ctx)
    }
    fun setJamHiddenAlbum(ctx: Context, key: String, hidden: Boolean) {
        jamHiddenAlbums = if (hidden) jamHiddenAlbums + key else jamHiddenAlbums - key; save(ctx)
    }
    fun setJamHiddenFolder(ctx: Context, folder: String, hidden: Boolean) {
        jamHiddenFolders = if (hidden) jamHiddenFolders + folder else jamHiddenFolders - folder; save(ctx)
    }

    /** Wird dieses Lied im Jam nie geteilt (Lied, Interpret, Album oder Ordner verborgen)? */
    fun isJamHidden(t: Track): Boolean =
        t.path in jamHiddenTracks || t.artist in jamHiddenArtists || (t.artist + "\u0000" + t.albumName) in jamHiddenAlbums ||
            (jamHiddenFolders.isNotEmpty() && jamHiddenFolders.any { t.path.startsWith("$it/") })
    @Synchronized
    fun setPairedDevices(ctx: Context, list: List<PairedDevice>) { pairedDevices = list; save(ctx) }
    fun setDlLastScan(ctx: Context, t: Long) { dlLastScan = t; save(ctx) }

    fun setArtistGrid(ctx: Context, grid: Boolean) {
        artistGrid = grid
        save(ctx)
    }

    fun setSort(ctx: Context, s: SortBy, level: Int) {
        sortBy = s
        sortLevel = level
        save(ctx)
    }

    /** Beim ersten Start gelten alle vorhandenen Lieder als gesehen. */
    fun initKnown(ctx: Context, paths: Collection<String>) {
        if (knownInit) return
        knownInit = true
        knownPaths = paths.toHashSet()
        save(ctx)
    }

    fun markSeen(ctx: Context, paths: Collection<String>) {
        knownPaths = knownPaths + paths
        save(ctx)
    }
}

private fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val out = ArrayList<T>()
    for (i in 0 until length()) out.add(f(getJSONObject(i)))
    return out
}

private fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>()
    for (i in 0 until length()) out.add(getString(i))
    return out
}

private fun JSONObject?.toMap(): Map<String, String> {
    if (this == null) return emptyMap()
    val out = HashMap<String, String>()
    for (k in keys()) out[k] = getString(k)
    return out
}
