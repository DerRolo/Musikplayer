package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File

/**
 * Hörbücher: wo man aufgehört hat – je Hörbuch das Kapitel (Pfad relativ zum Musikordner) und die Stelle darin.
 * Gegenstück zu BookMarks am Smartphone; über den Sync-Ordner abgeglichen (das Neuere gilt), so geht es am anderen Gerät weiter.
 * Kennung = die Kennung der Playlist-Datei (vom Smartphone), sonst der Dateiname.
 */
object PcBooks {
    data class Mark(val rel: String, val posMs: Long, val t: Long, val done: Boolean = false)

    private val file = File(Prefs.dir, "bookmarks.json")
    private val own = HashMap<String, Mark>()
    @Volatile private var others: Map<String, Mark> = emptyMap()
    private var loaded = false

    var tick by mutableIntStateOf(0)
        private set

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            if (!file.isFile) return
            val o = JSONObject(file.readText())
            for (k in o.keys()) o.optJSONObject(k)?.let { x -> own[k] = Mark(x.optString("p"), x.optLong("pos"), x.optLong("t"), x.optBoolean("done")) }
        } catch (e: Exception) { }
    }

    @Synchronized
    private fun write() {
        try { file.writeText(export().toString()) } catch (e: Exception) { }
    }

    /** Kennung eines Hörbuchs für die Stände. */
    fun keyOf(p: RPlaylist): String = p.markId.ifEmpty { p.phoneId.ifEmpty { p.id } }

    @Synchronized
    fun of(key: String): Mark? {
        load()
        val a = own[key]; val b = others[key]
        return when { a == null -> b; b == null -> a; b.t > a.t -> b; else -> a }
    }

    /** Stand zum Weiterhören (nicht zu Ende gehört). */
    fun resumable(key: String): Mark? = of(key)?.takeIf { !it.done && it.rel.isNotEmpty() }

    @Synchronized
    private fun put(key: String, m: Mark, check: Boolean): Boolean {
        load()
        val cur = own[key]
        if (check && cur != null && cur.rel == m.rel && !cur.done && kotlin.math.abs(cur.posMs - m.posMs) < 1500) return false
        own[key] = m
        return true
    }

    // Schreiben und Weitermelden außerhalb der Sperre (PcShared hält beim Schreiben seine eigene)
    fun save(key: String, rel: String, posMs: Long) {
        if (!put(key, Mark(rel, posMs.coerceAtLeast(0L), System.currentTimeMillis()), true)) return
        tick++
        write()
        PcShared.booksChanged()
    }

    /** „Von vorne“ bzw. zu Ende gehört. */
    fun clear(key: String) {
        put(key, Mark("", 0L, System.currentTimeMillis(), done = true), false)
        tick++
        write()
        PcShared.booksChanged()
    }

    /** Für den Sync-Ordner (eigene Stände). */
    @Synchronized
    fun export(): JSONObject {
        load()
        val o = JSONObject()
        for ((k, m) in own) o.put(k, JSONObject().put("p", m.rel).put("pos", m.posMs).put("t", m.t).put("done", m.done))
        return o
    }

    /** Stände der anderen Geräte (je Hörbuch der neueste). */
    fun importOthers(list: List<JSONObject>) {
        val m = HashMap<String, Mark>()
        for (o in list) for (k in o.keys()) o.optJSONObject(k)?.let { x ->
            val mk = Mark(x.optString("p"), x.optLong("pos"), x.optLong("t"), x.optBoolean("done"))
            if (mk.t > (m[k]?.t ?: 0L)) m[k] = mk
        }
        if (m != others) { others = m; tick++ }
    }
}
