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
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Meine Geräte", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Hält das Handy für deine gekoppelten Geräte (z. B. PC) erreichbar"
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
            .setContentText("Dein PC kann Musik von diesem Handy abspielen und es steuern.")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTE_ID, n, type)
        Devices.start(this)
        // Syncthing-Modus: eingebautes Syncthing läuft im selben Dienst
        if (Store.syncMode == 1) SyncEngine.start(this)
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
            while (noteAlive) {
                try { updateSyncNote() } catch (e: Exception) { }
                try { Thread.sleep(3000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; name = "SyncNote"; start() }
    }

    private fun updateSyncNote() {
        val s = if (SyncEngine.running) try { SyncEngine.state() } catch (e: Exception) { null } else null
        val transferring = s != null && s.connected && s.percent < 100
        val scanning = s?.folderState == "scanning"
        val ids = SoundPrints.running
        val nmc = NotificationManagerCompat.from(this)
        if (!transferring && !scanning && !ids) { nmc.cancel(SYNC_NOTE_ID); return }
        val lines = ArrayList<String>()
        if (transferring) lines += "Überträgt ${s!!.percent} % · ${"%.1f".format(s.needBytes / 1e9)} GB offen"
        else if (scanning) lines += "Prüft den Ordner auf Änderungen …"
        if (ids) lines += "Klang-IDs: ${SoundPrints.done} von ${SoundPrints.total}"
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
            ids && SoundPrints.total > 0 -> b.setProgress(SoundPrints.total, SoundPrints.done, false)
            else -> b.setProgress(0, 0, true)
        }
        try { nmc.notify(SYNC_NOTE_ID, b.build()) } catch (e: SecurityException) { } // Benachrichtigungen nicht erlaubt
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        noteAlive = false
        try { NotificationManagerCompat.from(this).cancel(SYNC_NOTE_ID) } catch (e: Exception) { }
        SyncEngine.stop()
        Devices.stop()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "devices"
        private const val NOTE_ID = 4711
        private const val SYNC_NOTE_ID = 4712
        private const val SYNC_CHANNEL = "syncprogress"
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
