package de.musikplayer.app

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Genres eines Liedes, in dieser Reihenfolge:
 * 1. **Von dir gesetzt** ([Store.trackGenres]) – gilt immer.
 * 2. **Aus der Datei** (Genre-Tag, [Store.tagGenres]).
 * 2b. **Pro Lied aus MusicBrainz** ([Store.webGenres]) – dort vergeben Hörer mehrere Genres je Lied/Interpret
 *     („Rock, Folk, Pop“). Wird zum Datei-Tag dazugenommen, höchstens 3 Genres zusammen.
 * 3. **Automatisch nach Interpret** ([Store.artistGenres], aus iTunes, nur ein Genre) – nur, wenn sonst nichts da ist.
 *
 * Die Erkennung läuft im Hintergrund ([detect]); du musst nichts einzeln bestätigen.
 */
object Genres {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** Ändert sich bei jeder Änderung an Genres (für die Anzeige). */
    var tick by mutableIntStateOf(0)
        private set
    /** Fortschritt der automatischen Erkennung, null = läuft nicht. */
    var info by mutableStateOf<String?>(null)
        private set
    /** Lieder geschafft / gesamt beim Nachschlagen (für den Fortschrittsbalken). */
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    /** Ergebnis des letzten Laufs („Fertig · …“ / „Pausiert …“), null = läuft oder noch keiner. */
    var result by mutableStateOf<String?>(null)
        private set
    val running: Boolean get() = info != null

    fun changed() { tick++ }

    /** ID3v1-Genres (alte Tags speichern nur eine Zahl). */
    private val ID3 = listOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal", "New Age", "Oldies",
        "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial", "Alternative", "Ska", "Death Metal", "Pranks",
        "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion", "Trance", "Classical", "Instrumental",
        "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise", "Alternative Rock", "Bass", "Soul", "Punk", "Space", "Meditative",
        "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic", "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk",
        "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta", "Top 40", "Christian Rap", "Pop/Funk", "Jungle",
        "Native American", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal", "Acid Punk",
        "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock"
    )

    /** Rohen Genre-Text aus Tag oder Eingabe in saubere Namen zerlegen („(17)Rock; Pop“ → Rock, Pop). */
    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(';', ',', '\u0000').mapNotNull { part ->
            var p = part.trim()
            val num = Regex("^\\((\\d+)\\)").find(p)
            if (num != null) {
                val rest = p.substring(num.range.last + 1).trim()
                p = rest.ifEmpty { ID3.getOrNull(num.groupValues[1].toInt()) ?: "" }
            } else if (p.all { it.isDigit() } && p.isNotEmpty()) p = ID3.getOrNull(p.toInt()) ?: ""
            p.takeIf { it.isNotBlank() && !it.equals("Other", true) && !it.equals("Unknown", true) }?.let { tidy(it) }
        }.distinctBy { it.lowercase() }
    }

    private val WHITESPACE = Regex("\\s+")   // einmal anlegen: je Aufruf neu kompiliert hing es im Haupt-Thread (3 s im Log)
    private fun tidy(s: String): String = s.trim().replace(WHITESPACE, " ").replaceFirstChar { it.uppercase() }

    /** Genres des Liedes (siehe Reihenfolge oben). */
    fun of(t: Track): List<String> {
        Store.trackGenres[t.path]?.let { return it }
        val tag = parse(Store.tagGenres[t.path])
        val web = parse(Store.webGenres[t.path])
        val both = if (web.isEmpty()) tag else (tag + web).distinctBy { key(it) }.take(MAX)
        if (both.isNotEmpty()) return both
        return Store.artistGenres[t.artist]?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
    }

    /** Höchstens so viele Genres automatisch je Lied (selbst gesetzt: beliebig viele). */
    private const val MAX = 3

    /** Vergleichsschlüssel: „Hip Hop“ = „Hip-Hop“ = „hiphop“. */
    private fun key(g: String) = g.lowercase().filter { it.isLetterOrDigit() || it == '&' }

    /** Von dir gesetzt (true) oder automatisch/aus der Datei (false)? */
    fun isManual(t: Track) = t.path in Store.trackGenres

    /** Alle Genres mit ihren Liedern; gleiche Namen (Groß/klein) zusammengefasst, größte zuerst. */
    fun all(tracks: List<Track>): List<Pair<String, List<Track>>> {
        val canon = HashMap<String, String>()
        val map = LinkedHashMap<String, MutableList<Track>>()
        for (t in tracks) for (g in of(t)) {
            val name = canon.getOrPut(key(g)) { g }
            map.getOrPut(name) { ArrayList() }.add(t)
        }
        return map.entries.map { it.key to it.value.toList() }.sortedWith(compareByDescending<Pair<String, List<Track>>> { it.second.size }.thenBy { it.first.lowercase() })
    }

    /** Alle bekannten Genre-Namen (für die Auswahl im Dialog). */
    fun names(tracks: List<Track>): List<String> = all(tracks).map { it.first }

    /** Lieder eines Genres. */
    fun tracksOf(tracks: List<Track>, genre: String): List<Track> = key(genre).let { k -> tracks.filter { t -> of(t).any { key(it) == k } } }

    // ---------- Automatische Erkennung ----------

    /**
     * Im Hintergrund: 1. Genre-Tags aller noch nicht gelesenen Dateien lesen. 2. Für Interpreten ohne Genre-Tag das Genre
     * bei iTunes nachschlagen (etwa alle 3 s eins, damit iTunes nicht sperrt). Ergebnisse gelten sofort, vorläufig.
     */
    // ---- Gezielt neu suchen, wenn sich der Interpret eines Liedes ändert ----
    // Je Lied wird gemerkt, mit welchem Interpreten online gesucht wurde. Blieb die Suche leer und hat das Lied jetzt
    // einen anderen Interpreten (z. B. „johnlegendVEVO“ → „John Legend“), wird nur dieses Lied neu gesucht – nicht alles.
    private val webKeys = HashMap<String, String>()
    @Volatile private var keysLoaded = false

    @Synchronized private fun loadKeys(ctx: Context) {
        if (keysLoaded) return
        keysLoaded = true
        try {
            val f = java.io.File(ctx.filesDir, "genre_keys.json")
            if (f.isFile) { val o = org.json.JSONObject(f.readText()); for (k in o.keys()) webKeys[k] = o.optString(k) }
        } catch (e: Exception) { }
        // Bis Update 88 galt eine abgelehnte Anfrage (z. B. HTTP 403) als „nichts gefunden“ – einmalig: diese Lieder wieder suchen
        try {
            val mark = java.io.File(ctx.filesDir, "genre_fix_88")
            if (!mark.exists()) { Store.load(ctx); Store.dropBlankWebGenres(ctx); mark.writeText("1"); AppLog.i("Genres", "Lieder ohne Genre werden einmalig neu gesucht") }
        } catch (e: Exception) { }
    }

    @Synchronized private fun noteKeys(ctx: Context, tracks: Map<String, Track>) {
        for ((p, t) in tracks) webKeys[p] = Identity.compact(t.artist)
        try { java.io.File(ctx.filesDir, "genre_keys.json").writeText(org.json.JSONObject(webKeys as Map<*, *>).toString()) } catch (e: Exception) { }
    }

    /** Muss dieses Lied (noch einmal) online gesucht werden? */
    @Synchronized fun needsWeb(t: Track): Boolean {
        val v = Store.webGenres[t.path] ?: return true
        if (v.isNotBlank()) return false
        return webKeys[t.path] != Identity.compact(t.artist)
    }

    /** Für die Gesamtübersicht: wie viele Lieder geprüft sind (Genre aus Datei, Netz, von Hand – oder gesucht, nichts gefunden). */
    fun checkedCount(ctx: Context, tracks: List<Track>): Int {
        loadKeys(ctx.applicationContext)
        // gleiche Zählweise wie am PC: von Hand gesetzt oder fertig gesucht (Genre aus der Datei allein zählt nicht als geprüft)
        return tracks.count { t -> t.path in Store.trackGenres || !needsWeb(t) }
    }

    /** Lieder, die gerade laufen: werden vor allen anderen bei MusicBrainz nachgeschlagen. */
    private val wanted = java.util.concurrent.ConcurrentLinkedDeque<Track>()
    private var quickJob: Job? = null

    /** Läuft ein Lied, das noch keine Online-Genres hat: gleich nachschlagen (nicht erst, wenn die lange Liste dort ankommt). */
    fun prioritize(ctx: Context, t: Track) {
        loadKeys(ctx.applicationContext)
        if (!Store.autoGenres || !needsWeb(t) || t.artist == UNKNOWN_ARTIST || t.artist.isBlank()) return
        if (wanted.none { it.path == t.path }) wanted.addFirst(t)
        if (job?.isActive == true || quickJob?.isActive == true) return
        val app = ctx.applicationContext
        quickJob = scope.launch { drainWanted(app, HashMap()) }
    }

    /** Vorgezogene Lieder abarbeiten. */
    private suspend fun drainWanted(app: Context, artistCache: HashMap<String, String>) {
        while (true) {
            val t = wanted.pollFirst() ?: return
            if (!needsWeb(t)) continue
            val g = withContext(Dispatchers.IO) { MusicBrainzGenres.forSong(t, artistCache) } ?: return
            Store.addWebGenres(app, mapOf(t.path to g)); noteKeys(app, mapOf(t.path to t)); changed()
        }
    }

    /** Optionen › „Genres neu suchen“: Online-Ergebnisse vergessen und von vorn suchen (deine eigenen bleiben). */
    fun searchAgain(ctx: Context) {
        stop(); quickJob?.cancel()
        Store.clearWebGenres(ctx.applicationContext)
        changed()
        detect(ctx)
    }

    fun detect(ctx: Context) {
        if (!Store.autoGenres || job?.isActive == true) return
        val app = ctx.applicationContext
        result = null
        job = scope.launch {
            info = "Startet …"
            val tracks = withContext(Dispatchers.IO) { Library.ensureLoaded(app); Library.allTracks.toList() }
            // 1. Tags
            val todo = tracks.filter { it.path !in Store.tagGenres }
            if (todo.isNotEmpty()) {
                val found = HashMap<String, String>()
                for ((i, t) in todo.withIndex()) {
                    if (!isActive || !Store.autoGenres) break
                    if (i % 20 == 0) { Analysis.gate(heavy = true); info = "Lese Genres aus Dateien … ${i + 1}/${todo.size}" }
                    found[t.path] = withContext(Dispatchers.IO) { readTag(t.path) }
                    if (found.size >= 100) { Store.addTagGenres(app, found); found.clear(); changed() }
                }
                if (found.isNotEmpty()) Store.addTagGenres(app, found)
                changed()
            }
            // 2. Pro Lied mehrere Genres aus MusicBrainz (1 Anfrage pro Sekunde – so verlangt es MusicBrainz)
            val artistCache = HashMap<String, String>()
            // Handy arbeitet von hinten, der PC von vorn – so teilen sich beide die Arbeit und treffen sich in der Mitte
            loadKeys(app)
            val songs = tracks.filter { needsWeb(it) && it.artist != UNKNOWN_ARTIST && it.artist.isNotBlank() }
                .sortedWith(compareBy({ it.artist.lowercase() }, { it.albumName.lowercase() }, { it.title.lowercase() })).asReversed()
            val found = HashMap<String, String>()
            val searched = HashMap<String, Track>()
            var fails = 0
            total = songs.size; done = 0; result = null
            for ((i, t) in songs.withIndex()) {
                if (!isActive || !Store.autoGenres) break
                drainWanted(app, artistCache)
                done = i
                if (!needsWeb(t)) continue
                Analysis.gate()
                info = "Mehrere Genres je Lied … ${i + 1}/${songs.size}"
                val g = withContext(Dispatchers.IO) { MusicBrainzGenres.forSong(t, artistCache) }
                if (g == null) { fails++; if (fails >= 3) { result = "Pausiert – keine Verbindung zu MusicBrainz. Startet beim nächsten App-Start neu."; break }; delay(10_000); continue }
                fails = 0
                found[t.path] = g; searched[t.path] = t
                if (found.size >= 25) { Store.addWebGenres(app, found); noteKeys(app, searched); found.clear(); searched.clear(); changed(); withContext(Dispatchers.IO) { syncShared(app) } }
            }
            if (found.isNotEmpty()) { Store.addWebGenres(app, found); noteKeys(app, searched); changed() }
            done = total
            // 3. Nur wo gar nichts gefunden wurde: Haupt-Genre des Interpreten (iTunes)
            val byArtist = tracks.filter { it.artist != UNKNOWN_ARTIST && it.artist.isNotBlank() }.groupBy { it.artist }
            val artists = byArtist.filter { (a, l) -> a !in Store.artistGenres && l.none { parse(Store.tagGenres[it.path]).isNotEmpty() || parse(Store.webGenres[it.path]).isNotEmpty() } }.keys.toList()
            fails = 0
            if (result == null) for ((i, a) in artists.withIndex()) {
                if (!isActive || !Store.autoGenres) break
                drainWanted(app, artistCache)
                Analysis.gate()
                info = "Interpreten ohne Genre … ${i + 1}/${artists.size}"
                val g = withContext(Dispatchers.IO) { lookupArtist(a) }
                if (g == null) { fails++; if (fails >= 3) break; delay(5000); continue }
                fails = 0
                Store.setArtistGenre(app, a, g)
                changed()
                delay(3200)
            }
            if (result == null && isActive) result = "Fertig · ${tracks.count { parse(Store.webGenres[it.path]).isNotEmpty() }} Lieder mit Online-Genres"
            info = null
            withContext(Dispatchers.IO) { syncShared(app) }
        }
    }

    fun stop() { job?.cancel(); job = null; info = null }

    private var lastShared = ""

    /**
     * Mit dem PC abgleichen (Sync-Ordner, Datei „genres_<Gerät>.json“): Genres, die der PC schon gefunden hat, werden übernommen
     * (das Handy sucht sie dann nicht mehr), die eigenen gehen an den PC. Nur wenn der Sync aktiv ist.
     */
    fun syncShared(ctx: Context): Boolean {
        if (Store.syncMode != 1) return false
        var ch = false
        try {
            val dir = java.io.File(PlaylistFiles.root(), ".musikplayer")
            if (!dir.isDirectory) dir.mkdirs()
            val rootPath = PlaylistFiles.root().path + "/"
            val tracks = Library.allTracks.toList()
            fun relOf(t: Track) = if (t.path.startsWith(rootPath)) t.path.substring(rootPath.length).lowercase() else null
            val byRel = HashMap<String, Track>()
            for (t in tracks) relOf(t)?.let { byRel[it] = t }
            val me = "genres_" + Store.deviceId + ".json"
            val found = HashMap<String, String>()
            // „schon gesucht, nichts gefunden“ vom anderen Gerät: hier nicht nochmal suchen
            val none = HashMap<String, Track>()
            for (f in dir.listFiles { x -> x.isFile && x.name.startsWith("genres_") && x.name.endsWith(".json") && x.name != me && !x.name.contains("sync-conflict") }.orEmpty()) {
                val o = try { JSONObject(f.readText()) } catch (e: Exception) { null } ?: continue
                val g = o.optJSONObject("g") ?: JSONObject()
                for (k in g.keys()) {
                    val t = byRel[k] ?: continue
                    val v = g.optString(k)
                    // auch wenn hier schon „nichts gefunden“ stand: was der PC hat, zählt
                    if (v.isNotBlank() && Store.webGenres[t.path].isNullOrBlank() && found[t.path].isNullOrBlank()) { found[t.path] = v; none.remove(t.path) }
                }
                o.optJSONArray("n")?.let { a ->
                    for (i in 0 until a.length()) {
                        val t = byRel[a.optString(i)] ?: continue
                        if (t.path !in Store.webGenres && t.path !in found) { found[t.path] = ""; none[t.path] = t }
                    }
                }
            }
            if (found.isNotEmpty()) { Store.addWebGenres(ctx.applicationContext, found); if (none.isNotEmpty()) noteKeys(ctx, none); ch = true; changed() }
            val o = JSONObject()
            for (t in tracks) {
                val k = relOf(t) ?: continue
                if (t.path in Store.trackGenres) continue
                val l = (parse(Store.tagGenres[t.path]) + parse(Store.webGenres[t.path])).distinctBy { key(it) }.take(MAX)
                    .ifEmpty { Store.artistGenres[t.artist]?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList() }
                if (l.isNotEmpty()) o.put(k, l.joinToString(", "))
            }
            // geprüft, aber nichts gefunden (mit dem jetzigen Interpreten) – damit der PC diese Lieder nicht nochmal sucht
            val n = org.json.JSONArray()
            for (t in tracks) {
                val k = relOf(t) ?: continue
                if (Store.webGenres[t.path]?.isBlank() == true && !needsWeb(t) && parse(Store.tagGenres[t.path]).isEmpty()) n.put(k)
            }
            val text = JSONObject().put("g", o).put("n", n).toString()
            if (text != lastShared) { java.io.File(dir, me).writeText(text); lastShared = text }
        } catch (e: Exception) { }
        return ch
    }

    private fun readTag(path: String): String {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
        } catch (e: Exception) { "" } finally { try { r.release() } catch (e: Exception) { } }
    }

    /** iTunes: Haupt-Genre des Interpreten. "" = nicht gefunden, null = Netzfehler (später nochmal). */
    private fun lookupArtist(artist: String): String? = try {
        val url = "https://itunes.apple.com/search?term=" + URLEncoder.encode(artist, "UTF-8") + "&entity=musicArtist&limit=5&country=DE"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        try {
            if (c.responseCode != 200) null
            else {
                val arr = JSONObject(c.inputStream.use { String(it.readBytes()) }).optJSONArray("results")
                val want = Names.fold(artist)
                var g = ""
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (Names.fold(o.optString("artistName")) == want) { g = o.optString("primaryGenreName"); break }
                }
                g
            }
        } finally { c.disconnect() }
    } catch (e: Exception) { null }
}
