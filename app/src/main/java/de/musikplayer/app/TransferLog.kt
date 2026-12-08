package de.musikplayer.app

import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Verlauf: Was wurde zwischen den Geräten übernommen (Klang-IDs, Genres, Schlagwörter, Anpassungen, Dateien …)?
 * Gleiche Einträge innerhalb von 2 Minuten werden zusammengezählt. Bleibt über Neustarts erhalten (300 Einträge).
 * In der Glocke stehen die letzten 3, „Verlauf“ zeigt alles (zusammen mit den Sync-Ereignissen).
 */
object TransferLog {
    class Entry(val time: Long, val what: String, val n: Int)
    val entries = mutableStateListOf<Entry>()
    @Volatile private var loaded = false
    private fun file(): File? = Library.appContext?.let { File(it.filesDir, "transferlog.json") }

    @Synchronized private fun load() {
        if (loaded) return
        val f = file() ?: return
        loaded = true
        try {
            if (!f.isFile) return
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { entries.add(Entry(it.optLong("t"), it.optString("w"), it.optInt("n"))) }
        } catch (e: Exception) { }
    }

    @Synchronized private fun save() {
        val f = file() ?: return
        try {
            val a = JSONArray(); for (e in entries) a.put(JSONObject().put("t", e.time).put("w", e.what).put("n", e.n))
            f.writeText(a.toString())
        } catch (e: Exception) { }
    }

    @Synchronized fun add(what: String, n: Int) {
        if (n <= 0) return
        load()
        val now = System.currentTimeMillis()
        val i = entries.indexOfFirst { it.what == what && now - it.time < 120_000 }
        if (i >= 0) { val e = entries.removeAt(i); entries.add(0, Entry(now, what, e.n + n)) } else entries.add(0, Entry(now, what, n))
        while (entries.size > 300) entries.removeAt(entries.lastIndex)
        save()
    }

    fun all(): List<Entry> { load(); return entries.toList() }

    private val fmt by lazy { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY) }
    fun line(e: Entry) = "${fmt.format(Date(e.time))}  ${e.what}" + if (e.n >= 0) ": ${e.n}" else ""
}
