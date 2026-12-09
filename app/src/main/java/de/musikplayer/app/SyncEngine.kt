package de.musikplayer.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Eingebautes Syncthing auf dem Handy: Das Programm liegt in der App (lib/arm64-v8a/libsyncthing.so) und läuft im
 * Hintergrund-Dienst „Für meine Geräte erreichbar“. Eingerichtet wird es nur über seine Schnittstelle auf diesem Handy
 * (127.0.0.1) – Geräte, Ordner, Papierkorb. Keine extra App, kein Browser.
 * Eigene Ports (Oberfläche 8385, Verbindungen 22001), damit es neben einer anderen Syncthing-App laufen kann.
 */
object SyncEngine {
    const val GUI = "127.0.0.1:8385"
    const val PORT = 22001
    const val FOLDER_ID = "musikplayer-musik"
    const val TRASH_DAYS = 30

    @Volatile private var wanted = false
    @Volatile private var proc: Process? = null
    private var thread: Thread? = null
    private val log = ArrayDeque<String>()

    /** Zustand für die Anzeige. */
    var running by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var pauseReason by mutableStateOf<String?>(null)
        private set
    /** Gerade von Hand synchronisiert („Jetzt synchronisieren“): Syncthing darf trotz ausgeschalteter Automatik laufen. */
    @Volatile var manual = false
    /** Sanft beenden läuft: Syncthing bleibt noch an, bis die gerade übertragenen Dateien fertig sind (SyncActivity.stopSoft). */
    @Volatile var windDown = false
    /** Was zuletzt an Syncthing gemeldet wurde (null = noch nichts seit dem Start; Syncthing kann aus der letzten Sitzung noch pausiert sein). */
    @Volatile private var applied: Boolean? = null

    fun binary(ctx: Context): File? = File(ctx.applicationInfo.nativeLibraryDir, "libsyncthing.so").takeIf { it.isFile }
    fun available(ctx: Context) = binary(ctx) != null
    private fun home(ctx: Context) = File(ctx.filesDir, "syncthing").apply { mkdirs() }

    fun lastLog(): List<String> = synchronized(log) { log.toList() }

    /** Starten (Dienst): läuft weiter, bis [stop]; stürzt es ab, startet es nach 5 s neu. */
    @Synchronized
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        val bin = binary(app) ?: return
        if (wanted) return
        wanted = true
        thread = Thread({
            var lastCond = 0L
            while (wanted) {
                try {
                    val pb = ProcessBuilder(bin.path, "serve", "--home", home(app).path, "--no-browser",
                        "--gui-address", "http://$GUI", "--gui-apikey", Store.stApiKey(app))
                    pb.environment().apply {
                        put("HOME", home(app).path); put("STNOUPGRADE", "1"); put("STNODEFAULTFOLDER", "1"); put("STNORESTART", "1")
                    }
                    pb.redirectErrorStream(true)
                    val p = pb.start()
                    proc = p; running = true; applied = null
                    // Ausgabe lesen (sonst blockiert der Prozess), die letzten Zeilen merken
                    Thread { p.inputStream.bufferedReader().forEachLine { l -> synchronized(log) { log.addLast(l); while (log.size > 60) log.removeFirst() } } }.start()
                    var configured = false
                    while (wanted && p.isAlive) {
                        if (!configured && ping()) configured = prepare()
                        if (System.currentTimeMillis() - lastCond > 30_000) { applyConditions(app); lastCond = System.currentTimeMillis() }
                        Thread.sleep(2000)
                    }
                    if (p.isAlive) p.destroy()
                } catch (e: Exception) {
                    synchronized(log) { log.addLast("Start fehlgeschlagen: ${e.message}") }
                }
                running = false; proc = null
                if (wanted) Thread.sleep(5000)
            }
        }, "Syncthing")
        thread?.isDaemon = true
        thread?.start()
    }

    @Synchronized
    fun stop() {
        wanted = false
        proc?.destroy()
        running = false
    }

    // ---------- Schnittstelle (REST) ----------

    private fun call(method: String, path: String, body: String? = null, ctx: Context? = null): String? = try {
        val c = URL("http://$GUI$path").openConnection() as HttpURLConnection
        c.connectTimeout = 2000; c.readTimeout = 10000
        c.requestMethod = method
        c.setRequestProperty("X-API-Key", Store.stApiKeyOrEmpty())
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        try { if (c.responseCode in 200..299) c.inputStream.use { String(it.readBytes()) } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    fun ping(): Boolean = call("GET", "/rest/system/ping") != null

    /** Einmal nach dem Start: eigene Ports, keine Standard-Ordner. Ändert sich etwas, startet Syncthing neu. */
    private fun prepare(): Boolean {
        val o = call("GET", "/rest/config/options")?.let { JSONObject(it) } ?: return false
        val listen = JSONArray(listOf("tcp://0.0.0.0:$PORT", "quic://0.0.0.0:$PORT"))
        // nur direkt im eigenen Netz: keine Relais, keine globale Suche (am Handy gibt es dafür keine Namensauflösung)
        if (o.optJSONArray("listenAddresses")?.toString() != listen.toString() || o.optBoolean("relaysEnabled", true) || o.optBoolean("globalAnnounceEnabled", true)) {
            o.put("listenAddresses", listen).put("urAccepted", -1).put("crashReportingEnabled", false)
                .put("relaysEnabled", false).put("globalAnnounceEnabled", false).put("natEnabled", false)
            call("PUT", "/rest/config/options", o.toString())
            call("POST", "/rest/system/restart")
        }
        return true
    }

    /** Eigene Geräte-Kennung (null = läuft nicht). */
    fun myId(): String? = call("GET", "/rest/system/status")?.let { JSONObject(it).optString("myID").ifEmpty { null } }

    /**
     * Mit dem PC verbinden: Gerät „PC“ eintragen und den gemeinsamen Ordner [folderId] am Pfad [path] anlegen
     * (beide Geräte, Papierkorb 30 Tage, Änderungen sofort). Vorlage sind Syncthings eigene Standardwerte.
     */
    fun configure(pcId: String, pcName: String, addrs: List<String>, folderId: String, label: String, path: String): Boolean {
        val me = myId() ?: return false
        val dev = (call("GET", "/rest/config/devices/$pcId") ?: call("GET", "/rest/config/defaults/device"))?.let { JSONObject(it) } ?: return false
        val old = dev.optJSONArray("addresses")?.toString()
        dev.put("deviceID", pcId).put("name", pcName).put("addresses", JSONArray(addrs + "dynamic")).put("autoAcceptFolders", false)
        // nur schreiben, wenn sich etwas ändert – jedes Schreiben startet die Verbindungsversuche neu
        if (old != dev.optJSONArray("addresses").toString() || call("GET", "/rest/config/devices/$pcId") == null) {
            if (call("PUT", "/rest/config/devices/$pcId", dev.toString()) == null && call("POST", "/rest/config/devices", dev.toString()) == null) return false
        }
        val f = (call("GET", "/rest/config/folders/$folderId") ?: call("GET", "/rest/config/defaults/folder"))?.let { JSONObject(it) } ?: return false
        val devs = JSONArray()
        val ids = LinkedHashSet<String>()
        f.optJSONArray("devices")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("deviceID")?.let { ids += it } }
        ids += me; ids += pcId
        for (id in ids) devs.put(JSONObject().put("deviceID", id))
        val before = f.toString()
        f.put("id", folderId).put("label", label).put("path", path).put("type", "sendreceive").put("devices", devs)
            .put("fsWatcherEnabled", true).put("paused", false)
            .put("versioning", JSONObject().put("type", "trashcan").put("params", JSONObject().put("cleanoutDays", TRASH_DAYS.toString())))
        val same = f.toString() == before && call("GET", "/rest/config/folders/$folderId") != null
        if (same) return true
        return call("PUT", "/rest/config/folders/$folderId", f.toString()) != null || call("POST", "/rest/config/folders", f.toString()) != null
    }

    /** Stand: verbunden mit dem PC?, wie viel Prozent hat der PC von uns bzw. wir vom Ordner, offene Bytes. */
    data class State(val connected: Boolean, val percent: Int, val needBytes: Long, val folderState: String, val folderPath: String?, val trashDays: Int = 0, val needFiles: Int = 0, val shared: Boolean = false)

    fun state(): State? {
        val folders = call("GET", "/rest/config/folders")?.let { JSONArray(it) } ?: return null
        val f = (0 until folders.length()).map { folders.getJSONObject(it) }.firstOrNull() ?: return State(false, 0, 0, "", null)
        val id = f.optString("id")
        val conns = call("GET", "/rest/system/connections")?.let { JSONObject(it).optJSONObject("connections") }
        val connected = conns?.keys()?.asSequence()?.any { conns.optJSONObject(it)?.optBoolean("connected") == true } == true
        val st = call("GET", "/rest/db/status?folder=$id")?.let { JSONObject(it) }
        val need = st?.optLong("needBytes") ?: 0L
        val global = st?.optLong("globalBytes") ?: 0L
        val pct = if (global > 0) (100 - need * 100 / global).toInt().coerceIn(0, 100) else 100
        val v = f.optJSONObject("versioning")
        val days = if (v?.optString("type") == "trashcan") v.optJSONObject("params")?.optString("cleanoutDays")?.toIntOrNull() ?: 0 else 0
        return State(connected, pct, need, st?.optString("state").orEmpty(), f.optString("path"), days, st?.optInt("needFiles") ?: 0, (f.optJSONArray("devices")?.length() ?: 0) >= 2)
    }

    /** Dateien, die Syncthing gerade überträgt (nicht die noch wartenden) – zum sanften Beenden. */
    fun inProgress(): Set<String> {
        val folders = call("GET", "/rest/config/folders")?.let { JSONArray(it) } ?: return emptySet()
        val id = (0 until folders.length()).map { folders.getJSONObject(it) }.firstOrNull()?.optString("id") ?: return emptySet()
        val a = call("GET", "/rest/db/need?folder=$id&perpage=200")?.let { JSONObject(it).optJSONArray("progress") } ?: return emptySet()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifEmpty { null } }.toSet()
    }

    /** Ordner sofort neu einlesen und abgleichen („Jetzt abgleichen“). */
    fun rescan(): Boolean {
        val folders = call("GET", "/rest/config/folders")?.let { JSONArray(it) } ?: return false
        val id = (0 until folders.length()).map { folders.getJSONObject(it) }.firstOrNull()?.optString("id") ?: return false
        return call("POST", "/rest/db/scan?folder=$id") != null
    }

    /** Papierkorb für den gemeinsamen Ordner einschalten (30 Tage). */
    fun enableTrash(): Boolean {
        val folders = call("GET", "/rest/config/folders")?.let { JSONArray(it) } ?: return false
        val f = (0 until folders.length()).map { folders.getJSONObject(it) }.firstOrNull() ?: return false
        f.put("versioning", JSONObject().put("type", "trashcan").put("params", JSONObject().put("cleanoutDays", TRASH_DAYS.toString())))
        return call("PUT", "/rest/config/folders/${f.optString("id")}", f.toString()) != null
    }

    fun pause(on: Boolean) { call("POST", if (on) "/rest/system/pause" else "/rest/system/resume"); paused = on }

    /** Bedingungen aus den Optionen: nur im WLAN, nur beim Laden. Passt es nicht, pausieren. */
    fun applyConditions(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true || caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val charging = (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val reason = when {
            Store.stUserPaused -> "Pausiert"
            SyncActivity.syncBlock() != null -> "Versionen unterschiedlich – Sync gesperrt"
            !Store.autoSyncBoth && !manual && !windDown -> if (Store.autoSync) "Automatik am PC aus – Sync nur auf Knopfdruck" else "Automatik aus – Sync nur auf Knopfdruck"
            Store.stWifiOnly && !wifi -> "Wartet auf WLAN"
            Store.stChargingOnly && !charging -> "Wartet aufs Laden"
            else -> null
        }
        pauseReason = reason
        if (applied != (reason != null)) { pause(reason != null); applied = reason != null }
    }

    /** Sofort neu prüfen (nach Änderung in den Optionen). */
    fun recheck(ctx: Context) { Thread { applyConditions(ctx.applicationContext) }.start() }
}
