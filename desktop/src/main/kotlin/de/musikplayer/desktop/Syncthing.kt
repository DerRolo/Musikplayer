package de.musikplayer.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Syncthing am PC: läuft es, welcher Ordner wird geteilt, ist der Papierkorb (Dateiversionierung) an?
 * Liest Adresse und API-Schlüssel aus Syncthings config.xml und spricht nur mit diesem PC (localhost).
 * Außerdem: Papierkorb „.stversions“ ansehen und Lieder daraus zurückholen.
 */
object Syncthing {
    const val DOWNLOAD = "https://syncthing.net/downloads/"
    const val DAYS = 30

    data class Folder(val id: String, val label: String, val path: String, val versioning: String, val days: Int)
    data class Status(val installed: Boolean, val running: Boolean, val folder: Folder?, val error: String? = null)

    private fun configFile(): File? {
        val home = System.getProperty("user.home")
        val cands = listOfNotNull(
            System.getenv("LOCALAPPDATA")?.let { File(it, "Syncthing/config.xml") },
            File(home, "AppData/Local/Syncthing/config.xml"),
            File(home, ".local/state/syncthing/config.xml"),
            File(home, ".config/syncthing/config.xml")
        )
        return cands.firstOrNull { it.isFile }
    }

    /** Adresse, Schlüssel, https? – vom installierten Syncthing oder vom mitgelieferten (in der App gestartet). */
    private fun gui(): Triple<String, String, Boolean>? = externalGui() ?: if (Managed.running) Triple(Managed.GUI, Managed.key(), false) else null

    private fun externalGui(): Triple<String, String, Boolean>? {
        val xml = configFile()?.readText() ?: return null
        val gui = Regex("<gui[^>]*>([\\s\\S]*?)</gui>").find(xml) ?: return null
        val tls = Regex("tls=\"true\"").containsMatchIn(gui.value.substringBefore('>'))
        val addr = Regex("<address>([^<]+)</address>").find(gui.groupValues[1])?.groupValues?.get(1) ?: "127.0.0.1:8384"
        val key = Regex("<apikey>([^<]+)</apikey>").find(gui.groupValues[1])?.groupValues?.get(1) ?: return null
        return Triple(addr.replace("0.0.0.0", "127.0.0.1"), key, tls)
    }

    private fun call(method: String, path: String, body: String? = null): String? {
        val (addr, key, tls) = gui() ?: return null
        val c = URL((if (tls) "https://" else "http://") + addr + path).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection) trustLocal(c)
        c.connectTimeout = 2000; c.readTimeout = 5000
        c.requestMethod = method
        c.setRequestProperty("X-API-Key", key)
        try {
            if (body != null) {
                c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            if (c.responseCode !in 200..299) return null
            return c.inputStream.use { String(it.readBytes()) }
        } catch (e: java.io.IOException) {
            // Syncthing antwortet nicht (Zeitüberschreitung o. Ä.): kein Absturz der Abgleich-Schleife, der nächste Durchlauf versucht es neu
            return null
        } finally { c.disconnect() }
    }

    /** Syncthing-Oberfläche hat ein eigenes Zertifikat – nur für localhost vertrauen. */
    private fun trustLocal(c: HttpsURLConnection) {
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(a: Array<X509Certificate>, b: String) {}
            override fun checkServerTrusted(a: Array<X509Certificate>, b: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ctx = SSLContext.getInstance("TLS"); ctx.init(null, tm, null)
        c.sslSocketFactory = ctx.socketFactory
        c.hostnameVerifier = HostnameVerifier { h, _ -> h == "127.0.0.1" || h == "localhost" }
    }

    /** Stand für den gewählten Ordner [dir]. */
    fun status(dir: String?): Status {
        val installed = configFile() != null || Managed.available()
        if (!installed) return Status(false, false, null)
        val text = try { call("GET", "/rest/config/folders") } catch (e: Exception) { null } ?: return Status(true, false, null)
        val arr = try { JSONArray(text) } catch (e: Exception) { return Status(true, true, null, "Antwort nicht lesbar") }
        val want = dir?.let { File(it).absolutePath.trimEnd('\\', '/').lowercase() }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val p = File(o.optString("path")).absolutePath.trimEnd('\\', '/').lowercase()
            if (want != null && p == want) {
                val v = o.optJSONObject("versioning")
                return Status(true, true, Folder(o.optString("id"), o.optString("label"), o.optString("path"), v?.optString("type").orEmpty(),
                    v?.optJSONObject("params")?.optString("cleanoutDays")?.toIntOrNull() ?: 0))
            }
        }
        return Status(true, true, null)
    }

    /** Papierkorb für den Ordner einschalten: gelöschte/ersetzte Dateien 30 Tage in „.stversions“ aufheben. */
    fun enableTrash(f: Folder): Boolean = try {
        val path = "/rest/config/folders/" + java.net.URLEncoder.encode(f.id, "UTF-8")
        val o = JSONObject(call("GET", path) ?: "{}")
        o.put("versioning", JSONObject().put("type", "trashcan").put("params", JSONObject().put("cleanoutDays", DAYS.toString())))
        call("PUT", path, o.toString()) != null
    } catch (e: Exception) { false }

    /** Ist ein Syncthing erreichbar (installiert oder mitgeliefert)? Startet das mitgelieferte, wenn keins installiert ist. */
    fun ensureRunning(): Boolean {
        if (externalGui() == null && Managed.available()) Managed.start()
        return try { call("GET", "/rest/system/ping") != null } catch (e: Exception) { false }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /**
     * „Mit Handy verbinden“ – alles in einem Schritt: am PC den Ordner (mit Papierkorb) anlegen bzw. finden und das Handy eintragen,
     * dann das eingebaute Syncthing am Handy mit dem PC und demselben Ordner einrichten. Ergebnis: (ok, Text).
     */
    fun setupWithPhone(dir: String): Pair<Boolean, String> {
        if (dir.isBlank() || !File(dir).isDirectory) return false to "Erst einen Ordner wählen"
        if (!ensureRunning()) return false to "Syncthing läuft nicht"
        val info = PhoneLink.stInfo() ?: return false to "Smartphone nicht erreichbar (oder Smartphone-App zu alt)"
        if (!info.optBoolean("available")) return false to "Syncthing ist für dieses Smartphone nicht in der App enthalten"
        val myId = call("GET", "/rest/system/status")?.let { JSONObject(it).optString("myID") } ?: return false to "Syncthing antwortet nicht"
        // Handy erst starten lassen (Kennung fehlt, solange es nicht läuft): Einrichten am Handy startet es und gibt die Kennung zurück
        var phoneId = info.optString("id")
        val folders = JSONArray(call("GET", "/rest/config/folders") ?: "[]")
        val want = File(dir).absolutePath.trimEnd('\\', '/').lowercase()
        var folder = (0 until folders.length()).map { folders.getJSONObject(it) }
            .firstOrNull { File(it.optString("path")).absolutePath.trimEnd('\\', '/').lowercase() == want }
        val folderId = folder?.optString("id") ?: "musikplayer-musik"
        val label = folder?.optString("label")?.ifBlank { null } ?: "Musik"
        val host = java.net.InetAddress.getLocalHost().hostName
        val myAddrs = java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<java.net.Inet4Address>().map { "tcp://${it.hostAddress}:22000" }
        val res = PhoneLink.stSetup(JSONObject().put("pcId", myId).put("pcName", host).put("addrs", JSONArray(myAddrs))
            .put("folderId", folderId).put("label", label)) ?: return false to "Smartphone hat nicht geantwortet"
        if (!res.optBoolean("ok")) return false to "Am Smartphone hat das Einrichten nicht geklappt"
        phoneId = res.optString("id").ifEmpty { phoneId }
        if (phoneId.isBlank()) return false to "Keine Kennung vom Smartphone"
        // Handy am PC eintragen
        val dev = JSONObject(call("GET", "/rest/config/devices/${enc(phoneId)}") ?: call("GET", "/rest/config/defaults/device") ?: "{}")
        val phoneAddr = PhoneLink.phoneHost()?.let { "tcp://$it:${info.optInt("port", 22001)}" }
        dev.put("deviceID", phoneId).put("name", "Smartphone (Musikplayer)").put("addresses", JSONArray(listOfNotNull(phoneAddr, "dynamic")))
        val had = call("GET", "/rest/config/devices/${enc(phoneId)}")?.let { JSONObject(it).optJSONArray("addresses")?.toString() }
        if (had != dev.optJSONArray("addresses").toString() &&
            call("PUT", "/rest/config/devices/${enc(phoneId)}", dev.toString()) == null && call("POST", "/rest/config/devices", dev.toString()) == null)
            return false to "Smartphone konnte nicht eingetragen werden"
        // nur direkt im eigenen Netz (wie am Handy)
        call("GET", "/rest/config/options")?.let { JSONObject(it) }?.takeIf { it.optBoolean("relaysEnabled", true) || it.optBoolean("globalAnnounceEnabled", true) }
            ?.let { call("PUT", "/rest/config/options", it.put("relaysEnabled", false).put("globalAnnounceEnabled", false).toString()) }
        // Ordner am PC anlegen/teilen, Papierkorb an
        val f = folder ?: JSONObject(call("GET", "/rest/config/defaults/folder") ?: "{}").put("id", folderId).put("label", label).put("path", dir)
        val ids = LinkedHashSet<String>()
        f.optJSONArray("devices")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("deviceID")?.let { ids += it } }
        ids += myId; ids += phoneId
        f.put("devices", JSONArray(ids.map { JSONObject().put("deviceID", it) })).put("fsWatcherEnabled", true).put("paused", false)
            .put("versioning", JSONObject().put("type", "trashcan").put("params", JSONObject().put("cleanoutDays", DAYS.toString())))
        if (call("PUT", "/rest/config/folders/${enc(folderId)}", f.toString()) == null && call("POST", "/rest/config/folders", f.toString()) == null)
            return false to "Ordner konnte nicht geteilt werden"
        return true to "Verbunden ✓ – Smartphone und PC gleichen jetzt ab"
    }

    /** Fortschritt des Handys für den Ordner [dir]: (verbunden, Prozent, offene Bytes); null = unbekannt. */
    fun phoneProgress(dir: String?): Triple<Boolean, Int, Long>? {
        val st = status(dir); val f = st.folder ?: return null
        val folder = JSONObject(call("GET", "/rest/config/folders/${enc(f.id)}") ?: return null)
        val myId = call("GET", "/rest/system/status")?.let { JSONObject(it).optString("myID") } ?: return null
        val devs = folder.optJSONArray("devices") ?: return null
        val others = (0 until devs.length()).mapNotNull { devs.optJSONObject(it)?.optString("deviceID") }.filter { it != myId }
        val conns = call("GET", "/rest/system/connections")?.let { JSONObject(it).optJSONObject("connections") }
        // das verbundene Gerät nehmen (sonst das erste)
        val dev = others.firstOrNull { conns?.optJSONObject(it)?.optBoolean("connected") == true } ?: others.firstOrNull() ?: return null
        val c = call("GET", "/rest/db/completion?folder=${enc(f.id)}&device=${enc(dev)}")?.let { JSONObject(it) } ?: return null
        return Triple(conns?.optJSONObject(dev)?.optBoolean("connected") == true, c.optDouble("completion", 0.0).toInt(), c.optLong("needBytes"))
    }

    /** Dateien, die Syncthing gerade überträgt (nicht die wartenden) – zum sanften Beenden. */
    fun inProgress(dir: String?): Set<String> = try {
        val f = status(dir).folder
        val a = f?.let { call("GET", "/rest/db/need?folder=${enc(it.id)}&perpage=200")?.let { t -> JSONObject(t).optJSONArray("progress") } }
        if (a == null) emptySet() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifEmpty { null } }.toSet()
    } catch (e: Exception) { emptySet() }

    /** Zustand für die Glocke: was Syncthing hier gerade tut und was das Handy noch braucht. */
    class Live(val connected: Boolean, val percent: Int, val phoneNeedItems: Int, val phoneNeedBytes: Long, val state: String, val needItems: Int)

    fun live(dir: String?): Live? = try {
        val f = status(dir).folder
        if (f == null) null else {
            val st = call("GET", "/rest/db/status?folder=${enc(f.id)}")?.let { JSONObject(it) }
            val folder = JSONObject(call("GET", "/rest/config/folders/${enc(f.id)}") ?: "{}")
            val myId = call("GET", "/rest/system/status")?.let { JSONObject(it).optString("myID") }
            val devs = folder.optJSONArray("devices")
            val others = if (devs == null) emptyList() else (0 until devs.length()).mapNotNull { devs.optJSONObject(it)?.optString("deviceID") }.filter { it != myId }
            val conns = call("GET", "/rest/system/connections")?.let { JSONObject(it).optJSONObject("connections") }
            val dev = others.firstOrNull { conns?.optJSONObject(it)?.optBoolean("connected") == true } ?: others.firstOrNull()
            val c = dev?.let { d -> call("GET", "/rest/db/completion?folder=${enc(f.id)}&device=${enc(d)}")?.let { JSONObject(it) } }
            Live(
                dev != null && conns?.optJSONObject(dev)?.optBoolean("connected") == true,
                c?.optDouble("completion", 0.0)?.toInt() ?: 0, c?.optInt("needItems") ?: 0, c?.optLong("needBytes") ?: 0L,
                st?.optString("state").orEmpty(), st?.optInt("needFiles") ?: 0
            )
        }
    } catch (e: Exception) { null }

    /** Andere Geräte im Ordner (z. B. eine frühere Syncthing-App am Handy): Kennung → Name. */
    fun otherDevices(dir: String?, keep: Set<String>): List<Pair<String, String>> {
        val f = status(dir).folder ?: return emptyList()
        val folder = JSONObject(call("GET", "/rest/config/folders/${enc(f.id)}") ?: return emptyList())
        val myId = call("GET", "/rest/system/status")?.let { JSONObject(it).optString("myID") } ?: return emptyList()
        val devs = folder.optJSONArray("devices") ?: return emptyList()
        val names = JSONArray(call("GET", "/rest/config/devices") ?: "[]").let { a -> (0 until a.length()).associate { a.getJSONObject(it).let { d -> d.optString("deviceID") to d.optString("name") } } }
        return (0 until devs.length()).mapNotNull { devs.optJSONObject(it)?.optString("deviceID") }.filter { it != myId && it !in keep }.map { it to (names[it] ?: it.take(7)) }
    }

    /** Gerät aus dem Ordner nehmen (z. B. alte Syncthing-App am Handy). */
    fun removeFromFolder(dir: String?, deviceId: String): Boolean {
        val f = status(dir).folder ?: return false
        val path = "/rest/config/folders/${enc(f.id)}"
        val folder = JSONObject(call("GET", path) ?: return false)
        val devs = folder.optJSONArray("devices") ?: return false
        folder.put("devices", JSONArray((0 until devs.length()).mapNotNull { devs.optJSONObject(it) }.filter { it.optString("deviceID") != deviceId }))
        return call("PUT", path, folder.toString()) != null
    }

    /** Ordner sofort neu einlesen lassen (z. B. nach „Sync“ oder neuen Liedern aus dem Eingang). */
    fun rescan(dir: String?): Boolean = try {
        val f = status(dir).folder
        f != null && call("POST", "/rest/db/scan?folder=${enc(f.id)}") != null
    } catch (e: Exception) { false }

    /** Alles anhalten / weiterlaufen lassen. */
    fun pause(on: Boolean) = call("POST", if (on) "/rest/system/pause" else "/rest/system/resume") != null

    /**
     * Mitgeliefertes Syncthing (syncthing.exe in der App), falls keins installiert ist: eigener Ordner unter
     * %APPDATA%\Musikplayer\syncthing, Oberfläche nur an diesem PC (Port 8386).
     */
    object Managed {
        const val GUI = "127.0.0.1:8386"
        @Volatile var running = false
            private set
        private var proc: Process? = null

        fun exe(): File? = System.getProperty("compose.application.resources.dir")?.let { File(it, "syncthing.exe") }?.takeIf { it.isFile }
        fun available() = exe() != null

        fun key(): String {
            if (Prefs.stKey.isBlank()) { Prefs.stKey = java.util.UUID.randomUUID().toString().replace("-", ""); Prefs.save() }
            return Prefs.stKey
        }

        @Synchronized
        fun start() {
            if (proc?.isAlive == true) return
            val exe = exe() ?: return
            val home = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Musikplayer/syncthing").apply { mkdirs() }
            val pb = ProcessBuilder(exe.path, "serve", "--home", home.path, "--no-browser", "--gui-address", "http://$GUI", "--gui-apikey", key())
            pb.environment()["STNODEFAULTFOLDER"] = "1"; pb.environment()["STNOUPGRADE"] = "1"
            pb.redirectErrorStream(true)
            proc = pb.start().also { p -> Thread { p.inputStream.bufferedReader().forEachLine { } }.apply { isDaemon = true }.start() }
            running = true
            Runtime.getRuntime().addShutdownHook(Thread { proc?.destroy() })
            // kurz warten, bis die Oberfläche antwortet
            repeat(20) { if (try { URL("http://$GUI/rest/noauth/health").openStream().close(); true } catch (e: Exception) { false }) return; Thread.sleep(500) }
        }
    }

    /** Eine Datei im Syncthing-Papierkorb. [orig] = Ziel beim Zurückholen. */
    data class Trashed(val file: File, val orig: File, val name: String, val deleted: Long)

    /** Inhalt von „<Ordner>/.stversions“ (neueste zuerst, höchstens 500). */
    fun trash(dir: String?): List<Trashed> {
        val root = dir?.let { File(it) } ?: return emptyList()
        val vdir = File(root, ".stversions")
        if (!vdir.isDirectory) return emptyList()
        val out = ArrayList<Trashed>()
        vdir.walkTopDown().filter { it.isFile }.forEach { f ->
            // Papierkorb-Art: gleiche Pfade wie im Ordner; andere Arten hängen „~JJJJMMTT-hhmmss“ an
            val rel = f.relativeTo(vdir).path
            val clean = rel.replace(Regex("~\\d{8}-\\d{6}(?=\\.[^.\\\\/]+$|$)"), "")
            // nur echt Gelöschtes: ältere Fassungen noch vorhandener Dateien (z. B. geänderte Playlists) gehören nicht in den Papierkorb
            val orig = File(root, clean)
            if (!orig.exists()) out += Trashed(f, orig, File(clean).name, f.lastModified())
        }
        return out.sortedByDescending { it.deleted }.take(500)
    }

    /** Zurück an den alten Ort (nur wenn dort nichts liegt). */
    fun restore(t: Trashed): Boolean {
        if (t.orig.exists()) return false
        t.orig.parentFile?.mkdirs()
        return t.file.renameTo(t.orig)
    }
}
