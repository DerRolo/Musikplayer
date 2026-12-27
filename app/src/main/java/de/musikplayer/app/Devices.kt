package de.musikplayer.app

import android.content.ComponentName
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Ein gekoppeltes Gerät (z. B. ein PC mit der Musikplayer-App für Windows). [key] gilt nur zwischen diesem Handy und ihm. */
data class PairedDevice(val id: String, val name: String, val key: String, val added: Long) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("k", key).put("ad", added)

    companion object {
        fun from(o: JSONObject) = PairedDevice(o.optString("id"), o.optString("n"), o.optString("k"), o.optLong("ad"))
    }
}

/**
 * „Meine Geräte“ – wie Spotify Connect, aber ohne Konto und ohne Server:
 *
 * - Das Handy ist die Zentrale. Es hat die Musik, die Warteschlange und den Stand (Lied, Position, Zufall, Wiederholen).
 * - Gekoppelte Geräte (die PC-App) sehen den Stand, steuern ihn und holen sich Bibliothek, Cover und Musik als Stream.
 * - Ausgabe „PC“: Das Handy pausiert seinen eigenen Player, merkt sich aber alles weiter. Der PC spielt das aktuelle
 *   Lied selbst (Stream vom Handy) und meldet jede Sekunde seine Position. Ist das Lied zu Ende, schaltet das Handy
 *   weiter – Zufall, Wiederholen und „Nur dieses Lied“ gelten also genauso. Zurück aufs Handy: Es spielt an derselben Stelle weiter.
 *
 * Kopplung: Die PC-App zeigt einen QR-Code (oder Adresse + Code). Das Handy meldet sich damit beim PC und schickt ihm
 * einen eigenen Schlüssel und seine Adressen (WLAN und ggf. Tailscale). Ab dann fragt der PC das Handy direkt.
 *
 * Erreichbar: Ein kleiner Dienst mit Benachrichtigung hält das im Hintergrund am Laufen ([DeviceService]),
 * auch wenn die App nicht offen ist. Netz: TCP [PORT] (Abfragen, Musik), UDP [UDP_PORT] (PC sucht das Handy im WLAN).
 *
 * Kein Jam: keine Gruppe, keine Anfragen – nur deine eigenen, einmal gekoppelten Geräte.
 */
object Devices {
    const val PORT = 47820
    const val UDP_PORT = 47821
    /** Port, auf dem die PC-App während der Kopplung wartet. */
    const val PC_PORT = 47830

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var server: JamServer? = null
    private var udp: DatagramSocket? = null
    private var controller: MediaController? = null
    private var connecting = false
    private var wifiLock: WifiManager.MulticastLock? = null

    /** Läuft der Dienst gerade (Schalter „Für meine Geräte erreichbar“)? */
    var running by mutableStateOf(false)
        private set
    /** Tatsächlicher TCP-Port (normalerweise [PORT]). */
    @Volatile var port = 0
        private set

    // ---------- Ausgabe auf einem gekoppelten Gerät ----------

    /** Id des Geräts, auf dem gerade ausgegeben wird, oder null = auf diesem Handy. */
    @Volatile var outTarget: String? = null
        private set(v) { val changed = field != v; field = v; if (changed) remoteChanged() }

    /** Meldet der Mediensitzung: Ausgabe/Lautstärke am PC hat sich geändert (Lautstärketasten auch bei gesperrtem Handy). */
    @Volatile var onRemoteChanged: (() -> Unit)? = null
    private fun remoteChanged() { onRemoteChanged?.let { f -> Handler(Looper.getMainLooper()).post { f() } } }

    /** Lautstärke am PC in Stufen (wie das Handy: 0–15). */
    const val PC_VOL_STEPS = 15
    fun setPcVolumeSteps(ctx: Context, steps: Int) {
        Store.pcVolume = (steps.toFloat() / PC_VOL_STEPS).coerceIn(0f, 1f)
        Store.setPcVolume(ctx, Store.pcVolume)
        remoteChanged()
    }
    /** Für die Anzeige (Compose): Name des Ausgabegeräts oder null. */
    var outName by mutableStateOf<String?>(null)
        private set
    /** Läuft die Musik auf dem gekoppelten Gerät (das Handy selbst ist dann pausiert)? */
    @Volatile var virtualPlaying = false
        private set(v) { val ch = field != v; field = v; if (ch) remoteChanged() }
    @Volatile private var pcPos = 0L
    @Volatile private var pcAt = 0L
    @Volatile private var lastReport = 0L
    /** Hat der PC seit der Übergabe schon eine Position gemeldet? Nur davor greift die Rückfall-Kontrolle. */
    @Volatile private var gotReport = false
    /** Zählt jeden Sprung (anderes Lied, Spulen, Ausgabewechsel). So merkt der PC, dass er neu ansetzen muss. */
    @Volatile var seq = 1L
        private set

    /** Wann sich welches gekoppelte Gerät zuletzt gemeldet hat (für „verbunden“). */
    val lastSeen = ConcurrentHashMap<String, Long>()
    /** Letzte Adresse, von der sich das Gerät gemeldet hat (für den Abgleich vom Handy aus). */
    private val lastAddr = ConcurrentHashMap<String, String>()
    /** Version der PC-App je Gerät (schickt sie bei jeder Anfrage mit; leer = ältere PC-App ohne Angabe). */
    private val versions = ConcurrentHashMap<String, String>()
    /**
     * Version der Verbindung Handy↔PC (Befehle, Antworten). Nur wenn sie sich unterscheidet, sperren Handy und PC –
     * unterschiedliche App-Versionen allein stören nicht mehr. ERHÖHEN, wenn sich an /c/… oder /pc/… etwas Unverträgliches ändert
     * (gleiche Zahl in desktop/…/PhoneLink.kt PROTO).
     */
    const val PROTO = 1
    private val protos = ConcurrentHashMap<String, Int>()
    /** „Trotzdem nutzen“, am PC gewählt („Handy|PC“) – gilt dann auch hier. */
    private val forcedOnPc = ConcurrentHashMap<String, String>()
    @Volatile private var myVer: String = ""

    /** App-Version des PCs (null = noch nicht gemeldet). */
    fun pcVersion(id: String): String? = versions[id]

    /** Wie [myVersion], ohne Context (leer, solange noch nicht ermittelt). */
    val myVersionCached: String get() = myVer

    /** Version dieser App, z. B. „1.12“. */
    fun myVersion(ctx: Context): String = myVer.ifEmpty { Updater.installedName(ctx).also { myVer = it } }

    /**
     * Unterschiedliche Versionen von Handy und PC? Dann (Handy, PC) – sonst null. Null auch, wenn „Trotzdem nutzen“
     * für genau dieses Paar gewählt wurde oder der PC sich noch nie gemeldet hat.
     */
    fun mismatch(ctx: Context, id: String): Pair<String, String>? {
        val pc = versions[id] ?: return null
        val me = myVersion(ctx)
        if (protos[id] == PROTO) return null
        if (pc == me || Store.versionOverride == "$me|$pc" || forcedOnPc[id] == "$me|$pc") return null
        return me to pc
    }

    /** Ist [a] älter als [b]? („1.9“ < „1.12“; leer = ganz alt) */
    fun older(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d < 0 }
        return false
    }

    /** IP des gekoppelten Geräts, wenn es sich in der letzten Minute gemeldet hat. */
    fun addressOf(id: String): String? = lastAddr[id]?.takeIf { (lastSeen[id] ?: 0L) > System.currentTimeMillis() - 60_000 }
    /** Für die Anzeige: Zähler, der sich bei jeder Meldung ändert. */
    var seenTick by mutableStateOf(0)
        private set
    /** Anzeige neu aufbauen (z. B. nach „Trotzdem nutzen“). */
    fun refreshSeen() { seenTick++ }

    val outIsRemote: Boolean get() = outTarget != null

    // ---------- Lautstärke: eine für beide, wie bei Spotify ----------

    /** Lautstärke der aktuellen Ausgabe (0–1): Handy = Medienlautstärke, PC = [Store.pcVolume]. */
    fun volume(): Float =
        if (outTarget != null) Store.pcVolume
        else try {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() /
                am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        } catch (e: Exception) { 0.5f }

    /** Lautstärke der aktuellen Ausgabe setzen (vom PC-Regler). */
    fun setVolume(v: Float) {
        val x = v.coerceIn(0f, 1f)
        if (outTarget != null) { Store.pcVolume = x; remoteChanged(); return }
        try {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(x * max), 0)
        } catch (e: Exception) { }
    }

    /** Lautstärketasten am Handy, während der PC spielt: PC lauter/leiser. */
    fun nudgePcVolume(ctx: Context, up: Boolean) {
        Store.pcVolume = (Store.pcVolume + if (up) 1f / 15 else -1f / 15).coerceIn(0f, 1f)
        Store.setPcVolume(ctx, Store.pcVolume)
        remoteChanged()
        onMessage?.invoke("${outName ?: "PC"}: ${Math.round(Store.pcVolume * 100)} %")
    }

    /** Meldungen für die App (z. B. „PC nicht mehr erreichbar“); setzt das ViewModel. */
    @Volatile var onMessage: ((String) -> Unit)? = null

    fun isOnline(id: String) = (lastSeen[id] ?: 0L) > System.currentTimeMillis() - 12_000

    // ---------- Start / Stopp ----------

    /** Beim App-Start und nach dem Neustart des Handys: Dienst wieder an, wenn der Schalter an ist. */
    fun ensure(ctx: Context) {
        Store.load(ctx.applicationContext)
        myVersion(ctx)
        if (Store.devReachable) DeviceService.start(ctx)
    }

    /** Vom [DeviceService] aufgerufen. */
    fun start(ctx: Context) {
        if (running) return
        app = ctx.applicationContext
        Store.load(app)
        val s = JamServer { r -> route(r) }
        port = startOn(s)
        server = s
        startUdp()
        Thread({ try { Library.ensureLoaded(app) } catch (e: Exception) { } }, "DevicesLib").start()
        try {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wm.createMulticastLock("musikplayer-devices").apply { setReferenceCounted(false); acquire() }
        } catch (e: Exception) { }
        main.post { connect() }
        running = true
        KeepAwake.start(app)
    }

    fun stop() {
        if (outTarget != null) main.post { backToPhone(play = false) }
        server?.stop(); server = null
        try { udp?.close() } catch (e: Exception) { }
        udp = null
        try { wifiLock?.release() } catch (e: Exception) { }
        wifiLock = null
        main.post { controller?.removeListener(listener); controller?.release(); controller = null }
        running = false
        port = 0
    }

    /** Fester Port, damit der PC das Handy auch über Tailscale (ohne Suche im WLAN) findet; notfalls die nächsten. */
    private fun startOn(s: JamServer): Int {
        for (p in PORT until PORT + 10) {
            try { return s.start(p) } catch (e: Exception) { }
        }
        return s.start()
    }

    private fun connect() {
        if (controller?.isConnected == false) { controller?.release(); controller = null }
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            connecting = false
            controller = try { f.get().also { it.addListener(listener) } } catch (e: Exception) { null }
        }, ContextCompat.getMainExecutor(app))
    }

    /**
     * „Automatisch“: Bluetooth-Gerät (oder Kopfhörer) verbunden → Handy gibt dort aus; sonst der PC, wenn er verbunden ist;
     * zuletzt das Handy selbst. Greift nur, wenn man am Handy auf Abspielen drückt und keine Ausgabe von Hand gewählt hat.
     */
    private fun autoRoute() {
        if (outTarget != null || Jam.active || Output.selected != Output.AUTO) return
        if (Output.devices.any { it.kind == "bt" || it.kind == "wired" || it.kind == "usb" }) return
        val now = System.currentTimeMillis()
        val pc = Store.pairedDevices.firstOrNull { (lastSeen[it.id] ?: 0L) > now - 12_000 && mismatch(app, it.id) == null } ?: return
        sendTo(pc.id)
    }

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) autoRoute()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (outTarget != null) { pcPos = clipStart(mediaItem); pcAt = System.currentTimeMillis() }
            seq++
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return
            if (outTarget != null) { pcPos = newPosition.positionMs + clipStart(controller?.currentMediaItem); pcAt = System.currentTimeMillis() }
            seq++
        }
    }

    // ---------- Ausgabe wechseln ----------

    /** Geschätzte Position (im ganzen Lied, ohne Stille-Schnitt) auf dem Ausgabegerät. */
    fun estimatedPos(): Long = if (virtualPlaying) pcPos + (System.currentTimeMillis() - pcAt) else pcPos

    /** Wie [estimatedPos], aber bezogen auf das (evtl. beschnittene) Lied im Player – für die Anzeige im Handy. */
    fun estimatedItemPos(): Long = onMain { (estimatedPos() - clipStart(controller?.currentMediaItem)).coerceAtLeast(0) } ?: 0L

    /** Ausgabe auf das gekoppelte Gerät [id] legen. Das Handy pausiert, die Stelle bleibt. */
    fun sendTo(id: String): Boolean = onMain {
        val c = controller ?: return@onMain false
        if (Jam.active) return@onMain false
        val raw = Jam.player
        val wasPlaying = raw?.playWhenReady ?: c.playWhenReady
        pcPos = c.currentPosition + clipStart(c.currentMediaItem)
        pcAt = System.currentTimeMillis()
        lastReport = pcAt // Zeit zum Ansetzen geben
        gotReport = false
        // Erst den eigentlichen Player anhalten, dann umschalten: Sobald outTarget gesetzt ist, ändert pause() über die
        // Mediensitzung nur noch das Flag „spielt am PC“ und hält den Ton am Handy NICHT an.
        raw?.pause()
        outTarget = id
        main.removeCallbacks(watchdogTick); main.postDelayed(watchdogTick, 4000)
        outName = Store.pairedDevices.firstOrNull { it.id == id }?.name ?: "PC"
        virtualPlaying = wasPlaying
        if (raw == null) c.pause()
        seq++
        remoteChanged()
        true
    } ?: false

    /** Ausgabe zurück auf dieses Handy: an der Stelle weiterspielen, an der das Gerät war. */
    fun backToPhone(play: Boolean = virtualPlaying) {
        val c = controller
        val pos = estimatedPos()
        outTarget = null
        outName = null
        virtualPlaying = false
        seq++
        remoteChanged()
        if (c != null) {
            c.seekTo((pos - clipStart(c.currentMediaItem)).coerceAtLeast(0))
            if (play) { c.prepare(); c.play() }
        }
    }

    /** Abspielen/Pausieren, während die Ausgabe auf dem gekoppelten Gerät liegt (aus App, Benachrichtigung, Kopfhörer). */
    fun setPlaying(on: Boolean) {
        // Abspielen gedrückt, aber der PC ist weg: nicht stumm bleiben, hier weiterspielen
        val target = outTarget
        if (on && target != null && !isOnline(target)) { backToPhone(play = true); return }
        if (on == virtualPlaying) return
        pcPos = estimatedPos(); pcAt = System.currentTimeMillis()
        virtualPlaying = on
        remoteChanged()
    }

    init {
        // Sleep-Timer/Ausklingen gelten auch, wenn der PC spielt
        SleepTimer.remotePlaying = { if (outTarget != null) virtualPlaying else null }
        SleepTimer.remoteStop = { if (outTarget != null) setPlaying(false) }
    }

    /** Vom Player-Dienst: Jemand hat „Abspielen“ gedrückt, während die Ausgabe auf dem PC liegt. */
    fun onPlayRequested() = setPlaying(true)

    /** Lied auf dem gekoppelten Gerät zu Ende: wie der Player weiterschalten (Wiederholen, Zufall, Nur dieses Lied). */
    private fun handleEnded() {
        val c = controller ?: return
        when {
            c.repeatMode == Player.REPEAT_MODE_ONE -> c.seekTo(0)
            PlayOnce.on -> virtualPlaying = false
            c.hasNextMediaItem() -> c.seekToNextMediaItem()
            c.repeatMode == Player.REPEAT_MODE_ALL && c.mediaItemCount > 0 -> c.seekTo(0, 0)
            else -> { virtualPlaying = false; c.seekTo(0) }
        }
        pcPos = clipStart(c.currentMediaItem); pcAt = System.currentTimeMillis()
        seq++
        remoteChanged()
    }

    /**
     * Gerät meldet sich nicht mehr (aus, WLAN weg): Ausgabe zurück aufs Handy, pausiert.
     * Läuft regelmäßig, solange die Ausgabe auf dem Gerät liegt – nicht nur, wenn eine Anfrage kommt
     * (sonst blieb die Ausgabe auf einem ausgeschalteten PC hängen).
     */
    private val watchdogTick = object : Runnable {
        override fun run() { watchdog(); if (outTarget != null) main.postDelayed(this, 4000) }
    }

    private fun watchdog() {
        val id = outTarget ?: return
        val last = maxOf(lastReport, lastSeen[id] ?: 0L)
        val now = System.currentTimeMillis()
        if (now - last > 90_000) {   // großzügig: das WLAN schläft bei gesperrtem Bildschirm gern kurz
            backToPhone(play = false)
            onMessage?.invoke("${Store.pairedDevices.firstOrNull { it.id == id }?.name ?: "PC"} nicht mehr erreichbar – Ausgabe wieder auf diesem Gerät")
        } else if (virtualPlaying && !gotReport && now - pcAt > 20_000) {
            // Der PC antwortet, meldet aber keine Position: er hat die Wiedergabe nicht übernommen. Nicht stumm bleiben.
            backToPhone(play = true)
            onMessage?.invoke("Wiedergabe wurde am PC nicht gestartet – sie läuft wieder auf diesem Gerät")
        }
    }

    private fun isFav(path: String): Boolean =
        Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.any { Store.resolve(it) == Store.resolve(path) } == true

    private fun clipStart(item: MediaItem?): Long = item?.clippingConfiguration?.startPositionMs ?: 0L
    private fun clipEnd(item: MediaItem?): Long =
        item?.clippingConfiguration?.endPositionMs?.takeIf { it != C.TIME_END_OF_SOURCE } ?: 0L

    // ---------- Kopplung ----------

    /**
     * Inhalt des QR-Codes der PC-App: `musikplayer-pair:1?h=192.168.178.20,100.101.1.2&p=47830&s=ABC123&n=Mein-PC`
     * – oder von Hand: Adresse + Code. Meldet sich beim PC und speichert ihn als gekoppeltes Gerät.
     */
    data class PairInfo(val hosts: List<String>, val port: Int, val secret: String)

    fun parsePair(text: String): PairInfo? {
        val t = text.trim()
        if (!t.startsWith("musikplayer-pair:")) return null
        val q = t.substringAfter('?', "")
        val m = q.split('&').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to java.net.URLDecoder.decode(it[1], "UTF-8") } }.toMap()
        val hosts = m["h"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val secret = m["s"].orEmpty()
        if (hosts.isEmpty() || secret.isEmpty()) return null
        return PairInfo(hosts, m["p"]?.toIntOrNull() ?: PC_PORT, secret)
    }

    /** Ergebnis der Kopplung: Name des PCs oder Fehlertext. */
    sealed class PairResult { data class Ok(val name: String) : PairResult(); data class Fail(val msg: String) : PairResult() }

    /** Läuft im Hintergrund (Netz). Der Dienst muss laufen, damit der PC das Handy danach erreicht. */
    fun pair(ctx: Context, info: PairInfo): PairResult {
        app = ctx.applicationContext
        Store.load(app)
        val key = randomKey()
        val body = JSONObject()
            .put("secret", info.secret)
            .put("id", Store.deviceId)
            .put("name", Jam.myName)
            .put("key", key)
            .put("port", if (port > 0) port else PORT)
            .put("addrs", JSONArray(myAddresses()))
            .toString()
        var last = "PC nicht erreichbar. Sind PC und Smartphone im selben Netz, und ist die Kopplung am PC noch offen?"
        for (h in info.hosts) {
            try {
                val res = JSONObject(httpPost("http://$h:${info.port}/pair", body))
                if (!res.optBoolean("ok")) { last = res.optString("error").ifBlank { "Code passt nicht – am PC neuen Code anzeigen lassen." }; continue }
                val dev = PairedDevice(res.optString("id"), res.optString("name").ifBlank { "PC" }, key, System.currentTimeMillis())
                if (dev.id.isBlank()) { last = "Antwort vom PC unvollständig"; continue }
                Store.setPairedDevices(app, Store.pairedDevices.filter { it.id != dev.id } + dev)
                lastSeen[dev.id] = System.currentTimeMillis()
                main.post { seenTick++ }
                return PairResult.Ok(dev.name)
            } catch (e: Exception) { }
        }
        return PairResult.Fail(last)
    }

    fun unpair(ctx: Context, id: String) {
        Store.setPairedDevices(ctx.applicationContext, Store.pairedDevices.filter { it.id != id })
        if (outTarget == id) main.post { backToPhone(play = false) }
        lastSeen.remove(id)
        seenTick++
    }

    private fun randomKey(): String {
        val b = ByteArray(24); SecureRandom().nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    /** IPv4-Adressen dieses Handys (WLAN, Hotspot, Tailscale …), ohne Loopback. */
    fun myAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { it.hostAddress ?: "" } }
            .filter { it.isNotEmpty() }
            .sortedBy { if (isTailscale(it)) 1 else 0 }
    } catch (e: Exception) { emptyList() }

    /** Tailscale vergibt Adressen aus 100.64.0.0/10. */
    fun isTailscale(ip: String): Boolean {
        val p = ip.split('.').mapNotNull { it.toIntOrNull() }
        return p.size == 4 && p[0] == 100 && p[1] in 64..127
    }

    // ---------- Server ----------

    private fun authed(r: JamServer.Request): PairedDevice? {
        val id = r.headers["x-dev"] ?: r.query["d"] ?: return null
        val key = r.headers["x-key"] ?: r.query["k"] ?: return null
        val dev = Store.pairedDevices.firstOrNull { it.id == id && it.key == key } ?: return null
        val now = System.currentTimeMillis()
        // Protokoll: PC meldet sich (wieder) – nur beim ersten Kontakt nach einer Pause, nicht bei jeder Anfrage
        if ((lastSeen[id] ?: 0L) < now - 30_000) AppLog.i("Verbindung", "PC meldet sich: ${dev.name} ${r.remote} · Version ${r.headers["x-ver"].orEmpty()}")
        if (r.remote.isNotBlank()) lastAddr[id] = r.remote
        val v = r.headers["x-ver"].orEmpty()
        if (versions.put(id, v) != v) main.post { seenTick++ }
        val pr = r.headers["x-proto"]?.toIntOrNull() ?: 0
        if (protos.put(id, pr) != pr) main.post { seenTick++ }
        // Schalter „Automatisch synchronisieren“ am PC: gilt nur zusammen mit dem eigenen (fehlt bei älterer PC-App = an)
        val peerOn = r.headers["x-auto"] != "0"
        if (peerOn != Store.peerAutoSync) {
            Store.setPeerAutoSync(app, peerOn)
            Thread { try { SyncEngine.applyConditions(app); SyncActivity.checkAvail() } catch (e: Exception) { } }.start()
        }
        val f = r.headers["x-ver-ok"].orEmpty()
        if (forcedOnPc.put(id, f) != f) main.post { seenTick++ }
        val before = lastSeen.put(id, now) ?: 0L
        if (now - before > 5_000) main.post { seenTick++ }
        return dev
    }

    private fun route(r: JamServer.Request): JamServer.Response {
        val p = r.path
        val dev = authed(r) ?: return JamServer.Response.error(403, "nicht gekoppelt")
        main.post { watchdog() }
        return when {
            p == "/c/hello" -> JamServer.Response.json(
                JSONObject().put("id", Store.deviceId).put("name", Jam.myName).put("port", port)
                    .put("addrs", JSONArray(myAddresses())).put("app", "musikplayer").put("v", 1).put("ver", myVer).toString()
            )
            p == "/c/state" -> JamServer.Response.json(stateJson(dev).toString())
            // Protokoll des Smartphones für den PC (dort Optionen › Update › Protokoll)
            p == "/c/log" -> JamServer.Response.json(JSONObject().put("log", AppLog.text()).toString())
            p == "/c/cmd" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                val err = onMain(5000) { command(dev, o) } ?: "Zeitüberschreitung"
                if (err.isEmpty()) JamServer.Response.json(stateJson(dev).toString()) else JamServer.Response.error(409, err)
            }
            p == "/c/report" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                onMain { report(dev, o) }
                JamServer.Response.json("{\"ok\":true}")
            }
            p == "/c/library" -> {
                // Genres mitgeben: der PC nutzt sie für Empfehlungen und die Anzeige
                val o = Jam.libraryForShare().toJson()
                val byId = Library.tracks.associateBy { it.id }
                val root = PlaylistFiles.root().path + "/"
                o.optJSONArray("tracks")?.let { a -> for (i in 0 until a.length()) { val x = a.getJSONObject(i); byId[x.optLong("id")]?.let { t ->
                    editInfo(t, x.put("g", Genres.of(t).joinToString(" · ")))
                    // Pfad im gemeinsamen Ordner: so findet der PC dasselbe Lied in seiner eigenen Bibliothek
                    if (t.path.startsWith(root)) x.put("rp", t.path.removePrefix(root))
                } } }
                // Hörbuch-Dateien (nicht in der Bibliothek): für die Hörbücher am PC mitgeben, dort nicht als Musik zeigen
                val books = Library.allTracks.filter { Store.isBook(it) && !Store.isBlocked(it) }
                o.put("books", JSONArray().also { arr -> for (t in books) arr.put(RemoteTrack.of(t).toJson().also { x ->
                    if (t.path.startsWith(root)) x.put("rp", t.path.removePrefix(root)) }) })
                // Playlists für den PC wie am Handy: alle (auch leere), Reihenfolge wie dort, fixiert, eigenes Bild, Nutzung
                val byPath = (Library.tracks + books).associateBy { it.path }
                val use = Store.orderedByUse(Store.playlists).map { it.id }
                o.put("playlists", JSONArray().also { arr ->
                    for (pl in Store.ordered(Store.playlists)) arr.put(
                        JSONObject().put("id", pl.id).put("n", pl.name).put("au", pl.audio).put("fav", pl.id == FAV_ID)
                            .put("t", JSONArray(pl.trackPaths.mapNotNull { byPath[Store.resolve(it)]?.id }))
                            .put("pin", pl.pinned).put("cs", pl.coverStamp).put("use", use.indexOf(pl.id))
                            .put("ow", pl.owner).put("sv", pl.saved)
                            // zuletzt gehört (für die Sortierung „Zuletzt gehört“ am PC)
                            .put("lp", History.lastOfPlaylist(pl.id))
                            // zuletzt hinzugefügt (Reihenfolge im „Hinzufügen“-Dialog am PC, wie hier)
                            .put("la", maxOf(pl.lastAdded, pl.id.toLongOrNull() ?: 0L))
                    )
                })
                JamServer.Response.json(o.toString())
            }
            // Hat sich hier etwas geändert, seit zuletzt abgeglichen wurde? (für „Synchronisation verfügbar“ am PC)
            // Bibliotheksvergleich: was hier steht, gesperrt ist, außerhalb liegt oder nicht eingelesen wurde
            p == "/c/libcheck" -> JamServer.Response.json(LibCheck.json().toString())
            // Gesamtübersicht der Hintergrundaufgaben (für den PC)
            p == "/c/overview" -> JamServer.Response.json(Analysis.overviewJson(app).toString())
            p == "/c/sync/status" -> JamServer.Response.json(JSONObject().put("prep", SyncActivity.prep).put("state", SyncActivity.st?.folderState ?: "idle")
                .put("need", SyncActivity.st?.needFiles ?: 0)
                .put("spRemaining", if (SoundPrints.running) SoundPrints.remaining else 0).put("spTotal", if (SoundPrints.running) SoundPrints.batchTotal else 0)
                .put("work", Analysis.workJson()).toString())
            p == "/c/sync/avail" -> {
                val sig = SyncActivity.folderSig()
                JamServer.Response.json(JSONObject().put("changed", Store.lastSyncSig.startsWith("v2:") && sig != Store.lastSyncSig).put("sig", sig).toString())
            }
            // Abgleich mit dem Musikordner am PC
            p == "/c/sync/check" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                JamServer.Response.json(DeviceSync.checkFromPc(app, o).toString())
            }
            // Vollständiger Abgleich-Plan mit Klang-Erkennung (der PC zeigt ihn an)
            p == "/c/sync/plan" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                val base = "http://${r.remote}:${o.optInt("port", PC_PORT)}"
                try { JamServer.Response.json(DeviceSync.planForPc(app, dev, base).toString()) }
                catch (e: Exception) { JamServer.Response.json(JSONObject().put("error", e.message ?: "Fehler").toString()) }
            }
            // Ausgeblendete Abgleich-Vorschläge wieder zeigen
            p == "/c/sync/unignore" -> { main.post { Store.clearSyncIgnore(app) }; JamServer.Response.json("{\"ok\":true}") }
            p == "/c/sync/stop" -> { DeviceSync.cancelled = true; JamServer.Response.json("{\"ok\":true}") }
            p == "/c/sync/run" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                fun ids(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
                val ig = o.optJSONArray("ignore")?.let { x -> List(x.length()) { x.optString(it) } }.orEmpty()
                val ord = o.optJSONArray("order")
                main.post { DeviceSync.runFromPc(app, ids("toPhone"), ids("better"), ig, ord) }
                JamServer.Response.json("{\"ok\":true}")
            }
            p == "/c/sync/pull" -> {
                val o = try { JSONObject(r.bodyText()) } catch (e: Exception) { JSONObject() }
                val a = o.optJSONArray("ids") ?: JSONArray()
                val ids = List(a.length()) { a.optLong(it) }
                val base = "http://${r.remote}:${o.optInt("port", PC_PORT)}"
                main.post { DeviceSync.pullFromPc(app, dev, base, ids) }
                JamServer.Response.json("{\"ok\":true}")
            }
            // Video zum Lied: Lage (bzw. „keins“) und die Datei selbst
            p.startsWith("/c/videometa/") || p.startsWith("/c/video/") -> {
                val id = p.substringAfterLast('/').toLongOrNull() ?: return JamServer.Response.error(404)
                val t = Library.allTracks.firstOrNull { it.id == id } ?: return JamServer.Response.error(404)
                val file = SongVideos.file(t)
                if (p.startsWith("/c/video/")) { if (file == null) JamServer.Response.error(404) else JamServer.Response.file(file) }
                else if (file == null) JamServer.Response.json("{\"none\":true}")
                else SongVideos.meta(t).let { m ->
                    JamServer.Response.json(JSONObject().put("x", m.x.toDouble()).put("y", m.y.toDouble()).put("zoom", m.zoom.toDouble())
                        .put("start", m.startMs).put("size", file.length()).toString())
                }
            }
            p.startsWith("/c/file/") -> {
                val id = p.removePrefix("/c/file/").toLongOrNull() ?: return JamServer.Response.error(404)
                val t = Library.allTracks.firstOrNull { it.id == id } ?: return JamServer.Response.error(404)
                JamServer.Response.file(java.io.File(t.path))
            }
            // Cover-Suche für den PC (gleiche Suche wie am Handy, ohne Karaoke & Co.)
            p == "/c/covers" -> {
                val q = r.query["q"].orEmpty()
                val list = kotlinx.coroutines.runBlocking { searchCovers(q) }
                JamServer.Response.json(JSONArray(list.take(40).map { JSONObject().put("thumb", it.thumb).put("full", it.full).put("label", it.label).put("kind", it.kind) }).toString())
            }
            // Eingebautes Syncthing: Kennung und Ordner für den PC; Einrichten durch den PC (ein Klick dort)
            p == "/c/st/info" -> {
                val ready = SyncEngine.running && SyncEngine.ping()
                JamServer.Response.json(JSONObject().put("available", SyncEngine.available(app)).put("mode", Store.syncMode)
                    .put("id", if (ready) SyncEngine.myId() ?: "" else "").put("path", PlaylistFiles.root().path).put("port", SyncEngine.PORT).toString())
            }
            p == "/c/st/setup" && r.method == "POST" -> {
                val o = JSONObject(String(r.body))
                // Syncthing-Modus einschalten und starten, falls noch nicht
                if (Store.syncMode != 1) Store.setSyncMode(app, 1)
                SyncEngine.start(app)
                var waited = 0
                while (!SyncEngine.ping() && waited < 30) { Thread.sleep(1000); waited++ }
                val addrs = o.optJSONArray("addrs")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
                val ok = SyncEngine.configure(o.optString("pcId"), o.optString("pcName", "PC"), addrs, o.optString("folderId", SyncEngine.FOLDER_ID),
                    o.optString("label", "Musik"), PlaylistFiles.root().path)
                if (ok) SyncActivity.note("Syncthing eingerichtet (${o.optString("pcName", "PC")})")
                JamServer.Response.json(JSONObject().put("ok", ok).put("id", SyncEngine.myId() ?: "").toString())
            }
            // Songtext für den PC (gleiche Quellen und gleicher Speicher wie am Handy)
            p.startsWith("/c/lyrics/") -> {
                val id = p.removePrefix("/c/lyrics/").toLongOrNull() ?: return JamServer.Response.error(404)
                val t = Library.allTracks.firstOrNull { it.id == id } ?: return JamServer.Response.error(404)
                if (r.query["retry"] == "1") Lyrics.forget(app, t)
                val d = Lyrics.loadBlocking(app, t) ?: return JamServer.Response.json("{\"none\":true}")
                JamServer.Response.json(JSONObject().put("lrc", d.toLrc(Store.lyricsOffsets[Lyrics.keyOf(t)] ?: 0L)).put("synced", d.synced).put("src", d.source).toString())
            }
            // eigenes Bild einer Playlist (wie am Handy)
            p.startsWith("/c/plcover/") -> {
                val f = java.io.File(java.io.File(app.filesDir, "covers"), p.removePrefix("/c/plcover/").substringBefore('?').replace("/", "") + ".jpg")
                if (f.isFile) JamServer.Response.image(f.readBytes()) else JamServer.Response.error(404)
            }
            // Profil (Name, Bildstand) und Profilbild für die Anzeige oben rechts am PC
            p == "/c/profile" -> JamServer.Response.json(JSONObject().put("name", Store.profileName.ifBlank { Jam.deviceName }).put("stamp", Store.profileStamp).toString())
            p.startsWith("/c/profilepic") -> {
                val f = java.io.File(app.filesDir, "profile.jpg")
                if (f.isFile) JamServer.Response.image(f.readBytes()) else JamServer.Response.error(404)
            }
            p.startsWith("/c/cover/") -> {
                val id = p.removePrefix("/c/cover/").toLongOrNull() ?: return JamServer.Response.error(404)
                Jam.coverResponse(id, r.query["s"]?.toIntOrNull() ?: 300)
            }
            else -> JamServer.Response.error(404)
        }
    }

    private fun trackJson(item: MediaItem?): JSONObject? {
        item ?: return null
        val t = Library.trackOf(item) ?: return null
        // „g“: Genres für die Anzeige im großen Player am PC
        return editInfo(t, RemoteTrack.of(t).toJson().put("g", Genres.of(t).joinToString(" · ")))
    }

    /** Für „Bearbeiten“ am PC: Namensvorschlag (+ unsicher?), Herz, eigene Genres, Album. */
    private fun editInfo(t: Track, x: JSONObject): JSONObject {
        val base = t.fileName.substringBeforeLast('.')
        val pr = Names.fileBaseName(t.title)
        if (pr != base && pr != Names.unstamp(base)) x.put("pr", pr).put("pu", Library.proposalUnsure(t)).put("pt", Library.nameTaken(t, pr))
        x.put("fav", Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.contains(Store.resolve(t.path)) == true)
        x.put("gl", JSONArray(Genres.of(t))).put("gm", Genres.isManual(t))
        return x
    }

    /** Stand für das gekoppelte Gerät. Positionen immer im ganzen Lied (ohne Stille-Schnitt). */
    private fun stateJson(dev: PairedDevice): JSONObject = onMain {
        connect()
        val c = controller
        val o = JSONObject().put("id", Store.deviceId).put("name", Jam.myName).put("seq", seq).put("now", System.currentTimeMillis())
        if (c == null) return@onMain o.put("ready", false)
        val item = c.currentMediaItem
        val remote = outTarget != null
        val q = JSONArray()
        val start = c.currentMediaItemIndex.coerceAtLeast(0)
        // Vorschläge (ähnliche Musik) bleiben eine Überraschung – wie am Handy nicht einzeln zeigen (sie stehen immer hinten)
        for (i in start until minOf(c.mediaItemCount, start + 100)) {
            val m = c.getMediaItemAt(i)
            if (i > start && Autoplay.isAuto(m)) break
            trackJson(m)?.let { q.put(it) }
        }
        var qn = 0
        run { var i = start + 1; while (i < c.mediaItemCount && QueueKeep.isQueued(c.getMediaItemAt(i))) { qn++; i++ } }
        val auto = Autoplay.isAuto(item)
        val autoPl = if (auto) contextOf(item)?.takeIf { it.startsWith("p:") }?.let { src -> Store.playlists.firstOrNull { it.id == src.substring(2) && !it.audio } } else null
        val curTrack = item?.let { Library.trackOf(it) }
        o.put("ready", true)
            .put("track", trackJson(item) ?: JSONObject.NULL)
            .put("playing", if (remote) virtualPlaying else c.playWhenReady)
            .put("pos", if (remote) estimatedPos() else c.currentPosition + clipStart(item))
            .put("clipS", clipStart(item)).put("clipE", clipEnd(item))
            .put("shuffle", Jam.host?.jamShuffleOn ?: c.shuffleModeEnabled)
            // Vorschläge laufen: PC zeigt statt Zufall/Wiederholen „Gefällt mir nicht“ und „+ zur Playlist“
            .put("auto", auto)
            .put("sm", Store.syncMode)
            .put("autoPl", autoPl?.name ?: JSONObject.NULL)
            .put("autoFrom", if (auto) sourceLabelOf(contextOf(item)) ?: JSONObject.NULL else JSONObject.NULL)
            // woher es spielt (wie „Spielt aus …“ am Handy): p:<Playlist>, radio:…, aradio:…
            .put("ctx", contextOf(item) ?: "").put("ctxN", sourceLabelOf(contextOf(item)) ?: "")
            .put("autoIn", autoPl != null && curTrack != null && Store.resolve(curTrack.path) in autoPl.trackPaths)
            .put("moreAuto", (start + 1 until c.mediaItemCount).any { Autoplay.isAuto(c.getMediaItemAt(it)) })
            .put("repeat", if (PlayOnce.on) 3 else c.repeatMode)
            .put("out", outTarget ?: "phone")
            // nur eine Hörprobe (Duplikate, Stille, Aufräumen): der PC soll sie weder übernehmen noch mitspielen
            .put("prev", item?.mediaId?.startsWith("t:adj:") == true)
            .put("outName", outName ?: Jam.myName)
            .put("jam", Jam.active)
            .put("queue", q)
            .put("qn", qn)
            .put("addrs", JSONArray(myAddresses()))
            .put("vol", volume().toDouble())
            .put("fav", item?.let { Library.trackOf(it) }?.let { isFav(it.path) } ?: false)
            .put("sync", DeviceSync.progress?.toJson() ?: JSONObject.NULL)
            // Sleep-Timer / Ausklingen: Restzeit und Ausblend-Lautstärke (spielt der PC, blendet er selbst aus)
            .put("sleep", SleepTimer.sleepRemainingMs.value).put("fade", SleepTimer.fadeRemainingMs.value).put("fv", SleepTimer.volumePercent.value)
            // App-Version: Der PC sperrt bei unterschiedlichen Versionen (mit „Trotzdem nutzen“)
            .put("ver", myVer).put("verOk", Store.versionOverride).put("proto", PROTO)
            // Bibliothek geändert (z. B. neue Lieder vom PC eingelesen) → der PC holt sie neu
            .put("libV", Library.version)
            .put("asy", Store.autoSync)
    } ?: JSONObject().put("ready", false).put("ver", myVer).put("proto", PROTO).put("asy", Store.autoSync)

    /** Befehl vom gekoppelten Gerät. Rückgabe: "" = ok, sonst Fehlertext. Läuft auf dem Hauptthread. */
    private fun command(dev: PairedDevice, o: JSONObject): String {
        connect()
        val c = controller ?: return "Player startet gerade – gleich nochmal versuchen"
        val h = Jam.host
        val remote = outTarget != null
        when (o.optString("cmd")) {
            "play" -> if (remote) setPlaying(true) else { c.prepare(); c.play() }
            "pause" -> if (remote) setPlaying(false) else c.pause()
            "toggle" -> if (remote) setPlaying(!virtualPlaying) else if (c.playWhenReady) c.pause() else { c.prepare(); c.play() }
            // „Lied wiederholen“: Weiter und Zurück spielen dasselbe Lied von vorn (wie am Handy)
            "next" -> if (h == null && c.repeatMode == Player.REPEAT_MODE_ONE) restartCurrent(c, remote) else c.seekToNextMediaItem()
            "prev" -> {
                val pos = if (remote) estimatedPos() - clipStart(c.currentMediaItem) else c.currentPosition
                // zweimal kurz hintereinander Zurück = wirklich ein Lied zurück (der PC sieht die Stelle etwas verzögert)
                val quick = System.currentTimeMillis() - lastPrevAt < 3000
                lastPrevAt = System.currentTimeMillis()
                if (h == null && c.repeatMode == Player.REPEAT_MODE_ONE) restartCurrent(c, remote)
                else if ((pos > 3000 && !quick) || !c.hasPreviousMediaItem()) { c.seekTo(0); if (remote) { pcPos = clipStart(c.currentMediaItem); pcAt = System.currentTimeMillis() } }
                else c.seekToPreviousMediaItem()
            }
            "seek" -> {
                val abs = o.optLong("ms")
                c.seekTo((abs - clipStart(c.currentMediaItem)).coerceAtLeast(0))
                if (remote) { pcPos = abs; pcAt = System.currentTimeMillis() }
            }
            "jump" -> {
                val i = c.currentMediaItemIndex + o.optInt("i")
                if (i in 0 until c.mediaItemCount) c.seekTo(i, 0)
            }
            // Zufall wie in der App (eigenes Mischen, je Liste gemerkt) – nicht der eingebaute Zufall des Players
            "shuffle" -> if (h != null) h.jamShuffle() else onShuffle?.invoke() ?: run { c.shuffleModeEnabled = !c.shuffleModeEnabled }
            // PC wird beendet/heruntergefahren: Ausgabe zurück aufs Handy (pausiert)
            "bye" -> if (outTarget == dev.id) {
                backToPhone(play = false)
                onMessage?.invoke("${dev.name} wurde beendet – Ausgabe wieder auf dem Smartphone")
            }
            "dislike" -> onDislike?.invoke() ?: return "App auf dem Smartphone öffnen"
            "autoAdd" -> if (onAutoAdd?.invoke() != true) return "Keine Playlist als Herkunft"
            "volume" -> {
                setVolume(o.optDouble("v", 0.5).toFloat())
                if (remote) Store.setPcVolume(app, Store.pcVolume)
            }
            // Vom PC: Lieder zu Handy-Playlists (und ggf. neue Playlist)
            "plAdd" -> {
                val ids = o.optJSONArray("ids") ?: return "Keine Lieder"
                val byId = Library.tracks.associateBy { it.id }
                val tracks = List(ids.length()) { ids.optLong(it) }.mapNotNull { byId[it] }
                if (tracks.isEmpty()) return "Lieder nicht gefunden"
                val pls = o.optJSONArray("pls")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty().toMutableList()
                o.optString("new").trim().takeIf { it.isNotEmpty() }?.let { pls += Store.createPlaylist(app, it).id }
                for (id in pls) Store.addToPlaylist(app, id, tracks.map { it.path }, true)
                onPlaylistsChanged?.invoke()
                Jam.onLibraryChanged?.invoke()
            }
            // Vom PC: Bearbeiten (Name, Interpret, Album, Genres, Sperren, Herz, Cover)
            "edit" -> { val err = (onEdit ?: return "App auf dem Smartphone öffnen").invoke(o); if (err != null) return err; Jam.onLibraryChanged?.invoke() }
            // Vom PC: Songradio zu diesem Lied
            // Vom PC: die dort angezeigten Empfehlungen sollen auch hier in dieser Reihenfolge weiterlaufen
            "recs" -> {
                val ids = o.optJSONArray("ids") ?: return "Keine Lieder"
                val byId = Library.tracks.associateBy { it.id }
                Autoplay.recs["p:" + o.optString("pl")] = List(ids.length()) { ids.optLong(it) }.mapNotNull { byId[it] }
            }
            "radio" -> onRadio?.invoke(o.optLong("id")) ?: return "App auf dem Smartphone öffnen"
            "act" -> { val err = (onAction ?: return "App auf dem Smartphone öffnen").invoke(o); if (err != null) return err }
            "fav" -> {
                val t = c.currentMediaItem?.let { Library.trackOf(it) } ?: return "Kein Lied"
                Store.toggleFavorite(app, t.path)
                Jam.onLibraryChanged?.invoke()
            }
            // Wie am Handy: Aus → Liste → Lied → Nur dieses Lied → Aus (über die App, damit es pro Liste gemerkt wird)
            "repeat" -> if (h != null) h.jamRepeat() else onRepeat?.invoke() ?: run {
                val cur = if (PlayOnce.on) 3 else when (c.repeatMode) { Player.REPEAT_MODE_ALL -> 1; Player.REPEAT_MODE_ONE -> 2; else -> 0 }
                val nx = (cur + 1) % 4
                c.repeatMode = when (nx) { 1 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
                PlayOnce.on = nx == 3
                // auch ohne offene App merken (je Liste, wie in der App) – sonst setzt die App es beim nächsten Öffnen zurück
                val k = modeKeyOf(contextOf(c.currentMediaItem))
                Store.setMode(app, k, Store.modeOf(k).first, nx)
            }
            "playList" -> {
                val ids = o.optJSONArray("ids") ?: return "Keine Lieder"
                val byId = Library.tracks.associateBy { it.id }
                val all = List(ids.length()) { ids.optLong(it) }
                val tracks = all.mapNotNull { byId[it] }
                if (tracks.isEmpty()) return "Lieder nicht gefunden"
                // Angetipptes Lied über seine Id suchen, nicht über die Nummer: fehlen hier Lieder aus der Liste,
                // verschiebt sich sonst alles (man tippt ein Lied an und das nächste oder übernächste läuft)
                val wantId = all.getOrNull(o.optInt("index"))
                val want = wantId?.let { id -> tracks.indexOfFirst { it.id == id } } ?: 0
                if (want < 0) return "Dieses Lied ist (noch) nicht auf dem Smartphone"
                val ctxName = o.optString("ctx").ifBlank { "pc" }
                // Hörbuch vom Anfang gestartet: beim gemerkten Kapitel weiter (die Stelle setzt die Wiedergabe)
                val index = (if (o.optInt("index") == 0 && !o.has("pos")) BookMarks.startIndex(ctxName, tracks) else want).coerceIn(0, tracks.lastIndex)
                // Vom PC eingereihte Lieder (qn Stück hinter dem Startlied) bleiben als Warteschlange erhalten
                val qIds = o.optInt("qn").let { n -> if (n > 0) all.drop(o.optInt("index") + 1).take(n).toSet() else emptySet() }
                val items = tracks.map { t -> Library.mediaItem(t, ctxName).let { if (t.id in qIds) QueueKeep.flag(it) else it } }
                // Der PC spielt schon und gibt das Handy an sich ab: gleich an seiner Stelle ansetzen (kein Ton am Handy, kein Sprung danach)
                val toPcNow = o.optBoolean("toPc") && !Jam.active && !remote && h == null
                val startPos = if (toPcNow && o.has("pos")) (o.optLong("pos") - clipStart(items[index])).coerceAtLeast(0L) else 0L
                // gemerkten Wiederholen-Modus dieser Liste übernehmen (wie beim Starten in der App)
                val (_, rep) = Store.modeOf(modeKeyOf(ctxName))
                c.repeatMode = when (rep) { 1 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
                PlayOnce.on = rep == 3
                val playNow = o.optBoolean("play", true)
                if (h != null) h.jamPlay(items, index)
                else {
                    c.setMediaItems(QueueKeep.insert(items, index, if (o.has("qn")) emptyList() else QueueKeep.after(c)), index, startPos); c.prepare(); if (playNow && !toPcNow) c.play()
                    // PC-Kopf: ▶ mit Zufall-Schalter – Zufall dieser Liste so setzen (mischt den Rest, das Startlied bleibt)
                    if (o.has("sh")) onShuffleSet?.invoke(ctxName, o.optBoolean("sh"))
                }
                if (remote) { virtualPlaying = playNow; pcAt = System.currentTimeMillis() }
                // Der PC spielt schon und gibt das Handy an sich ab: Ausgabe bleibt der PC, gleiche Stelle (kein Neustart, kein Ton am Handy)
                else if (toPcNow) {
                    sendTo(dev.id)
                    if (playNow) setPlaying(true)
                }
            }
            "out" -> {
                val to = o.optString("to")
                if (to == "phone") { if (remote) backToPhone() }
                else {
                    if (Jam.active) return "Während eines Jams geht die Ausgabe nicht auf den PC"
                    if (outTarget != dev.id) { if (remote) outTarget = null; sendTo(dev.id) }
                }
            }
            else -> return "Unbekannter Befehl"
        }
        return ""
    }

    /** Dasselbe Lied von vorn (bei „Lied wiederholen“). */
    private fun restartCurrent(c: MediaController, remote: Boolean) {
        c.seekTo(0)
        if (remote) { virtualPlaying = true; pcPos = clipStart(c.currentMediaItem); pcAt = System.currentTimeMillis(); seq++ }
        else { c.prepare(); c.play() }
    }

    /** Vom ViewModel gesetzt: Wiederholen weiterschalten wie in der App (merkt es pro Liste). */
    @Volatile var onRepeat: (() -> Unit)? = null
    /** Vom ViewModel gesetzt: Zufall wie in der App. */
    @Volatile var onShuffle: (() -> Unit)? = null
    /** Vom PC: Liste mit diesem Zufall-Zustand starten (Kontext, an/aus). */
    @Volatile var onShuffleSet: ((String, Boolean) -> Unit)? = null
    private var lastPrevAt = 0L
    /** Vorschläge: „Gefällt mir nicht“ bzw. „+ zur Playlist, aus der sie kommen“ vom PC (über die App). */
    @Volatile var onDislike: (() -> Unit)? = null
    /** Playlists vom PC geändert (App neu laden lassen) bzw. Songradio vom PC starten. */
    @Volatile var onPlaylistsChanged: (() -> Unit)? = null
    /** Bearbeiten vom PC (über die App ausgeführt); null = ok, sonst Fehlertext. */
    @Volatile var onEdit: ((JSONObject) -> String?)? = null
    @Volatile var onRadio: ((Long) -> Unit)? = null
    /** Aktionsmenü vom PC (Als Nächstes, Warteschlange, Herz, Interpreten-Radio, Sleep-Timer, Ausklingen). */
    @Volatile var onAction: ((JSONObject) -> String?)? = null
    @Volatile var onAutoAdd: (() -> Boolean)? = null

    /** Meldung des Ausgabegeräts: Position, und ob das Lied zu Ende ist. */
    private fun report(dev: PairedDevice, o: JSONObject) {
        if (outTarget != dev.id) return
        lastReport = System.currentTimeMillis()
        gotReport = true
        if (o.optLong("seq") != seq) return // gehört noch zum vorigen Lied / Sprung
        if (o.optBoolean("ended")) { handleEnded(); return }
        if (o.has("pos")) { pcPos = o.optLong("pos"); pcAt = System.currentTimeMillis() }
    }

    // ---------- Suche im WLAN (UDP) ----------

    /** Die PC-App ruft „MUSIKPLAYER?“ ins Netz; gekoppelte Handys antworten mit Id und Port. So klappt es auch nach IP-Wechsel. */
    private fun startUdp() {
        Thread({
            val s = try { DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(UDP_PORT)) } } catch (e: Exception) { null }
                ?: return@Thread
            udp = s
            val buf = ByteArray(512)
            while (!s.isClosed) {
                try {
                    val pk = DatagramPacket(buf, buf.size)
                    s.receive(pk)
                    val msg = String(pk.data, 0, pk.length, Charsets.UTF_8)
                    if (!msg.startsWith("MUSIKPLAYER?")) continue
                    val asker = msg.substringAfter(' ', "").trim()
                    // Nur gekoppelten Geräten antworten
                    if (Store.pairedDevices.none { it.id == asker }) continue
                    val ans = JSONObject().put("id", Store.deviceId).put("name", Jam.myName).put("port", port).toString().toByteArray()
                    s.send(DatagramPacket(ans, ans.size, pk.address, pk.port))
                } catch (e: Exception) { if (s.isClosed) break }
            }
        }, "DevicesUdp").apply { isDaemon = true }.start()
    }

    // ---------- Hilfen ----------

    private fun <T> onMain(timeoutMs: Long = 3000, block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: T? = null
        main.post { try { result = block() } finally { latch.countDown() } }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return result
    }

    private fun httpPost(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 6000
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
            return stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: "{}"
        } finally { c.disconnect() }
    }
}
