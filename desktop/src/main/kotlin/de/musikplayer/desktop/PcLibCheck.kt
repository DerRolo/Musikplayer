package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Bibliotheksvergleich: Welche Lieder stehen nur am PC oder nur am Smartphone – und warum
 * (gesperrt, nicht übertragen, vom Medienspeicher nicht eingelesen, zusätzlicher PC-Ordner, Konfliktkopie …).
 * Grundlage: die Liste des Smartphones (/c/libcheck) und die Bibliothek hier.
 */
object PcLibCheck {
    class Entry(val rel: String, val onPc: Boolean, val reason: String)
    class Result(val pcCount: Int, val phoneCount: Int, val entries: List<Entry>, val time: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var result by mutableStateOf<Result?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Am PC angestoßen: Liste vom Smartphone holen und vergleichen. */
    fun run() {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try {
                val o = PhoneLink.libCheck()
                if (o == null) error = "Das Smartphone antwortet nicht – App am Smartphone öffnen und nochmal versuchen."
                else { result = compare(o); AppLog.i("Bibliothek", "Vergleich: ${result?.entries?.size} Unterschiede") }
            } catch (e: Exception) { error = "Vergleich fehlgeschlagen"; AppLog.e("Bibliothek", "Vergleich fehlgeschlagen", e) }
            busy = false
        }
    }

    /** Vom Smartphone angestoßen (es schickt seine Liste mit): Ergebnis als JSON zurück. */
    fun compareJson(phone: JSONObject): JSONObject {
        val r = compare(phone)
        result = r
        val a = JSONArray()
        for (e in r.entries) a.put(JSONObject().put("rel", e.rel).put("pc", e.onPc).put("why", e.reason))
        return JSONObject().put("pc", r.pcCount).put("phone", r.phoneCount).put("entries", a)
    }

    private fun compare(o: JSONObject): Result {
        fun set(name: String): HashSet<String> { val a = o.optJSONArray(name) ?: JSONArray(); return HashSet<String>().also { s -> for (i in 0 until a.length()) s += a.optString(i).lowercase() } }
        val phoneLib = set("lib")
        val phoneBlocked = set("blocked")
        val missing = HashMap<String, String>()
        o.optJSONObject("missing")?.let { m -> for (k in m.keys()) missing[k.lowercase()] = m.optString(k) }
        val pcTracks = PcLibrary.tracks
        val pcRels = pcTracks.map { it.rel.lowercase() }.toHashSet()
        val out = ArrayList<Entry>()
        for (t in pcTracks) {
            val k = t.rel.lowercase()
            if (k in phoneLib) continue
            val why = when {
                t.rel.startsWith("@") -> "liegt in einem zusätzlichen PC-Ordner (wird nicht geteilt)"
                k in phoneBlocked -> "am Smartphone gesperrt"
                missing[k] != null -> "am Smartphone vorhanden, aber " + missing[k]
                t.rel.contains(".sync-conflict-") -> "Syncthing-Konfliktkopie"
                else -> "fehlt am Smartphone (noch nicht übertragen?)"
            }
            out += Entry(t.rel, true, why)
        }
        val dir = PcLibrary.dir
        val a = o.optJSONArray("lib") ?: JSONArray()
        for (i in 0 until a.length()) {
            val rel = a.optString(i)
            if (rel.lowercase() in pcRels) continue
            val f = dir?.let { File(it, rel) }
            val why = when {
                f != null && f.isFile -> if (rel.split('/').any { it.startsWith(".") }) "am PC in einem versteckten Ordner" else "am PC vorhanden, aber nicht eingelesen"
                else -> "fehlt am PC (noch nicht übertragen?)"
            }
            out += Entry(rel, false, why)
        }
        val outside = o.optJSONArray("outside") ?: JSONArray()
        for (i in 0 until outside.length()) out += Entry(outside.optString(i), false, "liegt am Smartphone außerhalb des Sync-Ordners")
        return Result(pcTracks.size, o.optInt("count", phoneLib.size), out.sortedWith(compareBy({ it.reason }, { it.rel.lowercase() })), System.currentTimeMillis())
    }
}
