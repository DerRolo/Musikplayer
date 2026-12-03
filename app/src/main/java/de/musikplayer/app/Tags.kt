package de.musikplayer.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Unsichtbare Schlagwörter für die Suche („Soundtrack“, „Film Score“, „Weltraum“ …): Zu jedem Interpreten und jedem Album
 * holt die App im Hintergrund die Schlagworte aus MusicBrainz (Hörer-Tags, Albumart „Soundtrack“, Kurzbeschreibung des Interpreten).
 * Sie werden nirgends angezeigt oder angeklickt – die Suche findet damit aber auch Lieder, in deren Namen das Wort nicht vorkommt.
 * Deutsch und Englisch (und weitere Schreibweisen) gelten als gleich, siehe [SYN].
 */
object Tags {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val art = HashMap<String, List<String>>()
    private val alb = HashMap<String, List<String>>()
    @Volatile private var loaded = false
    var info: String? = null
        private set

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

    private fun file(ctx: Context) = File(ctx.filesDir, "tags.json")

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(ctx)
            if (!f.isFile) return
            val o = JSONObject(f.readText())
            for ((name, m) in listOf("a" to art, "al" to alb)) o.optJSONObject(name)?.let { j -> for (k in j.keys()) j.optJSONArray(k)?.let { a -> m[k] = List(a.length()) { a.optString(it) } } }
        } catch (e: Exception) { }
    }

    @Synchronized private fun save(ctx: Context) {
        try {
            val o = JSONObject()
            o.put("a", JSONObject().also { j -> for ((k, v) in art) j.put(k, JSONArray(v)) })
            o.put("al", JSONObject().also { j -> for ((k, v) in alb) j.put(k, JSONArray(v)) })
            file(ctx).writeText(o.toString())
        } catch (e: Exception) { }
    }

    private fun terms(t: Track): List<String> {
        val a = art[Names.fold(t.artist)].orEmpty()
        val b = alb[Names.fold(t.artist) + "|" + Names.fold(t.albumName)].orEmpty()
        return if (b.isEmpty()) a else a + b
    }

    /** Passt das Suchwort (schon ohne Akzente, klein) zu einem Schlagwort dieses Liedes? */
    fun has(t: Track, w: String): Boolean {
        if (w.length < 3 || art.isEmpty() && alb.isEmpty()) return false
        val ex = expand(w)
        return terms(t).any { term -> val f = Names.fold(term); ex.any { it in f } }
    }

    /** Hintergrund: fehlende Interpreten und Alben nachholen (eine Anfrage pro Sekunde, gemeinsam mit den Genres). */
    fun run(ctx: Context) {
        if (!Store.autoGenres || job?.isActive == true) return
        val app = ctx.applicationContext
        load(app)
        job = scope.launch {
            val tracks = withContext(Dispatchers.IO) { Library.ensureLoaded(app); Library.allTracks.toList() }.filter { it.artist != UNKNOWN_ARTIST && it.artist.isNotBlank() }
            val artists = tracks.map { it.artist }.distinctBy { Names.fold(it) }.filter { Names.fold(it) !in art }
            val albums = tracks.filter { it.albumName.isNotBlank() && !it.albumName.equals(it.artist, true) }.distinctBy { Names.fold(it.artist) + "|" + Names.fold(it.albumName) }
                .filter { (Names.fold(it.artist) + "|" + Names.fold(it.albumName)) !in alb }
            var fails = 0
            val total = artists.size + albums.size
            var n = 0
            for (a in artists) {
                if (!isActive || !Store.autoGenres) break
                n++; info = "Schlagwörter … $n/$total"
                val r = withContext(Dispatchers.IO) { artistTags(a) }
                if (r == null) { fails++; if (fails >= 3) break; delay(10_000); continue }
                fails = 0; synchronized(this@Tags) { art[Names.fold(a)] = r }
                if (n % 25 == 0) save(app)
            }
            if (fails < 3) for (t in albums) {
                if (!isActive || !Store.autoGenres) break
                n++; info = "Schlagwörter … $n/$total"
                val r = withContext(Dispatchers.IO) { albumTags(t.artist, t.albumName) }
                if (r == null) { fails++; if (fails >= 3) break; delay(10_000); continue }
                fails = 0; synchronized(this@Tags) { alb[Names.fold(t.artist) + "|" + Names.fold(t.albumName)] = r }
                if (n % 25 == 0) save(app)
            }
            save(app)
            info = null
        }
    }

    private fun artistTags(name: String): List<String>? {
        val r = MusicBrainzGenres.get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + URLEncoder.encode("artist:\"${MusicBrainzGenres.esc(name)}\"", "UTF-8")) ?: return null
        val arr = r.optJSONArray("artists") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            if (Names.fold(a.optString("name")) != Names.fold(name) || a.optInt("score") < 90) continue
            return clean(a.optJSONArray("tags"), a.optString("disambiguation").split(' ', ',').filter { it.length >= 4 } + listOfNotNull(a.optString("type").takeIf { it.isNotBlank() }))
        }
        return emptyList()
    }

    private fun albumTags(artist: String, album: String): List<String>? {
        val q = "releasegroup:\"${MusicBrainzGenres.esc(album)}\" AND artist:\"${MusicBrainzGenres.esc(artist)}\""
        val r = MusicBrainzGenres.get("https://musicbrainz.org/ws/2/release-group?fmt=json&limit=5&query=" + URLEncoder.encode(q, "UTF-8")) ?: return null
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
