package de.musikplayer.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Cover-Suche direkt am PC (ohne Handy) – gleiche Quellen wie am Handy: iTunes und Deezer (Alben und Lieder),
 * MusicBrainz/Cover Art Archive. Ergebnis: (Vorschau, groß, Beschriftung), passende zuerst.
 */
object PcCovers {
    private val pool = Executors.newFixedThreadPool(5) { r -> Thread(r, "PcCovers").apply { isDaemon = true } }

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Musikplayer/1 ( https://github.com/DerRolo/Musikplayer )")
        try { if (c.responseCode in 200..299) c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    private fun arr(text: String?, key: String): JSONArray? = try { text?.let { JSONObject(it).optJSONArray(key) } } catch (e: Exception) { null }

    fun search(query: String): List<Triple<String, String, String>> {
        if (query.isBlank()) return emptyList()
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val jobs: List<Callable<List<Triple<String, String, String>>>> = listOf(
            Callable {
                val out = ArrayList<Triple<String, String, String>>()
                arr(get("https://itunes.apple.com/search?term=$q&entity=album&limit=100&country=DE"), "results")?.let { a ->
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); val u = o.optString("artworkUrl100")
                        if (u.isNotEmpty()) out += Triple(u, u.replace("100x100bb", "1000x1000bb"), o.optString("artistName") + " – " + o.optString("collectionName")) }
                }
                out
            },
            Callable {
                val out = ArrayList<Triple<String, String, String>>()
                arr(get("https://api.deezer.com/search/album?q=$q&limit=60"), "data")?.let { a ->
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i)
                        val thumb = o.optString("cover_medium"); val full = o.optString("cover_xl").ifEmpty { o.optString("cover_big") }
                        if (thumb.isNotEmpty() && full.isNotEmpty()) out += Triple(thumb, full, o.optJSONObject("artist")?.optString("name").orEmpty() + " – " + o.optString("title")) }
                }
                out
            },
            Callable {
                val out = ArrayList<Triple<String, String, String>>()
                arr(get("https://itunes.apple.com/search?term=$q&entity=song&limit=100&country=DE"), "results")?.let { a ->
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); val u = o.optString("artworkUrl100")
                        if (u.isNotEmpty()) out += Triple(u, u.replace("100x100bb", "1000x1000bb"), o.optString("artistName") + " – " + o.optString("trackName")) }
                }
                out
            },
            Callable {
                val out = ArrayList<Triple<String, String, String>>()
                arr(get("https://api.deezer.com/search?q=$q&limit=60"), "data")?.let { a ->
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); val al = o.optJSONObject("album") ?: continue
                        val thumb = al.optString("cover_medium"); val full = al.optString("cover_xl").ifEmpty { al.optString("cover_big") }
                        if (thumb.isNotEmpty() && full.isNotEmpty()) out += Triple(thumb, full, o.optJSONObject("artist")?.optString("name").orEmpty() + " – " + o.optString("title")) }
                }
                out
            },
            Callable {
                val out = ArrayList<Triple<String, String, String>>()
                arr(get("https://musicbrainz.org/ws/2/release-group/?query=$q&fmt=json&limit=30"), "release-groups")?.let { a ->
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); val id = o.optString("id"); if (id.isEmpty()) continue
                        val artist = o.optJSONArray("artist-credit")?.optJSONObject(0)?.optString("name").orEmpty()
                        out += Triple("https://coverartarchive.org/release-group/$id/front-250", "https://coverartarchive.org/release-group/$id/front-1200", "$artist – " + o.optString("title")) }
                }
                out
            }
        )
        val all = try { pool.invokeAll(jobs, 25, TimeUnit.SECONDS).mapNotNull { f -> try { f.get() } catch (e: Exception) { null } }.flatten() } catch (e: Exception) { emptyList() }
        // gleiche Bilder nur einmal; Treffer mit allen Suchwörtern in der Beschriftung zuerst
        val words = query.lowercase().split(Regex("\\s+")).filter { it.length > 1 }
        return all.distinctBy { it.second.substringBefore('?') }
            .sortedByDescending { t -> val l = t.third.lowercase(); words.count { it in l } }
            .take(150)
    }
}
