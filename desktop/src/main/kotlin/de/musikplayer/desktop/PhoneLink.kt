package de.musikplayer.desktop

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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.net.URLEncoder

/** Ein Lied vom Handy (Felder wie RemoteTrack der Android-App). */
data class RTrack(
    val id: Long, val title: String, val artist: String, val album: String, val durationMs: Long, val plays: Int, val added: Long, val genre: String = "",
    val fileName: String = "", val size: Long = 0L,
    /** Bearbeiten: Namensvorschlag (null = passt), unsicher?, Name vergeben?, Herz, Genres einzeln. */
    val proposal: String? = null, val proposalUnsure: Boolean = false, val proposalTaken: Boolean = false,
    val fav: Boolean = false, val genres: List<String> = emptyList(),
    /** Genres selbst gesetzt (sonst automatisch erkannt ✦). */
    val genresManual: Boolean = false
) {
    companion object {
        fun from(o: JSONObject) = RTrack(
            o.optLong("id"), o.optString("t"), o.optString("a"), o.optString("al"), o.optLong("d"), o.optInt("p"), o.optLong("ad"), o.optString("g"),
            o.optString("f"), o.optLong("s"),
            o.optString("pr").ifEmpty { null }, o.optBoolean("pu"), o.optBoolean("pt"), o.optBoolean("fav"),
            o.optJSONArray("gl")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(), o.optBoolean("gm")
        )
    }
}

data class RPlaylist(
    val id: String, val name: String, val audio: Boolean, val favorites: Boolean, val trackIds: List<Long>,
    /** wie am Handy: fixiert, eigenes Bild (0 = keins), Rang nach Nutzung (0 = meistgehört). */
    val pinned: Boolean = false, val coverStamp: Long = 0L, val useRank: Int = 0
)

data class RLibrary(val tracks: List<RTrack>, val playlists: List<RPlaylist>) {
    val byId: Map<Long, RTrack> by lazy { tracks.associateBy { it.id } }
}

/** Stand auf dem Handy. Positionen im ganzen Lied (ohne Stille-Schnitt). */
data class PState(
    val ready: Boolean,
    val track: RTrack?,
    val playing: Boolean,
    val pos: Long,
    val clipS: Long,
    val clipE: Long,
    val shuffle: Boolean,
    val repeat: Int,
    val out: String,
    val outName: String,
    val jam: Boolean,
    /** Ist das laufende Lied ein Lieblingssong? */
    val fav: Boolean,
    /** Lautstärke der aktuellen Ausgabe (0–1); -1 = ältere Handy-App ohne gemeinsame Lautstärke. */
    val vol: Float,
    val queue: List<RTrack>,
    val seq: Long,
    val name: String,
    val addrs: List<String>,
    /** Wann (PC-Uhr) dieser Stand ankam – zum Weiterzählen der Position. */
    val receivedAt: Long,
    /** Version der Handy-App (leer = ältere App ohne Angabe) und dort gewähltes „Trotzdem nutzen“. */
    val ver: String = "",
    val verOk: String = "",
    /** Vorschläge laufen (Liste zu Ende): statt Zufall/Wiederholen „Gefällt mir nicht“ und „+ zur Playlist“. */
    val auto: Boolean = false,
    /** Playlist, nach der die Vorschläge kommen (null = keine Playlist), und ob das Lied schon drin ist. */
    val autoPl: String? = null,
    val autoIn: Boolean = false,
    /** Kommen nach der Warteschlange noch (verborgene) Vorschläge? */
    val moreAuto: Boolean = false,
    /** Wonach die Vorschläge kommen („Ähnlich wie …“): Playlist, Interpret, Genre, Album; null = Bibliothek. */
    val autoFrom: String? = null,
    /** Art am Handy: 0 Abgleich, 1 Syncthing (null = ältere App). */
    val sm: Int? = null,
    /** Sleep-Timer und Ausklingen: Restzeit (ms, 0 = aus) und Ausblend-Lautstärke in %. */
    val sleepMs: Long = 0L,
    val fadeMs: Long = 0L,
    val fadePct: Int = 100,
    /** Verbindungs-Version des Handys (0 = ältere App ohne Angabe). */
    val proto: Int = 0,
    /** Woher es spielt (wie „Spielt aus …“ am Handy): "p:<Playlist-ID>", "radio:…", "aradio:…"; [ctxName] = lesbarer Name. */
    val ctx: String = "",
    val ctxName: String = "",
    /** Zähler der Handy-Bibliothek: ändert er sich, holt der PC sie neu (z. B. neue Lieder vom PC eingelesen). */
    val libV: Long = -1L
) {
    companion object {
        fun from(o: JSONObject): PState {
            val q = o.optJSONArray("queue") ?: JSONArray()
            val a = o.optJSONArray("addrs") ?: JSONArray()
            return PState(
                o.optBoolean("ready"),
                o.optJSONObject("track")?.let { RTrack.from(it) },
                o.optBoolean("playing"), o.optLong("pos"), o.optLong("clipS"), o.optLong("clipE"),
                o.optBoolean("shuffle"), o.optInt("repeat"), o.optString("out", "phone"), o.optString("outName"),
                o.optBoolean("jam"), o.optBoolean("fav"), o.optDouble("vol", -1.0).toFloat(), List(q.length()) { RTrack.from(q.getJSONObject(it)) }, o.optLong("seq"),
                o.optString("name"), List(a.length()) { a.optString(it) }, System.currentTimeMillis(),
                o.optString("ver"), o.optString("verOk"),
                o.optBoolean("auto"), o.optString("autoPl").takeIf { it.isNotEmpty() && !o.isNull("autoPl") },
                o.optBoolean("autoIn"), o.optBoolean("moreAuto"),
                o.optString("autoFrom").takeIf { it.isNotEmpty() && !o.isNull("autoFrom") },
                if (o.has("sm")) o.optInt("sm") else null,
                o.optLong("sleep"), o.optLong("fade"), o.optInt("fv", 100), o.optInt("proto"),
                o.optString("ctx"), o.optString("ctxN"), o.optLong("libV", -1L)
            )
        }
    }
}

/**
 * Verbindung zum gekoppelten Handy: findet es (zuletzt bekannte Adresse, gespeicherte Adressen inkl. Tailscale,
 * sonst Suche im Netz per UDP), fragt jede ~0,7 s den Stand ab und spielt selbst, wenn die Ausgabe auf diesem PC liegt.
 */
object PhoneLink {
    const val UDP_PORT = 47821

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val engine = AudioEngine()

    /** Verbindungs-Version (gleiche Zahl wie Devices.PROTO am Handy). Erhöhen, wenn sich /c/… oder /pc/… unverträglich ändert. */
    const val PROTO = 1

    /** Stand vom Handy; ohne Handy (oder bei unverträglicher Version) der eigene Stand des PCs ([Local]). */
    private var phoneState by mutableStateOf<PState?>(null)
    val state: PState? get() = if (Local.on) Local.state else phoneState
    var connected by mutableStateOf(false)
        private set
    /** Adresse, unter der das Handy zuletzt antwortete (z. B. „192.168.178.31:47820“). */
    var address by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Suche Handy …")
        private set
    private var phoneLibrary by mutableStateOf<RLibrary?>(null)
    val library: RLibrary? get() = if (Local.on) Local.library else phoneLibrary
    /** Kann die App gerade etwas zeigen/abspielen – übers Handy oder ohne Handy ([Local])? */
    val ready: Boolean get() = Local.on || connected
    var libraryLoading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    /** Für die Anzeige: Position, die die Oberfläche gerade zeigen soll. */
    fun displayPos(): Long {
        val s = state ?: return 0L
        if (s.out == Prefs.pcId && engine.active) return engine.positionMs
        return if (s.playing) s.pos + (System.currentTimeMillis() - s.receivedAt) else s.pos
    }

    val outputIsPc: Boolean get() = state?.out == Prefs.pcId

    /** Verbunden über Tailscale (unterwegs) statt im selben Netz? */
    val viaTailscale: Boolean get() = address?.let { isTailscale(it) } == true

    fun phone(): Phone? = Prefs.phones.firstOrNull { it.id == Prefs.activePhone } ?: Prefs.phones.firstOrNull()

    private var started = false
    private var failures = 0

    fun start() {
        if (started) return
        started = true
        engine.volume = Prefs.volume
        engine.onEnded = { tok -> scope.launch { if (Local.owns) Local.onEnded(tok) else onTrackEnded(tok) } }
        scope.launch { pollLoop() }
        scope.launch { reportLoop() }
    }

    /** Handy gewechselt oder neu gekoppelt: von vorn suchen. */
    fun reset() {
        address = null; phoneState = null; connected = false; phoneLibrary = null; failures = 0
        engine.stop(); loadedSeq = -1; loadedTrack = -1
        status = "Suche Handy …"
    }

    // ---------- Abfragen ----------

    private suspend fun pollLoop() {
        while (true) {
            val p = phone()
            if (p == null) { status = "Noch kein Handy gekoppelt"; connected = false; delay(1000); continue }
            val res = withContext(Dispatchers.IO) { fetchState(p) }
            if (res != null) {
                failures = 0
                connected = true
                status = if (viaTailscale) "Verbunden mit ${p.name} über Tailscale (unterwegs)" else "Verbunden mit ${p.name}"
                phoneState = res
                rememberAddrs(p, res.addrs)
                follow(res)
                if (phoneLibrary == null && !libraryLoading) loadLibrary()
            } else {
                failures++
                if (failures >= 3) {
                    // gerade eben noch verbunden: der PC übernimmt Warteschlange und Stelle und spielt selbst weiter
                    val wasConnected = connected
                    val ps = phoneState
                    val pos = engine.positionMs; val wasActive = engine.active
                    connected = false
                    if (wasConnected && Local.on) Local.adopt(ps, pos, wasActive)
                    status = "${p.name} nicht erreichbar – ist „Für meine Geräte erreichbar“ an und das Handy im selben Netz" +
                        (if (p.addrs.any { isTailscale(it) }) " oder Tailscale auf beiden an?" else "? Für unterwegs: Tailscale (siehe Optionen).")
                    if (phoneState?.out == Prefs.pcId && !Local.owns && !Local.on) engine.stop()
                }
            }
            // Unterwegs etwas seltener fragen (spart mobile Daten am Handy)
            delay(if (!connected) 2500 else if (viaTailscale) 1200 else 700)
        }
    }

    private fun headers(c: HttpURLConnection, p: Phone) {
        c.setRequestProperty("X-Dev", Prefs.pcId)
        c.setRequestProperty("X-Key", p.key)
        // eigene Version mitschicken: das Handy zeigt dann an, wenn sie nicht passt
        c.setRequestProperty("X-Ver", BuildInfo.VERSION)
        c.setRequestProperty("X-Ver-Ok", Prefs.versionOverride)
        c.setRequestProperty("X-Proto", PROTO.toString())
    }

    /**
     * Unterschiedliche Versionen von Handy und PC? Dann (Handy, PC) – die PC-App sperrt dann Wiedergabe und Abgleich,
     * bis beide gleich sind oder „Trotzdem nutzen“ gewählt wurde (hier oder am Handy, nur für genau dieses Paar).
     */
    fun versionMismatch(): Pair<String, String>? {
        val s = phoneState ?: return null
        if (!connected) return null
        // gleiche Verbindungs-Version: unterschiedliche App-Versionen stören nicht
        if (s.proto == PROTO) return null
        val pair = "${s.ver}|${BuildInfo.VERSION}"
        if (s.ver == BuildInfo.VERSION || Prefs.versionOverride == pair || s.verOk == pair) return null
        return s.ver to BuildInfo.VERSION
    }

    /** Ist [a] älter als [b]? („1.9“ < „1.12“; leer = ganz alt) */
    fun older(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d < 0 }
        return false
    }

    /**
     * Songtext vom Handy (dort aus .lrc, Datei oder LRCLIB, mit Speicher). JSON-Text;
     * "OLD" = Handy-App kennt das noch nicht, null = nicht erreichbar.
     */
    fun lyricsJson(id: Long, retry: Boolean): String? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { get(a, "/c/lyrics/$id" + (if (retry) "?retry=1" else ""), p, 20000) }
        catch (e: RuntimeException) { if (e.message == "HTTP 404") "OLD" else null }
        catch (e: Exception) { null }
    }

    private fun get(base: String, path: String, p: Phone, timeout: Int = 3000): String {
        val c = URL("http://$base$path").openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout + 2000
        headers(c, p)
        try {
            if (c.responseCode == 403) throw SecurityException("nicht gekoppelt")
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    private fun post(base: String, path: String, p: Phone, body: String, timeout: Int = 4000): Pair<Int, String> {
        val c = URL("http://$base$path").openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout + 2000
        headers(c, p)
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            return code to text
        } finally { c.disconnect() }
    }

    /** Für den Abgleich: GET/POST an das Handy mit den Kopplungs-Angaben. */
    fun httpGet(base: String, path: String, p: Phone, timeout: Int = 4000): String = get(base, path, p, timeout)
    fun httpPost(base: String, path: String, p: Phone, body: String, timeout: Int = 4000): Pair<Int, String> = post(base, path, p, body, timeout)

    /** Stand holen; findet dabei die passende Adresse (bekannt → gespeichert → Suche im Netz). */
    private fun fetchState(p: Phone): PState? {
        address?.let { a ->
            try { return PState.from(JSONObject(get(a, "/c/state", p))) } catch (e: SecurityException) { notPaired(p); return null } catch (e: Exception) { }
        }
        val candidates = (p.addrs.map { "$it:${p.port}" } + discover(p).map { it }).distinct()
        for (a in candidates) {
            try {
                val s = PState.from(JSONObject(get(a, "/c/state", p, timeout = if (isTailscale(a)) 5000 else 1500)))
                address = a
                return s
            } catch (e: SecurityException) { notPaired(p); return null } catch (e: Exception) { }
        }
        address = null
        return null
    }

    private fun notPaired(p: Phone) {
        scope.launch { status = "${p.name} kennt diesen PC nicht mehr – bitte neu koppeln" }
    }

    /** Neue Adressen des Handys merken (z. B. neue WLAN-IP oder Tailscale eingeschaltet). */
    private fun rememberAddrs(p: Phone, addrs: List<String>) {
        if (addrs.isEmpty()) return
        val merged = (addrs + p.addrs).distinct().take(8)
        if (merged != p.addrs) Prefs.upsertPhone(p.copy(addrs = merged))
    }

    /** Im lokalen Netz nach dem Handy rufen (UDP-Broadcast). Antwortet nur, wenn es diesen PC kennt. */
    private fun discover(p: Phone): List<String> {
        val found = ArrayList<String>()
        try {
            DatagramSocket().use { s ->
                s.broadcast = true
                s.soTimeout = 700
                val msg = "MUSIKPLAYER? ${Prefs.pcId}".toByteArray()
                for (b in broadcastAddresses()) {
                    try { s.send(DatagramPacket(msg, msg.size, b, UDP_PORT)) } catch (e: Exception) { }
                }
                val buf = ByteArray(512)
                val end = System.currentTimeMillis() + 1200
                while (System.currentTimeMillis() < end) {
                    try {
                        val pk = DatagramPacket(buf, buf.size)
                        s.receive(pk)
                        val o = JSONObject(String(pk.data, 0, pk.length, Charsets.UTF_8))
                        if (o.optString("id") == p.id) found.add("${pk.address.hostAddress}:${o.optInt("port", p.port)}")
                    } catch (e: java.net.SocketTimeoutException) { break } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) { }
        return found
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val out = ArrayList<InetAddress>()
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) ia.broadcast?.let { out.add(it) }
            }
        } catch (e: Exception) { }
        out.add(InetAddress.getByName("255.255.255.255"))
        return out.distinct()
    }

    fun isTailscale(hostPort: String): Boolean {
        val p = hostPort.substringBefore(':').split('.').mapNotNull { it.toIntOrNull() }
        return p.size == 4 && p[0] == 100 && p[1] in 64..127
    }

    // ---------- Befehle ----------

    /** Befehl ans Handy; der neue Stand kommt gleich mit zurück. */
    fun cmd(o: JSONObject) {
        if (Local.on) { Local.cmd(o); return }
        val p = phone() ?: return
        val a = address ?: run { message = "Handy nicht verbunden"; return }
        scope.launch {
            val res = withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, o.toString()) } catch (e: Exception) { null } }
            when {
                res == null -> message = "Handy antwortet nicht"
                res.first in 200..299 -> try { PState.from(JSONObject(res.second)).also { phoneState = it; follow(it) } } catch (e: Exception) { }
                else -> message = try { JSONObject(res.second).optString("error") } catch (e: Exception) { "Fehler ${res.first}" }
            }
        }
    }

    fun cmd(name: String): Unit = cmd(JSONObject().put("cmd", name))

    /** Lieder zu Handy-Playlists hinzufügen (und ggf. eine neue anlegen); danach die Bibliothek neu holen. */
    fun addToPlaylists(ids: List<Long>, pls: List<String>, newName: String?) {
        if (Local.on) { message = "Handy-Playlists gehen nur mit verbundenem Handy"; return }
        val p = phone() ?: return
        val a = address ?: run { message = "Handy nicht verbunden"; return }
        scope.launch {
            val o = JSONObject().put("cmd", "plAdd").put("ids", JSONArray(ids)).put("pls", JSONArray(pls)).put("new", newName ?: "")
            val res = withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, o.toString()) } catch (e: Exception) { null } }
            message = if (res != null && res.first in 200..299) "Zur Playlist hinzugefügt" else "Handy hat es nicht angenommen"
            loadLibrary()
        }
    }

    /** Eingebautes Syncthing am Handy: Kennung, Ordner, Port (null = nicht erreichbar/ältere App). */
    fun stInfo(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/st/info", p, 5000)) } catch (e: Exception) { null }
    }

    /** Syncthing am Handy einrichten (PC-Gerät + Ordner). Wartet, bis das Handy fertig ist. */
    fun stSetup(body: JSONObject): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { post(a, "/c/st/setup", p, body.toString(), 40000).let { (c, t) -> if (c in 200..299) JSONObject(t) else null } } catch (e: Exception) { null }
    }

    /** Adresse des Handys (ohne Port), für Syncthing. */
    fun phoneHost(): String? = address?.substringBefore(':')

    /**
     * Bearbeiten am PC – ausgeführt am Handy (gleiche Logik wie dort). Danach Bibliothek und Stand neu holen.
     * [op]: rename, artist, album, genres, block, unblock, fav, cover.
     */
    fun edit(op: String, ids: List<Long>, value: String = "", values: List<String>? = null, after: (() -> Unit)? = null) {
        if (Local.on) { message = "Bearbeiten geht nur mit verbundenem Handy"; return }
        val p = phone() ?: return
        val a = address ?: run { message = "Handy nicht verbunden"; return }
        scope.launch {
            val o = JSONObject().put("cmd", "edit").put("op", op).put("ids", JSONArray(ids)).put("value", value)
            if (values != null) o.put("values", JSONArray(values))
            val res = withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, o.toString(), 15000) } catch (e: Exception) { null } }
            message = when {
                res == null -> "Handy nicht erreichbar"
                res.first !in 200..299 -> try { JSONObject(res.second).optString("error").ifBlank { "Hat nicht geklappt" } } catch (e: Exception) { "Hat nicht geklappt" }
                else -> "Erledigt"
            }
            loadLibrary()
            after?.invoke()
        }
    }

    /** Cover-Suche über das Handy (gleiche Quellen, ohne Karaoke). (Vorschau, groß, Beschriftung). */
    fun coverSearch(q: String): List<Triple<String, String, String>> {
        val p = phone() ?: return emptyList()
        val a = address ?: return emptyList()
        return try {
            val arr = JSONArray(get(a, "/c/covers?q=" + java.net.URLEncoder.encode(q, "UTF-8"), p, 30000))
            List(arr.length()) { arr.getJSONObject(it).let { o -> Triple(o.optString("thumb"), o.optString("full"), o.optString("label")) } }
        } catch (e: Exception) { emptyList() }
    }

    /** Songradio auf dem Handy starten (dieses Lied + ähnliche). */
    /** Aktionsmenü wie am Handy (ausgeführt dort): next, queue, fav, aradio, sleep, sleepOff, fade, fadeOff. */
    fun act(a: String, ids: List<Long> = emptyList(), extra: JSONObject.() -> Unit = {}) {
        val o = JSONObject().put("cmd", "act").put("a", a).put("ids", JSONArray(ids)).apply(extra)
        if (Local.on) { Local.cmd(o); return }
        val p = phone() ?: return
        val addr = address ?: run { message = "Handy nicht verbunden"; return }
        scope.launch {
            val res = withContext(Dispatchers.IO) { try { post(addr, "/c/cmd", p, o.toString(), 8000) } catch (e: Exception) { null } }
            message = when {
                res == null -> "Handy nicht erreichbar"
                res.first !in 200..299 -> try { JSONObject(res.second).optString("error").ifBlank { "Hat nicht geklappt" } } catch (e: Exception) { "Hat nicht geklappt" }
                a == "next" -> "Als Nächstes eingereiht"
                a == "queue" -> "Zur Warteschlange hinzugefügt"
                a == "aradio" -> "Interpreten-Radio"
                else -> message
            }
            if (a == "fav" || a.startsWith("pl")) loadLibrary()
        }
    }

    fun radio(id: Long): Unit = cmd(JSONObject().put("cmd", "radio").put("id", id))

    /**
     * PC wird beendet (Fenster zu, Windows fährt herunter): Liegt die Ausgabe hier, gibt der PC sie ans Handy zurück
     * (pausiert). Kurz warten, aber nie lange blockieren.
     */
    fun goodbye() {
        if (!outputIsPc) return
        val p = phone() ?: return
        val a = address ?: return
        try { post(a, "/c/cmd", p, JSONObject().put("cmd", "bye").toString(), timeout = 1200) } catch (e: Exception) { }
    }

    fun togglePlay(): Unit = cmd("toggle")
    fun next(): Unit = cmd("next")
    fun prev(): Unit = cmd("prev")
    fun shuffle(): Unit = cmd("shuffle")
    fun repeat(): Unit = cmd("repeat")
    /** Vorschlag gefällt nicht: kommt nach dieser Liste seltener, gleich weiter. */
    fun dislike(): Unit = cmd("dislike")
    /** Vorschlag in die Playlist, aus der er kam (nochmal = wieder raus). */
    fun autoAdd(): Unit = cmd("autoAdd")
    fun seek(ms: Long) {
        if (outputIsPc) engine.seek(ms)
        cmd(JSONObject().put("cmd", "seek").put("ms", ms))
    }
    fun jump(offset: Int): Unit = cmd(JSONObject().put("cmd", "jump").put("i", offset))
    fun playList(ids: List<Long>, index: Int, ctx: String = ""): Unit = cmd(JSONObject().put("cmd", "playList").put("ids", JSONArray(ids)).put("index", index).put("ctx", ctx))

    /** Pegel fürs Equalizer-Symbol: spielt der PC, direkt aus der Wiedergabe; spielt das Handy, die vorab ausgewerteten Pegel des Liedes. */
    fun levels(): Pair<Float, Float>? {
        val s = state ?: return null
        if (!s.playing) return null
        return if (outputIsPc) engine.lowLevel to engine.highLevel else LevelMap.at(s.track?.id, displayPos())
    }
    /** Herz für das laufende Lied an/aus (wie am Handy). */
    fun toggleFavorite(): Unit = cmd("fav")
    fun outputToPc(): Unit = cmd(JSONObject().put("cmd", "out").put("to", "pc"))
    fun outputToPhone(): Unit = cmd(JSONObject().put("cmd", "out").put("to", "phone"))

    // ---------- Lautstärke: eine für Handy und PC (wie bei Spotify) ----------

    /** Zuletzt hier eingestellte Lautstärke, solange das Handy sie noch nicht bestätigt hat. */
    var localVolume by mutableStateOf<Float?>(null)
        private set
    private var volAt = 0L
    private var volJob: kotlinx.coroutines.Job? = null

    /** Lautstärke der aktuellen Ausgabe (Handy oder dieser PC) für die Anzeige. */
    fun volume(): Float = localVolume ?: state?.vol?.takeIf { it >= 0f } ?: Prefs.volume

    /**
     * Regler am PC: stellt die Lautstärke der aktuellen Ausgabe – spielt das Handy, dessen Medienlautstärke,
     * spielt der PC, seine eigene. Das Handy merkt sie sich, so gilt dieselbe Lautstärke auf beiden Seiten.
     */
    fun setVolume(v: Float) {
        val x = v.coerceIn(0f, 1f)
        if (Local.on) { localVolume = null; engine.volume = x; Prefs.volume = x; Local.volumeChanged(); Prefs.save(); return }
        localVolume = x; volAt = System.currentTimeMillis()
        if (outputIsPc || state?.vol == null || (state?.vol ?: -1f) < 0f) engine.volume = x
        Prefs.volume = x
        // höchstens alle 150 ms ans Handy schicken, der letzte Wert gewinnt
        if (volJob?.isActive == true) return
        volJob = scope.launch {
            delay(150)
            val send = localVolume ?: return@launch
            val p = phone() ?: return@launch
            val a = address ?: return@launch
            withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, JSONObject().put("cmd", "volume").put("v", send.toDouble()).toString(), 2500) } catch (e: Exception) { null } }
            Prefs.save()
        }
    }

    fun loadLibrary() {
        if (Local.on) { Local.reload(); return }
        val p = phone() ?: return
        val a = address ?: return
        libraryLoading = true
        scope.launch {
            val lib = withContext(Dispatchers.IO) {
                try {
                    val o = JSONObject(get(a, "/c/library", p, timeout = 8000))
                    val t = o.optJSONArray("tracks") ?: JSONArray()
                    val pl = o.optJSONArray("playlists") ?: JSONArray()
                    RLibrary(
                        List(t.length()) { RTrack.from(t.getJSONObject(it)) },
                        List(pl.length()) { i ->
                            val x = pl.getJSONObject(i); val ids = x.optJSONArray("t") ?: JSONArray()
                            RPlaylist(x.optString("id"), x.optString("n"), x.optBoolean("au"), x.optBoolean("fav"), List(ids.length()) { ids.optLong(it) },
                                x.optBoolean("pin"), x.optLong("cs"), x.optInt("use", i))
                        }
                    )
                } catch (e: Exception) { null }
            }
            libraryLoading = false
            if (lib != null) { phoneLibrary = lib; LocalPlays.learn(lib); LocalPlays.upload() }
        }
    }

    fun fileUrl(id: Long): String? = authUrl("/c/file/$id")
    /** Eigenes Bild einer Playlist (vom Handy). */
    fun playlistCoverUrl(id: String, stamp: Long): String? = authUrl("/c/plcover/" + java.net.URLEncoder.encode(id, "UTF-8"))?.let { "$it&v=$stamp" }
    fun coverUrl(id: Long, size: Int): String? = authUrl("/c/cover/$id")?.let { "$it&s=$size" }

    private fun authUrl(path: String): String? {
        val p = phone() ?: return null
        val a = address ?: return null
        return "http://$a$path?d=${URLEncoder.encode(Prefs.pcId, "UTF-8")}&k=${URLEncoder.encode(p.key, "UTF-8")}"
    }

    // ---------- Ausgabe auf diesem PC ----------

    private var loadedSeq = -1L
    private var loadedTrack = -1L
    private var endedSent = -1L

    /** Dem Stand des Handys folgen: Liegt die Ausgabe hier, das aktuelle Lied an der richtigen Stelle spielen. */
    private var seenLibV = -1L

    private fun follow(s: PState) {
        // Handy hat seine Bibliothek neu eingelesen (neue Lieder, umbenannt …): hier auch neu holen
        if (s.libV >= 0 && s.libV != seenLibV) { val first = seenLibV < 0; seenLibV = s.libV; if (!first && !libraryLoading) loadLibrary() }
        // ohne Handy bzw. Versionen unverträglich: der PC spielt selbst – nicht dazwischenfunken
        if (Local.on) return
        if (System.currentTimeMillis() - volAt > 1500) localVolume = null
        val t = s.track
        // Versionen passen nicht (und kein „Trotzdem nutzen“): hier nichts abspielen
        if (s.out != Prefs.pcId || t == null || versionMismatch() != null) {
            if (engine.active) engine.stop()
            loadedSeq = -1; loadedTrack = -1
            return
        }
        if (s.seq != loadedSeq || !engine.active && endedSent != s.seq) {
            if (t.id == loadedTrack && engine.active) engine.seek(s.pos)
            else {
                val url = fileUrl(t.id) ?: return
                engine.load(url, s.pos, s.clipE, s.playing, s.seq)
            }
            loadedSeq = s.seq; loadedTrack = t.id
        }
        if (engine.paused == s.playing) engine.setPaused(!s.playing)
        // Lautstärke vom Handy übernehmen (z. B. Lautstärketasten am Handy), außer ich habe gerade selbst geregelt
        if (System.currentTimeMillis() - volAt > 1500) {
            localVolume = null
            if (s.vol >= 0f) engine.volume = s.vol
        }
        // Sleep-Timer / Ausklingen vom Handy: hier genauso leiser werden
        engine.fade = (s.fadePct / 100f).coerceIn(0f, 1f)
    }

    private fun onTrackEnded(tok: Long) {
        if (tok != loadedSeq || endedSent == tok) return
        endedSent = tok
        val p = phone() ?: return
        val a = address ?: return
        scope.launch(Dispatchers.IO) { try { post(a, "/c/report", p, JSONObject().put("seq", tok).put("ended", true).toString()) } catch (e: Exception) { } }
    }

    /** Jede Sekunde die eigene Position melden, solange hier ausgegeben wird. */
    private suspend fun reportLoop() {
        while (true) {
            delay(1000)
            if (Local.on || !outputIsPc || !engine.active) continue
            val p = phone() ?: continue
            val a = address ?: continue
            val body = JSONObject().put("seq", loadedSeq).put("pos", engine.positionMs).put("playing", !engine.paused).toString()
            withContext(Dispatchers.IO) { try { post(a, "/c/report", p, body, timeout = 2500) } catch (e: Exception) { } }
            engine.error?.let { message = "Abspielen fehlgeschlagen: $it" }
        }
    }

    /** Eigene IPv4-Adressen für den QR-Code (WLAN/LAN zuerst, Tailscale danach, ohne 169.254.*). */
    fun myAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { it.hostAddress } }
            .filter { !it.startsWith("169.254.") }
            .sortedBy { ip ->
                when {
                    ip.startsWith("192.168.") -> 0
                    ip.startsWith("10.") -> 1
                    ip.startsWith("172.") -> 2
                    isTailscale(ip) -> 4
                    else -> 3
                }
            }
    } catch (e: Exception) { emptyList() }
}
