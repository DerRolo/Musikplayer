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
    /**
     * Startseite und Mixe neu rechnen: nur beim App-Start und wenn man auf der Startseite nochmal auf „Start“ klickt –
     * nicht beim Sync und nicht nach jedem Lied (spart Strom, nichts springt beim Hinsehen).
     */
    var startRefresh by mutableStateOf(0)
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

    // ---------------------------------------------------------------- Verlauf ‹ › (wie bei Spotify)
    /** Eine besuchte Ansicht: Seite, offener Interpretenordner, offene erzeugte Liste, offene Playlist. */
    data class View(val page: Page, val artist: String?, val gen: String?, val playlist: String?)

    /** Von der Playlist-Seite gemeldet: welche Playlist gerade offen ist. */
    var shownPlaylist by mutableStateOf<String?>(null)
    /** Hochzählen = Playlist-Seite soll eine offene Playlist schließen. */
    var closeTick by mutableStateOf(0)
    var canBack by mutableStateOf(false)
        private set
    var canForward by mutableStateOf(false)
        private set
    private val backStack = ArrayDeque<View>()
    private val fwdStack = ArrayDeque<View>()
    private var cur: View? = null

    /** Gleichzeitig mit [shownPlaylist] beim Zeichnen gesetzt (kein State), damit Scroll-Zustände der Detailansicht schon den richtigen Schlüssel bekommen. */
    @JvmField var shownSync: String? = null

    // Scroll-Positionen je Ansicht: beim Verlassen merken, bei Zurück/Vor wieder einstellen
    private val scrollStore = HashMap<String, Pair<Int, Int>>()
    private val liveSlots = HashMap<String, Int>()
    @Volatile private var restoreUntil = 0L
    /** Schlüssel der aktuellen Ansicht für Scroll-Zustände (im großen Player getrennt). */
    fun scrollCtx(): String = current().toString() + if (playerOpen) "|P" else ""
    /** Nummer des Scrollers in dieser Ansicht (in der Reihenfolge, wie sie gezeichnet werden). */
    fun takeSlot(ctx: String): Int { val n = liveSlots[ctx] ?: 0; liveSlots[ctx] = n + 1; return n }
    fun freeSlot(ctx: String) { val n = (liveSlots[ctx] ?: 1) - 1; if (n <= 0) liveSlots.remove(ctx) else liveSlots[ctx] = n }
    fun saveScroll(ctx: String, slot: Int, index: Int, offset: Int) { scrollStore["$ctx#$slot"] = index to offset }
    /** Nur kurz nach Zurück/Vor gibt es eine gemerkte Position – sonst beginnt eine Ansicht wie gewohnt oben. */
    fun savedScroll(ctx: String, slot: Int): Pair<Int, Int>? = if (System.currentTimeMillis() < restoreUntil) scrollStore["$ctx#$slot"] else null

    /** Die Ansicht, in der die App gerade steht. */
    fun current(): View = View(
        page,
        artist.takeIf { page == Page.Library },
        gen.takeIf { page == Page.Playlists },
        (shownPlaylist ?: shownSync ?: playlist).takeIf { page == Page.Playlists || page == Page.Audio }
    )

    private fun flags() { canBack = backStack.isNotEmpty(); canForward = fwdStack.isNotEmpty() }

    /** Ansicht hat gewechselt (von App() beobachtet): auf den Zurück-Stapel, Vor-Stapel leeren. */
    fun record(v: View) {
        if (v == cur) return          // z. B. gerade durch Zurück/Vor wiederhergestellt
        cur?.let { backStack.addLast(it); if (backStack.size > 50) backStack.removeFirst() }
        fwdStack.clear(); cur = v; flags()
    }
    fun goBack() {
        val t = backStack.removeLastOrNull() ?: return
        cur?.let { fwdStack.addLast(it) }
        restore(t)
    }
    fun goForward() {
        val t = fwdStack.removeLastOrNull() ?: return
        cur?.let { backStack.addLast(it) }
        restore(t)
    }
    private fun restore(v: View) {
        cur = v; flags()
        restoreUntil = System.currentTimeMillis() + 1500
        playerOpen = false
        page = v.page
        artist = v.artist
        gen = v.gen
        playlist = v.playlist
        if (v.playlist == null) closeTick++
    }

    /** Aus dem großen Player gekommen? Dann führt Zurück wieder dorthin (wie am Handy). */
    private var backToPlayer = false

    fun toArtist(a: String) { if (a.isBlank()) return; backToPlayer = playerOpen; artist = a; locate = null; page = Page.Library; playerOpen = false }
    fun toGenre(g: String) { if (g.isBlank()) return; artist = null; locate = null; genre = g; page = Page.Library; playerOpen = false }
    /** Zurück aus dem Interpretenordner. */
    fun back() { artist = null; if (backToPlayer) { backToPlayer = false; playerOpen = true } }
    /** Erzeugte Liste (Rolo-AI-Mix, Mix für heute) als Seite – Kennung aus [GenLists]; Zurück führt dorthin, wo man herkam. */
    var gen by mutableStateOf<String?>(null)
    private var genFrom: Pair<Page, Boolean>? = null
    fun toGen(ctx: String) { if (gen == null) genFrom = page to playerOpen; gen = ctx; page = Page.Playlists; playerOpen = false }
    fun genBack() { gen = null; genFrom?.let { page = it.first; playerOpen = it.second }; genFrom = null }

    /** „Spielt aus …“ bzw. eine Kachel: die Quelle öffnen, egal welcher Art (Playlist, Mix, Songradio, Interpret, Album, Genre). */
    fun toSource(ctx: String) {
        val lib = PhoneLink.library
        when {
            ctx.startsWith("p:") -> toPlaylist(ctx.substring(2))
            GenLists.get(ctx) != null -> toGen(ctx)
            ctx.startsWith("radio:") || ctx.startsWith("aradio:") -> { history = ctx; page = Page.Playlists; playerOpen = false }
            ctx.startsWith("a:") -> toArtist(ctx.substring(2))
            ctx.startsWith("g:") -> toGenre(ctx.substring(2))
            ctx.startsWith("album:") && lib != null -> {
                val r = ctx.removePrefix("album:"); val ar = r.substringBefore(':'); val al = r.substringAfter(':')
                val l = lib.tracks.filter { it.album == al && it.artist == ar }.ifEmpty { lib.tracks.filter { it.album == al } }
                openGroup = ("$al · $ar") to l; artist = null; page = Page.Library; playerOpen = false
            }
        }
    }

    fun toTrack(id: Long) { artist = null; locate = id; page = Page.Library; playerOpen = false }
    fun toPlaylist(id: String) {
        gen = null
        playlist = id
        page = if (PhoneLink.library?.playlists?.firstOrNull { it.id == id }?.audio == true) Page.Audio else Page.Playlists
        playerOpen = false
    }
}
