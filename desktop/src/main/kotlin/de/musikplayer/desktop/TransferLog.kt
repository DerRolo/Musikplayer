package de.musikplayer.desktop

import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Übertragungsprotokoll: Was wurde zwischen den Geräten zuletzt übernommen (Klang-IDs, Genres, Schlagwörter, Anpassungen, Dateien …)?
 * Gleiche Einträge innerhalb von 2 Minuten werden zusammengezählt, damit die Liste kurz und lesbar bleibt.
 */
object TransferLog {
    class Entry(val time: Long, val what: String, val n: Int)
    val entries = mutableStateListOf<Entry>()

    @Synchronized fun add(what: String, n: Int) {
        if (n <= 0) return
        val now = System.currentTimeMillis()
        val i = entries.indexOfFirst { it.what == what && now - it.time < 120_000 }
        if (i >= 0) { val e = entries.removeAt(i); entries.add(0, Entry(now, what, e.n + n)) } else entries.add(0, Entry(now, what, n))
        while (entries.size > 40) entries.removeAt(entries.lastIndex)
    }

    private val fmt by lazy { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY) }
    fun line(e: Entry) = "${fmt.format(Date(e.time))}  ${e.what}: ${e.n}"
}
