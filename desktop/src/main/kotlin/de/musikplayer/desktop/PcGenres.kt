package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/**
 * Genres am PC finden und zuordnen – wie am Handy: Datei-Tag → MusicBrainz (je Lied, höchstens 3) → iTunes (Interpret).
 * Gemerkt wird, welche Lieder schon durchgegangen sind („done“) und wann zuletzt gesucht wurde.
 * Selbst gesetzte Genres (PC oder Handy) werden nie angefasst; automatische stehen mit ✦ und hier in pc_genres.json.
 */
object PcGenres {
    private const val UA = "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )"
    private val file = File(Prefs.dir, "pc_genres.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val auto = HashMap<String, List<String>>()
    private val done = HashSet<String>()
    /** Mit echter Antwort gesucht, nichts gefunden (nur das geht als „nicht nochmal suchen“ ans Smartphone). */
    private val none = HashSet<String>()
    private val artistCache = HashMap<String, String>()

    /** Zuletzt komplett durchsucht / zuletzt neue Lieder geprüft (ms, 0 = noch nie). */
    var lastScan by mutableStateOf(0L)
        private set
    var autoRun by mutableStateOf(true)
    var running by mutableStateOf(false)
        private set
    var batchTotal by mutableStateOf(0)
        private set
    var batchDone by mutableStateOf(0)
        private set
    var found by mutableStateOf(0)
        private set
    /** Aufgeschlüsselt für die Anzeige: aus der Datei, aus dem Netz, vom Smartphone übernommen, ohne Antwort, nichts gefunden. */
    var fromFile by mutableStateOf(0)
        private set
    var fromWeb by mutableStateOf(0)
        private set
    var fromPhone by mutableStateOf(0)
        private set
    var noAnswer by mutableStateOf(0)
        private set
    var nothing by mutableStateOf(0)
        private set
    /** Netzsuche wegen wiederholter Fehler ausgesetzt (dann zählen nur noch Datei-Genres und Übernahmen). */
    var netDown by mutableStateOf(false)
        private set
    /** Ergebnis des letzten Durchgangs (für die Glocke), null = nichts zu melden. */
    var result by mutableStateOf<String?>(null)
    /** Zusammenfassung des letzten Durchgangs – bleibt gespeichert und sichtbar, bis ein neuer Durchgang fertig ist. */
    var lastSummary by mutableStateOf("")
        private set
    var tick by mutableStateOf(0)
        private set
    var openNew by mutableStateOf(0)
        private set

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                lastScan = o.optLong("lastScan"); autoRun = o.optBoolean("auto", true); lastSummary = o.optString("summary")
                o.optJSONObject("genres")?.let { g -> for (k in g.keys()) g.optJSONArray(k)?.let { a -> auto[k] = List(a.length()) { a.optString(it) } } }
                o.optJSONArray("done")?.let { a -> for (i in 0 until a.length()) done += a.optString(i) }
                o.optJSONArray("none")?.let { a -> for (i in 0 until a.length()) none += a.optString(i) }
                // Bis Update 87 galt eine abgelehnte Anfrage (z. B. HTTP 403) als „nichts gefunden“ und das Lied als fertig geprüft.
                // Einmalig: Lieder ohne Genre wieder als offen behandeln, damit sie richtig gesucht werden.
                if (!o.optBoolean("noneV")) done.removeAll { auto[it].isNullOrEmpty() }
            }
        } catch (e: Exception) { }
    }

    @Synchronized fun genres(rel: String): List<String> = auto[rel.lowercase()].orEmpty()

    @Synchronized fun save() {
        try {
            val o = JSONObject().put("lastScan", lastScan).put("auto", autoRun).put("summary", lastSummary)
            o.put("genres", JSONObject().also { g -> for ((k, v) in auto) g.put(k, JSONArray(v)) })
            o.put("done", JSONArray(done.toList()))
            o.put("none", JSONArray(none.toList())).put("noneV", true)
            file.writeText(o.toString())
        } catch (e: Exception) { }
    }

    fun setAuto(on: Boolean) { autoRun = on; save() }

    private var lastShared = ""

    /**
     * Mit dem Handy abgleichen (über den Sync-Ordner, Datei „genres_<Gerät>.json“): Genres, die das Handy schon hat, werden
     * übernommen und gelten als geprüft; die eigenen gehen ans Handy. Nur wenn der Sync aktiv ist. true = hier hat sich etwas geändert.
     */
    fun syncShared(): Boolean {
        val dir = PcShared.dir() ?: return false
        if (Prefs.syncMode != 1) return false
        var ch = false
        var takenN = 0
        try {
            if (!dir.isDirectory) dir.mkdirs()
            val me = "genres_" + Prefs.pcId + ".json"
            val have = PcLibrary.tracks.map { it.rel.lowercase() }.toHashSet()
            for (f in dir.listFiles { x -> x.isFile && x.name.startsWith("genres_") && x.name.endsWith(".json") && x.name != me && !x.name.contains("sync-conflict") }.orEmpty()) {
                val fo = try { JSONObject(f.readText()) } catch (e: Exception) { null } ?: continue
                val g = fo.optJSONObject("g") ?: JSONObject()
                synchronized(this) {
                    for (k in g.keys()) {
                        // auch wenn hier schon „nichts gefunden“ stand: was das Smartphone hat, zählt
                        if (k !in have || !auto[k].isNullOrEmpty()) continue
                        val l = g.optString(k).split(',', ';').map { it.trim() }.filter { it.isNotBlank() }
                        if (l.isNotEmpty()) { auto[k] = l; done += k; none -= k; ch = true; takenN++ }
                    }
                    // am Smartphone gesucht, nichts gefunden: hier nicht nochmal suchen
                    fo.optJSONArray("n")?.let { a -> for (i in 0 until a.length()) { val k = a.optString(i); if (k !in done && k in have) { done += k; none += k; ch = true } } }
                }
            }
            val o = JSONObject()
            val noneOut = org.json.JSONArray()
            synchronized(this) {
                for ((k, v) in auto) if (v.isNotEmpty()) o.put(k, v.joinToString(", "))
                // geprüft, nichts gefunden – damit das Smartphone diese Lieder nicht nochmal sucht
                for (k in none) if (auto[k].isNullOrEmpty() && k in have) noneOut.put(k)
            }
            val text = JSONObject().put("g", o).put("n", noneOut).toString()
            if (text != lastShared) { File(dir, me).writeText(text); lastShared = text }
        } catch (e: Exception) { }
        if (ch) { save(); tick++ }
        TransferLog.add("Genres", takenN)
        return ch
    }

    /** Lieder, für die automatisch ein Genre gefunden wurde. */
    /** Lieder im Musikordner mit Genre (nur vorhandene – alte Einträge umbenannter/gelöschter Dateien zählen nicht). */
    fun genreCount(): Int {
        val manual = manualKeys()   // außerhalb der eigenen Sperre (fragt PcShared)
        return synchronized(this) { PcLibrary.tracks.count { val k = it.rel.lowercase(); k in manual || auto[k]?.isNotEmpty() == true } }
    }

    /** Lieder mit von Hand gesetzten Genres: werden nicht gesucht und gelten als geprüft. Nicht unter der eigenen Sperre aufrufen. */
    private fun manualKeys(): Set<String> {
        val lib = Local.library?.tracks.orEmpty()
        val out = HashSet<String>()
        for (t in lib) if (t.genresManual) out += t.rel.lowercase()
        for (t in PcLibrary.tracks) if (PcShared.of(t.rel)?.genres != null) out += t.rel.lowercase()
        return out
    }

    /** Wurde schon einmal gesucht (auch ein unterbrochener Durchgang zählt)? */
    val started: Boolean get() = synchronized(this) { lastScan > 0L || done.isNotEmpty() }

    /** Lieder, die noch nie durchgegangen wurden. */
    fun countNew(): Int {
        val manual = manualKeys()
        return synchronized(this) { PcLibrary.tracks.count { val k = it.rel.lowercase(); k !in done && k !in manual } }
    }

    fun remap(from: String, to: String) = synchronized(this) {
        auto.remove(from.lowercase())?.let { auto[to.lowercase()] = it }
        if (done.remove(from.lowercase())) done += to.lowercase()
        if (none.remove(from.lowercase())) none += to.lowercase()
    }

    /** Nach dem Einlesen des Musikordners: neue Lieder automatisch prüfen – aber erst, wenn einmal alles durchsucht wurde. */
    fun autoStart() { if (autoRun && started && countNew() > 0) start(false) }

    /** all = alle Lieder neu durchsuchen (ersetzt nur automatische Genres), sonst nur die noch nicht geprüften. */
    fun start(all: Boolean) {
        if (job?.isActive == true) return
        job = scope.launch {
            val tracks = PcLibrary.tracks
            val libTracks = Local.library?.tracks.orEmpty().associateBy { it.rel.lowercase() }
            val todo = tracks.filter { t ->
                val k = t.rel.lowercase()
                if (!all && k in synchronized(this@PcGenres) { done }) return@filter false
                val manual = libTracks[k]?.genresManual == true || PcShared.of(t.rel)?.genres != null
                !manual
            }.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
            running = true; result = null
            batchTotal = todo.size; batchDone = 0; found = 0
            fromFile = 0; fromWeb = 0; fromPhone = 0; noAnswer = 0; nothing = 0; netDown = false
            var fails = 0; var dirty = 0; var unresolved = 0
            var net = true
            for (t in todo) {
                if (!isActive) break
                val k = t.rel.lowercase()
                if (!all && synchronized(this@PcGenres) { k in done }) { batchDone++; fromPhone++; continue }  // inzwischen vom Handy geliefert
                PcTasks.gate()
                if (!isActive) break
                val f = PcLibrary.fileOf(t)
                var g: List<String> = emptyList()
                var lookupFailed = false
                if (f != null) g = splitTag(PcLibrary.genreOf(f))
                val fileHad = g.isNotEmpty()
                if (g.isEmpty() && net && t.title.isNotBlank() && t.artist.isNotBlank()) {
                    val r = retryNet { fromWeb(t) }
                    if (r == null) { fails++; lookupFailed = true } else { fails = 0; g = r }
                }
                if (g.isEmpty() && net && !lookupFailed && t.artist.isNotBlank()) {
                    val r = retryNet { itunes(t.artist) }
                    if (r == null) { fails++; lookupFailed = true } else if (r.isNotEmpty()) { fails = 0; g = listOf(r) } else fails = 0
                }
                // erst nach mehreren Fehlschlägen in Folge (inkl. Wiederholungen mit Pause) gilt es als echter Ausfall
                if (fails >= 5 && net) {
                    net = false; netDown = true
                    AppLog.w("Genres", "Netzsuche ausgesetzt: $fails Anfragen hintereinander ohne Antwort (MusicBrainz/iTunes) – ${lastNetError ?: "kein Fehlertext"}")
                }
                when {
                    fileHad -> fromFile++
                    g.isNotEmpty() -> fromWeb++
                    lookupFailed || !net -> noAnswer++
                    else -> nothing++
                }
                synchronized(this@PcGenres) {
                    if (g.isNotEmpty()) { if (auto[k] != g) found++; auto[k] = g } else if (all && !lookupFailed && net) auto.remove(k)
                    // nur „geprüft“, wenn die Suche wirklich eine Antwort hatte – ein Netzfehler zählt nicht
                    if (g.isNotEmpty() || (!lookupFailed && net)) done += k else unresolved++
                    if (g.isEmpty() && !lookupFailed && net) none += k else none -= k
                }
                batchDone++
                if (++dirty >= 25) { save(); tick++; dirty = 0; syncShared() }
            }
            if (isActive) lastScan = System.currentTimeMillis()
            val stamp = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm").format(java.util.Date())
            save(); tick++; syncShared()
            result = when {
                batchTotal == 0 -> "Nichts offen – alle Lieder sind schon geprüft"
                !isActive -> "Abgebrochen · $batchDone von $batchTotal Lieder geprüft, $found neue Genres – „Fehlende prüfen“ macht dort weiter"
                !net -> "Server antwortet nicht (MusicBrainz/iTunes) – später nochmal, $batchDone von $batchTotal durchgegangen, $unresolved ohne Antwort"
                unresolved > 0 -> "Fertig · $batchTotal Lieder, $found neue Genres – bei $unresolved antwortete der Server nicht, „Fehlende prüfen“ holt sie nach"
                else -> "Fertig · $batchTotal Lieder geprüft, $found neue Genres"
            }
            lastSummary = "$stamp · ${result ?: ""}"
            AppLog.i("Genres", "Durchgang: $batchDone von $batchTotal · Datei $fromFile · Netz $fromWeb · vom Smartphone $fromPhone · nichts gefunden $nothing · ohne Antwort $noAnswer")
            save()
            running = false
        }
    }

    fun stop() { job?.cancel(); running = false }

    /** Netzabfrage mit bis zu 3 Versuchen (Pause dazwischen) – MusicBrainz drosselt gern kurz mit 503. null = alle Versuche fehlgeschlagen. */
    private suspend fun <T> retryNet(block: () -> T?): T? {
        repeat(3) { n ->
            val r = withContext(Dispatchers.IO) { block() }
            if (r != null) return r
            if (n < 2) delay(4000L * (n + 1))
        }
        return null
    }

    private fun splitTag(s: String): List<String> =
        s.split(';', '/', ',').map { it.trim() }.filter { it.isNotEmpty() && !it.all { c -> c.isDigit() || c == '(' || c == ')' } }.distinct().take(3)

    private fun fold(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    // ---- MusicBrainz (1 Anfrage pro Sekunde, Absender nötig) ----
    private var lastCall = 0L

    /** Genres oder leer = nichts gefunden, null = Netzfehler. */
    /** Erst pro Interpret (eine Anfrage für alle seine Lieder); ohne Interpret-Genres das Lied selbst, höchstens 2 je Interpret. */
    private fun fromWeb(t: PcTrack): List<String>? {
        val want = fold(t.artist)
        artistCache[t.artist]?.takeIf { it.isNotEmpty() }?.let { return it.split(';').filter { s -> s.isNotEmpty() } }
        if (t.artist !in artistCache) {
            val art = get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + URLEncoder.encode("artist:\"${esc(t.artist)}\"", "UTF-8")) ?: return null
            val av = HashMap<String, Int>()
            art.optJSONArray("artists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    if (fold(a.optString("name")) != want || a.optInt("score") < 90) continue
                    addTags(a.optJSONArray("tags"), av); break
                }
            }
            val res = pickTop(av)
            artistCache[t.artist] = res.joinToString(";")
            if (res.isNotEmpty()) return res
        }
        val missKey = "~" + t.artist
        val miss = artistCache[missKey]?.toIntOrNull() ?: 0
        if (miss >= 2) return emptyList()
        val title = cleanTitle(t.title)
        if (title.isBlank()) return emptyList()
        val q = "recording:\"${esc(title)}\" AND artist:\"${esc(t.artist)}\""
        val rec = get("https://musicbrainz.org/ws/2/recording?fmt=json&limit=8&query=" + URLEncoder.encode(q, "UTF-8")) ?: return null
        val votes = HashMap<String, Int>()
        rec.optJSONArray("recordings")?.let { arr ->
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optInt("score") < 85) continue
                if (!artistMatches(r.optJSONArray("artist-credit"), want)) continue
                addTags(r.optJSONArray("tags"), votes)
            }
        }
        val own = pickTop(votes)
        if (own.isNotEmpty()) return own
        artistCache[missKey] = (miss + 1).toString()
        return emptyList()
    }

    private fun artistMatches(credits: JSONArray?, want: String): Boolean {
        if (credits == null) return false
        for (i in 0 until credits.length()) {
            val c = credits.optJSONObject(i) ?: continue
            val n = fold(c.optString("name").ifEmpty { c.optJSONObject("artist")?.optString("name").orEmpty() })
            if (n.isNotEmpty() && (n == want || n.contains(want) || want.contains(n))) return true
        }
        return false
    }

    private fun addTags(tags: JSONArray?, votes: MutableMap<String, Int>) {
        if (tags == null) return
        for (i in 0 until tags.length()) {
            val o = tags.optJSONObject(i) ?: continue
            val name = GENRES[o.optString("name").lowercase().trim()] ?: continue
            votes[name] = (votes[name] ?: 0) + o.optInt("count", 1).coerceAtLeast(1)
        }
    }

    private fun pickTop(votes: Map<String, Int>): List<String> {
        val top = votes.values.maxOrNull() ?: return emptyList()
        return votes.entries.filter { it.value * 3 >= top }.sortedByDescending { it.value }.take(3).map { it.key }
    }

    private fun cleanTitle(s: String): String = s
        .replace(Regex("\\s*[\\(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE), "")
        .trim()

    internal fun esc(s: String): String = s.replace(Regex("([+\\-&|!(){}\\[\\]^\"~*?:\\\\/])"), "\\\\$1")

    /** Eigene Sperre nur für den Abstand zwischen Anfragen – nicht die des ganzen Objekts (sonst stockt die App beim Warten). */
    private val rateLock = Any()
    /** Letzter Netzfehler (fürs Protokoll). */
    @Volatile private var lastNetError: String? = null
    private var lastErrLogged = 0L

    private fun netError(msg: String) {
        lastNetError = msg
        val now = System.currentTimeMillis()
        if (now - lastErrLogged > 60_000) { lastErrLogged = now; AppLog.w("Genres", "MusicBrainz: $msg") }
    }

    internal fun get(url: String): JSONObject? {
        synchronized(rateLock) {
            val wait = lastCall + 1100 - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            lastCall = System.currentTimeMillis()
        }
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json")
            c.connectTimeout = 8000; c.readTimeout = 12000
            try {
                when (val code = c.responseCode) {
                    200 -> JSONObject(c.inputStream.use { String(it.readBytes()) })
                    // gedrosselt: kurz warten, als „keine Antwort“ zählen (wird wiederholt)
                    503, 429 -> { netError("gedrosselt (HTTP $code)"); Thread.sleep(3000); null }
                    // Anfrage unpassend (z. B. Sonderzeichen) bzw. nichts da: „nichts gefunden“
                    400, 404 -> JSONObject()
                    // gesperrt oder Serverfehler: als Ausfall zählen, nicht als „nichts gefunden“ (sonst gälte das Lied als fertig geprüft)
                    else -> { netError("HTTP $code"); null }
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { netError("${e.javaClass.simpleName}: ${e.message}"); null }
    }

    /** iTunes: Haupt-Genre des Interpreten. "" = nicht gefunden, null = Netzfehler. */
    private fun itunes(artist: String): String? {
        artistCache["itunes:$artist"]?.let { return it }
        val r = try {
            val url = "https://itunes.apple.com/search?term=" + URLEncoder.encode(artist, "UTF-8") + "&entity=musicArtist&limit=5&country=DE"
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000
            try {
                if (c.responseCode != 200) null
                else {
                    val arr = JSONObject(c.inputStream.use { String(it.readBytes()) }).optJSONArray("results")
                    val want = fold(artist)
                    var g = ""
                    if (arr != null) for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        if (fold(o.optString("artistName")) == want) { g = o.optString("primaryGenreName"); break }
                    }
                    g
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { null }
        if (r != null) artistCache["itunes:$artist"] = r
        return r
    }

    /** Schlagwort (klein) → Genre-Name. */
    val GENRES: Map<String, String> = buildMap {
        fun g(name: String, vararg alias: String) { put(name.lowercase(), name); alias.forEach { put(it, name) } }
        g("Rock", "rock music"); g("Pop", "pop music", "pop/rock" ); g("Folk", "folk music"); g("Hip-Hop", "hip hop", "hiphop", "hip-hop/rap")
        g("Rap", "rap music"); g("R&B", "rnb", "r and b", "rhythm and blues", "contemporary r&b"); g("Soul"); g("Funk"); g("Jazz")
        g("Blues"); g("Country"); g("Reggae"); g("Ska"); g("Punk", "punk rock"); g("Metal", "heavy metal"); g("Hard Rock")
        g("Alternative Rock", "alternative"); g("Indie Rock"); g("Indie", "indie pop"); g("Grunge"); g("Classic Rock"); g("Soft Rock")
        g("Progressive Rock", "prog rock", "progressive"); g("Psychedelic Rock", "psychedelic"); g("Folk Rock"); g("Pop Rock")
        g("Singer-Songwriter", "singer/songwriter", "singer songwriter"); g("Acoustic"); g("Electronic", "electronica", "electro")
        g("Dance", "dance-pop", "dance pop"); g("House", "deep house"); g("Techno"); g("Trance"); g("Drum and Bass", "drum & bass", "dnb", "drum n bass")
        g("Dubstep"); g("EDM"); g("Ambient"); g("Downtempo", "chillout", "chill-out"); g("Trip-Hop", "trip hop"); g("Lo-Fi", "lofi", "lo-fi hip hop")
        g("Synth-Pop", "synthpop", "synth pop"); g("New Wave"); g("Disco"); g("Eurodance"); g("Schlager"); g("Volksmusik"); g("Deutschrap", "german hip hop", "deutscher hip hop")
        g("Neue Deutsche Welle", "ndw"); g("Deutschrock", "german rock"); g("Liedermacher"); g("Klassik", "classical", "classical music")
        g("Soundtrack", "film score", "score", "film soundtrack"); g("Musical", "show tunes"); g("Gospel"); g("Christian"); g("Latin", "latin pop")
        g("Reggaeton"); g("Afrobeat", "afrobeats"); g("K-Pop", "kpop"); g("J-Pop", "jpop"); g("World", "world music"); g("Celtic")
        g("Gangsta Rap", "gangsta", "west coast hip hop", "g-funk"); g("Trap"); g("Grime"); g("Emo"); g("Pop Punk", "pop-punk")
        g("Post-Punk", "post punk"); g("Hardcore"); g("Metalcore"); g("Death Metal"); g("Black Metal"); g("Nu Metal", "nu-metal")
        g("Industrial"); g("Gothic", "gothic rock"); g("Darkwave"); g("Shoegaze"); g("Britpop"); g("Garage Rock", "garage")
        g("Rock and Roll", "rock & roll", "rock'n'roll", "rock n roll"); g("Rockabilly"); g("Bluegrass"); g("Americana"); g("Swing")
        g("Bossa Nova"); g("Chanson"); g("Neo-Soul", "neo soul"); g("Motown"); g("Big Band"); g("Instrumental"); g("Experimental")
        g("Comedy"); g("Children's Music", "kinderlieder", "children's"); g("Hörbuch", "audiobook", "spoken word"); g("Christmas", "weihnachten", "christmas music")
    }
}
