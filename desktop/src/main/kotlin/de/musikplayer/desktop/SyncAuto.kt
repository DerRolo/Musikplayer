package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Automatisch synchronisieren (Schalter in den Optionen). Aus: Syncthing ruht, nur „Sync“ lässt es kurz laufen und legt es danach wieder schlafen.
 * Ob etwas zu synchronisieren ist, merkt die App ohne Syncthing: jede Seite hat eine Änderungsmarke (Anzahl, Größe, jüngste Änderung der
 * Dateien im Musikordner) vom letzten abgeschlossenen Sync; weicht sie ab – bei uns oder beim Handy –, erscheint „Synchronisation verfügbar“.
 */
object SyncAuto {
    /** Eigene Änderungen / Änderungen am Handy seit dem letzten Sync. */
    var availOwn by mutableStateOf(false)
        private set
    var availPeer by mutableStateOf(false)
        private set
    private var key by mutableStateOf("")
    private var dismissedKey by mutableStateOf(Prefs.availDismissed)
    /** Spiegel von [Prefs.autoSync] als Zustand, damit die Anzeige mitgeht. */
    var auto by mutableStateOf(Prefs.autoSync)
        private set
    /** Spiegel des Schalters am verbundenen Smartphone (zuletzt gemeldet, bleibt auch ohne Verbindung gemerkt). */
    var peer by mutableStateOf(Prefs.peerAutoSync)
        private set

    /** Automatisch wird nur synchronisiert, wenn der Schalter auf BEIDEN Geräten an ist. Ein Gerät allein entscheidet nichts. */
    val both: Boolean get() = auto && peer

    /** Das Smartphone meldet seinen Schalter. */
    fun peerChanged(on: Boolean) {
        if (peer == on) return
        peer = on; Prefs.peerAutoSync = on; Prefs.save()
        Thread { applyPause() }.start()
    }

    /** Das Handy möchte synchronisieren und wartet auf unsere Antwort (Automatik aus). */
    var askFromPhone by mutableStateOf(false)
        private set
    /** Antwort des Handys auf unsere Anfrage (null = offen). */
    @Volatile var phoneAnswer: Boolean? = null
    private var askAt = 0L

    fun onAsk() {
        if (PhoneLink.syncBlock() != null) { answer(false); return }
        if (Prefs.autoSync) { answer(true); return }
        askFromPhone = true; askAt = System.currentTimeMillis()
        Inbox.scope.launch { delay(55_000); if (askFromPhone && System.currentTimeMillis() - askAt >= 54_000) askFromPhone = false }
    }

    fun answer(accept: Boolean) {
        askFromPhone = false
        PhoneLink.act(if (accept) "syncyes" else "syncno")
        if (accept) Inbox.sync(fromPeer = true)
    }

    /** Schalter „Automatisch synchronisieren“. */
    fun switchAuto(on: Boolean) {
        Prefs.autoSync = on; Prefs.save(); auto = on
        // Aus: nicht mitten in einer Datei abbrechen, sondern sanft beenden (laufende Dateien fertig, einlesen, dann ruhen)
        if (on) Thread { applyPause() }.start() else Inbox.scope.launch { stopSoft() }
    }

    /** „Stoppen“ gewünscht – ein laufendes „Jetzt synchronisieren“ beendet sich sanft. */
    @Volatile var stopRequested = false
    /** Hat sich der letzte Sync auf Wunsch beendet (für die Meldung danach)? */
    @Volatile var stoppedByUser = false
    var stopping by mutableStateOf(false)
        private set
    @Volatile private var windDown = false

    /** Wartet, bis die gerade übertragenen Dateien fertig sind (höchstens 90 s). */
    private suspend fun finishCurrentFiles() {
        val dir = PcLibrary.dir?.path
        val current = withContext(Dispatchers.IO) { Syncthing.inProgress(dir) }
        if (current.isEmpty()) return
        AppLog.i("Sync", "Sanft beenden: ${current.size} Datei(en) laufen noch")
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 90_000) {
            Activity.step = "Beendet … ${current.size} laufende Datei(en) noch fertig übertragen"
            delay(2000)
            val now = withContext(Dispatchers.IO) { Syncthing.inProgress(dir) }
            if (now.none { it in current }) break
        }
    }

    /**
     * Synchronisation sanft stoppen (Schalter „Automatisch“ aus oder „Stoppen“): was gerade übertragen wird, noch fertig machen,
     * Musikordner neu einlesen, dann ruht Syncthing. Nichts wird mitten in einer Datei abgeschnitten; der Rest folgt beim nächsten Sync.
     */
    suspend fun stopSoft() {
        if (manual) { stopRequested = true; return }
        if (stopping) return
        val l = if (Prefs.syncMode == 1) withContext(Dispatchers.IO) { Syncthing.live(PcLibrary.dir?.path) } else null
        val active = paused == false && l != null && l.connected && (l.percent < 100 || l.needItems > 0 || l.phoneNeedItems > 0 || l.state.startsWith("sync"))
        if (!active) { withContext(Dispatchers.IO) { applyPause() }; return }
        stopping = true; windDown = true
        try { finishCurrentFiles() } finally {
            windDown = false
            withContext(Dispatchers.IO) { applyPause() }
            Activity.step = null
            stopping = false
            PcLibrary.rescan()
            val txt = "Synchronisation gestoppt – Übertragenes ist übernommen, der Rest folgt beim nächsten Sync"
            Activity.result = txt; AppLog.i("Sync", "Sanft beendet")
            Inbox.scope.launch { delay(10_000); if (Activity.result == txt && Activity.step == null) Activity.result = null }
        }
    }

    /** Knopf „Stoppen“. */
    fun requestStop() { Inbox.scope.launch { stopSoft() } }
    /** Sync läuft gerade von Hand (Syncthing ist dafür aufgeweckt). */
    @Volatile var manual = false
    private var paused: Boolean? = null

    val available: Boolean get() = PhoneLink.connected && !both && PhoneLink.syncBlock() == null && (availOwn || availPeer) && dismissedKey != key

    private val SIG_EXT = setOf("mp3", "flac", "m4a", "ogg", "opus", "wav", "aac", "wma", "m3u8", "m3u")

    /** Änderungsmarke des Musikordners (ohne Eingang und versteckte Ordner). */
    fun sig(): String {
        val root = PcLibrary.dir ?: return ""
        // Nur Grundlegendes zählt: Lieder (Anzahl, Größe, Namen) und Playlist-Dateien. Hören, Songtexte, Cover und Ähnliches lösen nichts aus.
        var n = 0; var size = 0L; var names = 0L
        root.walkTopDown().onEnter { d -> !(d.name.startsWith(".") || d.name.equals(Inbox.NAME, true) || d.name.equals("Eingang", true)) || d == root }
            .filter { it.isFile && !it.name.startsWith(".") && (it.extension.lowercase() in SIG_EXT) }
            .forEach { f -> n++; size += f.length(); names += f.relativeTo(root).path.lowercase().hashCode().toLong() }
        return "v2:$n:$size:$names"
    }

    /** Antwort für das Handy: haben wir Änderungen seit dem letzten Sync? */
    fun status(): JSONObject { val s = sig(); return JSONObject().put("changed", Prefs.lastSyncSig.startsWith("v2:") && s != Prefs.lastSyncSig).put("sig", s) }

    /** Schlafen legen bzw. aufwecken, wie es der Schalter und ein laufender Sync verlangen (nur bei Änderung). */
    fun applyPause() {
        if (Prefs.syncMode != 1) return
        val want = PhoneLink.syncBlock() != null || (!(Prefs.autoSync && Prefs.peerAutoSync) && !manual && !windDown)
        if (paused != want) { Syncthing.pause(want); paused = want }
    }

    /** Etwa jede Minute: Ruhezustand abgleichen und prüfen, ob ein Sync verfügbar ist. */
    suspend fun tick() {
        if (Prefs.syncMode != 1) { availOwn = false; availPeer = false; return }
        withContext(Dispatchers.IO) { applyPause() }
        if (both || !PhoneLink.connected) { availOwn = false; availPeer = false; return }
        val own = withContext(Dispatchers.IO) { sig() }
        if (own.isEmpty()) return
        if (!Prefs.lastSyncSig.startsWith("v2:")) { Prefs.lastSyncSig = own; Prefs.save() }   // erster Start: Stand gilt als gleich
        availOwn = own != Prefs.lastSyncSig
        var peerSig = ""
        if (PhoneLink.connected) {
            val r = withContext(Dispatchers.IO) { PhoneLink.syncAvail() }
            if (r != null) { availPeer = r.optBoolean("changed"); peerSig = r.optString("sig") }
        }
        key = "$own|$peerSig"
    }

    fun dismiss() { Prefs.availDismissed = key; dismissedKey = key; Prefs.save() }

    /** Sync beginnt: Syncthing aufwecken (und das Handy auch, wenn es nicht selbst angefragt hat). */
    fun begin(fromPeer: Boolean) {
        if (Prefs.syncMode != 1) return
        manual = true
        Thread { applyPause() }.start()
        if (!fromPeer && PhoneLink.connected) PhoneLink.act("syncnow")
    }

    /** Warten, bis beide Seiten gleich sind (verbunden, nichts offen). Gibt true zurück, wenn es geklappt hat. */
    suspend fun waitIdle(maxSec: Int = 600): Boolean {
        // Zeitgrenzen nach der Uhr (nicht nach Durchläufen – langsame Antworten zählen mit):
        // höchstens [maxSec] insgesamt, 2 Minuten ohne Verbindung, 3 Minuten ohne jeden Fortschritt
        val start = System.currentTimeMillis()
        var idle = 0
        var lastSig = ""; var lastChange = start
        stoppedByUser = false
        while (System.currentTimeMillis() - start < maxSec * 1000L) {
            // „Stoppen“ bzw. Automatik aus: laufende Dateien fertig machen, dann raus
            if (stopRequested) { finishCurrentFiles(); stopRequested = false; stoppedByUser = true; return false }
            delay(2000)
            val now = System.currentTimeMillis()
            val l = withContext(Dispatchers.IO) { Syncthing.live(PcLibrary.dir?.path) }
            val ph = if (l?.connected == true) withContext(Dispatchers.IO) { PhoneLink.syncStatus() } else null
            val phoneBusy = ph != null && (ph.optBoolean("prep") || ph.optInt("need") > 0 || ph.optString("state") != "idle")
            if (l != null && l.connected && l.percent >= 100 && l.needItems == 0 && l.phoneNeedItems == 0 && l.state == "idle" && !phoneBusy) { if (++idle >= 6) return true } else idle = 0
            if (now - start >= 120_000 && (l == null || !l.connected)) { AppLog.i("Sync", "Abgebrochen: 2 Minuten keine Verbindung zum Smartphone"); return false }
            val sig = "${l?.percent}|${l?.needItems}|${l?.phoneNeedItems}|${l?.state}|${ph?.optInt("need")}"
            if (sig != lastSig) { lastSig = sig; lastChange = now }
            else if (idle == 0 && now - lastChange > 180_000) { AppLog.w("Sync", "Abgebrochen: 3 Minuten kein Fortschritt ($sig)"); return false }
        }
        AppLog.w("Sync", "Abgebrochen: Zeitgrenze erreicht")
        return false
    }

    /** Sync fertig: Stand merken (bei Erfolg), Syncthing wieder schlafen legen, Hinweis neu bewerten. */
    suspend fun finish(ok: Boolean) {
        if (ok) { delay(3000); val s = withContext(Dispatchers.IO) { sig() }; Prefs.lastSyncSig = s; Prefs.availDismissed = ""; dismissedKey = ""; Prefs.save() }
        manual = false
        withContext(Dispatchers.IO) { applyPause() }
        tick()
    }
}
