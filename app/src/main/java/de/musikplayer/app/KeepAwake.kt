package de.musikplayer.app

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager

/**
 * Hält Prozessor und WLAN wach, solange es einen Grund gibt – auch bei gesperrtem Bildschirm:
 *  - der PC ist verbunden (sonst reißt die Verbindung ab, sobald das Handy gesperrt wird),
 *  - Syncthing überträgt noch,
 *  - die Hintergrund-Analyse (Klang-IDs, Genres, Schlagwörter …) darf gerade arbeiten (Schalter „Im Hintergrund“/„Nur beim Laden“).
 * Ist 2 Minuten lang kein Grund mehr da, wird losgelassen (spart Akku). Ohne Grund wird nichts wach gehalten.
 */
object KeepAwake {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    @Volatile private var thread: Thread? = null
    @Volatile private var lastNeed = 0L
    @Volatile var reason: String? = null
        private set
    private const val HOLD_MS = 900_000L   // 15 min: kurze Aussetzer sollen das Smartphone nicht einschlafen lassen

    @Synchronized
    fun start(ctx: Context) {
        if (thread != null) return
        val app = ctx.applicationContext
        thread = Thread({
            while (true) {
                try { update(app) } catch (e: Throwable) { }
                try { Thread.sleep(5000) } catch (e: InterruptedException) { break }
            }
        }, "KeepAwake").apply { isDaemon = true; start() }
    }

    private fun need(): String? {
        if (Devices.outIsRemote) return "Spielt am PC"
        if (Devices.running && Store.pairedDevices.any { Devices.isOnline(it.id) }) return "PC verbunden"
        if (SyncEngine.running && SyncActivity.progressText() != null) return "Überträgt"
        if (Analysis.running && Analysis.mayWorkInBackground()) return "Analyse"
        return null
    }

    @Synchronized
    private fun update(app: Context) {
        val r = need()
        val now = System.currentTimeMillis()
        if (r != null) lastNeed = now
        val hold = r != null || now - lastNeed < HOLD_MS
        reason = if (hold) (r ?: "kurz nachlaufen") else null
        if (hold && wake == null) {
            try {
                wake = (app.getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "musikplayer:keepawake").apply { setReferenceCounted(false); acquire() }
                @Suppress("DEPRECATION")
                wifi = (app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "musikplayer:keepawake").apply { setReferenceCounted(false); acquire() }
                AppLog.i("Wach halten", "an: $r")
            } catch (e: Exception) { AppLog.e("Wach halten", "an", e) }
        } else if (!hold && wake != null) {
            try { wake?.release() } catch (e: Exception) { }
            try { wifi?.release() } catch (e: Exception) { }
            wake = null; wifi = null
            AppLog.i("Wach halten", "aus")
        }
    }
}
