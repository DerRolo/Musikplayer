package de.musikplayer.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Stille & Lautstärke mit dem Smartphone teilen: jedes Gerät legt seine Messwerte als „.musikplayer/<Geräte-Id>.meas“
 * in den Sync-Ordner (nur die eigene Datei). Das andere übernimmt sie für dieselbe Datei (gleicher Pfad und gleiche Größe),
 * statt selbst zu messen – so sind beide gleich weit, und das Handy muss nicht stundenlang rechnen.
 * Nur übernommen, wenn beide mit derselben Empfindlichkeit und demselben Verfahren (2) messen.
 * Format: {"alg":2,"thr":33,"t":{rel:[Größe, erster Ton, letzter Ton, LUFS, Spitze]}} – erster Ton −3 = Stille nicht gemessen, LUFS −99 = nicht gemessen.
 */
object PcMeasShare {
    private const val ALG = 2
    private var lastHash = 0
    private var lastWrite = 0L
    /** Schon gelesen: Datei → „Änderungszeit|Liederzahl|Schwelle“ und wann (spätestens alle 10 min neu lesen). */
    private val seen = HashMap<String, Pair<String, Long>>()
    /** Nach einem Sync: alles neu lesen und die eigene Datei gleich schreiben. */
    @Synchronized fun forget() { seen.clear(); lastWrite = 0L }
    @Volatile var adopted = 0
        private set

    private fun dir(): File? = PcShared.dir()

    /** Aus [PcShared.reload] (alle 30 s): Fremdes übernehmen, Eigenes schreiben (höchstens alle 3 Minuten, nur bei Änderung). */
    @Synchronized
    fun sync() {
        val d = dir() ?: return
        if (!d.isDirectory) return
        // 1) andere Geräte
        val n = PcLibrary.tracks.size
        if (n == 0) return   // Bibliothek noch nicht eingelesen: nichts als gelesen merken
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".meas") && x.name != Prefs.pcId + ".meas" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val sig = "${f.lastModified()}|$n|${PcAdjust.thr}"
            val was = seen[f.name]
            if (was != null && was.first == sig && System.currentTimeMillis() - was.second < 600_000) continue
            try {
                val o = JSONObject(f.readText())
                if (o.optInt("thr") != PcAdjust.thr) AppLog.w("Stille & Lautstärke", "${f.name}: andere Empfindlichkeit (${o.optInt("thr")} statt ${PcAdjust.thr}) – Messwerte werden nicht übernommen")
                if (o.optInt("alg") == ALG && o.optInt("thr") == PcAdjust.thr) {
                    val t = o.optJSONObject("t") ?: JSONObject()
                    val m = HashMap<String, DoubleArray>()
                    for (k in t.keys()) t.optJSONArray(k)?.let { a -> m[k.lowercase()] = DoubleArray(a.length()) { a.optDouble(it) } }
                    val n = PcAdjust.adoptMeas { m[it] }
                    if (n > 0) { adopted += n; AppLog.i("Stille & Lautstärke", "$n Messungen vom anderen Gerät übernommen (${f.name})") }
                }
                seen[f.name] = sig to System.currentTimeMillis()
            } catch (e: Exception) { }
        }
        // 2) eigene Datei
        val now = System.currentTimeMillis()
        if (now - lastWrite < 180_000) return
        val mine = PcAdjust.exportMeas()
        val h = mine.size * 31 + mine.entries.sumOf { (it.key.hashCode() + it.value.contentHashCode()).toLong() }.toInt()
        if (h == lastHash) return
        try {
            val t = JSONObject()
            for ((k, v) in mine) t.put(k, JSONArray().apply { v.forEach { put(it) } })
            val o = JSONObject().put("dev", Prefs.pcId).put("alg", ALG).put("thr", PcAdjust.thr).put("t", t)
            val f = File(d, Prefs.pcId + ".meas")
            val tmp = File(d, Prefs.pcId + ".meas.tmp")
            tmp.writeText(o.toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            lastHash = h; lastWrite = now
        } catch (e: Exception) { AppLog.e("Stille & Lautstärke", "Messwerte teilen", e) }
    }
}
