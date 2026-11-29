package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.Executors

/** Fortschritt einer Übertragung (eine Richtung). */
data class SyncProgress(val total: Int, val done: Int, val failed: Int, val current: String, val finished: Boolean) {
    companion object {
        fun from(o: JSONObject?): SyncProgress? = o?.let {
            SyncProgress(it.optInt("total"), it.optInt("done"), it.optInt("failed"), it.optString("current"), it.optBoolean("finished"))
        }
    }
    fun toJson(): JSONObject = JSONObject().put("total", total).put("done", done).put("failed", failed).put("current", current).put("finished", finished)
}

/** Ergebnis der Prüfung „was fehlt wo?“. */
data class SyncPlan(val toPhone: List<PcTrack>, val toPc: List<RTrackFull>)

/** Lied vom Handy mit Dateiname und Größe (für den Abgleich). */
data class RTrackFull(val id: Long, val title: String, val artist: String, val album: String, val durationMs: Long, val fileName: String, val size: Long) {
    companion object {
        fun from(o: JSONObject) = RTrackFull(
            o.optLong("id"), o.optString("t"), o.optString("a").takeIf { it != "Unbekannt" }.orEmpty(), o.optString("al"),
            o.optLong("d"), o.optString("f"), o.optLong("s")
        )
    }
}

/**
 * Abgleich zwischen dem Musikordner am PC und dem Handy – in beide Richtungen, gelöscht wird nie.
 *
 * Der PC hat dafür einen kleinen Server (Port [PORT], derselbe wie beim Koppeln; Windows hat ihn dabei schon freigegeben).
 * Das gekoppelte Handy holt sich darüber Liste und Dateien; umgekehrt holt der PC neue Lieder vom Handy
 * und legt sie als „Interpret\Album\Lied“ in den Musikordner. Starten kann man den Abgleich auf beiden Seiten.
 */
object PcSync {
    const val PORT = Pairing.PORT

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var server: HttpServer? = null

    /** Vom Handy auf den PC. */
    var toPcProgress by mutableStateOf<SyncProgress?>(null)
        private set
    /** Vom PC aufs Handy (Stand vom Handy gemeldet). */
    var toPhoneProgress by mutableStateOf<SyncProgress?>(null)
        private set
    var plan by mutableStateOf<SyncPlan?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // ---------- Server ----------

    fun startServer() {
        if (server != null) return
        try {
            val s = HttpServer.create(InetSocketAddress(PORT), 16)
            s.createContext("/") { ex -> try { handle(ex) } catch (e: Exception) { try { send(ex, 500, "{}") } catch (_: Exception) { } } }
            s.executor = Executors.newFixedThreadPool(4)
            s.start()
            server = s
        } catch (e: Exception) {
            error = "Port $PORT ist belegt (${e.message}). Läuft die App zweimal?"
        }
    }

    fun stopServer() { server?.stop(0); server = null }

    private fun send(ex: HttpExchange, code: Int, body: String) {
        val b = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, b.size.toLong())
        ex.responseBody.use { it.write(b) }
    }

    private fun query(ex: HttpExchange): Map<String, String> =
        (ex.requestURI.rawQuery ?: "").split('&').mapNotNull { p ->
            p.split('=', limit = 2).takeIf { it.size == 2 }?.let { java.net.URLDecoder.decode(it[0], "UTF-8") to java.net.URLDecoder.decode(it[1], "UTF-8") }
        }.toMap()

    /** Nur gekoppelte Handys (Id + Schlüssel aus der Kopplung). */
    private fun authed(ex: HttpExchange): Phone? {
        val q = query(ex)
        val id = ex.requestHeaders.getFirst("X-Dev") ?: q["d"] ?: return null
        val key = ex.requestHeaders.getFirst("X-Key") ?: q["k"] ?: return null
        return Prefs.phones.firstOrNull { it.id == id && it.key == key }
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        if (path == "/pair") { Pairing.handleExchange(ex); return }
        val phone = authed(ex) ?: return send(ex, 403, "{\"error\":\"nicht gekoppelt\"}")
        when {
            path == "/pc/library" -> {
                val a = JSONArray(); PcLibrary.tracks.forEach { a.put(it.toRemoteJson()) }
                send(ex, 200, JSONObject().put("name", Prefs.pcName).put("dir", Prefs.musicDir ?: "").put("tracks", a).toString())
            }
            path.startsWith("/pc/file/") -> {
                val id = path.removePrefix("/pc/file/").toLongOrNull()
                val t = id?.let { PcLibrary.byId(it) }
                val f = t?.let { PcLibrary.fileOf(it) }
                if (f == null || !f.isFile) send(ex, 404, "{}") else sendFile(ex, f)
            }
            path == "/pc/sync/check" -> {
                // Das Handy schickt seine Lieder; zurück kommen die, die hier fehlen
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                val a = o.optJSONArray("tracks") ?: JSONArray()
                val missing = JSONArray()
                for (i in 0 until a.length()) {
                    val t = RTrackFull.from(a.getJSONObject(i))
                    if (!PcLibrary.has(t.title, t.artist, t.durationMs, t.fileName, t.size)) missing.put(t.id)
                }
                send(ex, 200, JSONObject().put("missing", missing).put("ready", PcLibrary.dir != null).toString())
            }
            path == "/pc/sync/pull" -> {
                // Das Handy bittet: hol dir diese Lieder von mir
                if (PcLibrary.dir == null) return send(ex, 409, "{\"error\":\"Am PC ist kein Musikordner gewählt\"}")
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                val ids = o.optJSONArray("ids") ?: JSONArray()
                val list = (0 until ids.length()).map { ids.optLong(it) }
                val base = "${ex.remoteAddress.address.hostAddress}:${phone.port}"
                scope.launch { pullFromPhone(phone, base, list) }
                send(ex, 200, "{\"ok\":true}")
            }
            path == "/pc/sync/state" -> send(ex, 200, JSONObject().put("toPc", toPcProgress?.toJson() ?: JSONObject.NULL).toString())
            else -> send(ex, 404, "{}")
        }
    }

    /** Datei ausliefern, mit „Range“ (für späteres Streamen und abgebrochene Übertragungen). */
    private fun sendFile(ex: HttpExchange, f: File) {
        val len = f.length()
        val range = ex.requestHeaders.getFirst("Range")
        var start = 0L; var end = len - 1
        if (range != null && range.startsWith("bytes=")) {
            val r = range.removePrefix("bytes=").split('-')
            start = r.getOrNull(0)?.toLongOrNull() ?: 0L
            end = r.getOrNull(1)?.toLongOrNull()?.coerceAtMost(len - 1) ?: (len - 1)
        }
        val n = (end - start + 1).coerceAtLeast(0)
        ex.responseHeaders.add("Content-Type", "application/octet-stream")
        ex.responseHeaders.add("Accept-Ranges", "bytes")
        if (range != null) ex.responseHeaders.add("Content-Range", "bytes $start-$end/$len")
        ex.sendResponseHeaders(if (range != null) 206 else 200, n)
        RandomAccessFile(f, "r").use { raf ->
            raf.seek(start)
            ex.responseBody.use { out ->
                val buf = ByteArray(64 * 1024); var left = n
                while (left > 0) {
                    val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (r < 0) break
                    out.write(buf, 0, r); left -= r
                }
            }
        }
    }

    // ---------- Vom PC aus starten ----------

    /** Prüfen, was wo fehlt (Musikordner neu einlesen, Handy-Bibliothek holen, Handy fragen). */
    fun check() {
        val p = PhoneLink.phone() ?: run { error = "Kein Handy gekoppelt"; return }
        val a = PhoneLink.address ?: run { error = "Handy nicht verbunden"; return }
        if (PcLibrary.dir == null) { error = "Bitte zuerst einen Musikordner wählen"; return }
        checking = true; error = null; plan = null
        PcLibrary.rescan {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try {
                        val lib = JSONObject(PhoneLink.httpGet(a, "/c/library", p, 15000))
                        val ta = lib.optJSONArray("tracks") ?: JSONArray()
                        val phoneTracks = (0 until ta.length()).map { RTrackFull.from(ta.getJSONObject(it)) }
                        val toPc = phoneTracks.filter { !PcLibrary.has(it.title, it.artist, it.durationMs, it.fileName, it.size) }
                        val body = JSONObject().put("tracks", JSONArray().also { arr -> PcLibrary.tracks.forEach { arr.put(it.toRemoteJson()) } })
                        val (code, text) = PhoneLink.httpPost(a, "/c/sync/check", p, body.toString(), 30000)
                        if (code !in 200..299) throw RuntimeException(if (code == 404) "Die Handy-App ist zu alt – bitte aktualisieren" else "Handy antwortet mit Fehler $code")
                        val miss = JSONObject(text).optJSONArray("missing") ?: JSONArray()
                        val ids = (0 until miss.length()).map { miss.optLong(it) }.toHashSet()
                        SyncPlan(PcLibrary.tracks.filter { it.id in ids }, toPc) to null
                    } catch (e: Exception) { null to (e.message ?: "Fehler beim Prüfen") }
                }
                checking = false
                plan = res.first
                error = res.second
            }
        }
    }

    fun clearPlan() { plan = null }

    /** Abgleich starten: das Handy holt [toPhone], der PC holt [toPc]. */
    fun run(toPhone: List<PcTrack>, toPc: List<RTrackFull>) {
        val p = PhoneLink.phone() ?: return
        val a = PhoneLink.address ?: return
        plan = null; error = null
        if (toPhone.isNotEmpty()) scope.launch {
            val body = JSONObject().put("ids", JSONArray(toPhone.map { it.id })).put("port", PORT)
            val res = withContext(Dispatchers.IO) { try { PhoneLink.httpPost(a, "/c/sync/pull", p, body.toString(), 8000) } catch (e: Exception) { null } }
            if (res == null || res.first !in 200..299) error = "Handy hat den Abgleich nicht angenommen"
            else watchPhone(p, a)
        }
        if (toPc.isNotEmpty()) scope.launch { pullFromPhone(p, a, toPc.map { it.id }, toPc) }
    }

    /** Fortschritt auf dem Handy mitlesen (kommt im Stand mit). */
    private suspend fun watchPhone(p: Phone, a: String) {
        while (true) {
            delay(1200)
            val prog = withContext(Dispatchers.IO) {
                try { SyncProgress.from(JSONObject(PhoneLink.httpGet(a, "/c/state", p, 4000)).optJSONObject("sync")) } catch (e: Exception) { null }
            }
            if (prog != null) toPhoneProgress = prog
            if (prog?.finished == true) break
        }
    }

    // ---------- Vom Handy auf den PC ----------

    private fun safe(s: String): String {
        val t = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.', ' ')
        return if (t.isEmpty()) "_" else t
    }

    /** Lieder vom Handy holen und als „Interpret\Album\Datei“ in den Musikordner legen. */
    private suspend fun pullFromPhone(p: Phone, base: String, ids: List<Long>, known: List<RTrackFull>? = null) {
        val root = PcLibrary.dir ?: return
        val info = known?.associateBy { it.id } ?: withContext(Dispatchers.IO) {
            try {
                val lib = JSONObject(PhoneLink.httpGet(base, "/c/library", p, 15000))
                val ta = lib.optJSONArray("tracks") ?: JSONArray()
                (0 until ta.length()).map { RTrackFull.from(ta.getJSONObject(it)) }.associateBy { it.id }
            } catch (e: Exception) { emptyMap() }
        }
        var done = 0; var failed = 0
        for (id in ids) {
            val t = info[id]
            toPcProgress = SyncProgress(ids.size, done, failed, t?.title ?: "…", false)
            if (t == null) { failed++; continue }
            val ok = withContext(Dispatchers.IO) {
                val dir = File(root, if (t.artist.isBlank()) "" else safe(t.artist)).let { if (t.album.isNotBlank() && t.artist.isNotBlank()) File(it, safe(t.album)) else it }
                dir.mkdirs()
                val name = safe(t.fileName.ifBlank { t.title + ".mp3" })
                var target = File(dir, name)
                if (target.exists()) {
                    val b = name.substringBeforeLast('.'); val e = name.substringAfterLast('.', "")
                    var i = 2
                    while (target.exists()) { target = File(dir, if (e.isEmpty()) "$b ($i)" else "$b ($i).$e"); i++ }
                }
                val part = File(dir, target.name + ".part")
                try {
                    val c = URL("http://$base/c/file/$id").openConnection() as HttpURLConnection
                    c.setRequestProperty("X-Dev", Prefs.pcId); c.setRequestProperty("X-Key", p.key)
                    c.connectTimeout = 5000; c.readTimeout = 30000
                    try {
                        if (c.responseCode != 200) return@withContext false
                        c.inputStream.use { inp -> part.outputStream().use { inp.copyTo(it, 64 * 1024) } }
                    } finally { c.disconnect() }
                    part.renameTo(target)
                } catch (e: Exception) { part.delete(); false }
            }
            if (ok) done++ else failed++
        }
        toPcProgress = SyncProgress(ids.size, done, failed, "", true)
        PcLibrary.rescan()
    }
}
