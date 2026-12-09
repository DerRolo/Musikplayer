package de.musikplayer.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Hält „Meine Geräte“ im Hintergrund am Laufen (Schalter „Für meine Geräte erreichbar“), auch wenn die App zu ist.
 * Android verlangt dafür eine dauerhafte Benachrichtigung. Solange nichts passiert, wartet der Dienst nur.
 */
class DeviceService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this, "Geräte-Dienst")
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Meine Geräte", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Hält das Smartphone für deine gekoppelten Geräte (z. B. PC) erreichbar"
                    setShowBadge(false)
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 3, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Für meine Geräte erreichbar")
            .setContentText("Dein PC kann Musik von diesem Smartphone abspielen und es steuern.")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTE_ID, n, type)
        Devices.start(this)
        // Syncthing-Modus: eingebautes Syncthing läuft im selben Dienst
        // erst nach ~10 s: beim App-Start zuerst die Oberfläche (Bibliothek, Bilder, Startseite), dann Syncthing (prüft den ganzen Ordner)
        if (Store.syncMode == 1) { val svc = this; android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ try { SyncEngine.start(svc) } catch (e: Exception) { AppLog.w("Sync", "Syncthing-Start", e) } }, 10_000) }
        startSyncNote()
    }

    // ---------- Fortschritt als Benachrichtigung (auch auf dem Sperrbildschirm) ----------

    @Volatile private var noteAlive = false

    /**
     * Solange etwas läuft – Übertragung vom/zum PC, Ordner prüfen, Klang-IDs berechnen – zeigt eine zweite, leise Benachrichtigung
     * den Stand (mit Balken). Ist alles ruhig, verschwindet sie wieder. Eigener Kanal, damit man sie getrennt abschalten kann.
     */
    private fun startSyncNote() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(SYNC_CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(SYNC_CHANNEL, "Sync-Fortschritt", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Zeigt, was gerade abgeglichen wird (Übertragung, Klang-IDs)"
                    setShowBadge(false)
                }
            )
        }
        noteAlive = true
        Thread {
            var tick = 0
            while (noteAlive) {
                try { updateSyncNote() } catch (e: Exception) { }
                // Automatik aus: etwa jede Minute nachsehen, ob es etwas zu synchronisieren gibt (auch bei geschlossener App)
                if (tick++ % 20 == 7) try { SyncActivity.checkAvail(); updateAvailNote() } catch (e: Exception) { }
                try { Thread.sleep(3000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; name = "SyncNote"; start() }
    }

    private fun updateSyncNote() {
        val s = if (SyncEngine.running) try { SyncEngine.state() } catch (e: Exception) { null } else null
        val transferring = s != null && s.connected && s.percent < 100
        val scanning = s?.folderState == "scanning"
        // Klang-IDs zeigt die Hintergrund-Analyse selbst, wenn ihr Dienst läuft
        val ids = SoundPrints.running && !AnalysisService.running
        val nmc = NotificationManagerCompat.from(this)
        if (!transferring && !scanning && !ids) { nmc.cancel(SYNC_NOTE_ID); return }
        val lines = ArrayList<String>()
        if (transferring) lines += "Überträgt ${s!!.percent} % · ${"%.1f".format(s.needBytes / 1e9)} GB offen"
        else if (scanning) lines += "Prüft den Ordner auf Änderungen …"
        if (ids) lines += "Klang-IDs: noch ${SoundPrints.remaining} von ${SoundPrints.batchTotal}"
        SyncActivity.progressText()?.let { lines += it }
        if (SyncActivity.pending > 0) lines += "Eingang am PC: ${SyncActivity.pending} warten auf dich"
        val open = PendingIntent.getActivity(
            this, 4, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, SYNC_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Musikplayer gleicht ab")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
        when {
            transferring -> b.setProgress(100, s!!.percent, false)
            ids && SoundPrints.batchTotal > 0 -> b.setProgress(SoundPrints.batchTotal, SoundPrints.batchDone, false)
            else -> b.setProgress(0, 0, true)
        }
        try { nmc.notify(SYNC_NOTE_ID, b.build()) } catch (e: SecurityException) { } // Benachrichtigungen nicht erlaubt
    }

    /** „Synchronisation verfügbar“ – wegwischbar; Antippen oder „Jetzt“ startet den Sync. */
    private fun updateAvailNote() {
        val nmc = NotificationManagerCompat.from(this)
        if (!SyncActivity.available) { nmc.cancel(AVAIL_NOTE_ID); return }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(AVAIL_CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(AVAIL_CHANNEL, "Synchronisation verfügbar", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Hinweis, wenn sich etwas geändert hat und „Automatisch synchronisieren“ aus ist"; setShowBadge(false)
            })
        }
        fun svc(code: Int, action: String) = PendingIntent.getService(this, code, Intent(this, DeviceService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = "Tippen zum Synchronisieren."
        val b = NotificationCompat.Builder(this, AVAIL_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Synchronisation verfügbar")
            .setContentText(text)
            .setAutoCancel(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(svc(5, ACTION_SYNC))
            .setDeleteIntent(svc(6, ACTION_DISMISS))
            .addAction(0, "Jetzt synchronisieren", svc(7, ACTION_SYNC))
        try { nmc.notify(AVAIL_NOTE_ID, b.build()) } catch (e: SecurityException) { }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_SYNC) {
            try { NotificationManagerCompat.from(this).cancel(AVAIL_NOTE_ID) } catch (e: Exception) { }
            Thread { kotlinx.coroutines.runBlocking { SyncActivity.syncNow() } }.apply { isDaemon = true; name = "SyncNow"; start() }
            return START_STICKY
        }
        if (intent?.action == ACTION_DISMISS) { SyncActivity.dismissAvail(this); return START_STICKY }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App komplett geschlossen (aus der Übersicht gewischt): Verbindung zum PC beenden – außer das Handy steuert gerade den PC
        if (!Devices.outIsRemote) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        noteAlive = false
        try { NotificationManagerCompat.from(this).cancel(SYNC_NOTE_ID); NotificationManagerCompat.from(this).cancel(AVAIL_NOTE_ID) } catch (e: Exception) { }
        SyncEngine.stop()
        Devices.stop()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "devices"
        private const val NOTE_ID = 4711
        private const val SYNC_NOTE_ID = 4712
        private const val SYNC_CHANNEL = "syncprogress"
        private const val AVAIL_NOTE_ID = 4713
        private const val AVAIL_CHANNEL = "syncavail"
        private const val ACTION_SYNC = "de.musikplayer.app.SYNC_NOW"
        private const val ACTION_DISMISS = "de.musikplayer.app.SYNC_DISMISS"
        private const val ACTION_STOP = "de.musikplayer.app.DEVICES_STOP"

        fun start(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, DeviceService::class.java)) } catch (e: Exception) { }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, DeviceService::class.java)) } catch (e: Exception) { }
        }
    }
}

/** Nach dem Neustart des Handys: „Meine Geräte“ wieder starten, wenn der Schalter an ist. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == "android.intent.action.QUICKBOOT_POWERON") Devices.ensure(context)
    }
}
