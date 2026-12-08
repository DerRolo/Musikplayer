package de.musikplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Dein Geschmack, von dir selbst angegeben – auf Smartphone und PC gleich, geteilt über „.musikplayer/<Gerät>.taste“
 * (je Eintrag gilt die jüngste Entscheidung, auch Zurücknehmen):
 *  - „Aus Geschmacksprofil ausschließen“: das Lied kommt in Songradio, Vorschlägen und Rolo-AI-Mixen nicht mehr vor
 *    (abspielen, suchen, in Playlists – alles andere bleibt).
 *  - „Passt hier nicht rein“: nur für diesen Mix / dieses Songradio – dort kommt es nicht mehr.
 *  - „Wie fühlt sich das an?“: deine Einschätzung (mehrere Stimmungen möglich). Nur ein Richtwert neben der Klang-Analyse:
 *    die Suche findet das Lied auch über diese Wörter, Songradio und Vorschläge bevorzugen Lieder mit ähnlicher Stimmung.
 * Schlüssel sind Pfade im gemeinsamen Musikordner (auf beiden Geräten gleich).
 */
object Taste {
    /** Gegensätze: hat das Startlied die eine Stimmung und der Kandidat die andere, passt er schlechter. */
    val OPPOSITE = mapOf("ruhig" to "kraftvoll", "kraftvoll" to "ruhig", "langsam" to "schnell", "schnell" to "langsam",
        "traurig" to "fröhlich", "fröhlich" to "traurig", "dunkel" to "fröhlich")

    private val map = HashMap<String, Pair<String, Long>>()   // "x|rel", "m|rel", "n|ctx|rel" (klein) → (Wert, Zeit)
    @Volatile private var loaded = false
    var tick by mutableStateOf(0)
        private set
    private val seen = HashMap<String, Long>()
    private var lastWritten = ""

    private fun norm(rel: String) = rel.replace('\\', '/').trim('/').lowercase()
    private fun local(): File? = Library.appContext?.let { File(it.filesDir, "taste.json") }
    private fun sharedDir(): File? = try { File(PlaylistFiles.root(), ".musikplayer").takeIf { it.isDirectory } } catch (e: Exception) { null }
    private val myName: String get() = Store.deviceId + ".taste"

    /** Pfad auf diesem Gerät → Pfad im gemeinsamen Musikordner. */
    fun relOf(path: String): String = try { val r = PlaylistFiles.root().path + "/"; if (path.startsWith(r)) path.removePrefix(r) else path } catch (e: Exception) { path }

    @Synchronized private fun load() {
        if (loaded) return
        loaded = true
        try { local()?.takeIf { it.isFile }?.let { read(JSONObject(it.readText())) } } catch (e: Exception) { }
    }
    private fun read(o: JSONObject): Boolean {
        var ch = false
        for (k in o.keys()) {
            val a = o.optJSONArray(k) ?: continue
            val v = a.optString(0) to a.optLong(1)
            if ((map[k]?.second ?: -1L) < v.second) { map[k] = v; ch = true }
        }
        return ch
    }
    private fun json(): JSONObject = JSONObject().also { o -> for ((k, v) in map) o.put(k, JSONArray().put(v.first).put(v.second)) }
    @Synchronized private fun put(key: String, value: String) {
        load()
        map[key] = value to System.currentTimeMillis()
        try { local()?.writeText(json().toString()) } catch (e: Exception) { }
        tick++
        try { syncShared() } catch (e: Exception) { }
    }

    fun isExcluded(rel: String): Boolean { if (!loaded) load(); return map["x|" + norm(rel)]?.first == "1" }
    fun setExcluded(rel: String, on: Boolean) = put("x|" + norm(rel), if (on) "1" else "0")

    fun moods(rel: String): Set<String> { if (!loaded) load(); return map["m|" + norm(rel)]?.first?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet() }
    fun setMoods(rel: String, moods: Set<String>) = put("m|" + norm(rel), moods.sorted().joinToString(","))

    /** Kontext gerätübergreifend gleich: Songradio über das Startlied (Pfad), Rolo-Mix über seine Kennung. */
    fun notFit(ctx: String, rel: String): Boolean { if (!loaded) load(); return map["n|" + ctx.lowercase() + "|" + norm(rel)]?.first == "1" }
    fun setNotFit(ctx: String, rel: String, on: Boolean) = put("n|" + ctx.lowercase() + "|" + norm(rel), if (on) "1" else "0")

    /** Wie viele Lieder ausgeschlossen / bewertet sind (für die Anzeige). */
    fun counts(): Pair<Int, Int> { load(); return map.count { it.key.startsWith("x|") && it.value.first == "1" } to map.count { it.key.startsWith("m|") && it.value.first.isNotBlank() } }

    /** Mit dem anderen Gerät abgleichen (jüngste Entscheidung je Eintrag gilt). */
    @Synchronized fun syncShared(): Boolean {
        load()
        val d = sharedDir() ?: return false
        var ch = false
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".taste") && x.name != myName && !x.name.contains("sync-conflict") }.orEmpty()) {
            if (seen[f.name] == f.lastModified()) continue
            try { if (read(JSONObject(f.readText()))) ch = true } catch (e: Exception) { }
            seen[f.name] = f.lastModified()
        }
        if (ch) { try { local()?.writeText(json().toString()) } catch (e: Exception) { }; tick++ }
        val text = json().toString()
        if (text != lastWritten) try { File(d, myName).writeText(text); lastWritten = text } catch (e: Exception) { }
        return ch
    }
}
