package de.musikplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Hörbuch-Ordner: alles, was in einem markierten Ordner (oder darunter) liegt, ist Hörbuch – auch später hinzugekommene Dateien.
 * Wird eine Datei aus dem Ordner verschoben, ist sie wieder Musik. Ordner = Pfad im gemeinsamen Musikordner (auf beiden Geräten gleich).
 * Geteilt über „.musikplayer/<Gerät>.bookdirs“; je Ordner gilt die jüngste Entscheidung (an/aus mit Zeitstempel).
 */
object BookFolders {
    private val map = HashMap<String, Pair<Boolean, Long>>()   // rel (klein) → (an, Zeit)
    private val names = HashMap<String, String>()               // rel (klein) → rel wie geschrieben
    @Volatile private var loaded = false
    @Volatile private var active: List<String> = emptyList()
    var tick by mutableStateOf(0)
        private set
    private val seen = HashMap<String, Long>()
    private var lastWritten = ""

    private fun norm(rel: String) = rel.replace('\\', '/').trim('/')
    private fun local(): File? = Library.appContext?.let { File(it.filesDir, "book_dirs.json") }

    @Synchronized private fun load() {
        if (loaded) return
        val f = local() ?: return
        loaded = true
        try { if (f.isFile) read(JSONObject(f.readText())) } catch (e: Exception) { }
        rebuild()
    }
    private fun read(o: JSONObject): Boolean {
        var ch = false
        for (k in o.keys()) {
            val a = o.optJSONArray(k) ?: continue
            val key = norm(k).lowercase(); val v: Pair<Boolean, Long> = (a.optInt(0) == 1) to a.optLong(1)
            if ((map[key]?.second ?: -1L) < v.second) { map[key] = v; names[key] = norm(k); ch = true }
        }
        return ch
    }
    private fun json(): JSONObject = JSONObject().also { o -> for ((k, v) in map) o.put(names[k] ?: k, JSONArray().put(if (v.first) 1 else 0).put(v.second)) }
    private fun rebuild() { active = map.filter { it.value.first }.keys.map { "$it/" }; tick++ }
    @Synchronized private fun save() { try { local()?.writeText(json().toString()) } catch (e: Exception) { } }

    /** Liegt diese Datei (Pfad im gemeinsamen Ordner) in einem Hörbuch-Ordner? */
    fun covers(rel: String): Boolean {
        if (!loaded) load()
        val a = active; if (a.isEmpty()) return false
        val r = norm(rel).lowercase()
        return a.any { r.startsWith(it) }
    }
    fun isMarked(relFolder: String): Boolean { load(); return map[norm(relFolder).lowercase()]?.first == true }
    fun list(): List<String> { load(); return map.filter { it.value.first }.keys.map { names[it] ?: it }.sorted() }

    @Synchronized fun set(relFolder: String, on: Boolean) {
        load()
        val key = norm(relFolder).lowercase()
        map[key] = on to System.currentTimeMillis(); names[key] = norm(relFolder)
        save(); rebuild()
        try { syncShared() } catch (e: Exception) { }
    }

    /** Mit dem anderen Gerät abgleichen (jüngste Entscheidung je Ordner gilt). */
    @Synchronized fun syncShared(): Boolean {
        load()
        val d = try { File(PlaylistFiles.root(), ".musikplayer") } catch (e: Exception) { null } ?: return false
        if (!d.isDirectory) return false
        var ch = false
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".bookdirs") && x.name != Store.deviceId + ".bookdirs" && !x.name.contains("sync-conflict") }.orEmpty()) {
            if (seen[f.name] == f.lastModified()) continue
            try { if (read(JSONObject(f.readText()))) ch = true } catch (e: Exception) { }
            seen[f.name] = f.lastModified()
        }
        if (ch) { save(); rebuild() }
        val text = json().toString()
        if (text != lastWritten) try { File(d, Store.deviceId + ".bookdirs").writeText(text); lastWritten = text } catch (e: Exception) { }
        return ch
    }
}
