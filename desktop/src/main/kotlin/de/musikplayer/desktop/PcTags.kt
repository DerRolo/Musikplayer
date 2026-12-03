package de.musikplayer.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.Normalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Unsichtbare Schlagwörter für die Suche (wie am Handy): zu jedem Interpreten und Album aus MusicBrainz im Hintergrund geholt.
 * Nirgends sichtbar – die Suche findet damit z. B. „Soundtrack“, „Weltraum“, „Filmmusik“ auch ohne das Wort im Namen.
 */
object PcTags {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val file = File(Prefs.dir, "pc_tags.json")
    private val art = HashMap<String, List<String>>()
    private val alb = HashMap<String, List<String>>()
    var info by mutableStateOf<String?>(null)
        private set

    fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                for ((name, m) in listOf("a" to art, "al" to alb)) o.optJSONObject(name)?.let { j -> for (k in j.keys()) j.optJSONArray(k)?.let { a -> m[k] = List(a.length()) { a.optString(it) } } }
            }
        } catch (e: Exception) { }
    }
    /** Gleichbedeutende Suchwörter (Deutsch/Englisch/andere Schreibweisen), alles ohne Akzente und klein. */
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
        setOf("rock", "rockmusik"), setOf("hiphop", "hip hop", "hip-hop", "rap"),
        setOf("jazz", "swing"), setOf("hoerbuch", "audiobook", "hoerspiel"),
        setOf("video game", "videospiel", "game", "gaming", "spiel", "game music")
    )
    private val NOISE = setOf("seen live", "favorites", "favourite", "favorite", "love", "albums i own", "my music", "owned", "check out", "unknown", "spotify", "lastfm", "mix", "all")

    private fun expand(w: String): Set<String> = SYN.firstOrNull { w in it } ?: setOf(w)

    private fun clean(arr: JSONArray?, extra: List<String> = emptyList()): List<String> {
        val out = ArrayList<String>()
        if (arr != null) {
            val l = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.sortedByDescending { it.optInt("count") }
            for (o in l) { val n = o.optString("name").trim().lowercase(); if (n.length in 2..30 && n !in NOISE && !n.all { it.isDigit() }) out += n; if (out.size >= 15) break }
        }
        for (e in extra) { val n = e.trim().lowercase(); if (n.length >= 2 && n !in out) out += n }
        return out
    }


    @Synchronized private fun save() {
        try {
            val o = JSONObject()
            o.put("a", JSONObject().also { j -> for ((k, v) in art) j.put(k, JSONArray(v)) })
            o.put("al", JSONObject().also { j -> for ((k, v) in alb) j.put(k, JSONArray(v)) })
            file.writeText(o.toString())
        } catch (e: Exception) { }
    }

    private fun terms(artist: String, album: String): List<String> {
        val a = synchronized(this) { art[fold(artist)].orEmpty() }
        val b = synchronized(this) { alb[fold(artist) + "|" + fold(album)].orEmpty() }
        return a + b
    }

    /** Passt das Suchwort (ohne Akzente, klein) zu einem Schlagwort dieses Liedes? */
    fun has(t: RTrack, w: String): Boolean {
        if (w.length < 3 || art.isEmpty() && alb.isEmpty()) return false
        val ex = expand(w)
        return terms(t.artist, t.album).any { term -> val f = fold(term); ex.any { it in f } }
    }

    /** Alle Wörter der Suche in Titel, Interpret, Album, Genre oder Schlagwörtern. */
    fun matches(t: RTrack, q: String): Boolean {
        val words = fold(q).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = fold(t.title + " " + t.artist + " " + t.album + " " + t.genre + " " + t.genres.joinToString(" "))
        return words.all { it in hay || has(t, it) }
    }

    fun autoStart() {
        if (!PcGenres.autoRun || job?.isActive == true) return
        job = scope.launch {
            delay(45_000)
            val tracks = PcLibrary.tracks.filter { it.artist.isNotBlank() }
            val artists = tracks.map { it.artist }.distinctBy { fold(it) }.filter { fold(it) !in art }
            val albums = tracks.filter { it.album.isNotBlank() && !it.album.equals(it.artist, true) }.distinctBy { fold(it.artist) + "|" + fold(it.album) }
                .filter { (fold(it.artist) + "|" + fold(it.album)) !in alb }
            var fails = 0; var n = 0
            val total = artists.size + albums.size
            for (a in artists) {
                if (!isActive || !PcGenres.autoRun) break
                n++; info = "Schlagwörter … $n/$total"
                val r = artistTags(a)
                if (r == null) { fails++; if (fails >= 3) break; delay(10_000); continue }
                fails = 0; synchronized(this@PcTags) { art[fold(a)] = r }
                if (n % 25 == 0) save()
            }
            if (fails < 3) for (t in albums) {
                if (!isActive || !PcGenres.autoRun) break
                n++; info = "Schlagwörter … $n/$total"
                val r = albumTags(t.artist, t.album)
                if (r == null) { fails++; if (fails >= 3) break; delay(10_000); continue }
                fails = 0; synchronized(this@PcTags) { alb[fold(t.artist) + "|" + fold(t.album)] = r }
                if (n % 25 == 0) save()
            }
            save()
            info = null
        }
    }

    private fun artistTags(name: String): List<String>? {
        val r = PcGenres.get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + URLEncoder.encode("artist:\"${PcGenres.esc(name)}\"", "UTF-8")) ?: return null
        val arr = r.optJSONArray("artists") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            if (fold(a.optString("name")) != fold(name) || a.optInt("score") < 90) continue
            return clean(a.optJSONArray("tags"), a.optString("disambiguation").split(' ', ',').filter { it.length >= 4 } + listOfNotNull(a.optString("type").takeIf { it.isNotBlank() }))
        }
        return emptyList()
    }

    private fun albumTags(artist: String, album: String): List<String>? {
        val q = "releasegroup:\"${PcGenres.esc(album)}\" AND artist:\"${PcGenres.esc(artist)}\""
        val r = PcGenres.get("https://musicbrainz.org/ws/2/release-group?fmt=json&limit=5&query=" + URLEncoder.encode(q, "UTF-8")) ?: return null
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
}
