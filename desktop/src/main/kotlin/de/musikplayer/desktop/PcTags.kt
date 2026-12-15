package de.musikplayer.desktop

import java.text.Normalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Unsichtbare Schlagwörter für die Textsuche („Soundtrack“, „Film Score“, „Weltraum“, Filmtitel …).
 * Zu jedem Interpreten und Album holt die App im Hintergrund Schlagwörter aus frei nutzbaren Quellen (einzeln zuschaltbar, siehe [SOURCES]).
 * Nichts davon ist in der Oberfläche zu sehen oder anklickbar – die Suche findet damit auch Lieder, in deren Namen das Wort nicht steht.
 * Eigene Schlagwörter je Album sind möglich. Alles wird zwischen Handy und PC geteilt (Datei „tags_<Gerät>.json“ im Sync-Ordner,
 * wandert mit dem normalen Abgleich bzw. sofort bei Schnell-Sync): jedes Gerät übernimmt, was dem anderen fehlt.
 */
object PcTags {
    class Source(val id: String, val label: String, val sub: String, val info: String, val needsKey: Boolean = false)
    val SOURCES = listOf(
        Source("mb", "MusicBrainz", "Hörer-Tags zu Interpreten, Alben", "Hörer-Tags zu Interpret und Album, dazu die Albumart (Soundtrack …). Kostenlos, ohne Konto."),
        Source("deezer", "Deezer", "Genre, Art des Albums", "Genre und Art des Albums aus dem Deezer-Katalog. Kostenlos, ohne Konto, kein Deezer-Programm nötig."),
        Source("itunes", "iTunes-Katalog", "Genres, Alben", "Genre des Albums aus dem Apple-Katalog. Kostenlos, ohne Konto – iTunes muss nicht installiert sein, es ist nur eine Online-Abfrage."),
        Source("wiki", "Wikipedia", "Filmtitel bei Soundtracks", "Bei Soundtrack-Alben: Name des Films, der Serie oder des Spiels aus dem Wikipedia-Artikel. Kostenlos, ohne Konto."),
        Source("lastfm", "Last.fm", "Hörer-Tags, Stimmungen", "Die besten Hörer-Tags (Stimmungen, „epic“, „space“ …). Braucht einen kostenlosen Schlüssel: Schalter antippen, dann „So bekommst du ihn“.", true)
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val art = HashMap<String, List<String>>()
    private val alb = HashMap<String, List<String>>()
    private val man = HashMap<String, Pair<Long, List<String>>>()
    private val ds = HashMap<String, Set<String>>()
    private val src = HashMap<String, Boolean>()
    private var lfm = ""
    private var cfgT = 0L
    @Volatile private var loaded = false
    /** Zählt übernommene Einträge anderer Geräte (für das Übertragungsprotokoll). */
    private var mergedN = 0
    private var lastWritten = ""
    var info by mutableStateOf<String?>(null)
        private set
    /** Zählt hoch, wenn sich etwas geändert hat (Anzeige neu aufbauen). */
    var tick by mutableStateOf(0)
        private set

    private val localFileRef = File(Prefs.dir, "pc_tags.json")
    private fun localFile() = localFileRef
    fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()
    private fun sharedDir(): File? = PcShared.dir()
    private fun syncActive() = Prefs.syncMode == 1
    private fun deviceId() = Prefs.pcId
    private fun trackList(): List<Pair<String, String>> = PcLibrary.tracks.map { it.artist to it.album }
    private fun mbGet(url: String) = PcGenres.get(url)
    private fun genresBusy() = PcGenres.running
    private fun mbEsc(s: String) = PcGenres.esc(s)
    init { load() }
    fun autoStart() { start() }
    /** Für die Suche. */
    fun has(t: RTrack, w: String) = hasTerm(t.artist, t.album, w)
    /** Alle Wörter der Suche in Titel, Interpret, Album, Genre oder Schlagwörtern. */
    fun matches(t: RTrack, q: String, typos: Boolean = false): Boolean {
        val words = fold(q).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = fold(t.title + " " + t.artist + " " + t.album + " " + t.genre + " " + t.genres.joinToString(" "))
        return words.all { it in hay || has(t, it) || moodHit(t, it) || (typos && SearchEngine.typoHit(hay, it)) }
    }

    /** Filtert eine Liste: erst exakt; nur bei wenigen echten Treffern auch mit Tippfehlern (echte Treffer bleiben vorn). */
    fun filter(list: List<RTrack>, q: String): List<RTrack> {
        if (q.isBlank()) return list
        val exact = list.filter { matches(it, q) }
        if (exact.size >= 6 || fold(q).split(' ').none { it.length >= 4 }) return exact
        val seen = exact.toHashSet()
        return exact + list.filter { it !in seen && matches(it, q, typos = true) }
    }

    /** Stimmungswort („traurig“, „ruhig“ …) passt zum Klang dieses Liedes (Klangprofil, [MoodWords]). */
    fun moodHit(t: RTrack, w: String): Boolean {
        val m = MoodWords.moodOf(w) ?: return false
        // deine eigene Einschätzung („Wie fühlt sich das an?“) zählt zuerst
        if (t.rel.isNotEmpty() && m.label in Taste.moods(t.rel)) return true
        val f = (if (t.rel.isNotEmpty()) PcSoundFeels.of(t.rel, t.size) else null) ?: return false
        return m.test(f)
    }


    // ---------- Suchwörter ----------
    private val SYN: List<Set<String>> = listOf(
        setOf("soundtrack", "filmmusik", "film score", "filmscore", "ost", "score", "filmsoundtrack", "kinomusik", "movie", "film"),
        setOf("space", "weltraum", "weltall", "kosmos", "cosmic", "spacemusic", "astronomy"),
        setOf("classical", "klassik", "klassisch", "orchestral", "orchester", "symphony", "sinfonie"),
        setOf("chill", "chillout", "entspannung", "entspannt", "relax", "relaxing", "lounge", "downtempo"),
        setOf("ambient", "atmosphaerisch", "atmospheric", "drone"),
        setOf("anime", "manga"),
        setOf("japanese", "japanisch", "japan", "jpop", "j-pop"),
        setOf("chinese", "chinesisch", "china", "mandarin", "cantopop", "mandopop"),
        setOf("korean", "koreanisch", "korea", "kpop", "k-pop"),
        setOf("christmas", "weihnachten", "weihnachtslied", "xmas"),
        setOf("children", "kinder", "kids", "kinderlieder"),
        setOf("instrumental", "ohne gesang"),
        setOf("electronic", "elektronisch", "elektro", "electronica"),
        setOf("hiphop", "hip hop", "hip-hop", "rap"),
        setOf("jazz", "swing"), setOf("hoerbuch", "audiobook", "hoerspiel"),
        setOf("video game", "videospiel", "game", "gaming", "spiel", "game music")
    )
    private val NOISE = setOf("seen live", "favorites", "favourite", "favorite", "love", "albums i own", "my music", "owned", "check out", "unknown", "spotify", "lastfm", "mix", "all")
    // Stimmungswörter („traurig“ = „sad“ …) gelten auch für Schlagwörter, deutsch und englisch
    private fun expand(w: String): Set<String> = SYN.firstOrNull { w in it } ?: MoodWords.moodOf(w)?.words ?: setOf(w)

    private fun akey(artist: String, album: String) = fold(artist) + "|" + fold(album)

    private fun terms(artist: String, album: String): List<String> = synchronized(this) {
        val k = akey(artist, album)
        art[fold(artist)].orEmpty() + alb[k].orEmpty() + man[k]?.second.orEmpty() + man[fold(artist) + "|"]?.second.orEmpty()
    }

    /** Schlagwörter eines Liedes (ohne Akzente, klein, ohne Allerweltswörter) – für die Vorschläge. */
    fun termsOf(artist: String, album: String): Set<String> = terms(artist, album).map { fold(it) }.filter { it.length >= 2 && it !in NOISE }.toHashSet()

    /** Passt das Suchwort (ohne Akzente, klein) zu einem Schlagwort dieses Liedes? */
    fun hasTerm(artist: String, album: String, w: String): Boolean {
        if (w.length < 3 || (art.isEmpty() && alb.isEmpty() && man.isEmpty())) return false
        val ex = expand(w)
        return terms(artist, album).any { term -> val f = fold(term); ex.any { it in f } }
    }

    // ---------- Einstellungen ----------
    fun isOn(id: String): Boolean = synchronized(this) { src[id] ?: (id != "lastfm") }
    val masterOn: Boolean get() = isOn("all")
    val lastfmKey: String get() = lfm
    fun setOn(id: String, on: Boolean) { synchronized(this) { src[id] = on; cfgT = System.currentTimeMillis() }; persist(); tick++; if (on) start() }
    fun setLastfmKey(k: String) { synchronized(this) { lfm = k.trim(); cfgT = System.currentTimeMillis(); if (lfm.isNotEmpty()) src["lastfm"] = true }; persist(); tick++; if (lfm.isNotEmpty()) start() }
    /** Wie viele Interpreten/Alben schon Schlagwörter haben. */
    fun counts(): Pair<Int, Int> = synchronized(this) { art.values.count { it.isNotEmpty() } to alb.values.count { it.isNotEmpty() } }

    /** Eigene Schlagwörter dieses Albums (Interpret + Album; Album leer = für den ganzen Interpreten). */
    fun manualOf(artist: String, album: String): List<String> = synchronized(this) { man[akey(artist, album)]?.second.orEmpty() }
    fun setManual(artist: String, album: String, words: List<String>) {
        val clean = words.map { it.trim().lowercase() }.filter { it.length >= 2 }.distinct()
        synchronized(this) { man[akey(artist, album)] = System.currentTimeMillis() to clean }
        persist(); tick++
    }

    // ---------- Speichern und Teilen ----------
    private fun toJson(): JSONObject {
        val o = JSONObject()
        synchronized(this) {
            o.put("a", JSONObject().also { j -> for ((k, v) in art) j.put(k, JSONArray(v)) })
            o.put("al", JSONObject().also { j -> for ((k, v) in alb) j.put(k, JSONArray(v)) })
            o.put("man", JSONObject().also { j -> for ((k, v) in man) j.put(k, JSONObject().put("t", v.first).put("g", JSONArray(v.second))) })
            o.put("ds", JSONObject().also { j -> for ((k, v) in ds) j.put(k, JSONArray(v.toList())) })
            o.put("cfg", JSONObject().put("t", cfgT).put("lfm", lfm).put("src", JSONObject().also { j -> for ((k, v) in src) j.put(k, v) }))
        }
        return o
    }

    private fun mergeLists(m: HashMap<String, List<String>>, j: JSONObject?): Boolean {
        var ch = false
        if (j == null) return false
        for (k in j.keys()) {
            val a = j.optJSONArray(k) ?: continue
            val l = List(a.length()) { a.optString(it) }
            val old = m[k]
            if (old == null) { m[k] = l; ch = true; mergedN++ }
            else { val add = l.filter { it !in old }; if (add.isNotEmpty()) { m[k] = old + add; ch = true; mergedN++ } }
        }
        return ch
    }

    /** o (eigene Datei oder die eines anderen Geräts) einarbeiten. true = hat sich etwas geändert. */
    private fun merge(o: JSONObject): Boolean = synchronized(this) {
        var ch = mergeLists(art, o.optJSONObject("a"))
        if (mergeLists(alb, o.optJSONObject("al"))) ch = true
        o.optJSONObject("man")?.let { j ->
            for (k in j.keys()) {
                val e = j.optJSONObject(k) ?: continue
                val t = e.optLong("t"); val a = e.optJSONArray("g") ?: continue
                if (t > (man[k]?.first ?: -1L)) { man[k] = t to List(a.length()) { a.optString(it) }; ch = true; mergedN++ }
            }
        }
        o.optJSONObject("ds")?.let { j ->
            for (k in j.keys()) {
                val a = j.optJSONArray(k) ?: continue
                val l = List(a.length()) { a.optString(it) }.toSet()
                val old = ds[k].orEmpty()
                if (!old.containsAll(l)) { ds[k] = old + l; ch = true }
            }
        }
        o.optJSONObject("cfg")?.let { c ->
            if (c.optLong("t") > cfgT) {
                cfgT = c.optLong("t"); lfm = c.optString("lfm")
                c.optJSONObject("src")?.let { s -> for (k in s.keys()) src[k] = s.optBoolean(k) }
                ch = true
            }
        }
        ch
    }

    @Synchronized private fun persist() {
        try { localFile().writeText(toJson().toString()) } catch (e: Exception) { }
    }

    /** Beim Start: gespeicherten Stand laden. */
    @Synchronized fun load() {
        if (loaded) return
        loaded = true
        try { val f = localFile(); if (f.isFile) merge(JSONObject(f.readText())) } catch (e: Exception) { }
    }

    /**
     * Mit den anderen Geräten abgleichen: deren Dateien einlesen (was hier fehlt, wird übernommen), die eigene schreiben.
     * Nur wenn der Sync-Ordner aktiv ist. true = hier hat sich etwas geändert.
     */
    @Synchronized fun syncShared(): Boolean {
        load()
        val dir = sharedDir() ?: return false
        if (!syncActive()) return false
        var ch = false
        val before = mergedN
        try {
            if (!dir.isDirectory) dir.mkdirs()
            val me = "tags_" + deviceId() + ".json"
            for (f in dir.listFiles { x -> x.isFile && x.name.startsWith("tags_") && x.name.endsWith(".json") && x.name != me && !x.name.contains("sync-conflict") }.orEmpty()) {
                try { if (merge(JSONObject(f.readText()))) ch = true } catch (e: Exception) { }
            }
            val text = toJson().toString()
            if (text != lastWritten) { File(dir, me).writeText(text); lastWritten = text }
        } catch (e: Exception) { }
        if (ch) { persist(); tick++ }
        TransferLog.add("Schlagwörter (Interpreten/Alben)", mergedN - before)
        return ch
    }

    // ---------- Holen im Hintergrund ----------
    private fun albumSources() = listOf("mb", "deezer", "itunes", "lastfm", "wiki").filter { isOn(it) && (it != "lastfm" || lfm.isNotEmpty()) }
    private fun artistSources() = listOf("mb", "lastfm").filter { isOn(it) && (it != "lastfm" || lfm.isNotEmpty()) }

    private val reverse = false

    /** all = false: nur noch Fehlendes holen (Standard). all = true: alle Interpreten und Alben erneut abfragen; Vorhandenes bleibt erhalten, Neues kommt dazu. */
    fun start(all: Boolean = false) {
        if (!masterOn || job?.isActive == true) return
        load()
        job = scope.launch {
            delay(3000)
            var full = all
            while (isActive && masterOn) {
            // Läuft parallel zur Genre-Suche (früher wurde gewartet – blieben dort Lieder ohne Antwort offen, wartete das ewig).
            // Beide teilen sich dieselbe Abfragestelle mit 1 Anfrage je Sekunde; sie wechseln sich ab.
            if (genresBusy()) AppLog.i("Schlagwörter", "startet parallel zur Genre-Suche")
            syncShared()
            val tracks = trackList().filter { it.first.isNotBlank() }
            var artists = tracks.map { it.first }.distinctBy { fold(it) }
            var albums = tracks.filter { it.second.isNotBlank() && !it.second.equals(it.first, true) }.distinctBy { akey(it.first, it.second) }
            // Handy arbeitet von hinten, PC von vorn: so teilen sich die Geräte die Arbeit und treffen sich in der Mitte
            if (reverse) { artists = artists.asReversed(); albums = albums.asReversed() }
            val aAll = artistSources(); val bAll = albumSources()
            val missing = artists.sumOf { a -> aAll.count { it !in ds["a:" + fold(a)].orEmpty() } } + albums.sumOf { b -> bAll.count { it !in ds["al:" + akey(b.first, b.second)].orEmpty() } }
            // Zähler läuft über alle Schlagwörter: bereits Geholtes zählt mit, der Fortschritt beginnt nie von vorn
            val overall = artists.size * aAll.size + albums.size * bAll.size
            val total = if (full) overall else missing
            val n = java.util.concurrent.atomic.AtomicInteger((overall - total).coerceAtLeast(0))

            /** Ein Durchgang über alle Interpreten und Alben mit den Quellen, die [sub] erlaubt. true = Verbindung weg. */
            suspend fun pass(sub: (String) -> Boolean): Boolean {
                val aS = artistSources().filter(sub); val bS = albumSources().filter(sub)
                var fails = 0
                for (a in artists) {
                    if (!isActive || !masterOn) return false
                    PcTasks.gate()
                    val fa = fold(a)
                    // das andere Gerät kann inzwischen schon geholt haben (siehe syncShared)
                    val need = if (full) aS else aS.filter { it !in synchronized(this@PcTags) { ds["a:$fa"].orEmpty() } }
                    if (need.isEmpty()) continue
                    var net = true
                    for (s in need) {
                        info = "Schlagwörter … ${n.incrementAndGet()} von $overall"
                        val r = withContext(Dispatchers.IO) { try { if (s == "mb") mbArtist(a) else lfmArtist(a) } catch (e: Exception) { null } }
                        if (r == null) { net = false; break }
                        synchronized(this@PcTags) { art[fa] = (art[fa].orEmpty() + r).distinct(); ds["a:$fa"] = ds["a:$fa"].orEmpty() + s }
                    }
                    if (!net) { fails++; if (fails >= 5) return true; delay(10_000) } else fails = 0
                    if (n.get() % 10 == 0) { persist(); syncShared(); tick++ } else if (n.get() % 5 == 0) tick++
                }
                for (b in albums) {
                    if (!isActive || !masterOn) return false
                    PcTasks.gate()
                    val k = akey(b.first, b.second)
                    val need = if (full) bS else bS.filter { it !in synchronized(this@PcTags) { ds["al:$k"].orEmpty() } }
                    if (need.isEmpty()) continue
                    var net = true
                    for (s in need) {
                        // Wikipedia erst, wenn die anderen Quellen schon gesagt haben, ob es ein Soundtrack ist
                        if (s == "wiki" && "mb" !in synchronized(this@PcTags) { ds["al:$k"].orEmpty() }) continue
                        info = "Schlagwörter … ${n.incrementAndGet()} von $overall"
                        val r = withContext(Dispatchers.IO) {
                            try {
                                when (s) {
                                    "mb" -> mbAlbum(b.first, b.second)
                                    "deezer" -> deezer(b.first, b.second)
                                    "itunes" -> itunes(b.first, b.second)
                                    "lastfm" -> lfmAlbum(b.first, b.second)
                                    else -> wiki(b.first, b.second, synchronized(this@PcTags) { alb[k].orEmpty() })
                                }
                            } catch (e: Exception) { null }
                        }
                        if (r == null) { net = false; break }
                        synchronized(this@PcTags) { alb[k] = (alb[k].orEmpty() + r).distinct(); ds["al:$k"] = ds["al:$k"].orEmpty() + s }
                    }
                    if (!net) { fails++; if (fails >= 5) return true; delay(10_000) } else fails = 0
                    if (n.get() % 10 == 0) { persist(); syncShared(); tick++ } else if (n.get() % 5 == 0) tick++
                }
                return false
            }

            // MusicBrainz (1 Anfrage/s) und die übrigen Quellen laufen gleichzeitig
            var paused = false
            coroutineScope {
                val x = async { pass { it == "mb" } }
                val y = async { pass { it != "mb" && it != "wiki" } }
                paused = x.await() or y.await()
            }
            if (!paused && isActive && masterOn) paused = pass { it == "wiki" }
            persist(); syncShared(); tick++
            if (!paused) { info = null; break }
            full = false   // nach einer Pause dort weitermachen, wo es aufhörte (Stand steht in ds)
            // Nicht dauerhaft stehen bleiben: nach einer Pause automatisch erneut versuchen
            for (m in 5 downTo 1) { info = "Pausiert – Server nicht erreichbar, nächster Versuch in $m Min."; delay(60_000); if (!masterOn) break }
            }
        }
    }

    /** Fortschritt über alle Schlagwörter: (bereits geholt, insgesamt). */
    fun progress(): Pair<Int, Int> = synchronized(this) {
        val tr = trackList().filter { it.first.isNotBlank() }
        val aS = artistSources(); val bS = albumSources()
        val artists = tr.map { it.first }.distinctBy { fold(it) }
        val albums = tr.filter { it.second.isNotBlank() && !it.second.equals(it.first, true) }.distinctBy { akey(it.first, it.second) }
        val overall = artists.size * aS.size + albums.size * bS.size
        val missing = artists.sumOf { a -> aS.count { it !in ds["a:" + fold(a)].orEmpty() } } + albums.sumOf { b -> bS.count { it !in ds["al:" + akey(b.first, b.second)].orEmpty() } }
        (overall - missing).coerceAtLeast(0) to overall
    }

    val running: Boolean get() = job?.isActive == true
    fun stop() { job?.cancel(); job = null; info = null; persist(); tick++ }

    // ---------- Quellen (null = Netzfehler, leer = nichts gefunden) ----------
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun same(a: String, b: String): Boolean { val x = fold(a); val y = fold(b); return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x)) }

    private fun clean(arr: JSONArray?, extra: List<String> = emptyList(), min: Int = 0): List<String> {
        val out = ArrayList<String>()
        if (arr != null) {
            val l = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { it.optInt("count", min) >= min }.sortedByDescending { it.optInt("count") }
            for (o in l) { val n = o.optString("name").trim().lowercase(); if (n.length in 2..30 && n !in NOISE && !n.all { it.isDigit() }) out += n; if (out.size >= 15) break }
        }
        for (e in extra) { val n = e.trim().lowercase(); if (n.length >= 2 && n !in out) out += n }
        return out
    }

    private fun web(url: String): JSONObject? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )")
            c.setRequestProperty("Accept", "application/json")
            c.connectTimeout = 8000; c.readTimeout = 12000
            try {
                when (c.responseCode) {
                    200 -> JSONObject(c.inputStream.use { String(it.readBytes()) })
                    429, 503 -> { Thread.sleep(3000); null }
                    else -> JSONObject()
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { null }
    }

    private fun mbArtist(name: String): List<String>? {
        val r = mbGet("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + enc("artist:\"${mbEsc(name)}\"")) ?: return null
        val arr = r.optJSONArray("artists") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            if (fold(a.optString("name")) != fold(name) || a.optInt("score") < 90) continue
            return clean(a.optJSONArray("tags"), a.optString("disambiguation").split(' ', ',').filter { it.length >= 4 } + listOfNotNull(a.optString("type").takeIf { it.isNotBlank() }))
        }
        return emptyList()
    }

    private fun mbAlbum(artist: String, album: String): List<String>? {
        val q = "releasegroup:\"${mbEsc(album)}\" AND artist:\"${mbEsc(artist)}\""
        val r = mbGet("https://musicbrainz.org/ws/2/release-group?fmt=json&limit=5&query=" + enc(q)) ?: return null
        val arr = r.optJSONArray("release-groups") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val g = arr.getJSONObject(i)
            if (g.optInt("score") < 90) continue
            val types = ArrayList<String>()
            g.optString("primary-type").takeIf { it.isNotBlank() }?.let { types += it }
            g.optJSONArray("secondary-types")?.let { s -> for (k in 0 until s.length()) types += s.optString(k) }
            return clean(g.optJSONArray("tags"), types)
        }
        return emptyList()
    }

    private fun deezer(artist: String, album: String): List<String>? {
        val r = web("https://api.deezer.com/search/album?limit=4&q=" + enc("artist:\"$artist\" album:\"$album\"")) ?: return null
        delay100()
        val arr = r.optJSONArray("data") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!same(o.optString("title"), album)) continue
            val d = web("https://api.deezer.com/album/" + o.optLong("id")) ?: return null
            val out = ArrayList<String>()
            d.optJSONObject("genres")?.optJSONArray("data")?.let { g -> for (k in 0 until g.length()) g.optJSONObject(k)?.optString("name")?.lowercase()?.takeIf { it.isNotBlank() }?.let { out += it } }
            d.optString("record_type").takeIf { it.isNotBlank() }?.let { out += it }
            return out
        }
        return emptyList()
    }

    private fun itunes(artist: String, album: String): List<String>? {
        val r = web("https://itunes.apple.com/search?entity=album&limit=5&term=" + enc("$artist $album")) ?: return null
        val arr = r.optJSONArray("results") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!same(o.optString("collectionName"), album) || !(same(o.optString("artistName"), artist) || o.optString("artistName").contains("Various", true))) continue
            return listOfNotNull(o.optString("primaryGenreName").trim().lowercase().takeIf { it.isNotBlank() })
        }
        return emptyList()
    }

    private fun lfmAlbum(artist: String, album: String): List<String>? {
        val r = web("https://ws.audioscrobbler.com/2.0/?method=album.gettoptags&format=json&autocorrect=1&api_key=" + enc(lfm) + "&artist=" + enc(artist) + "&album=" + enc(album)) ?: return null
        return clean(r.optJSONObject("toptags")?.optJSONArray("tag"), min = 25)
    }

    private fun lfmArtist(artist: String): List<String>? {
        val r = web("https://ws.audioscrobbler.com/2.0/?method=artist.gettoptags&format=json&autocorrect=1&api_key=" + enc(lfm) + "&artist=" + enc(artist)) ?: return null
        return clean(r.optJSONObject("toptags")?.optJSONArray("tag"), min = 25)
    }

    private val SOUNDTRACKY = Regex("soundtrack|score|\\bost\\b|music from|motion picture|video game|anime", RegexOption.IGNORE_CASE)
    private val WORK = Regex("(?:film|movie|series|game|anime|drama|show)\\s+(?:titled\\s+|called\\s+)?[“\"']?((?:[A-Z0-9][\\w'’:!&.-]*(?:\\s+|$)){1,6})")

    /** Nur bei Soundtrack-Alben: Titel des Films/der Serie/des Spiels aus dem Wikipedia-Artikel. */
    private fun wiki(artist: String, album: String, known: List<String>): List<String>? {
        if (known.none { it.contains("soundtrack") || it.contains("score") || it.contains("video game") } && !SOUNDTRACKY.containsMatchIn(album)) return emptyList()
        val r = web("https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1&prop=extracts&exintro=1&explaintext=1&exchars=600&redirects=1&gsrsearch=" + enc("$album $artist soundtrack")) ?: return null
        val pages = r.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val p = pages.optJSONObject(pages.keys().asSequence().firstOrNull() ?: return emptyList()) ?: return emptyList()
        val title = p.optString("title"); val text = p.optString("extract")
        val head = album.replace(Regex("(?i)\\b(original|motion picture|soundtrack|score|ost|music from|the)\\b"), " ").trim()
        if (!same(title, album) && !(head.length >= 3 && same(title, head)) && !text.contains(album, true)) return emptyList()
        val out = ArrayList<String>()
        WORK.findAll(text).take(2).forEach { m ->
            val w = m.groupValues[1].trim().trimEnd('.', ',', ';')
            if (w.length in 2..40 && !Regex("^(Directed|Written|Produced|Composed|The film|The series)", RegexOption.IGNORE_CASE).containsMatchIn(w)) out += w.lowercase()
        }
        return out
    }
    private fun delay100() { try { Thread.sleep(120) } catch (e: Exception) { } }
}
