package de.musikplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Stille & Lautstärke mit dem PC teilen – Gegenstück zu PcMeasShare am PC (gleiches Format „.musikplayer/<Geräte-Id>.meas“).
 * Jedes Gerät schreibt nur seine eigene Datei; das andere übernimmt die Werte für dieselbe Datei (gleicher Pfad und
 * gleiche Größe), statt selbst zu messen. Nur bei gleicher Empfindlichkeit und gleichem Verfahren (2).
 * Werte: [Größe, erster Ton ms, letzter Ton ms, LUFS, Spitze] – erster Ton −3 = Stille nicht gemessen, LUFS −99 = nicht gemessen.
 */
object MeasShare {
    private const val ALG = 2
    private var lastHash = 0
    private var lastWrite = 0L
    /** Schon gelesen: Datei → „Änderungszeit|Liederzahl|Schwelle“ und wann (spätestens alle 10 min neu lesen). */
    private val seen = HashMap<String, Pair<String, Long>>()
    /** Nach einem Sync: alles neu lesen. */
    fun forget() = synchronized(this) { seen.clear(); lastWrite = 0L }
    @Volatile var adopted = 0
        private set

    private fun rel(root: File, path: String): String? = if (path.startsWith(root.path + "/")) path.substring(root.path.length + 1) else null

    /** Aus [SharedData.sync]: Fremdes übernehmen, Eigenes schreiben (höchstens alle 3 Minuten, nur bei Änderung). */
    @Synchronized
    fun sync(ctx: Context) {
        val root = try { PlaylistFiles.root() } catch (e: Exception) { return }
        val d = File(root, ".musikplayer")
        if (!d.isDirectory) return
        AdjustShared.init(ctx)
        val tracks = Library.allTracks
        // 1) andere Geräte
        if (tracks.isEmpty()) return   // Bibliothek noch nicht geladen: nichts als gelesen merken
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".meas") && x.name != Store.deviceId + ".meas" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val sig = "${f.lastModified()}|${tracks.size}|${Store.silenceThr}"
            val was = seen[f.name]
            if (was != null && was.first == sig && System.currentTimeMillis() - was.second < 600_000) continue
            try {
                val o = JSONObject(f.readText())
                if (o.optInt("thr") != Store.silenceThr) AppLog.w("Stille & Lautstärke", "${f.name}: andere Empfindlichkeit (${o.optInt("thr")} statt ${Store.silenceThr}) – Messwerte werden nicht übernommen")
                if (o.optInt("alg") == ALG && o.optInt("thr") == Store.silenceThr) {
                    val t = o.optJSONObject("t") ?: JSONObject()
                    val m = HashMap<String, JSONArray>()
                    for (k in t.keys()) t.optJSONArray(k)?.let { m[k.lowercase()] = it }
                    var nT = 0; var nL = 0
                    for (tr in tracks) {
                        val r = rel(root, tr.path) ?: continue
                        val v = m[r.lowercase()] ?: continue
                        if (v.length() < 5 || v.optLong(0) != tr.size) continue
                        val first = v.optDouble(1); val lufs = v.optDouble(3)
                        if (first > -1.5 && !Trim.known(tr)) { Trim.adopt(tr, first.toLong(), v.optDouble(2).toLong()); nT++ }
                        if (lufs > -69.0 && AdjustShared.loudOf(tr) == null) { AdjustShared.adoptLoud(tr, lufs, v.optDouble(4)); nL++ }
                    }
                    if (nT > 0) Store.flushTrims(ctx)
                    if (nL > 0) AdjustShared.saveLoud(ctx)
                    if (nT + nL > 0) { adopted += maxOf(nT, nL); AppLog.i("Stille & Lautstärke", "vom PC übernommen: $nT Stille, $nL Lautstärke (${f.name})") }
                }
                seen[f.name] = sig to System.currentTimeMillis()
            } catch (e: Exception) { }
        }
        // 2) eigene Datei
        val now = System.currentTimeMillis()
        if (now - lastWrite < 180_000) return
        val t = JSONObject()
        var h = 0
        for (tr in tracks) {
            val r = rel(root, tr.path) ?: continue
            val tn = Trim.tonesOf(tr)
            val l = AdjustShared.loudOf(tr)
            if (tn == null && l == null) continue
            val a = JSONArray().put(tr.size).put(tn?.first ?: -3L).put(tn?.second ?: -3L).put(l?.first ?: -99.0).put(l?.second ?: 0.0)
            t.put(r, a); h = h * 31 + r.hashCode() + a.toString().hashCode()
        }
        if (h == lastHash) return
        try {
            val o = JSONObject().put("dev", Store.deviceId).put("alg", ALG).put("thr", Store.silenceThr).put("t", t)
            val f = File(d, Store.deviceId + ".meas")
            val tmp = File(d, Store.deviceId + ".meas.tmp")
            tmp.writeText(o.toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            lastHash = h; lastWrite = now
        } catch (e: Exception) { AppLog.e("Stille & Lautstärke", "Messwerte teilen", e) }
    }
}
