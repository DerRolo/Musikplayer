package de.musikplayer.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Für den Bibliotheksvergleich mit dem PC: was hier in der Bibliothek steht (Pfade im Sync-Ordner), was gesperrt ist,
 * welche Lieder außerhalb des Sync-Ordners liegen, und welche Musikdateien im Sync-Ordner liegen, aber nicht in der
 * Bibliothek – jeweils mit Grund. Der PC vergleicht damit seine Liste und zeigt die Unterschiede.
 */
object LibCheck {
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "mka", "aiff", "aif")

    fun json(): JSONObject {
        val root = PlaylistFiles.root()
        val pre = root.path + "/"
        fun rel(p: String) = if (p.startsWith(pre)) p.substring(pre.length) else null
        val visible = Library.tracks.map { it.path }.toHashSet()
        val lib = JSONArray(); val blocked = JSONArray(); val outside = JSONArray()
        for (t in Library.allTracks) {
            val r = rel(t.path)
            when {
                r == null -> outside.put(t.title + " – " + t.artist)
                t.path in visible -> lib.put(r)
                else -> blocked.put(r)
            }
        }
        // Musikdateien im Sync-Ordner, die nicht in der Bibliothek sind – mit Grund
        val known = Library.allTracks.map { it.path }.toHashSet()
        val missing = JSONObject()
        fun walk(d: File, depth: Int, hidden: Boolean) {
            if (depth > 10) return
            for (f in d.listFiles().orEmpty()) {
                val h = hidden || f.name.startsWith(".")
                if (f.isDirectory) { if (f.name != ".musikplayer" && f.name != ".stfolder") walk(f, depth + 1, h); continue }
                if (f.extension.lowercase() !in AUDIO || f.length() <= 0 || f.path in known) continue
                val r = rel(f.path) ?: continue
                missing.put(r, when {
                    h -> if (f.path.contains("/.stversions/")) "alte Version von Syncthing" else "versteckter Ordner"
                    f.name.contains(".sync-conflict-") -> "Syncthing-Konfliktkopie"
                    Library.isRecordingPath(f.path) -> "gilt als Aufnahme/Sprachnachricht"
                    f.path.contains("/Android/data/") -> "App-Daten"
                    else -> "vom Medienspeicher nicht eingelesen (oder ohne Länge)"
                })
            }
        }
        if (Store.syncMode == 1 && root.isDirectory) try { walk(root, 0, false) } catch (e: Exception) { }
        return JSONObject().put("lib", lib).put("blocked", blocked).put("outside", outside).put("missing", missing)
            .put("count", Library.tracks.size)
    }
}
