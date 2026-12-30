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

/** Kurzinfo zu einem Lied im Plan. */
data class Brief(
    val id: Long, val title: String, val artist: String, val album: String, val fileName: String,
    val durationMs: Long = 0L, val ignoreKey: String = "",
    /** Ordner relativ zum Musikordner („2Pac/Album“), nur bei „Ordnung“. */
    val dir: String = ""
) {
    val line: String get() = if (artist.isBlank()) title else "$title · $artist"
    companion object {
        fun from(o: JSONObject?) = Brief(
            o?.optLong("id") ?: 0L, o?.optString("t").orEmpty(), o?.optString("a").orEmpty(), o?.optString("al").orEmpty(), o?.optString("f").orEmpty(),
            o?.optLong("d") ?: 0L, o?.optString("ik").orEmpty(), o?.optString("dir").orEmpty()
        )
        fun list(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { from(a.optJSONObject(it)) }
    }
}
data class PlanMaybe(val toPhone: Boolean, val src: Brief, val other: Brief, val why: String, val srcBetter: Boolean, val ignoreKey: String = "")
data class PlanBetter(val onPhone: Boolean, val phone: Brief, val pc: Brief, val ignoreKey: String = "")

/**
 * Ergebnis der Prüfung – berechnet auf dem Handy (vier Stufen: gleiche Datei, früherer Name, gleicher Klang, Name und Länge).
 * [toPhone] = PC-Lieder fürs Handy, [toPc] = Handy-Lieder für den PC.
 */
/** „Ordnung“: dasselbe Lied auf beiden Seiten, aber anders abgelegt/benannt. */
data class OrderItem(val ph: Brief, val pc: Brief, /** Empfehlung: 1 Handy, 2 PC, 0 gleich gut. */ val rec: Int = 0)
/** Alle Unterschiede eines Interpreten. */
data class OrderGroup(val artist: String, val items: List<OrderItem>)

data class SyncPlan(
    val toPhone: List<Brief>, val toPc: List<Brief>, val same: Map<String, Int>,
    val maybe: List<PlanMaybe>, val better: List<PlanBetter>, val note: String?, val ignored: Int = 0,
    val order: List<OrderGroup> = emptyList()
) {
    companion object {
        fun from(o: JSONObject): SyncPlan {
            val sm = o.optJSONObject("same")
            val ma = o.optJSONArray("maybe") ?: JSONArray()
            val ba = o.optJSONArray("better") ?: JSONArray()
            return SyncPlan(
                Brief.list(o.optJSONArray("toPhone")), Brief.list(o.optJSONArray("toPc")),
                sm?.keys()?.asSequence()?.associateWith { sm.optInt(it) }.orEmpty(),
                List(ma.length()) { i -> ma.getJSONObject(i).let { m -> PlanMaybe(m.optBoolean("toPhone"), Brief.from(m.optJSONObject("src")), Brief.from(m.optJSONObject("other")), m.optString("why"), m.optBoolean("srcBetter"), m.optString("ik")) } },
                List(ba.length()) { i -> ba.getJSONObject(i).let { b -> PlanBetter(b.optBoolean("onPhone"), Brief.from(b.optJSONObject("phone")), Brief.from(b.optJSONObject("pc")), b.optString("ik")) } },
                o.optString("note").ifBlank { null },
                o.optInt("ignored"),
                (o.optJSONArray("order") ?: JSONArray()).let { oa ->
                    List(oa.length()) { i ->
                        val g = oa.getJSONObject(i)
                        val it = g.optJSONArray("items") ?: JSONArray()
                        OrderGroup(g.optString("a"), List(it.length()) { k -> it.getJSONObject(k).let { x -> OrderItem(Brief.from(x.optJSONObject("ph")), Brief.from(x.optJSONObject("pc")), x.optInt("rec")) } })
                    }.sortedBy { it.artist.lowercase() }
                }
            )
        }
    }
}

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
        // Unterschiedliche Versionen: Abgleich gesperrt (außer „Trotzdem nutzen“ für genau dieses Paar, hier oder am Handy)
        val pv = ex.requestHeaders.getFirst("X-Ver") ?: query(ex)["v"].orEmpty()
        val pair = "$pv|${BuildInfo.VERSION}"
        // gleiche Verbindungs-Version: unterschiedliche App-Versionen stören nicht
        val proto = ex.requestHeaders.getFirst("X-Proto")?.toIntOrNull() ?: 0
        if (proto != PhoneLink.PROTO && pv != BuildInfo.VERSION && Prefs.versionOverride != pair && PhoneLink.state?.verOk != pair)
            return send(ex, 409, JSONObject().put("error", "Versionen unterschiedlich (Smartphone ${pv.ifEmpty { "alt" }}, PC ${BuildInfo.VERSION}) – bitte erst aktualisieren").toString())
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
            path == "/pc/sync/stop" -> { cancelled = true; send(ex, 200, "{\"ok\":true}") }
            path == "/pc/sync/pull" -> {
                cancelled = false
                // Das Handy bittet: hol dir diese Lieder von mir
                if (PcLibrary.dir == null) return send(ex, 409, "{\"error\":\"Am PC ist kein Musikordner gewählt\"}")
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                val ids = o.optJSONArray("ids") ?: JSONArray()
                val list = (0 until ids.length()).map { ids.optLong(it) }
                val base = "${ex.remoteAddress.address.hostAddress}:${phone.port}"
                scope.launch { pullFromPhone(phone, base, list) }
                send(ex, 200, "{\"ok\":true}")
            }
            // Klang-IDs fürs Handy (binär, siehe PcSoundPrints.write)
            path == "/pc/fp" -> {
                val bo = java.io.ByteArrayOutputStream()
                PcSoundPrints.write(bo)
                val b = bo.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, b.size.toLong())
                ex.responseBody.use { it.write(b) }
            }
            // Bessere Angaben vom Handy: PC-Datei im selben Ordner umbenennen (nur wenn der Name frei ist)
            path == "/pc/sync/rename" -> {
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                val n = renameFiles(o.optJSONArray("items") ?: JSONArray())
                send(ex, 200, JSONObject().put("renamed", n).toString())
            }
            // Handy bittet: Syncthing auf beiden Seiten einrichten („Mit PC verbinden“ am Handy)
            path == "/pc/st/setup" -> {
                val (ok, msg) = Syncthing.setupWithPhone(Prefs.syncthingDir.ifBlank { PcLibrary.dir?.path ?: "" })
                if (ok && Prefs.syncMode != 1) { Prefs.syncMode = 1; Prefs.save() }
                send(ex, 200, JSONObject().put("ok", ok).put("msg", msg).toString())
            }
            path == "/pc/sync/state" -> send(ex, 200, JSONObject().put("toPc", toPcProgress?.toJson() ?: JSONObject.NULL).toString())
            // Eingang am Handy prüfen: Liste, Entscheidungen, Dateien zum Probehören, „Sync“ vom Handy aus
            path == "/pc/inbox" -> send(ex, 200, Inbox.listJson().toString())
            // Protokoll des PCs fürs Smartphone (Optionen › Update › Protokoll)
            path == "/pc/log" -> send(ex, 200, JSONObject().put("log", AppLog.text()).toString())
            // Stand der geteilten Hintergrundaufgaben (gemeinsame Anzeige am Smartphone)
            path == "/pc/work" -> send(ex, 200, PcTasks.workJson().toString())
            path == "/pc/overview" -> send(ex, 200, PcTasks.overviewJson().toString())
            // Bibliotheksvergleich vom Smartphone: es schickt seine Liste, der PC vergleicht mit seiner
            path == "/pc/libcompare" -> {
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                send(ex, 200, PcLibCheck.compareJson(o).toString())
            }
            path == "/pc/inbox/act" -> {
                val o = JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8))
                val keys = o.optJSONArray("keys")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
                val acts = o.optJSONObject("acts")?.let { a -> a.keys().asSequence().mapNotNull { k -> runCatching { k to Inbox.Act.valueOf(a.getString(k)) }.getOrNull() }.toMap() }
                val items = keys.mapNotNull { Inbox.byKey(it) }
                Inbox.decide(items, acts)
                send(ex, 200, JSONObject().put("ok", true).put("n", items.size).toString())
            }
            path == "/pc/inbox/file" -> {
                val q = query(ex)
                val f = Inbox.fileFor(q["key"].orEmpty(), q["w"].orEmpty())
                if (f == null || !f.isFile) send(ex, 404, "{}") else sendFile(ex, f)
            }
            path == "/pc/sync/now" -> { Inbox.sync(fromPeer = query(ex)["peer"] == "1"); send(ex, 200, "{\"ok\":true}") }
            // Das Handy möchte synchronisieren: Automatik an → sofort zusagen, sonst am PC fragen
            path == "/pc/sync/ask" -> { SyncAuto.onAsk(); send(ex, 200, "{\"ok\":true}") }
            path == "/pc/sync/answer" -> { SyncAuto.phoneAnswer = query(ex)["ok"] == "1"; send(ex, 200, "{\"ok\":true}") }
            path == "/pc/sync/avail" -> send(ex, 200, SyncAuto.status().toString())
            // Was am PC gerade synchronisiert wird – das Handy zeigt es mit an
            path == "/pc/sync/status" -> {
                val l = Activity.live
                send(ex, 200, JSONObject().put("active", Activity.step != null || SyncAuto.manual).put("step", Activity.step ?: "")
                    .put("prep", Activity.prep).put("state", l?.state ?: "idle").put("toPhone", l?.phoneNeedItems ?: 0).put("fromPhone", l?.needItems ?: 0).put("connected", l?.connected == true).toString())
            }
            // Schnell-Sync: Frage oder Antwort vom Handy
            path == "/pc/fastsync" -> {
                FastSync.fromPhone(JSONObject(String(ex.requestBody.readBytes(), Charsets.UTF_8)))
                send(ex, 200, JSONObject().put("ok", true).put("on", Prefs.fastSync).toString())
            }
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

    /** Prüfen: Musikordner neu einlesen, dann rechnet das Handy den Plan aus (es kennt Klang-IDs und frühere Namen). */
    fun check() {
        val p = PhoneLink.phone() ?: run { error = "Kein Smartphone gekoppelt"; return }
        val a = PhoneLink.address ?: run { error = "Smartphone nicht verbunden"; return }
        if (PcLibrary.dir == null) { error = "Bitte zuerst einen Musikordner wählen"; return }
        checking = true; error = null; plan = null
        val t0 = System.currentTimeMillis()
        PcLibrary.rescan {
            val t1 = System.currentTimeMillis()
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try {
                        val (code, text) = PhoneLink.httpPost(a, "/c/sync/plan", p, JSONObject().put("port", PORT).toString(), 180_000)
                        AppLog.i("Abgleich", "PC: Ordner eingelesen in ${t1 - t0} ms, Handy-Plan geholt in ${System.currentTimeMillis() - t1} ms")
                        if (code == 404) throw RuntimeException("Die Smartphone-App ist zu alt – bitte aktualisieren")
                        if (code !in 200..299) throw RuntimeException("Smartphone antwortet mit Fehler $code")
                        val o = JSONObject(text)
                        o.optString("error").takeIf { it.isNotBlank() }?.let { throw RuntimeException(it) }
                        SyncPlan.from(o) to null
                    } catch (e: Exception) { null to (e.message ?: "Fehler beim Prüfen") }
                }
                checking = false
                plan = res.first
                error = res.second
            }
        }
    }

    fun clearPlan() { plan = null }

    @Volatile private var cancelled = false

    /** Knopf „Abbrechen“: das laufende Lied wird noch fertig; das Smartphone bekommt ebenfalls Bescheid. */
    fun stop() {
        cancelled = true
        val p = PhoneLink.phone() ?: return
        val a = PhoneLink.address ?: return
        scope.launch(Dispatchers.IO) { try { PhoneLink.httpPost(a, "/c/sync/stop", p, "{}", 4000) } catch (e: Exception) { } }
    }

    /**
     * Abgleich ausführen – je Liste die gewählten Positionen. Das Handy holt seine Lieder und übernimmt bessere Angaben;
     * der PC holt seine und benennt eigene Dateien um. [ignore] = künftig nicht mehr vorschlagen (merkt sich das Handy).
     */
    fun run(plan: SyncPlan, toPhone: Set<Int>, toPc: Set<Int>, maybe: Set<Int>, better: Set<Int>, ignore: Set<String>, order: Map<OrderItem, Int> = emptyMap()) {
        val p = PhoneLink.phone() ?: return
        val a = PhoneLink.address ?: return
        this.plan = null; error = null
        cancelled = false
        Preview.stop()
        val pickedMaybe = plan.maybe.filterIndexed { i, _ -> i in maybe }
        val pickedBetter = plan.better.filterIndexed { i, _ -> i in better }
        val phoneIds = plan.toPhone.filterIndexed { i, _ -> i in toPhone }.map { it.id } + pickedMaybe.filter { it.toPhone }.map { it.src.id }
        val pcIds = plan.toPc.filterIndexed { i, _ -> i in toPc }.map { it.id } + pickedMaybe.filter { !it.toPhone }.map { it.src.id }
        val adopt = pickedBetter.filter { it.onPhone }.map { it.phone.id }
        val renames = pickedBetter.filter { !it.onPhone }
        // „Ordnung“: 1 = so wie am Handy (hier ändern), 2 = so wie am PC (am Handy ändern)
        val orderHere = order.filterValues { it == 1 }.keys.toList()
        val orderPhone = order.filterValues { it == 2 }.keys.map { x ->
            JSONObject().put("id", x.ph.id).put("dir", x.pc.dir).put("f", x.pc.fileName).put("a", x.pc.artist).put("al", x.pc.album).put("t", x.pc.title)
        }
        if (orderHere.isNotEmpty()) scope.launch {
            val r = withContext(Dispatchers.IO) { applyOrder(orderHere) }
            orderInfo = "Ordnung angewendet: ${r.first} Lieder" + (if (r.second > 0) ", ${r.second} Name schon vergeben" else "") + (if (r.third > 0) ", ${r.third} fehlgeschlagen" else "")
        }
        if (phoneIds.isNotEmpty() || adopt.isNotEmpty() || ignore.isNotEmpty() || orderPhone.isNotEmpty()) scope.launch {
            val body = JSONObject().put("toPhone", JSONArray(phoneIds)).put("better", JSONArray(adopt)).put("ignore", JSONArray(ignore.toList()))
                .put("order", JSONArray(orderPhone))
            val res = withContext(Dispatchers.IO) { try { PhoneLink.httpPost(a, "/c/sync/run", p, body.toString(), 8000) } catch (e: Exception) { null } }
            if (res == null || res.first !in 200..299) error = "Smartphone hat den Abgleich nicht angenommen"
            else if (phoneIds.isNotEmpty()) watchPhone(p, a)
        }
        if (renames.isNotEmpty()) scope.launch(Dispatchers.IO) {
            renameFiles(JSONArray(renames.map { JSONObject().put("id", it.pc.id).put("name", it.phone.title) }))
        }
        if (pcIds.isNotEmpty()) scope.launch { pullFromPhone(p, a, pcIds) }
    }

    /** Ergebnis der letzten „Ordnung“ am PC (für die Anzeige), null = nichts. */
    var orderInfo by mutableStateOf<String?>(null)

    /**
     * „Ordnung“ am PC übernehmen (so wie am Handy): im selben Musikordner nach <dir>/<Name> verschieben,
     * Titel/Interpret/Album in die Datei schreiben (MP3). Belegte Namen bleiben. Leere alte Ordner werden entfernt.
     * Ergebnis: (geändert, Name vergeben, fehlgeschlagen).
     */
    private fun applyOrder(list: List<OrderItem>): Triple<Int, Int, Int> {
        var done = 0; var taken = 0; var failed = 0
        for (x in list) {
            val t = PcLibrary.byId(x.pc.id) ?: run { failed++; null } ?: continue
            val f = PcLibrary.fileOf(t)?.takeIf { it.isFile } ?: run { failed++; null } ?: continue
            val root = PcLibrary.rootOf(t) ?: run { failed++; null } ?: continue
            var dir = root
            for (seg in x.ph.dir.split('/').filter { it.isNotBlank() }) dir = File(dir, safe(seg))
            val base = safe(x.ph.fileName.substringBeforeLast('.').ifBlank { f.nameWithoutExtension })
            val target = File(dir, if (f.extension.isEmpty()) base else "$base.${f.extension}")
            var cur = f
            if (target.absolutePath != f.absolutePath) {
                if (target.exists() && !target.absolutePath.equals(f.absolutePath, ignoreCase = true)) { taken++; continue }
                dir.mkdirs()
                val ok = f.renameTo(target) || try { f.copyTo(target); f.delete() } catch (e: Exception) { target.delete(); false }
                if (!ok) { failed++; continue }
                PcLibrary.relOf(target)?.let { PcMoves.moved(t.rel, it) }
                cur = target
                // leere alte Ordner aufräumen (nie den Musikordner selbst)
                var d = f.parentFile
                while (d != null && d.absolutePath != root.absolutePath && d.listFiles()?.isEmpty() == true) { d.delete(); d = d.parentFile }
            }
            Id3Tags.writeMp3(cur, x.ph.title.ifBlank { null }, x.ph.artist.ifBlank { null }, x.ph.album)
            done++
        }
        if (done > 0) scope.launch { PcLibrary.rescan() }
        return Triple(done, taken, failed)
    }

    /** Ausgeblendete Vorschläge wieder zeigen und neu prüfen. */
    fun unignore() {
        val p = PhoneLink.phone() ?: return
        val a = PhoneLink.address ?: return
        scope.launch {
            withContext(Dispatchers.IO) { try { PhoneLink.httpPost(a, "/c/sync/unignore", p, "{}", 8000) } catch (e: Exception) { null } }
            check()
        }
    }

    /** PC-Dateien im selben Ordner umbenennen ([items]: id + neuer Name ohne Endung). Belegte Namen werden übersprungen. */
    private fun renameFiles(items: JSONArray): Int {
        var n = 0
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val t = PcLibrary.byId(o.optLong("id")) ?: continue
            val f = PcLibrary.fileOf(t) ?: continue
            val name = safe(o.optString("name")).takeIf { it.isNotBlank() } ?: continue
            val target = File(f.parentFile, if (f.extension.isEmpty()) name else "$name.${f.extension}")
            if (target.exists() || target == f) continue
            if (f.renameTo(target)) {
                n++
                PcLibrary.relOf(target)?.let { PcMoves.moved(t.rel, it) }
            }
        }
        if (n > 0) scope.launch { PcLibrary.rescan() }
        return n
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
            if (cancelled) break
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
                        val expected = c.contentLengthLong
                        c.inputStream.use { inp -> part.outputStream().use { inp.copyTo(it, 64 * 1024) } }
                        if (expected > 0 && part.length() != expected) { part.delete(); return@withContext false }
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
