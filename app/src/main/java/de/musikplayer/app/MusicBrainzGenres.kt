package de.musikplayer.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Mehrere Genres je Lied aus MusicBrainz (frei, ohne Konto). Dort vergeben Hörer Schlagworte mit Stimmen;
 * wir nehmen nur echte Genres (Liste unten) mit genug Stimmen, höchstens 3.
 * Erst das Lied selbst; hat es keine Genres, die des Interpreten (einmal pro Interpret und Lauf).
 * MusicBrainz erlaubt eine Anfrage pro Sekunde und verlangt einen Absender – beides wird eingehalten.
 */
object MusicBrainzGenres {
    private const val UA = "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )"
    private var lastCall = 0L

    /**
     * "Rock;Folk;Pop", "" = nichts gefunden, null = Netzfehler (später nochmal).
     * Erst pro Interpret (eine Anfrage gilt für alle seine Lieder – viel schneller); hat der Interpret keine Genres,
     * wird das Lied selbst nachgeschlagen, bei höchstens 2 Liedern je Interpret.
     */
    fun forSong(t: Track, artistCache: MutableMap<String, String>): String? {
        val want = Names.fold(t.artist)
        artistCache[t.artist]?.takeIf { it.isNotEmpty() }?.let { return it }
        if (t.artist !in artistCache) {
            val art = get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + URLEncoder.encode("artist:\"${esc(t.artist)}\"", "UTF-8")) ?: return null
            val av = HashMap<String, Int>()
            art.optJSONArray("artists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    if (Names.fold(a.optString("name")) != want || a.optInt("score") < 90) continue
                    addTags(a.optJSONArray("tags"), av); break
                }
            }
            val res = pickTop(av).joinToString(";")
            artistCache[t.artist] = res
            if (res.isNotEmpty()) return res
        }
        // Interpret ohne Genres: das Lied selbst (höchstens 2 je Interpret)
        val missKey = "~" + t.artist
        val miss = artistCache[missKey]?.toIntOrNull() ?: 0
        if (miss >= 2) return ""
        val title = cleanTitle(t.title)
        if (title.isBlank()) return ""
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
        if (own.isNotEmpty()) return own.joinToString(";")
        artistCache[missKey] = (miss + 1).toString()
        return ""
    }

    private fun artistMatches(credits: JSONArray?, want: String): Boolean {
        if (credits == null) return false
        for (i in 0 until credits.length()) {
            val c = credits.optJSONObject(i) ?: continue
            val n = Names.fold(c.optString("name").ifEmpty { c.optJSONObject("artist")?.optString("name").orEmpty() })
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

    /** Die stärksten Genres: mind. ein Drittel der Stimmen des stärksten, höchstens 3. */
    private fun pickTop(votes: Map<String, Int>): List<String> {
        val top = votes.values.maxOrNull() ?: return emptyList()
        return votes.entries.filter { it.value * 3 >= top }.sortedByDescending { it.value }.take(3).map { it.key }
    }

    /** „Titel (feat. X)“ / „Titel ft. X“ → „Titel“, damit MusicBrainz das Lied findet. */
    fun cleanTitle(s: String): String = s
        .replace(Regex("\\s*[\\(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE), "")
        .trim()

    /** Sonderzeichen der Suchsprache (Lucene) entschärfen. */
    internal fun esc(s: String): String = s.replace(Regex("([+\\-&|!(){}\\[\\]^\"~*?:\\\\/])"), "\\\\$1")

    /** Eigene Sperre nur für den Abstand zwischen Anfragen (Genres, Schlagwörter und Interpret-Prüfung teilen sie sich). */
    private val rateLock = Any()
    private var lastErrLogged = 0L

    /**
     * MusicBrainz zählt pro Internetanschluss (IP): höchstens 1 Anfrage je Sekunde im Schnitt, sonst lehnt es ALLE ab.
     * Smartphone und PC im selben WLAN teilen sich also diese eine Anfrage je Sekunde. Sucht der PC gerade selbst,
     * wartet das Smartphone (es fragt alle 20 s nach) – zusammen schneller wird es dadurch nicht, aber es kommt
     * nichts mehr doppelt und keine Ablehnungen.
     */
    @Volatile var waitingForPc = false
        private set
    @Volatile private var peerChecked = 0L
    @Volatile private var peerBusy = false

    /** Nachfragen im Hintergrund (ist der PC aus, soll das nicht jede Anfrage um Sekunden verzögern). */
    private fun pcBusy(): Boolean {
        val now = System.currentTimeMillis()
        if (now - peerChecked > 20_000) {
            peerChecked = now
            Thread {
                peerBusy = try { SyncActivity.pcWork()?.optBoolean("mb") == true } catch (e: Exception) { false }
            }.apply { isDaemon = true; start() }
        }
        return peerBusy
    }

    private fun netError(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastErrLogged > 60_000) { lastErrLogged = now; AppLog.w("MusicBrainz", msg) }
    }

    internal fun get(url: String): JSONObject? {
        // PC sucht gerade bei MusicBrainz (gleicher Anschluss): warten, bis er fertig ist
        if (Store.syncMode == 1) {
            var logged = false
            while (pcBusy()) {
                if (!logged) { AppLog.i("MusicBrainz", "PC sucht gerade – Smartphone wartet (1 Anfrage je Sekunde pro Internetanschluss)"); logged = true }
                waitingForPc = true
                Thread.sleep(5_000)
            }
            waitingForPc = false
        }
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
                    503, 429 -> { netError("gedrosselt (HTTP $code)"); Thread.sleep(3000); null } // zu schnell – später nochmal
                    400, 404 -> JSONObject() // Anfrage unpassend bzw. nichts da: nichts zu holen
                    // gesperrt oder Serverfehler: als Ausfall zählen (sonst gälte das Lied als fertig geprüft)
                    else -> { netError("HTTP $code"); null }
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { netError("${e.javaClass.simpleName}: ${e.message}"); null }
    }

    /** Schlagwort (klein) → Genre-Name. Nur echte Genres, keine „british“, „seen live“ usw. */
    private val GENRES: Map<String, String> = buildMap {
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
