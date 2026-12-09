package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Wohin die App gerade zeigt – wie am Handy kann man von überall springen:
 * Interpret anklicken → Interpretenordner, Titel anklicken → Lied in der Bibliothek, „Ähnlich wie …“ → Playlist.
 */
object Nav {
    /** Beim Öffnen der App: Startseite (wie bei Spotify), nicht mehr der große Player. */
    var page by mutableStateOf(Page.Home)
    /** Suche oben im Fenster: gilt für Bibliothek, Playlists und Hörbücher gleichermaßen. */
    var search by mutableStateOf("")
    var playerOpen by mutableStateOf(false)
    /** Mini-Player „Songtext“: großer Player soll den Songtext gleich ausgeklappt zeigen (hochzählen = Wunsch). */
    var lyricsRequest by mutableStateOf(0)
    /** Echter Vollbildmodus (ohne Titelleiste). */
    var fullscreen by mutableStateOf(false)
    /** Großer Player ohne Seitenleisten. */
    var playerFull by mutableStateOf(false)
    /** Offener Interpretenordner in der Bibliothek (null = alle Lieder). */
    var artist by mutableStateOf<String?>(null)
    /** Genre, das die Bibliothek öffnen soll (Klick auf ein Genre in der Liste). */
    var genre by mutableStateOf<String?>(null)
    /** Album (Name, Lieder), das die Bibliothek als Ordner öffnen soll – aus der Suche. */
    var openGroup by mutableStateOf<Pair<String, List<RTrack>>?>(null)
    /** Lied, das die Bibliothek zeigen und markieren soll. */
    var locate by mutableStateOf<Long?>(null)
    /** Playlist, die die Playlist-Seite öffnen soll. */
    var playlist by mutableStateOf<String?>(null)
    /** Liste aus dem Verlauf öffnen (z. B. gerade gestartetes Songradio), „__all__“ = ganzer Verlauf. */
    var history by mutableStateOf<String?>(null)
    /** Profilmenü → Update: Optionen öffnen, Update-Reiter wählen und sofort suchen. */
    var updateRequest by mutableStateOf(false)
    /** Glocke → doppelte Lieder: Optionen › Duplikate öffnen, nur die eindeutig gleichen. */
    var dupesRequest by mutableStateOf(false)

    /** Aus dem großen Player gekommen? Dann führt Zurück wieder dorthin (wie am Handy). */
    private var backToPlayer = false

    fun toArtist(a: String) { if (a.isBlank()) return; backToPlayer = playerOpen; artist = a; locate = null; page = Page.Library; playerOpen = false }
    fun toGenre(g: String) { if (g.isBlank()) return; artist = null; locate = null; genre = g; page = Page.Library; playerOpen = false }
    /** Zurück aus dem Interpretenordner. */
    fun back() { artist = null; if (backToPlayer) { backToPlayer = false; playerOpen = true } }
    fun toTrack(id: Long) { artist = null; locate = id; page = Page.Library; playerOpen = false }
    fun toPlaylist(id: String) {
        playlist = id
        page = if (PhoneLink.library?.playlists?.firstOrNull { it.id == id }?.audio == true) Page.Audio else Page.Playlists
        playerOpen = false
    }
}
