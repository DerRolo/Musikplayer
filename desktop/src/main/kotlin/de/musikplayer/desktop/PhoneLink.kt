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
    val genresManual: Boolean = false,
    /** Pfad im gemeinsamen Ordner (Handy: „rp“, PC: Pfad im Musikordner) – damit finden beide Seiten dasselbe Lied. */
    val rel: String = "",
    /** Weitere Alben, in denen das Lied ebenfalls steht (am PC gesetzt). */
    val moreAlbums: List<String> = emptyList()
) {
    companion object {
        fun from(o: JSONObject) = RTrack(
            o.optLong("id"), o.optString("t"), o.optString("a"), o.optString("al"), o.optLong("d"), o.optInt("p"), o.optLong("ad"), o.optString("g"),
            o.optString("f"), o.optLong("s"),
            o.optString("pr").ifEmpty { null }, o.optBoolean("pu"), o.optBoolean("pt"), o.optBoolean("fav"),
            o.optJSONArray("gl")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(), o.optBoolean("gm"), o.optString("rp")
        )
    }
}

data class RPlaylist(
    val id: String, val name: String, val audio: Boolean, val favorites: Boolean, val trackIds: List<Long>,
    /** wie am Handy: fixiert, eigenes Bild (0 = keins), Rang nach Nutzung (0 = meistgehört). */
    val pinned: Boolean = false, val coverStamp: Long = 0L, val useRank: Int = 0,
    /** Gleiche Playlist am Handy (über die Kennung in der Datei) – für ihr eigenes Bild. */
    val phoneId: String = "",
    /** Zuletzt gehört (ms, 0 = nie) – am PC oder am Smartphone, das Neuere zählt. */
    val lastPlayed: Long = 0L,
    /** Zuletzt Lieder hinzugefügt (ms) – Reihenfolge im „Hinzufügen“-Dialog wie am Smartphone. */
    val lastAdded: Long = 0L,
    /** Kennung aus der Playlist-Datei (#MUSIKPLAYER-ID), leer ohne Datei/Kennung. */
    val markId: String = "",
    /** Hersteller (z. B. „Electronic Arts“): leer = eigene Playlist; sonst nur in der Suche, bis man sie mit „+“ in die eigenen Playlists holt. */
    val owner: String = "",
    /** Hersteller-Playlist, die du mit „+“ in deine Playlists übernommen hast (dieselbe Playlist, keine Kopie). */
    val saved: Boolean = false
)

/** [tracks] = Musik (Bibliothek), [books] = Dateien, die Hörbuch sind – nur in den Hörbüchern zu sehen, aber über [byId] auflösbar. */
data class RLibrary(val tracks: List<RTrack>, val playlists: List<RPlaylist>, val books: List<RTrack> = emptyList()) {
    val byId: Map<Long, RTrack> by lazy { (tracks + books).associateBy { it.id } }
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
    val libV: Long = -1L,
    /** Schalter „Automatisch synchronisieren“ des Smartphones (fehlt bei älterer App = an). */
    val autoSync: Boolean = true,
    /** Am Handy läuft gerade nur eine Hörprobe (Duplikate, Stille, Aufräumen): nicht übernehmen, nicht mitspielen. */
    val prev: Boolean = false,
    /** Wie viele der folgenden Lieder von Hand eingereiht sind (Warteschlange). */
    val qn: Int = 0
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
                o.optString("ctx"), o.optString("ctxN"), o.optLong("libV", -1L), o.optBoolean("asy", true), o.optBoolean("prev"), o.optInt("qn")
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

    /**
     * Stand der Wiedergabe: normalerweise der eigene des PCs ([Local]). Nur wenn das Handy hier ausgibt oder der PC das Handy
     * steuert ([Local.remote]), der des Handys – mit den Liedern dieses PCs (gleicher Pfad), damit Cover, Herz, Bearbeiten passen.
     */
    private var phoneState by mutableStateOf<PState?>(null)
    val state: PState? get() = if (Local.on) Local.state else phoneState?.let { mapped(it) }
    /** Stand des Handys, wie er kam (Handy-Nummern). */
    val phoneRaw: PState? get() = phoneState
    /** Das Handy gibt gerade auf diesem PC aus. */
    val phoneCasting: Boolean get() = connected && phoneState?.out == Prefs.pcId

    private var mappedFrom: PState? = null
    private var mappedLib: RLibrary? = null
    private var mappedRes: PState? = null
    private fun mapped(s: PState): PState {
        val lib = Local.library
        if (s === mappedFrom && lib === mappedLib) mappedRes?.let { return it }
        fun m(r: RTrack): RTrack = Local.pcIdOf(r.id)?.let { lib?.byId?.get(it) } ?: r
        // Herz des laufenden Liedes: wie am Smartphone (es führt die Lieblingssongs)
        val res = s.copy(track = s.track?.let { m(it).copy(fav = s.fav) }, queue = s.queue.map { m(it) })
        mappedFrom = s; mappedLib = lib; mappedRes = res
        return res
    }
    private var connectedState by mutableStateOf(false)
    var connected: Boolean
        get() = connectedState
        private set(v) {
            if (v != connectedState) AppLog.i("Verbindung", if (v) "Smartphone verbunden: ${phone()?.name.orEmpty()} ${address.orEmpty()}" else "Smartphone getrennt")
            connectedState = v
        }
    /** Adresse, unter der das Handy zuletzt antwortete (z. B. „192.168.178.31:47820“). */
    var address by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Suche Smartphone …")
        private set
    /** Name des verbundenen Smartphones (wie in „Meine Geräte“), null = noch keines. */
    var phoneName by mutableStateOf<String?>(null)
        private set
    /** Bibliothek des Handys – nur noch als Zusatz (Namensvorschläge, erkannte Genres, Höranzahl, Playlist-Bilder). */
    var phoneLib by mutableStateOf<RLibrary?>(null)
        private set
    /** Bibliothek der App: immer die eigene des PCs. */
    val library: RLibrary? get() = Local.library
    /** Die PC-App kann immer etwas zeigen und abspielen – auch ganz ohne Handy. */
    val ready: Boolean get() = true
    var libraryLoading by mutableStateOf(false)
        private set
    private var messageState by mutableStateOf<String?>(null)
    /** Kurze Meldung (schwebende Einblendung; steht auch im Protokoll). Eine neue Meldung ohne Knöpfe nimmt die alten Knöpfe weg. */
    var message: String?
        get() = messageState
        set(v) { if (v != null && v != messageState) AppLog.i("Meldung", v); messageState = v; messageActions = emptyList() }
    /** Knöpfe zur aktuellen Meldung (Beschriftung → Aktion). */
    var messageActions by mutableStateOf<List<Pair<String, () -> Unit>>>(emptyList())
        private set
    /** „Zu Lieblingssongs hinzugefügt“ / „… entfernt“ mit „Öffnen“ (Lieblingssongs zeigen) und „Rückgängig“. */
    fun favToast(added: Boolean, undo: () -> Unit) {
        toast(
            if (added) "Zu Lieblingssongs hinzugefügt" else "Aus Lieblingssongs entfernt",
            "Öffnen" to { library?.playlists?.firstOrNull { it.favorites }?.let { p -> Nav.page = Page.Playlists; Nav.playerOpen = false; Nav.playlist = p.id }; Unit },
            "Rückgängig" to undo
        )
    }

    /** Meldung mit Knöpfen, z. B. „Zu Lieblingssongs hinzugefügt“ · Öffnen · Rückgängig. */
    fun toast(text: String, vararg actions: Pair<String, () -> Unit>) { message = text; messageActions = actions.toList() }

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
    /** Zeitpunkt (PC-Uhr) der letzten Antwort des Smartphones. */
    private var lastContact = 0L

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
        address = null; phoneState = null; connected = false; phoneLib = null; failures = 0; lastContact = 0L; Local.controlPhone = false; contactDone = false; contactTries = 0; phoneVolSeen = -1f; prevPhonePlaying = null; prevPcPlaying = null
        engine.stop(); loadedSeq = -1; loadedTrack = -1
        status = "Suche Smartphone …"
    }

    // ---------- Abfragen ----------

    private suspend fun pollLoop() {
        while (true) {
            val p = phone()
            if (p == null) { status = "Noch kein Smartphone gekoppelt"; connected = false; delay(1000); continue }
            val res = withContext(Dispatchers.IO) { fetchState(p) }
            if (res != null && !res.ready) {
                // Das Smartphone antwortet, ist aber noch nicht bereit (Player startet oder App gerade ausgelastet):
                // Verbindung besteht, der letzte vollständige Stand bleibt gültig. Ein leerer Stand ist keine Aussage über Wiedergabe oder Version.
                failures = 0
                lastContact = System.currentTimeMillis()
                connected = true
                status = if (viaTailscale) "Verbunden mit ${p.name} über Tailscale (unterwegs)" else "Verbunden mit ${p.name}"
            } else if (res != null) {
                failures = 0
                lastContact = System.currentTimeMillis()
                connected = true
                phoneName = p.name
                status = if (viaTailscale) "Verbunden mit ${p.name} über Tailscale (unterwegs)" else "Verbunden mit ${p.name}"
                phoneState = res
                SyncAuto.peerChanged(res.autoSync)
                rememberAddrs(p, res.addrs)
                follow(res)
                if (phoneLib == null && !libraryLoading) loadPhoneLibrary()
            } else {
                failures++
                // Ein einzelner fehlgeschlagener Abruf ist kein Verbindungsverlust: erst nach mehreren Fehlversuchen UND 15 s ohne Antwort
                if (failures >= 3 && System.currentTimeMillis() - lastContact > 15_000) {
                    // Lief gerade die Wiedergabe des Smartphones (hier ausgegeben oder vom PC gesteuert): der PC übernimmt
                    // Warteschlange und Stelle und spielt selbst weiter. Spielte der PC ohnehin selbst, ändert sich nichts.
                    val wasConnected = connected
                    val wasRemote = Local.remote
                    val ps = phoneState
                    val pos = engine.positionMs; val wasActive = engine.active
                    connected = false
                    prevPhonePlaying = null; prevPcPlaying = null; contactDone = false; contactTries = 0; phoneVolSeen = -1f
                    Local.controlPhone = false
                    if (wasConnected && wasRemote) Local.adopt(ps, pos, wasActive)
                    status = "${p.name} nicht erreichbar – ist „Für meine Geräte erreichbar“ an und das Gerät im selben Netz" +
                        (if (p.addrs.any { isTailscale(it) }) " oder Tailscale auf beiden an?" else "? Für unterwegs: Tailscale (siehe Optionen).")
                    if (!Local.owns && loadedSeq >= 0) { engine.stop(); loadedSeq = -1; loadedTrack = -1 }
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
        c.setRequestProperty("X-Auto", if (Prefs.autoSync) "1" else "0")
    }

    /**
     * Unterschiedliche Versionen von Handy und PC? Dann (Handy, PC) – die PC-App sperrt dann Wiedergabe und Abgleich,
     * bis beide gleich sind oder „Trotzdem nutzen“ gewählt wurde (hier oder am Handy, nur für genau dieses Paar).
     */
    /**
     * Synchronisation gesperrt, solange Handy und PC verschiedene App-Versionen haben (null = erlaubt). Verbinden, Musik hören und
     * Steuern gehen weiter; Sync, Syncthing und Abgleich ruhen auf beiden Seiten. „Trotzdem nutzen“ gilt hierfür bewusst nicht.
     */
    fun syncBlock(): String? {
        val s = phoneState ?: return null
        if (!connected || s.ver == BuildInfo.VERSION) return null
        return "Version nicht aktuell (Smartphone ${s.ver.ifEmpty { "alt" }}, PC ${BuildInfo.VERSION}) – Synchronisation nicht möglich. Erst beide aktualisieren."
    }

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

    /** Protokoll des Smartphones (für „Protokoll speichern“ am PC). */
    fun phoneLog(): String? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/log", p, 15000)).optString("log") } catch (e: Exception) { AppLog.w("Verbindung", "Smartphone-Protokoll nicht abrufbar", e); null }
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

    /** Befehl an die Wiedergabe: der PC selbst ([Local]) oder – wenn gerade das Handy gilt – ans Handy (Nummern umgerechnet). */
    fun cmd(o: JSONObject) {
        Previews.onCommand(o.optString("cmd"))
        if (Local.on) { Local.cmd(o); return }
        // Liedwechsel: bis das Handy das neue Lied meldet, das alte hier nicht wieder anlaufen lassen (sonst „Nachlauf“ ~1 s)
        if (o.optString("cmd") in SWITCH) { holdSeq = loadedSeq; holdUntil = System.currentTimeMillis() + 3000 }
        // Herz beim laufenden Lied: das Smartphone entscheidet (es führt die Lieblingssongs und zeigt das Herz) –
        // seine Playlist-Datei kommt danach per Syncthing auch hierher
        if (o.optString("cmd") == "fav") {
            val was = phoneState?.fav == true
            phoneCmd(toPhone(o))
            favToast(!was) { phoneCmd(JSONObject().put("cmd", "fav")) }
            return
        }
        val x = toPhone(o)
        // Lieder, die es nur am PC gibt (Handy hat sie nicht): hier am PC spielen – wer zuletzt drückt, gilt
        val wanted = o.optJSONArray("ids")?.length() ?: 0
        if (wanted > 0 && (x.optJSONArray("ids")?.length() ?: 0) == 0 && !phoneCasting) {
            if (phoneState?.playing == true) phoneCmd(JSONObject().put("cmd", "pause"))
            Local.controlPhone = false
            Local.cmd(o); return
        }
        phoneCmd(x)
    }

    /** PC-Nummern in Handy-Nummern umrechnen (gleicher Pfad im Sync-Ordner); Lieder, die das Handy nicht hat, fallen weg. */
    private fun toPhone(o: JSONObject): JSONObject {
        val x = JSONObject(o.toString())
        fun one(id: Long): Long? = Local.phoneIdOf(id) ?: id.takeIf { PcLibrary.byId(id) == null }
        o.optJSONArray("ids")?.let { a -> x.put("ids", JSONArray(List(a.length()) { a.optLong(it) }.mapNotNull { one(it) })) }
        if (o.has("id")) one(o.optLong("id"))?.let { x.put("id", it) }
        return x
    }

    /** Befehle der Reihe nach ans Handy (z. B. Liste übergeben, dann an die Stelle springen). */
    fun phoneCmds(list: List<JSONObject>) {
        val p = phone() ?: return
        val a = address ?: run { message = "Smartphone nicht verbunden"; return }
        scope.launch {
            for (o in list) {
                val res = withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, o.toString()) } catch (e: Exception) { null } }
                if (res == null || res.first !in 200..299) {
                    message = if (res == null) "Smartphone antwortet nicht" else try { JSONObject(res.second).optString("error") } catch (e: Exception) { "Fehler ${res.first}" }
                    break
                }
                try { PState.from(JSONObject(res.second)).takeIf { it.ready }?.also { phoneState = it; follow(it) } } catch (e: Exception) { }
            }
        }
    }

    /** Befehl direkt ans Handy (Handy-Nummern). */
    fun phoneCmd(o: JSONObject) {
        val p = phone() ?: return
        val a = address ?: run { message = "Smartphone nicht verbunden"; return }
        scope.launch {
            val res = withContext(Dispatchers.IO) { try { post(a, "/c/cmd", p, o.toString()) } catch (e: Exception) { null } }
            when {
                res == null -> message = "Smartphone antwortet nicht"
                res.first in 200..299 -> try { PState.from(JSONObject(res.second)).takeIf { it.ready }?.also { phoneState = it; follow(it) } } catch (e: Exception) { }
                else -> message = try { JSONObject(res.second).optString("error") } catch (e: Exception) { "Fehler ${res.first}" }
            }
        }
    }

    fun cmd(name: String): Unit = cmd(JSONObject().put("cmd", name))

    /** Lieder zu Playlists hinzufügen (und ggf. eine neue anlegen) – Playlist-Dateien am PC, Syncthing bringt sie aufs Handy. */
    fun addToPlaylists(ids: List<Long>, pls: List<String>, newName: String?) {
        Local.cmd(JSONObject().put("cmd", "act").put("a", "plSet").put("ids", JSONArray(ids)).put("add", JSONArray(pls)).put("rem", JSONArray()).put("new", newName ?: ""))
    }

    /** Eingebautes Syncthing am Handy: Kennung, Ordner, Port (null = nicht erreichbar/ältere App). */
    fun stInfo(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/st/info", p, 5000)) } catch (e: Exception) { null }
    }

    /** Hat das Handy Änderungen seit dem letzten Sync? ({changed, sig}; null = nicht erreichbar/ältere App). */
    fun syncAvail(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/sync/avail", p, 8000)) } catch (e: Exception) { null }
    }

    /** Was das Handy gerade tut: {prep, state, need} (null = nicht erreichbar). */
    /** Gesamtübersicht des Smartphones (Hintergrundaufgaben); null = nicht erreichbar. */
    fun overview(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/overview", p, 15000)) } catch (e: Exception) { null }
    }

    /** Liste des Smartphones für den Bibliotheksvergleich (kann bei großen Ordnern ein paar Sekunden dauern). */
    fun libCheck(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/libcheck", p, 30000)) } catch (e: Exception) { null }
    }

    fun syncStatus(): JSONObject? {
        val p = phone() ?: return null
        val a = address ?: return null
        return try { JSONObject(get(a, "/c/sync/status", p, 5000)) } catch (e: Exception) { null }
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
     * Bearbeiten direkt am PC (ohne Handy): Dateiname am PC ändern, alles andere in den gemeinsamen Daten im Sync-Ordner –
     * das Handy übernimmt es von dort. [op]: rename, artist, album, genres, block, unblock, fav, cover.
     */
    fun edit(op: String, ids: List<Long>, value: String = "", values: List<String>? = null, after: (() -> Unit)? = null) {
        Local.edit(op, ids, value, values)
        after?.invoke()
    }

    /** Cover-Suche am PC selbst (iTunes, Deezer, MusicBrainz – wie am Handy). (Vorschau, groß, Beschriftung). */
    fun coverSearch(q: String): List<Triple<String, String, String>> = PcCovers.search(q)

    /**
     * Aktionsmenü wie am Handy: next, queue, aradio, sleep, sleepOff, fade, fadeOff – an die Wiedergabe, die gerade gilt.
     * Herz und Playlists (fav, pl…) sind immer die Dateien am PC; „remap“ geht immer ans Handy.
     */
    fun act(a: String, ids: List<Long> = emptyList(), extra: JSONObject.() -> Unit = {}) {
        val o = JSONObject().put("cmd", "act").put("a", a).put("ids", JSONArray(ids)).apply(extra)
        val local = a == "fav" || a.startsWith("pl")
        // „remap“ und „fastsync“ gehen immer ans Handy
        val toPhoneOnly = a == "remap" || a == "plCover" || a == "bookRestart" || a == "fastsync" || a == "syncnow" || a == "syncask" || a == "syncyes" || a == "syncno"
        if (!toPhoneOnly && (Local.on || local)) { Local.cmd(o); return }
        val p = phone() ?: return
        val addr = address ?: run { if (!toPhoneOnly) message = "Smartphone nicht verbunden"; return }
        val send = toPhone(o)
        scope.launch {
            val res = withContext(Dispatchers.IO) { try { post(addr, "/c/cmd", p, send.toString(), 8000) } catch (e: Exception) { null } }
            message = when {
                res == null -> "Smartphone nicht erreichbar"
                res.first !in 200..299 -> try { JSONObject(res.second).optString("error").ifBlank { "Hat nicht geklappt" } } catch (e: Exception) { "Hat nicht geklappt" }
                a == "next" -> "Als Nächstes eingereiht"
                a == "queue" -> "Zur Warteschlange hinzugefügt"
                a == "aradio" -> "Interpreten-Radio"
                else -> message
            }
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

    /** Nichts im Player: Play spielt ein zufälliges Lied aus der ganzen Bibliothek (Rest der Liste ebenfalls gemischt). */
    fun togglePlay() {
        if (state?.track == null) {
            val all = library?.tracks.orEmpty()
            if (all.isNotEmpty()) { playList(all.shuffled().take(1000).map { it.id }, 0, ""); return }
        }
        cmd("toggle")
    }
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
    fun playList(ids: List<Long>, index: Int, ctx: String = "", sh: Boolean? = null): Unit =
        cmd(JSONObject().put("cmd", "playList").put("ids", JSONArray(ids)).put("index", index).put("ctx", ctx).also { if (sh != null) it.put("sh", sh) })

    /** Pegel fürs Equalizer-Symbol: spielt der PC, direkt aus der Wiedergabe; spielt das Handy, die vorab ausgewerteten Pegel des Liedes. */
    fun levels(): Pair<Float, Float>? {
        val s = state ?: return null
        if (!s.playing) return null
        return if (outputIsPc) engine.lowLevel to engine.highLevel else LevelMap.at(s.track?.id, displayPos())
    }
    /** Herz für das laufende Lied an/aus (wie am Handy). */
    fun toggleFavorite(): Unit = cmd("fav")
    /** Ausgabe „Dieser PC“: steuert der PC gerade das Handy, holt er die Musik hierher (gleiche Stelle) und spielt selbst. */
    fun outputToPc() {
        if (Local.on || phoneCasting) return
        Local.takeFromPhone()
    }

    /** Ausgabe „Handy“: der PC gibt seine Warteschlange ans Handy und steuert es; gibt das Handy hier aus, geht es zurück aufs Handy. */
    fun outputToPhone() {
        if (!connected) { message = "Smartphone nicht verbunden"; return }
        if (phoneCasting) { Local.controlPhone = true; phoneCmd(JSONObject().put("cmd", "out").put("to", "phone")); return }
        if (Local.on) Local.pushToPhone()
    }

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
        if (outputIsPc || state?.vol == null || (state?.vol ?: -1f) < 0f) { engine.volume = x; Prefs.volume = x }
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

    /** Bibliothek neu einlesen: eigener Musikordner (und – wenn verbunden – die Zusatzangaben vom Handy). */
    fun loadLibrary() {
        Local.reload()
        loadPhoneLibrary()
    }

    private fun loadPhoneLibrary() {
        val p = phone() ?: return
        val a = address ?: return
        libraryLoading = true
        loadProfile()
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
                                x.optBoolean("pin"), x.optLong("cs"), x.optInt("use", i), lastPlayed = x.optLong("lp"), lastAdded = x.optLong("la"),
                                owner = x.optString("ow"), saved = x.optBoolean("sv"))
                        },
                        (o.optJSONArray("books") ?: JSONArray()).let { b -> List(b.length()) { RTrack.from(b.getJSONObject(it)) } }
                    )
                } catch (e: Exception) { null }
            }
            libraryLoading = false
            if (lib != null) { phoneLib = lib; LocalPlays.learn(lib); PhoneExtras.learn(lib); LocalPlays.upload() }
        }
    }

    /** Profil des Handys (Name, Bild) – oben rechts am PC. */
    var profileName by androidx.compose.runtime.mutableStateOf("")
    var profileStamp by androidx.compose.runtime.mutableStateOf(0L)
    fun profilePicUrl(): String? = if (profileStamp > 0L && connected) authUrl("/c/profilepic")?.let { "$it&v=$profileStamp" } else null
    private fun loadProfile() {
        val p = phone() ?: return
        val a = address ?: return
        scope.launch {
            val o = withContext(Dispatchers.IO) { try { JSONObject(get(a, "/c/profile", p, timeout = 4000)) } catch (e: Exception) { null } }
            if (o != null) { profileName = o.optString("name"); profileStamp = o.optLong("stamp") }
        }
    }

    fun fileUrl(id: Long): String? = authUrl("/c/file/$id")
    /** Eigenes Bild einer Playlist (vom Handy). */
    fun playlistCoverUrl(id: String, stamp: Long): String? = authUrl("/c/plcover/" + java.net.URLEncoder.encode(id, "UTF-8"))?.let { "$it&v=$stamp" }
    fun coverUrl(id: Long, size: Int): String? = authUrl("/c/cover/$id")?.let { "$it&s=$size" }

    fun videoUrl(kind: String, id: Long): String? = authUrl("/c/$kind/$id")

    private fun authUrl(path: String): String? {
        val p = phone() ?: return null
        val a = address ?: return null
        return "http://$a$path?d=${URLEncoder.encode(Prefs.pcId, "UTF-8")}&k=${URLEncoder.encode(p.key, "UTF-8")}"
    }

    // ---------- Ausgabe auf diesem PC ----------

    private var loadedSeq = -1L
    /** Nach einem Liedwechsel-Befehl: dieses alte Lied (seq) nicht fortsetzen, bis das neue gemeldet wird (höchstens 3 s). */
    @Volatile private var holdSeq = -2L
    @Volatile private var holdUntil = 0L
    private val SWITCH = setOf("playList", "next", "prev", "jump", "radio", "dislike")
    private var loadedTrack = -1L
    private var endedSent = -1L

    /** Dem Stand des Handys folgen: Liegt die Ausgabe hier, das aktuelle Lied an der richtigen Stelle spielen. */
    private var seenLibV = -1L

    /** Wer hat zuletzt gestartet? Für „nur ein Player“: Spielen beide, gewinnt der, der zuletzt auf Abspielen gedrückt hat. */
    private var prevPhonePlaying: Boolean? = null
    private var prevPcPlaying: Boolean? = null

    /** Erster Abgleich nach dem Verbinden schon gemacht? (Beim Verlust der Verbindung zurückgesetzt.) */
    private var contactDone = false
    private var contactTries = 0
    /** Wie oft hintereinander lief hier Ton, den niemand erwartet (verwaiste Wiedergabe)? */
    private var ghost = 0
    private var lastPhoneStart = 0L
    private var lastPcStart = 0L

    /**
     * Ein Player, solange beide verbunden sind – wer zuletzt startet, gilt:
     * - Beim Verbinden: spielt das Handy (selbst), zeigt und steuert der PC es und pausiert seine eigene Musik; spielt nur der PC,
     *   übernimmt das Handy still seinen Stand (Ausgabe bleibt der PC, Mini-Player am Handy sofort da).
     * - Danach: Startet das Handy, pausiert der PC und zeigt das Handy. Startet der PC, pausiert das Handy.
     * - Läuft hier Ton, den weder der PC noch das Handy erwartet, wird er angehalten.
     */
    private fun arbitrate(s: PState) {
        val phonePl = s.playing && s.out == "phone"
        val pcPl = Local.owns && Local.isPlaying
        // Hörprobe am Handy: nur die eigene Musik anhalten (nie zwei Töne), aber nichts übernehmen, nichts umschalten
        if (s.prev) {
            if (s.playing && pcPl) Local.cmd(JSONObject().put("cmd", "pause"))
            prevPhonePlaying = false; prevPcPlaying = false
            return
        }
        if (!contactDone) {
            contactTries++
            contactDone = when {
                s.out == Prefs.pcId -> true                       // Handy gibt hier aus: der Rest läuft über follow()
                phonePl -> { if (pcPl) Local.yieldToPhone(); Local.controlPhone = true; true }
                // Nur der PC spielt: das Handy übernimmt still seinen Stand. Dafür muss die Handy-Bibliothek da sein
                // (sonst lassen sich die Lieder nicht zuordnen) – bis dahin bei den nächsten Abfragen erneut versuchen.
                pcPl -> (phoneLib != null && Local.shareWithPhone()) || contactTries > 40
                else -> true
            }
            if (contactDone) AppLog.i("Verbindung", "Erster Abgleich der Wiedergabe: " + when { s.out == Prefs.pcId -> "Smartphone gibt hier aus"; phonePl -> "Smartphone spielt – PC zeigt es"; pcPl -> "PC spielt – Smartphone übernimmt den Stand"; else -> "niemand spielt" })
        } else {
            if (phonePl && prevPhonePlaying == false) lastPhoneStart = System.currentTimeMillis()
            if (pcPl && prevPcPlaying == false) lastPcStart = System.currentTimeMillis()
            if (phonePl && prevPhonePlaying == false) {
                // Handy hat gestartet: der PC gibt ab und zeigt/steuert ab jetzt das Handy
                if (pcPl) Local.yieldToPhone()
                if (s.out == "phone") Local.controlPhone = true
            } else if (pcPl && prevPcPlaying == false && phonePl) {
                // PC hat gestartet, das Handy spielte noch: Handy anhalten
                phoneCmd(JSONObject().put("cmd", "pause")); Local.controlPhone = false
            } else if (pcPl && prevPcPlaying == false && Local.on && phoneLib != null) {
                // PC hat selbst gestartet, das Handy ist still: es übernimmt den Stand (Ausgabe bleibt hier) – so zeigen beide dasselbe
                Local.shareWithPhone()
            } else if (pcPl && phonePl) {
                // beide laufen (z. B. Reste einer Umschaltung): der zuletzt gestartete gewinnt
                if (lastPhoneStart >= lastPcStart) { Local.yieldToPhone(); if (s.out == "phone") Local.controlPhone = true }
                else { phoneCmd(JSONObject().put("cmd", "pause")); Local.controlPhone = false }
            }
        }
        prevPhonePlaying = phonePl
        prevPcPlaying = pcPl
        // verwaiste Wiedergabe: Ton am PC ohne erwarteten Grund
        val expected = if (Local.on) Local.owns && Local.isPlaying else s.out == Prefs.pcId && s.playing && loadedSeq >= 0 && versionMismatch() == null
        if (engine.active && !engine.paused && !expected) { if (++ghost >= 3) { engine.setPaused(true); ghost = 0 } } else ghost = 0
    }

    /** Zuletzt vom Smartphone gemeldete Lautstärke, solange dieser PC dessen Ausgabe ist; -1 = noch keine. */
    private var phoneVolSeen = -1f

    private fun follow(s: PState) {
        arbitrate(s)
        // Handy hat seine Bibliothek neu eingelesen (neue Lieder, umbenannt …): hier auch neu holen
        if (s.libV >= 0 && s.libV != seenLibV) { val first = seenLibV < 0; seenLibV = s.libV; if (!first && !libraryLoading) loadPhoneLibrary() }
        // Der PC spielt selbst: nicht dazwischenfunken (lief hier eben noch die Musik des Handys, die anhalten)
        if (Local.on) {
            phoneVolSeen = -1f
            if (loadedSeq >= 0 && !Local.owns) { engine.stop(); loadedSeq = -1; loadedTrack = -1 }
            return
        }
        // Ab jetzt gilt das Handy (es gibt hier aus bzw. der PC steuert es): eigene Wiedergabe anhalten
        // Spielte der PC eben selbst: Stelle merken, damit dasselbe Lied genau dort weiterläuft (nicht an der – älteren – Stelle des Handys)
        var carryPos = -1L; var carryId: Long? = null; var carryRunning = false; val carryAt = System.currentTimeMillis()
        if (Local.owns) {
            if (engine.active) { carryPos = engine.positionMs; carryId = Local.currentPhoneId(); carryRunning = !engine.paused }
            Local.release()
        }
        if (System.currentTimeMillis() - volAt > 1500) localVolume = null
        val t = s.track
        // Versionen passen nicht (und kein „Trotzdem nutzen“): hier nichts abspielen
        if (s.out != Prefs.pcId || t == null || versionMismatch() != null) {
            phoneVolSeen = -1f
            if (engine.active) engine.stop()
            loadedSeq = -1; loadedTrack = -1
            return
        }
        if (s.seq != loadedSeq || !engine.active && endedSent != s.seq) {
            if (t.id == loadedTrack && engine.active) engine.seek(s.pos)
            else {
                // Liegt das Lied auch hier (gleicher Pfad): direkt aus der Datei, sonst vom Handy
                val url = Local.pcIdOf(t.id)?.let { PcLibrary.byId(it) }?.let { PcLibrary.fileOf(it) }?.takeIf { it.isFile }?.absolutePath ?: fileUrl(t.id) ?: return
                engine.gain = Local.pcIdOf(t.id)?.let { PcLibrary.byId(it) }?.let { PcAdjust.gainOf(it) } ?: 1f
                val now = System.currentTimeMillis()
                // gleiche Stelle wie eben am PC bzw. Stand des Handys samt Alter der Meldung – sonst läuft es ein Stück zurück
                val start = when {
                    carryPos >= 0 && carryId == t.id -> carryPos + (if (carryRunning) now - carryAt else 0L)
                    s.playing -> s.pos + (now - s.receivedAt).coerceIn(0L, 5000L)
                    else -> s.pos
                }
                engine.load(url, start, s.clipE, s.playing, s.seq)
            }
            loadedSeq = s.seq; loadedTrack = t.id
        }
        val holding = s.seq == holdSeq && System.currentTimeMillis() < holdUntil
        if (s.seq != holdSeq) holdSeq = -2L
        if (holding) { if (!engine.paused) engine.setPaused(true) }
        else if (engine.paused == s.playing) engine.setPaused(!s.playing)
        // Lautstärke vom Handy übernehmen (z. B. Lautstärketasten am Handy), außer ich habe gerade selbst geregelt
        if (System.currentTimeMillis() - volAt > 1500) {
            localVolume = null
            if (s.vol >= 0f) {
                if (phoneVolSeen < 0f) {
                    // Gerade erst verbunden bzw. übernommen: der PC behält seine Lautstärke und meldet sie dem Smartphone
                    engine.volume = Prefs.volume
                    phoneCmd(JSONObject().put("cmd", "volume").put("v", Prefs.volume.toDouble()))
                } else if (kotlin.math.abs(s.vol - phoneVolSeen) > 0.001f) {
                    // am Smartphone verstellt: übernehmen und merken, damit es nach einem Abbruch nicht zurückspringt
                    engine.volume = s.vol; Prefs.volume = s.vol; Prefs.save()
                }
                phoneVolSeen = s.vol
            }
        }
        // Sleep-Timer / Ausklingen vom Handy: hier genauso leiser werden
        engine.fade = (s.fadePct / 100f).coerceIn(0f, 1f)
    }

    private fun onTrackEnded(tok: Long) {
        if (tok != loadedSeq || endedSent == tok) return
        endedSent = tok
        // failed to load or play: show it instead of letting the phone skip through the whole list
        engine.error?.let { message = "Abspielen fehlgeschlagen: $it"; return }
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
