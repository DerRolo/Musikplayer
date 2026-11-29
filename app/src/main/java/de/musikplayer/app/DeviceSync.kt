package de.musikplayer.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Abgleich mit dem Musikordner am PC („Meine Geräte“) – in beide Richtungen, gelöscht wird nie.
 * Das Handy holt neue Lieder vom PC nach Music/<Interpret>/<Album>/ (wie beim Übernehmen im Jam, mit Duplikat-Erkennung);
 * der PC holt sich neue Lieder vom Handy selbst. Starten kann man auf beiden Seiten.
 */
object DeviceSync {
    /** PC-Server-Port (derselbe wie beim Koppeln). */
    const val PC_PORT = Devices.PC_PORT

    data class Progress(val total: Int, val done: Int, val failed: Int, val current: String, val finished: Boolean) {
        fun toJson(): JSONObject = JSONObject().put("total", total).put("done", done).put("failed", failed).put("current", current).put("finished", finished)
    }

    /** Prüfergebnis: was aufs Handy kommt und was auf den PC. */
    data class Plan(val device: PairedDevice, val base: String, val toPhone: List<RemoteTrack>, val toPcIds: List<Long>, val toPcTitles: List<String>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Vom PC aufs Handy (hier). */
    var progress by mutableStateOf<Progress?>(null)
        private set
    /** Vom Handy auf den PC (vom PC gemeldet). */
    var pcProgress by mutableStateOf<Progress?>(null)
        private set
    var plan by mutableStateOf<Plan?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun http(url: String, dev: PairedDevice, post: String? = null, timeout: Int = 8000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout + 7000
        c.setRequestProperty("X-Dev", Store.deviceId); c.setRequestProperty("X-Key", dev.key)
        try {
            if (post != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(post.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            if (code !in 200..299) throw RuntimeException(
                try { JSONObject(text).optString("error").ifBlank { "Fehler $code" } } catch (e: Exception) { "Fehler $code" }
            )
            return text
        } finally { c.disconnect() }
    }

    private fun parseTracks(a: JSONArray?): List<RemoteTrack> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { try { RemoteTrack.from(a.getJSONObject(it)) } catch (e: Exception) { null } }

    /** Welche der Lieder fehlen auf dem Handy? (gleiche Regeln wie die Duplikat-Suche) */
    fun missingHere(ctx: Context, list: List<RemoteTrack>): List<RemoteTrack> {
        Library.ensureLoaded(ctx)
        val m = Dupes.Matcher(Library.allTracks)
        return list.filter { m.find(it.asProbe()) == null }
    }

    // ---------- Vom Handy aus starten ----------

    /** Prüfen, was wo fehlt. Der PC muss dafür offen sein (er meldet sich dann regelmäßig, so kennt das Handy seine Adresse). */
    fun check(ctx: Context, dev: PairedDevice) {
        val addr = Devices.addressOf(dev.id) ?: run { error = "PC nicht erreichbar – ist die PC-App offen?"; return }
        val base = "http://$addr:$PC_PORT"
        val app = ctx.applicationContext
        checking = true; error = null; plan = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    val pc = JSONObject(http("$base/pc/library", dev, timeout = 15000))
                    if (pc.optString("dir").isBlank()) throw RuntimeException("Am PC ist noch kein Musikordner gewählt (PC-App → Abgleich)")
                    val toPhone = missingHere(app, parseTracks(pc.optJSONArray("tracks")))
                    val mine = Jam.libraryForShare().tracks
                    val body = JSONObject().put("tracks", JSONArray().also { a -> mine.forEach { a.put(it.toJson()) } })
                    val miss = JSONObject(http("$base/pc/sync/check", dev, body.toString(), 30000)).optJSONArray("missing") ?: JSONArray()
                    val ids = (0 until miss.length()).map { miss.optLong(it) }
                    val byId = mine.associateBy { it.id }
                    Plan(dev, base, toPhone, ids, ids.mapNotNull { byId[it]?.title }) to null
                } catch (e: Exception) { null to (e.message ?: "Fehler beim Prüfen") }
            }
            checking = false
            plan = res.first
            error = res.second
        }
    }

    fun clearPlan() { plan = null }

    /** Abgleich ausführen: Handy holt [toPhone], PC holt [toPc]. */
    fun run(ctx: Context, p: Plan, toPhone: Boolean, toPc: Boolean) {
        plan = null; error = null
        val app = ctx.applicationContext
        if (toPhone && p.toPhone.isNotEmpty()) scope.launch {
            pull(app, p.base, p.device, p.toPhone)
        }
        if (toPc && p.toPcIds.isNotEmpty()) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { http("${p.base}/pc/sync/pull", p.device, JSONObject().put("ids", JSONArray(p.toPcIds)).toString()); true }
                catch (e: Exception) { error = e.message; false }
            }
            if (ok) watchPc(p.base, p.device)
        }
    }

    private suspend fun watchPc(base: String, dev: PairedDevice) {
        while (true) {
            delay(1200)
            val pr = withContext(Dispatchers.IO) {
                try { JSONObject(http("$base/pc/sync/state", dev, timeout = 4000)).optJSONObject("toPc") } catch (e: Exception) { null }
            }?.let { Progress(it.optInt("total"), it.optInt("done"), it.optInt("failed"), it.optString("current"), it.optBoolean("finished")) }
            if (pr != null) pcProgress = pr
            if (pr?.finished == true) break
        }
    }

    // ---------- Vom PC aus gestartet (über Devices: /c/sync/…) ----------

    /** Der PC fragt: welche dieser Lieder fehlen dir? */
    fun checkFromPc(ctx: Context, body: JSONObject): JSONObject {
        val list = parseTracks(body.optJSONArray("tracks"))
        return JSONObject().put("missing", JSONArray(missingHere(ctx, list).map { it.id }))
    }

    /** Der PC sagt: hol dir diese Lieder von mir. [base] = „http://<PC>:<Port>“. */
    fun pullFromPc(ctx: Context, dev: PairedDevice, base: String, ids: List<Long>) {
        val app = ctx.applicationContext
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                try { parseTracks(JSONObject(http("$base/pc/library", dev, timeout = 15000)).optJSONArray("tracks")) } catch (e: Exception) { emptyList() }
            }
            val want = ids.toHashSet()
            pull(app, base, dev, all.filter { it.id in want })
        }
    }

    // ---------- Laden und einsortieren ----------

    private suspend fun pull(ctx: Context, base: String, dev: PairedDevice, tracks: List<RemoteTrack>) {
        val total = tracks.size
        if (total == 0) { progress = Progress(0, 0, 0, "", true); return }
        val fresh = ArrayList<Pair<String, RemoteTrack>>()
        var failed = 0
        for ((n, rt) in tracks.withIndex()) {
            progress = Progress(total, n - failed, failed, rt.title, false)
            val url = "$base/pc/file/${rt.id}?d=${q(Store.deviceId)}&k=${q(dev.key)}"
            val f = withContext(Dispatchers.IO) { Jam.downloadTo(url, rt) }
            if (f != null) fresh += f.path to rt else failed++
        }
        if (fresh.isNotEmpty()) withContext(Dispatchers.IO) {
            progress = Progress(total, fresh.size, failed, "Einsortieren …", false)
            Library.rescan(ctx, fresh.map { it.first })
            Library.load(ctx)
            for ((path, rt) in fresh) {
                val t = Library.allTracks.firstOrNull { it.path == path }
                if (rt.artist != UNKNOWN_ARTIST && rt.artist.isNotBlank() && t?.artist != rt.artist) Store.setTrackArtist(ctx, path, rt.artist)
                if (rt.albumName.isNotBlank() && t?.albumName != rt.albumName) Store.setAlbum(ctx, listOf(path), rt.albumName)
            }
            Library.load(ctx)
        }
        progress = Progress(total, fresh.size, failed, "", true)
        Jam.onLibraryChanged?.invoke()
        Devices.onMessage?.invoke("${fresh.size} Lieder vom PC geholt" + (if (failed > 0) ", $failed fehlgeschlagen" else ""))
    }
}
