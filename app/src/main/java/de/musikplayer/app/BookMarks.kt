package de.musikplayer.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File

/**
 * Hörbücher: wo man aufgehört hat – je Hörbuch (Playlist mit „Hörbuch/Podcast“) das Kapitel und die Stelle darin.
 * Gespeichert beim Pausieren, beim Kapitelwechsel und alle paar Sekunden während des Hörens (auch wenn die App
 * plötzlich geschlossen wird). Beim nächsten Start des Hörbuchs geht es dort weiter – in der App, in Android Auto
 * und über die Kopfhörertaste. Über den Sync-Ordner auch mit dem PC (das Neuere gilt).
 */
object BookMarks {
    /** [path] = Kapitel-Datei, [posMs] = Stelle darin, [t] = wann gespeichert, [done] = bis zum Ende gehört. */
    data class Mark(val path: String, val posMs: Long, val t: Long, val done: Boolean = false)

    private val own = HashMap<String, Mark>()
    /** Stände der anderen Geräte (Pfad schon auf dieses Gerät übertragen). */
    @Volatile private var others: Map<String, Mark> = emptyMap()
    private var file: File? = null
    @Volatile private var loaded = false

    /** Ändert sich bei jeder Änderung (für die Anzeige). */
    var tick by mutableIntStateOf(0)
        private set

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.applicationContext.filesDir, "bookmarks.json"); file = f
        try {
            if (!f.isFile) return
            val o = JSONObject(f.readText())
            for (k in o.keys()) o.optJSONObject(k)?.let { x -> own[k] = Mark(x.optString("p"), x.optLong("pos"), x.optLong("t"), x.optBoolean("done")) }
        } catch (e: Exception) { AppLog.w("Hörbücher", "Stände ließen sich nicht lesen", e) }
    }

    private fun writeFile() {
        val f = file ?: return
        val o = JSONObject()
        synchronized(this) { for ((k, m) in own) o.put(k, JSONObject().put("p", m.path).put("pos", m.posMs).put("t", m.t).put("done", m.done)) }
        try { f.writeText(o.toString()) } catch (e: Exception) { }
    }

    /** Hörbuch-Kennung aus einem Wiedergabe-Kontext („p:<id>“), sonst null. */
    fun bookOf(context: String?): String? {
        if (context == null || !context.startsWith("p:")) return null
        val id = context.substring(2)
        return id.takeIf { Store.playlists.any { it.id == id && it.audio } }
    }

    /** Aktueller Stand (eigener oder neuerer vom anderen Gerät). */
    @Synchronized
    fun of(id: String): Mark? {
        val a = own[id]; val b = others[id]
        return when { a == null -> b; b == null -> a; b.t > a.t -> b; else -> a }
    }

    /** Stand speichern (Kapitel [path], Stelle [posMs]). */
    fun save(ctx: Context, id: String, path: String, posMs: Long) {
        load(ctx)
        synchronized(this) {
            val cur = own[id]
            if (cur != null && cur.path == path && !cur.done && kotlin.math.abs(cur.posMs - posMs) < 1500) return
            own[id] = Mark(path, posMs.coerceAtLeast(0L), System.currentTimeMillis())
        }
        tick++
        writeFile()
    }

    /** Bis zum Ende gehört: nächstes Mal von vorne. */
    fun finish(ctx: Context, id: String) {
        load(ctx)
        synchronized(this) { val cur = own[id]; own[id] = Mark(cur?.path ?: "", 0L, System.currentTimeMillis(), done = true) }
        tick++
        writeFile()
    }

    /** „Von vorne“: Stand vergessen. */
    fun clear(ctx: Context, id: String) {
        load(ctx)
        synchronized(this) { own[id] = Mark("", 0L, System.currentTimeMillis(), done = true) }
        tick++
        writeFile()
    }

    /** Hat dieses Hörbuch einen Stand zum Weiterhören? */
    fun resumable(id: String): Mark? = of(id)?.takeIf { !it.done && it.path.isNotEmpty() }

    /** Startkapitel für das Hörbuch [context] in [list] (0, wenn kein Stand). */
    fun startIndex(context: String, list: List<Track>): Int {
        val id = bookOf(context) ?: return 0
        val m = resumable(id) ?: return 0
        val p = Store.resolve(m.path)
        return list.indexOfFirst { it.path == p }.coerceAtLeast(0)
    }

    /** Für den Sync-Ordner: eigene Stände mit Pfaden relativ zum Ordner. */
    @Synchronized
    fun export(root: File): JSONObject {
        val o = JSONObject()
        val pre = root.path + "/"
        for ((k, m) in own) {
            val rel = if (m.path.startsWith(pre)) m.path.substring(pre.length) else if (m.path.isEmpty()) "" else continue
            o.put(k, JSONObject().put("p", rel).put("pos", m.posMs).put("t", m.t).put("done", m.done))
        }
        return o
    }

    /** Stände der anderen Geräte übernehmen (je Hörbuch der neueste). */
    fun importOthers(root: File, list: List<JSONObject>) {
        val m = HashMap<String, Mark>()
        for (o in list) for (k in o.keys()) o.optJSONObject(k)?.let { x ->
            val rel = x.optString("p")
            val mk = Mark(if (rel.isEmpty()) "" else File(root, rel).path, x.optLong("pos"), x.optLong("t"), x.optBoolean("done"))
            if (mk.t > (m[k]?.t ?: 0L)) m[k] = mk
        }
        if (m != others) { others = m; tick++ }
    }
}
