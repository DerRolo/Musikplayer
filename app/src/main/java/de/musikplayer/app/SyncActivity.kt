package de.musikplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Was beim Abgleich gerade passiert – für das Zeichen am Reiter „Optionen“ und die Aktivität unter Optionen › Abgleich & Sync:
 * Syncthing überträgt (Prozent, offen), und wie viele neue Lieder im Eingang am PC auf eine Entscheidung warten.
 */
object SyncActivity {
    var st by mutableStateOf<SyncEngine.State?>(null)
        private set
    /** Es wird gerade viel synchronisiert (mehr als 3 Dateien oder 5 MB): die Hintergrund-Analyse wartet so lange. */
    @Volatile var bigTransfer = false
        private set
    /** Doppelte neue Lieder im Eingang am PC (null = PC nicht erreichbar) */
    var inbox by mutableStateOf<List<InboxItem>?>(null)
        private set
    var pcBusy by mutableStateOf(false)
        private set
    var pcInfo by mutableStateOf("")
        private set
    /** Neue Dateien vom PC in die Bibliothek holen (setzt das ViewModel). */
    @Volatile var onIndex: (() -> Unit)? = null
    /** Vom PC übernommene App-Daten: Bibliothek neu laden. */
    @Volatile var onShared: (() -> Unit)? = null

    /** Schnell-Sync: der PC möchte umschalten und wartet auf deine Antwort (null = nichts offen), und seine Rückmeldung. */
    var fastAsk by mutableStateOf<Boolean?>(null)
    var fastNote by mutableStateOf<String?>(null)

    /** Am Handy umgeschaltet: speichern, dem PC melden (ist er nicht da, später). */
    fun setFast(ctx: android.content.Context, on: Boolean) {
        Store.setFastSync(ctx, on, unsent = true)
        fastNote = null
        pushFast(ctx)
    }

    /** Offene Änderung an den PC schicken (läuft auch beim regelmäßigen Nachsehen). */
    fun pushFast(ctx: android.content.Context) {
        if (!Store.fastSyncUnsent) return
        val (dev, base) = pc() ?: return
        Thread {
            val ok = http("$base/pc/fastsync", dev, JSONObject().put("on", Store.fastSync).toString()) != null
            if (ok) Store.clearFastSyncUnsent(ctx.applicationContext)
        }.start()
    }

    /** Vom PC gekommen: Frage oder Antwort. */
    fun fromPc(o: JSONObject) {
        val on = o.optBoolean("on")
        if (o.optBoolean("ack")) {
            fastNote = if (o.optBoolean("accepted")) "PC: Schnell-Sync ${if (on) "an" else "aus"} ✓" else "Der PC hat Schnell-Sync nicht umgestellt – am PC ist es ${if (on) "aus" else "an"}"
        } else if (on != Store.fastSync) fastAsk = on
    }

    /** Antwort auf die Frage vom PC. */
    fun answerFast(ctx: android.content.Context, accept: Boolean) {
        val on = fastAsk ?: return
        fastAsk = null
        if (accept) Store.setFastSync(ctx, on, unsent = false)
        val (dev, base) = pc() ?: return
        Thread { http("$base/pc/fastsync", dev, JSONObject().put("on", on).put("ack", true).put("accepted", accept).toString()) }.start()
    }

    /** Der PC möchte synchronisieren und wartet auf unsere Antwort (Automatik aus). */
    var askFromPc by mutableStateOf(false)
        private set
    private var askSince = 0L
    /** Antwort des PCs auf unsere Anfrage (null = noch offen). */
    @Volatile var pcAnswer: Boolean? = null
    /** Wir bereiten gerade einen Sync vor (Ordner prüfen) – der PC wartet damit noch. */
    @Volatile var prep = false

    /** Der PC fragt an: Automatik an → sofort zusagen, sonst Annehmen/Ablehnen zeigen (der PC wartet 60 s). */
    fun onAsk() {
        if (syncBlock() != null) { answerPc(false); return }
        if (Store.autoSync) { answerPc(true); return }
        askFromPc = true; askSince = System.currentTimeMillis()
        Devices.onMessage?.invoke("PC möchte synchronisieren")
    }

    fun answerPc(accept: Boolean) {
        askFromPc = false
        val (dev, base) = pc() ?: return
        Thread { http("$base/pc/sync/answer?ok=${if (accept) 1 else 0}", dev, "{}") }.start()
        if (accept) kotlinx.coroutines.CoroutineScope(Dispatchers.Default).launch { syncNow(peer = true) }
    }

    /** Wir wollen synchronisieren: den PC fragen (er sagt bei eingeschalteter Automatik sofort zu). true = weiter. */
    private suspend fun askPc(): Boolean {
        val (dev, base) = pc() ?: return true
        pcAnswer = null
        step = "Wartet auf Bestätigung am PC … (höchstens 1 Minute)"
        val sent = withContext(Dispatchers.IO) { http("$base/pc/sync/ask", dev, "{}") } != null
        if (!sent) return true
        var t = 0
        while (t < 55 && pcAnswer == null) { delay(1000); t++ }
        return when (pcAnswer) {
            true -> true
            false -> { result = "Der PC hat abgelehnt – nicht synchronisiert"; note("PC hat die Synchronisation abgelehnt"); false }
            else -> { result = "Nicht bestätigt – Synchronisation abgebrochen"; note("PC hat nicht innerhalb einer Minute bestätigt"); false }
        }
    }

    /** Fehlermeldung nach einer Weile wieder ausblenden. */
    private suspend fun fadeResult(text: String?) { if (text == null) return; delay(10_000); if (result == text && step == null) result = null }

    /** Vom Zeichen am Reiter: gleich die Seite „Abgleich & Sync“ öffnen. */
    var openSync by mutableStateOf(false)

    /** Was gerade passiert (z. B. „Neue Lieder einlesen …“) und das Ergebnis danach – damit man sieht, dass etwas läuft. */
    private var stepState by mutableStateOf<String?>(null)
    private var resultState by mutableStateOf<String?>(null)
    var step: String?
        get() = stepState
        set(v) { if (v != null && v != stepState) AppLog.i("Sync", v); stepState = v }
    var result: String?
        get() = resultState
        set(v) { if (v != null && v != resultState) AppLog.i("Sync", "Ergebnis: $v"); resultState = v }
    /** Zuletzt vollständig mit dem PC abgeglichen (Uhrzeit), null = in dieser Sitzung noch nicht. */
    var lastOk by mutableStateOf<String?>(null)
        private set

    val transferring: Boolean get() = st?.let { it.connected && it.percent < 100 } == true
    /** Nur „arbeitet“, wenn wirklich etwas passiert: Ordner prüfen, übertragen (PC da) – nicht, wenn Syncthing nur auf den ausgeschalteten PC wartet. */
    val working: Boolean get() = transferring || step != null || st?.let { it.connected && (it.folderState == "scanning" || it.folderState.startsWith("sync")) } == true

    /** Zwei getrennte Verbindungen: die App-Verbindung (Kopplung, „Handy verbunden“ am PC) und Syncthing (überträgt die Dateien). */
    enum class Link { NOT_PAIRED, PC_OFFLINE, NEED_SETUP, READY, CONNECTED }

    fun link(): Link {
        Devices.seenTick   // Zustand lesen, damit die Anzeige mitläuft
        return when {
            st?.connected == true -> Link.CONNECTED
            Store.pairedDevices.isEmpty() -> Link.NOT_PAIRED
            Store.pairedDevices.none { Devices.isOnline(it.id) } -> Link.PC_OFFLINE
            st?.shared == true -> Link.READY
            else -> Link.NEED_SETUP
        }
    }

    /** Kurztext zur Verbindung – eindeutig, wer fehlt. */
    fun linkText(): String = when (link()) {
        Link.CONNECTED -> "verbunden"
        Link.NOT_PAIRED -> "noch nicht mit dem PC gekoppelt (Optionen › Meine Geräte)"
        Link.PC_OFFLINE -> "PC nicht erreichbar (PC aus, PC-App zu oder anderes Netz)"
        Link.NEED_SETUP -> "PC ist da, aber noch nicht eingerichtet"
        Link.READY -> "eingerichtet"
    }

    /**
     * Synchronisation gesperrt, solange Handy und PC verschiedene App-Versionen haben (null = erlaubt). Verbinden, Musik hören und
     * Steuern gehen weiter; Sync, Syncthing und Abgleich ruhen auf beiden Seiten. „Trotzdem nutzen“ gilt hierfür bewusst nicht.
     */
    fun syncBlock(): String? {
        Devices.seenTick
        val ctx = Library.appContext ?: return null
        val d = Store.pairedDevices.firstOrNull { Devices.isOnline(it.id) } ?: return null
        val pv = Devices.pcVersion(d.id) ?: return null
        val me = Devices.myVersion(ctx)
        if (pv == me) return null
        return "Version nicht aktuell (Smartphone $me, PC ${pv.ifEmpty { "alt" }}) – Synchronisation nicht möglich. Erst beide aktualisieren."
    }

    /** PC hat in den letzten Sekunden auf die App geantwortet (Ping im Hintergrund) – nur dann ist Synchronisation erlaubt und „verfügbar“ sichtbar. */
    var linkUp by mutableStateOf(false)
        private set
    /** Name des gekoppelten PCs (auch wenn gerade nicht erreichbar). */
    var pcName by mutableStateOf<String?>(null)
        private set

    /** Blockierend: einmal beim PC anklopfen. Setzt [linkUp] und [pcName]. */
    fun pingNow(): Boolean {
        pcName = (Store.pairedDevices.firstOrNull { Devices.isOnline(it.id) } ?: Store.pairedDevices.firstOrNull())?.name
        val up = pc()?.let { (dev, base) -> http("$base/pc/sync/status", dev) != null } ?: false
        if (up != linkUp) {
            linkUp = up
            note(if (up) "PC \"${pcName ?: "PC"}\" antwortet – verbunden" else "PC antwortet nicht – nicht verbunden, Synchronisation gesperrt")
            if (!up) { availOwn = false; availPeer = false; askFromPc = false }
        }
        return up
    }

    fun clock(): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date())
    val pending: Int get() = inbox?.size ?: 0

    /** Was der PC noch vom Handy braucht (Handy → PC), vom PC gemeldet; und der größte offene Stand seit „alles gleich“. */
    var peerNeeds by mutableStateOf(0)
        private set
    private var peakMe by mutableStateOf(0)
    private var peakPeer by mutableStateOf(0)

    /** „PC → Handy: noch 12 von 40 Dateien · Handy → PC: noch 3 von 5“ (null = nichts offen). */
    fun progressText(): String? {
        val s = st
        if (s == null || !s.connected) return null
        val parts = ArrayList<String>()
        if (s.needFiles > 0) parts += "PC → Smartphone: noch ${s.needFiles} von ${maxOf(peakMe, s.needFiles)} Dateien" + (if (s.needBytes > 0) " (${"%.0f".format(s.needBytes / 1048576.0)} MB)" else "")
        if (peerNeeds > 0) parts += "Smartphone → PC: noch $peerNeeds von ${maxOf(peakPeer, peerNeeds)} Dateien"
        return if (parts.isEmpty()) null else parts.joinToString("  ·  ")
    }

    /** Stand vom PC holen (was er noch vom Handy braucht). Blockiert – im Hintergrund aufrufen. */
    private fun refreshPeer() {
        val (dev, base) = pc() ?: run { peerNeeds = 0; return }
        http("$base/pc/sync/status", dev)?.let { t -> try { peerNeeds = JSONObject(t).optInt("fromPhone") } catch (e: Exception) { } }
    }

    /** Eine Seite des Vergleichs (wie am PC). */
    class Side(val name: String, val folder: String, val title: String, val artist: String, val album: String, val genre: String, val durationMs: Long, val size: Long,
               val kbps: Int, val ext: String, val cover: Boolean) {
        val lossless get() = ext in setOf("flac", "wav", "alac", "aiff", "ape")
        companion object {
            fun from(o: JSONObject?): Side? = o?.let {
                Side(it.optString("name"), it.optString("folder"), it.optString("t"), it.optString("a"), it.optString("al"), it.optString("g"), it.optLong("d"), it.optLong("s"),
                    it.optInt("kbps"), it.optString("ext"), it.optBoolean("cover"))
            }
        }
    }

    class InboxItem(val key: String, val how: String, val new: Side, val old: Side?, val act: String, val reason: String, val group: String, val sure: Boolean, val artist: String)

    /** Verlauf: was in letzter Zeit passiert ist (verbunden/getrennt, prüft, überträgt, Lieder eingelesen …) – ausklappbar unter Abgleich & Sync. */
    class Ev(val time: Long, val text: String)
    val log = androidx.compose.runtime.mutableStateListOf<Ev>()
    /** Routinemeldungen, die nichts Neues sagen: nicht im Verlauf. */
    private val quiet = listOf("Syncthing läuft", "Ordner: fertig", "Neue Lieder im Ordner suchen")
    fun note(text: String) {
        if (quiet.any { text.startsWith(it) }) return
        val l = log
        val now = System.currentTimeMillis()
        // dieselbe Meldung in den letzten 10 Minuten nicht nochmal (verhindert „verbunden / nicht verbunden“-Ketten)
        if (l.any { it.text == text && now - it.time < 600_000 }) return
        l.add(0, Ev(now, text))
        while (l.size > 40) l.removeAt(l.lastIndex)
    }

    private fun stateName(s: String) = when (s) {
        "scanning" -> "prüft den Ordner nach Änderungen"
        "syncing" -> "überträgt Dateien"
        "sync-preparing", "sync-waiting" -> "bereitet Übertragung vor"
        "idle" -> "fertig – nichts zu tun"
        "" -> "unbekannt"
        else -> s
    }

    private var loop = false

    /** Läuft, solange die App offen ist (aus MusicApp gestartet). */
    suspend fun poll() {
        if (loop) return
        loop = true
        var n = 0
        var wasBusy = true   // beim Start einmal nachsehen
        var prevRunning: Boolean? = null; var prevConn: Boolean? = null; var prevFolder: String? = null
        var needSince = 0L; var lastAuto = 0L
        var prevBlock: String? = null; var trashTried = false
        while (true) {
            st = withContext(Dispatchers.IO) { if (SyncEngine.running) try { SyncEngine.state() } catch (e: Exception) { null } else null }
            // Versionen unterschiedlich: einmal kurz Bescheid sagen, Syncthing ruht (SyncEngine.applyConditions)
            if (askFromPc && System.currentTimeMillis() - askSince > 55_000) askFromPc = false
            val blk = syncBlock()
            if (blk != prevBlock) {
                prevBlock = blk
                if (blk != null) { Devices.onMessage?.invoke("Version nicht aktuell – Synchronisation nicht möglich"); note(blk) }
                Library.appContext?.let { SyncEngine.recheck(it) }
            }
            withContext(Dispatchers.IO) { pingNow() }
            // Verlauf: nur Änderungen notieren
            val cur = st
            if (cur == null) { if (prevRunning != null) note(if (SyncEngine.running) "Syncthing antwortet nicht" else "Syncthing läuft nicht"); prevRunning = null }
            else {
                if (prevRunning == null) note("Syncthing läuft")
                prevRunning = true
                if (prevConn != null && prevConn != cur.connected) note(if (cur.connected) "PC verbunden" else "PC nicht (mehr) erreichbar")
                if (prevConn == null && !cur.connected) note("PC nicht erreichbar")
                prevConn = cur.connected
                // Papierkorb (30 Tage) soll immer an sein
                if (cur.folderPath != null && cur.trashDays == 0 && !trashTried) { trashTried = true; withContext(Dispatchers.IO) { SyncEngine.enableTrash() } }
                if (prevFolder != cur.folderState) { note("Ordner: " + stateName(cur.folderState)); prevFolder = cur.folderState }
            }
            // PC ist über die App erreichbar, Syncthing aber nicht verbunden (z. B. neue IP, Syncthing am PC neu gestartet):
            // nach 20 s von selbst neu einrichten (beide Seiten bekommen die aktuellen Adressen), danach höchstens alle 90 s
            if (Store.syncMode == 1 && SyncEngine.running && st != null && SyncEngine.pauseReason == null && (link() == Link.NEED_SETUP || link() == Link.READY)) {
                val now = System.currentTimeMillis()
                if (needSince == 0L) needSince = now
                if (now - needSince > (if (link() == Link.READY) 180_000 else 30_000) && now - lastAuto > 300_000) {
                    lastAuto = now
                    val dev = Store.pairedDevices.firstOrNull { Devices.isOnline(it.id) }
                    if (dev != null) {
                        note("PC erreichbar, aber nicht verbunden – richte neu ein …")
                        val r = withContext(Dispatchers.IO) { DeviceSync.askPcSyncthing(dev) }
                        note("Neu einrichten: $r")
                    }
                }
            } else needSince = 0L
            // Übertragung fertig (oder App gerade gestartet): Angekommenes in die Bibliothek holen
            val busy = transferring
            st?.let { if (it.connected && it.percent >= 100 && it.folderState == "idle") lastOk = clock() }
            if (wasBusy && !busy && st != null) { note("Neue Lieder im Ordner suchen (Übertragung vorbei oder App gestartet)"); onIndex?.invoke() }
            wasBusy = busy
            // Großer Sync: Hintergrund-Analyse ruht (Analysis.gate). Danach zuerst alles vom PC übernehmen, dann weiterrechnen.
            val big = st?.let { it.connected && (it.needFiles > 3 || it.needBytes > 5_000_000L) } == true || peerNeeds > 3
            if (big && !bigTransfer) note("Großer Sync – Hintergrund-Analyse ruht, bis er fertig ist")
            if (!big && bigTransfer) Library.appContext?.let { c ->
                note("Sync fertig – übernehme Ergebnisse vom PC, dann geht die Analyse weiter")
                withContext(Dispatchers.IO) {
                    try { MeasShare.forget(); IdentityCheck.forget(); if (SharedData.sync(c)) onShared?.invoke() } catch (e: Exception) { }
                }
                Analysis.kick(c)
            }
            bigTransfer = big
            // während großer Übertragungen zwischendurch alle ~2 Minuten, damit schon Angekommenes erscheint
            if (busy && n % 60 == 59) onIndex?.invoke()
            if (n % 6 == 0) { refreshInbox(); Library.appContext?.let { pushFast(it) } }
            // offene Dateien in beide Richtungen merken („noch 12 von 40“); der PC meldet seinen Teil
            if (transferring || peerNeeds > 0 || n % 6 == 2) withContext(Dispatchers.IO) { refreshPeer() }
            (st?.needFiles ?: 0).let { if (it == 0 && peakMe > 0) TransferLog.add("Dateien vom PC", peakMe); peakMe = if (it == 0) 0 else maxOf(peakMe, it) }
            if (peerNeeds == 0 && peakPeer > 0) TransferLog.add("Dateien an den PC", peakPeer)
            peakPeer = if (peerNeeds == 0) 0 else maxOf(peakPeer, peerNeeds)
            // Automatik aus: nachsehen, ob sich hier oder am PC etwas geändert hat (alle ~60 s)
            if (n % 12 == 5) withContext(Dispatchers.IO) { checkAvail() }
            // gemeinsame App-Daten (Zuordnungen, Genres, gesperrt …) mit dem PC abgleichen
            if (n % 12 == 3) Library.appContext?.let { c -> if (withContext(Dispatchers.IO) { try { SharedData.sync(c) } catch (e: Exception) { false } }) onShared?.invoke() }
            n++
            delay(if (transferring) 2000 else 5000)
        }
    }

    /** Protokoll des PCs (für „Protokoll herunterladen“), null = kein PC erreichbar. Nicht auf dem Haupt-Thread. */
    fun pcLog(): String? {
        val (dev, base) = pc() ?: return null
        return http("$base/pc/log", dev)?.let { try { JSONObject(it).optString("log") } catch (e: Exception) { null } }
    }

    /** Stand der geteilten Hintergrundaufgaben am PC (für die gemeinsame Anzeige); null = PC nicht erreichbar. */
    /** Bibliotheksvergleich mit dem PC: eigene Liste hinschicken, Unterschiede zurück; null = PC nicht erreichbar. */
    fun libCompare(): JSONObject? {
        val (dev, base) = pc() ?: return null
        return http("$base/pc/libcompare", dev, LibCheck.json().toString())?.let { try { JSONObject(it) } catch (e: Exception) { null } }
    }

    /** Gesamtübersicht des PCs (gleicher Aufbau wie [Analysis.overviewJson]); null = nicht erreichbar. */
    fun pcOverview(): JSONObject? {
        val (dev, base) = pc() ?: return null
        return http("$base/pc/overview", dev)?.let { try { JSONObject(it) } catch (e: Exception) { null } }
    }

    fun pcWork(): JSONObject? {
        val (dev, base) = pc() ?: return null
        return http("$base/pc/work", dev)?.let { try { JSONObject(it) } catch (e: Exception) { null } }
    }

    private fun pc(): Pair<PairedDevice, String>? {
        val d = Store.pairedDevices.firstOrNull { Devices.isOnline(it.id) } ?: return null
        val a = Devices.addressOf(d.id) ?: return null
        return d to "http://$a:${Devices.PC_PORT}"
    }

    private fun http(url: String, dev: PairedDevice, post: String? = null): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 15000
        headers(dev).forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (post != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(post.toByteArray(Charsets.UTF_8)) }
        }
        try { if (c.responseCode in 200..299) c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    fun headers(dev: PairedDevice) = mapOf("X-Dev" to Store.deviceId, "X-Key" to dev.key, "X-Ver" to Devices.myVersionCached, "X-Proto" to Devices.PROTO.toString())

    suspend fun refreshInbox() {
        val (dev, base) = pc() ?: run { inbox = null; return }
        val text = withContext(Dispatchers.IO) { http("$base/pc/inbox", dev) } ?: run { inbox = null; return }
        try {
            val o = JSONObject(text)
            pcBusy = o.optBoolean("busy"); pcInfo = o.optString("info")
            val a = o.optJSONArray("items") ?: JSONArray()
            inbox = (0 until a.length()).mapNotNull { i ->
                val x = a.getJSONObject(i)
                val nw = Side.from(x.optJSONObject("new")) ?: return@mapNotNull null
                InboxItem(x.optString("key"), x.optString("how"), nw, Side.from(x.optJSONObject("old")), x.optString("act"), x.optString("reason"),
                    x.optString("group"), x.optBoolean("sure"), x.optString("artist"))
            }
        } catch (e: Exception) { }
    }

    /** Entscheidungen an den PC schicken (acts null = jeweils die Empfehlung). */
    suspend fun decide(keys: List<String>, acts: Map<String, String>? = null): Boolean {
        val (dev, base) = pc() ?: return false
        val body = JSONObject().put("keys", JSONArray(keys)).apply { if (acts != null) put("acts", JSONObject(acts as Map<*, *>)) }.toString()
        val ok = withContext(Dispatchers.IO) { http("$base/pc/inbox/act", dev, body) } != null
        // Liste gleich ohne die erledigten zeigen, dann vom PC neu holen
        if (ok) inbox = inbox?.filter { it.key !in keys }
        delay(1500); refreshInbox()
        return ok
    }

    /** Adresse zum Probehören (Datei vom PC, mit Kopfzeilen). */
    fun fileUrl(key: String, which: String): Pair<String, Map<String, String>>? {
        val (dev, base) = pc() ?: return null
        return "$base/pc/inbox/file?key=${URLEncoder.encode(key, "UTF-8")}&w=$which" to headers(dev)
    }

    // ---------- „Automatisch synchronisieren“ aus: Hinweis „Synchronisation verfügbar“ ----------

    /** Hat sich hier / am PC etwas geändert, seit zuletzt abgeglichen wurde? */
    var availOwn by mutableStateOf(false)
        private set
    var availPeer by mutableStateOf(false)
        private set
    @Volatile var availKey = ""
    /** Hinweis zeigen: Automatik aus, es gibt Änderungen, und er wurde nicht weggewischt. */
    val available: Boolean get() = linkUp && Store.syncMode == 1 && !Store.autoSyncBoth && syncBlock() == null && (availOwn || availPeer) && availKey != Store.availDismissed && step == null

    /** Stand des Musikordners: Anzahl, Größe, neueste Änderung (ohne Punkt-Ordner wie .musikplayer und ohne Eingang). Blockiert – nicht im Hauptthread. */
    fun folderSig(): String {
        // Nur Grundlegendes zählt: Lieder (Anzahl, Größe, Namen) und Playlist-Dateien – Hören, Songtexte, Cover lösen nichts aus
        var n = 0L; var size = 0L; var names = 0L
        val ext = setOf("mp3", "flac", "m4a", "ogg", "opus", "wav", "aac", "wma", "m3u8", "m3u")
        try {
            val root = PlaylistFiles.root()
            root.walkTopDown().onEnter { d -> d == root || (!d.name.startsWith(".") && !d.name.equals("_Eingang", true) && !d.name.equals("Eingang", true)) }
                .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in ext }
                .forEach { n++; size += it.length(); names += it.relativeTo(root).path.lowercase().hashCode().toLong() }
        } catch (e: Exception) { }
        return "v2:$n:$size:$names"
    }

    /** Blockierend aufrufen (Hintergrund). Setzt [availOwn]/[availPeer]; mit Automatik an gibt es nichts anzuzeigen. */
    fun checkAvail() {
        if (Store.syncMode != 1 || Store.autoSyncBoth || !linkUp) { availOwn = false; availPeer = false; return }
        val sig = folderSig()
        if (!Store.lastSyncSig.startsWith("v2:")) Library.appContext?.let { Store.setLastSyncSig(it, sig) }   // neues Format: heutiger Stand gilt als gleich
        availOwn = sig != Store.lastSyncSig
        var peerSig = ""
        pc()?.let { (dev, base) ->
            http("$base/pc/sync/avail", dev)?.let { t -> try { val o = JSONObject(t); availPeer = o.optBoolean("changed"); peerSig = o.optString("sig") } catch (e: Exception) { } }
        } ?: run { availPeer = false }
        availKey = "$sig|$peerSig"
    }

    fun dismissAvail(ctx: android.content.Context) { Store.setAvailDismissed(ctx.applicationContext, availKey) }

    fun setAuto(ctx: android.content.Context, on: Boolean) {
        Store.setAutoSync(ctx.applicationContext, on)
        // Automatik aus: nicht mitten in einer Datei abbrechen, sondern sanft beenden (laufende Dateien fertig, einlesen, dann ruhen)
        if (!on) kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { stopSoft(ctx.applicationContext) }
        else SyncEngine.recheck(ctx)
        Thread { checkAvail() }.start()
        // dem PC mitteilen ist nicht nötig: der Schalter gilt pro Gerät
    }

    /** „Stoppen“ gewünscht – ein laufender „Jetzt synchronisieren“ beendet sich sanft. */
    @Volatile var stopRequested = false
    /** Sanftes Beenden läuft gerade. */
    var stopping by mutableStateOf(false)
        private set

    /** Wartet, bis die gerade übertragenen Dateien fertig sind (höchstens 90 s), neue fängt Syncthing in der Zeit kaum an. */
    private suspend fun finishCurrentFiles() {
        val current = withContext(Dispatchers.IO) { try { SyncEngine.inProgress() } catch (e: Exception) { emptySet() } }
        if (current.isEmpty()) return
        AppLog.i("Sync", "Sanft beenden: ${current.size} Datei(en) laufen noch")
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 90_000) {
            step = "Beendet … ${current.size} laufende Datei(en) noch fertig übertragen"
            delay(2000)
            val now = withContext(Dispatchers.IO) { try { SyncEngine.inProgress() } catch (e: Exception) { emptySet() } }
            if (now.none { it in current }) break
        }
    }

    /**
     * Synchronisation sanft stoppen (Schalter „Automatisch“ aus oder „Stoppen“): was gerade übertragen wird, noch fertig machen,
     * Angekommenes einlesen, dann ruht Syncthing. Nichts wird mitten in einer Datei abgeschnitten; der Rest folgt beim nächsten Sync.
     */
    suspend fun stopSoft(ctx: android.content.Context) {
        if (syncing) { stopRequested = true; return }   // „Jetzt synchronisieren“ läuft: beendet sich selbst sanft
        if (stopping) return
        val s = withContext(Dispatchers.IO) { if (SyncEngine.running) try { SyncEngine.state() } catch (e: Exception) { null } else null }
        val active = Store.syncMode == 1 && SyncEngine.running && !SyncEngine.paused && s != null && s.connected &&
            (s.percent < 100 || s.needFiles > 0 || s.folderState.startsWith("sync"))
        if (!active) { withContext(Dispatchers.IO) { SyncEngine.applyConditions(ctx) }; Thread { checkAvail() }.start(); return }
        stopping = true
        SyncEngine.windDown = true
        try {
            finishCurrentFiles()
        } finally {
            SyncEngine.windDown = false
            withContext(Dispatchers.IO) { SyncEngine.applyConditions(ctx) }
            step = "Neue Lieder einlesen …"
            try { onIndex?.invoke() } catch (e: Exception) { }
            step = null
            stopping = false
            result = "Synchronisation gestoppt – Übertragenes ist übernommen, der Rest folgt beim nächsten Sync"
            note("Sync sanft beendet")
            withContext(Dispatchers.IO) { checkAvail() }
        }
        fadeResult(result)
    }

    /** Knopf „Stoppen“. */
    fun requestStop(ctx: android.content.Context) {
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { stopSoft(ctx.applicationContext) }
    }

    /** Läuft gerade ein manueller Sync? (verhindert Doppelstart) */
    @Volatile private var syncing = false

    /**
     * „Jetzt synchronisieren“: Syncthing aufwecken (beide Seiten), Playlists schreiben, Ordner prüfen, warten bis nichts mehr offen ist,
     * Stand merken, bei ausgeschalteter Automatik wieder schlafen legen. [peer] = der PC hat es ausgelöst (dann ihn nicht nochmal rufen).
     */
    suspend fun syncNow(peer: Boolean = false) {
        if (syncing) return
        syncBlock()?.let { result = it; note(it); return }
        if (!peer && !withContext(Dispatchers.IO) { pingNow() }) {
            result = "PC nicht verbunden – Synchronisation nicht möglich"; note("Synchronisation abgelehnt: PC antwortet nicht")
            fadeResult(result); return
        }
        syncing = true
        stopRequested = false
        result = null
        val ctx = Library.appContext
        if (!peer && !askPc()) { step = null; syncing = false; fadeResult(result); return }
        step = "Weckt den Abgleich …"
        prep = true
        SyncEngine.manual = true
        var ok = false
        try {
            withContext(Dispatchers.IO) {
                if (ctx != null) { try { PlaylistFiles.exportAll(ctx) } catch (e: Exception) { }; SyncEngine.applyConditions(ctx) }
                if (SyncEngine.running) try { SyncEngine.rescan() } catch (e: Exception) { }
            }
            delay(2500)
            step = "Wartet auf die Verbindung zum PC …"
            prep = false
            // Zeitgrenzen nach der Uhr (langsame Antworten zählen mit): höchstens 10 Minuten insgesamt,
            // 2 Minuten ohne Verbindung, 3 Minuten ohne jeden Fortschritt → abbrechen und Bescheid sagen statt endlos zu warten
            var calm = 0; var offline = 0
            val start = System.currentTimeMillis()
            var lastSig = ""; var lastChange = start; var offlineSince = 0L
            var stalled = false
            var stopped = false
            while (System.currentTimeMillis() - start < 600_000) {
                // „Stoppen“ bzw. Automatik aus: laufende Dateien fertig machen, dann raus (danach wird eingelesen)
                if (stopRequested) { finishCurrentFiles(); stopped = true; break }
                st = withContext(Dispatchers.IO) { if (SyncEngine.running) try { SyncEngine.state() } catch (e: Exception) { null } else null }
                val s = st
                // Der PC meldet, ob er selbst noch den Ordner prüft oder noch etwas vom Handy braucht
                val pcSt = withContext(Dispatchers.IO) { pc()?.let { (dev, base) -> http("$base/pc/sync/status", dev)?.let { try { JSONObject(it) } catch (e: Exception) { null } } } }
                if (pcSt != null) peerNeeds = pcSt.optInt("fromPhone")
                val pcBusy = pcSt != null && (pcSt.optBoolean("prep") || pcSt.optInt("fromPhone") > 0 || pcSt.optString("state") != "idle")
                val now = System.currentTimeMillis()
                if (s == null || !s.connected) {
                    if (offline++ == 0) offlineSince = now
                    step = "Wartet auf die Verbindung zum PC … (${(now - offlineSince) / 1000} s)"
                    if (now - offlineSince > 120_000) break
                    calm = 0
                }
                else {
                    offline = 0
                    val busy = s.folderState != "idle" || s.percent < 100 || s.needBytes > 0 || s.needFiles > 0 || pcBusy
                    if (busy) { calm = 0; step = if (s.percent < 100) "Überträgt … ${s.percent} %" else "Gleicht mit dem PC ab …" } else calm++
                    if (calm >= 6) { ok = true; break }   // 12 s Ruhe, damit nachgereichte Dateien nicht verpasst werden
                    val sig = "${s.percent}|${s.needBytes}|${s.needFiles}|${s.folderState}|$peerNeeds"
                    if (sig != lastSig) { lastSig = sig; lastChange = now }
                    else if (calm == 0 && now - lastChange > 180_000) { stalled = true; AppLog.w("Sync", "Abgebrochen: 3 Minuten kein Fortschritt ($sig)"); break }
                }
                delay(2000)
            }
            step = "Neue Lieder einlesen …"
            onIndex?.invoke()
            refreshInbox()
            if (ok) {
                delay(3000)
                withContext(Dispatchers.IO) { ctx?.let { Store.setLastSyncSig(it, folderSig()) } }
                result = "Synchronisation erfolgreich ✓ ${clock()}"; note("Sync auf Knopfdruck: fertig")
                Devices.onMessage?.invoke("Synchronisation erfolgreich ✓")
            } else {
                val s2 = st
                result = when {
                    stopped -> "Synchronisation gestoppt – Übertragenes ist übernommen, der Rest folgt beim nächsten Sync"
                    s2 == null || !s2.connected -> "Kein Abgleich: Syncthing hat keine Verbindung zum PC bekommen (siehe Verlauf und Protokoll)"
                    stalled -> "Abgebrochen: 3 Minuten kein Fortschritt – später noch einmal versuchen"
                    else -> "Kein vollständiger Abgleich – Zeitgrenze erreicht, noch Arbeit offen"
                }
                note("Sync auf Knopfdruck: unvollständig" + if (s2 == null) " (Syncthing antwortet nicht)" else if (!s2.connected) " (keine Verbindung zum PC)" else "")
            }
        } finally {
            step = null
            prep = false
            SyncEngine.manual = false
            withContext(Dispatchers.IO) { ctx?.let { SyncEngine.applyConditions(it) }; checkAvail() }
            syncing = false
            stopRequested = false
        }
        if (!ok) fadeResult(result)
    }
}
