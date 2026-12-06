package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.util.UUID

/** Ein gekoppeltes Handy. [addrs] = zuletzt bekannte Adressen (WLAN, ggf. Tailscale), [port] = TCP-Port der Handy-App. */
data class Phone(val id: String, val name: String, val key: String, val port: Int, val addrs: List<String>) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("k", key).put("p", port).put("a", JSONArray(addrs))

    companion object {
        fun from(o: JSONObject): Phone {
            val a = o.optJSONArray("a") ?: JSONArray()
            return Phone(o.optString("id"), o.optString("n"), o.optString("k"), o.optInt("p", 47820), List(a.length()) { a.optString(it) })
        }
    }
}

/** Einstellungen der PC-App, in %APPDATA%\Musikplayer\settings.json. */
object Prefs {
    val dir: File = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Musikplayer").apply { mkdirs() }
    private val file = File(dir, "settings.json")

    var pcId: String = ""
        private set
    var pcName: String = ""
    var phones: List<Phone> = emptyList()
    var activePhone: String? = null
    var volume: Float = 0.8f
    var autoUpdate: Boolean = true
    var dismissedUpdate: Int = 0
    /**
     * Musikordner am PC (beliebig viele, auf jedem Laufwerk). Der erste ist das Ziel: Dorthin kommen neue Lieder vom Handy.
     */
    var musicDirs: List<String> = emptyList()
    /** Ziel-Ordner (der erste), null = noch keiner. */
    val musicDir: String? get() = musicDirs.firstOrNull()
    /** Design: 0 wie Windows, 1 hell, 2 dunkel; Farbvorlage wie am Handy. */
    var themeMode: Int = 2
    var palette: String = "musikplayer"
    /** „Trotzdem nutzen“ trotz unterschiedlicher Versionen – nur für genau dieses Paar („Handy|PC“). */
    var versionOverride: String = ""
    /** Songtext im großen Player: 0 aus, 1 Cover anklicken, 2 Karte unter dem Player, 3 beides (wie am Handy). */
    var lyricsMode: Int = 3
    /** Abgleich (0) oder Syncthing (1) – wie am Handy. [syncthingDir] = der mit Syncthing geteilte Ordner. */
    var syncMode: Int = 0
    var syncthingDir: String = ""
    /** Schlüssel fürs mitgelieferte Syncthing. */
    var stKey: String = ""
    /** Schnell-Sync: neue Lieder gehen ans Handy, ohne vorher eine Klang-ID zu bekommen (wird später nachgeholt). Gilt für PC und Handy gleich. */
    var fastSync: Boolean = false
    /** Die letzte Änderung von Schnell-Sync wurde dem Handy noch nicht gemeldet (Handy war nicht da). */
    var fastSyncUnsent: Boolean = false
    /** Automatisch synchronisieren: aus = Syncthing ruht und läuft nur bei „Sync“ (dann meldet die App, wenn etwas zu synchronisieren ist). */
    var autoSync: Boolean = true
    /** Zuletzt gemeldeter Schalter „Automatisch synchronisieren“ des verbundenen Smartphones (Automatik gilt nur, wenn beide an sind). */
    var peerAutoSync: Boolean = true
    /** „In Interpreten-Ordner verschieben“ im Dialog „Lied bearbeiten“ (letzter Zustand). */
    var moveOnAssign: Boolean = true
    /** Stand des Musikordners beim letzten abgeschlossenen Sync und der zuletzt weggeklickte Hinweis „Sync verfügbar“. */
    var lastSyncSig: String = ""
    var availDismissed: String = ""
    /** „Neue Lieder“: schon gesehene Lieder (Kennungen); beim ersten Öffnen gilt alles Vorhandene als gesehen. */
    val seenIds = HashSet<Long>()
    var seenInit: Boolean = false
    /** Bearbeiten am PC an (sonst nur hören und steuern). */
    var editMode: Boolean = false
    /** Zuletzt gewählte Zeiten für Sleep-Timer und Ausklingen (Minuten). */
    var sleepMinutes: Int = 30
    var fadeMinutes: Int = 60
    /** Anzeige-Größe (Faktor, 1.0 = Windows-Skalierung) und Seitenleiste ausgeklappt. */
    var uiScale: Float by mutableStateOf(1.15f)
    var sidebarOpen: Boolean = true
    /** Breite der Seitenleisten in dp (unter ~50 = ganz zu, unter ~170 = nur Symbole). */
    var sidebarW: Float by mutableStateOf(320f)
    var rightW: Float by mutableStateOf(340f)
    /** Ansicht wie am Handy: Sortierung, Richtung, Kacheln/Liste je Liste (z. B. "lib.sort" → 3). */
    val ui: MutableMap<String, Int> = HashMap()
    fun ui(key: String, def: Int) = ui[key] ?: def
    fun setUi(key: String, v: Int) { ui[key] = v; save() }

    @Synchronized
    fun load() {
        val o = try { if (file.isFile) JSONObject(file.readText()) else JSONObject() } catch (e: Exception) { JSONObject() }
        pcId = o.optString("pcId").ifBlank { UUID.randomUUID().toString() }
        pcName = o.optString("pcName").ifBlank { defaultName() }
        phones = o.optJSONArray("phones")?.let { a -> List(a.length()) { Phone.from(a.getJSONObject(it)) } }.orEmpty()
        activePhone = o.optString("active").ifBlank { null }
        volume = o.optDouble("volume", 0.8).toFloat().coerceIn(0f, 1f)
        autoUpdate = o.optBoolean("autoUpdate", true)
        dismissedUpdate = o.optInt("dismissedUpdate", 0)
        musicDirs = o.optJSONArray("musicDirs")?.let { a -> List(a.length()) { a.optString(it) }.filter { it.isNotBlank() } }
            ?: listOfNotNull(o.optString("musicDir").ifBlank { null })
        themeMode = o.optInt("themeMode", 2)
        palette = o.optString("palette").ifBlank { "musikplayer" }
        versionOverride = o.optString("versionOverride")
        lyricsMode = o.optInt("lyricsMode", 3).coerceIn(0, 3)
        syncMode = o.optInt("syncMode", 0).coerceIn(0, 1)
        syncthingDir = o.optString("syncthingDir")
        stKey = o.optString("stKey")
        editMode = o.optBoolean("editMode", false)
        fastSync = o.optBoolean("fastSync", false)
        fastSyncUnsent = o.optBoolean("fastSyncUnsent", false)
        autoSync = o.optBoolean("autoSyncOn", true); peerAutoSync = o.optBoolean("peerAutoSync", true); moveOnAssign = o.optBoolean("moveOnAssign", true); lastSyncSig = o.optString("lastSyncSig"); availDismissed = o.optString("availDismissed")
        seenInit = o.optBoolean("seenInit", false); seenIds.clear(); o.optJSONArray("seenIds")?.let { a -> for (i in 0 until a.length()) seenIds += a.optLong(i) }
        sleepMinutes = o.optInt("sleepMinutes", 30)
        fadeMinutes = o.optInt("fadeMinutes", 60)
        uiScale = o.optDouble("uiScale", 1.15).toFloat().coerceIn(0.8f, 2f); sidebarOpen = o.optBoolean("sidebarOpen", true)
        sidebarW = o.optDouble("sidebarW", 320.0).toFloat().coerceIn(0f, 520f); rightW = o.optDouble("rightW", 340.0).toFloat().coerceIn(0f, 620f)
        o.optJSONObject("ui")?.let { u -> ui.clear(); for (k in u.keys()) ui[k] = u.optInt(k) }
        Themes.mode = themeMode; Themes.paletteId = palette
        save()
    }

    @Synchronized
    fun save() {
        val o = JSONObject()
            .put("pcId", pcId).put("pcName", pcName)
            .put("phones", JSONArray().also { a -> phones.forEach { a.put(it.toJson()) } })
            .put("active", activePhone ?: "")
            .put("volume", volume.toDouble())
            .put("autoUpdate", autoUpdate)
            .put("dismissedUpdate", dismissedUpdate)
            .put("musicDir", musicDir ?: "").put("musicDirs", JSONArray(musicDirs))
            .put("themeMode", themeMode).put("palette", palette).put("versionOverride", versionOverride)
            .put("lyricsMode", lyricsMode)
            .put("syncMode", syncMode).put("syncthingDir", syncthingDir).put("stKey", stKey).put("editMode", editMode).put("fastSync", fastSync).put("fastSyncUnsent", fastSyncUnsent).put("autoSyncOn", autoSync).put("peerAutoSync", peerAutoSync).put("moveOnAssign", moveOnAssign).put("lastSyncSig", lastSyncSig).put("availDismissed", availDismissed).put("seenInit", seenInit).put("seenIds", JSONArray(seenIds.toList())).put("sleepMinutes", sleepMinutes).put("fadeMinutes", fadeMinutes).put("uiScale", uiScale.toDouble()).put("sidebarOpen", sidebarOpen).put("sidebarW", sidebarW.toDouble()).put("rightW", rightW.toDouble()).put("ui", JSONObject(ui as Map<*, *>))
        try {
            val tmp = File(dir, "settings.json.tmp")
            tmp.writeText(o.toString(2))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (e: Exception) { }
    }

    fun upsertPhone(p: Phone) {
        phones = phones.filter { it.id != p.id } + p
        if (activePhone == null || phones.none { it.id == activePhone }) activePhone = p.id
        save()
    }

    fun removePhone(id: String) {
        phones = phones.filter { it.id != id }
        if (activePhone == id) activePhone = phones.firstOrNull()?.id
        save()
    }

    private fun defaultName(): String =
        System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
            ?: try { InetAddress.getLocalHost().hostName } catch (e: Exception) { null }
            ?: "PC"
}
