package de.musikplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * „Album prüfen“: Entscheidungen merken – „Getrennt lassen“ (ähnliche Alben) und „Album behalten“ (Album mit einem Titel).
 * Dauerhaft gespeichert und mit dem anderen Gerät geteilt („.musikplayer/<Gerät>.albumok“, beide Seiten werden vereinigt),
 * damit nichts erneut vorgeschlagen wird. Schlüssel: Interpret + Albumname (klein geschrieben).
 */
object AlbumOk {
    private val keys = HashSet<String>()
    @Volatile private var loaded = false
    var tick by mutableStateOf(0)
        private set
    private val seen = HashMap<String, Long>()
    private var lastWritten = ""

    fun single(artist: String, name: String) = "1|" + artist.lowercase() + "\u0000" + name.lowercase()
    fun group(parts: List<Pair<String, String>>) = "g|" + parts.map { it.first.lowercase() + "\u0000" + it.second.lowercase() }.sorted().joinToString("\u0001")

    private fun local(): File? = Library.appContext?.let { File(it.filesDir, "album_ok.json") }

    @Synchronized private fun load() {
        if (loaded) return
        val f = local() ?: return
        loaded = true
        try { if (f.isFile) JSONArray(f.readText()).let { a -> for (i in 0 until a.length()) keys += a.optString(i) } } catch (e: Exception) { }
    }

    @Synchronized private fun save() {
        try { local()?.writeText(JSONArray(keys.toList()).toString()) } catch (e: Exception) { }
    }

    @Synchronized fun isOk(key: String): Boolean { load(); return key in keys }

    @Synchronized fun mark(list: Collection<String>, on: Boolean = true) {
        load()
        if (on) keys += list else keys -= list.toSet()
        save(); tick++
        try { syncShared() } catch (e: Exception) { }
    }

    /** Mit dem anderen Gerät abgleichen: fremde Entscheidungen dazunehmen, eigene schreiben (nur bei Änderung). */
    @Synchronized fun syncShared() {
        load()
        val d = try { File(PlaylistFiles.root(), ".musikplayer") } catch (e: Exception) { null } ?: return
        if (!d.isDirectory) return
        var added = 0
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".albumok") && x.name != Store.deviceId + ".albumok" && !x.name.contains("sync-conflict") }.orEmpty()) {
            if (seen[f.name] == f.lastModified()) continue
            try { val a = JSONArray(f.readText()); for (i in 0 until a.length()) if (keys.add(a.optString(i))) added++ } catch (e: Exception) { }
            seen[f.name] = f.lastModified()
        }
        if (added > 0) { save(); tick++ }
        val text = JSONArray(keys.sorted()).toString()
        if (text != lastWritten) try { File(d, Store.deviceId + ".albumok").writeText(text); lastWritten = text } catch (e: Exception) { }
    }
}
