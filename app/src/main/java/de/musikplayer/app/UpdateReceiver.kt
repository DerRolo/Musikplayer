package de.musikplayer.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * App-Update ohne Extra-Tippen:
 * - Rückmeldung der Android-Installation (Sitzung aus [Updater.installSession]): braucht Android doch eine Bestätigung,
 *   kommt genau ein System-Dialog; scheitert die stille Installation (z. B. Hersteller-Sperre), gleich der normale Installer.
 * - Nach dem Update (MY_PACKAGE_REPLACED): kurze Meldung „Aktualisiert – tippen zum Öffnen“, da Android die App dabei beendet.
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                AppLog.i("Update", "Aktualisiert auf ${Updater.installedName(ctx)} (Build ${Updater.installedNumber(ctx)})")
                notifyUpdated(ctx)
            }
            Updater.ACTION_RESULT -> {
                val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                when (st) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        // Android will doch einmal bestätigt haben (ältere Android-Version oder Gerät erlaubt es nicht still)
                        AppLog.i("Update", "Android fragt einmal nach")
                        @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm == null) { Updater.installClassic(ctx); return }
                        try { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Updater.status = "Bestätige einmal „Aktualisieren“ – danach geht es von selbst." }
                        catch (e: Exception) { AppLog.e("Update", "Bestätigung ließ sich nicht öffnen", e); Updater.installClassic(ctx) }
                    }
                    PackageInstaller.STATUS_SUCCESS -> { AppLog.i("Update", "Installiert"); Updater.status = "Installiert – die App startet neu." }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> { AppLog.i("Update", "Abgebrochen: $msg"); Updater.status = "Update abgebrochen." }
                    else -> {
                        // z. B. Xiaomi/HyperOS ohne stille Updates: auf den normalen Android-Installer ausweichen
                        AppLog.w("Update", "Stille Installation ging nicht ($st: $msg) – normaler Installer")
                        Updater.installClassic(ctx)
                    }
                }
            }
        }
    }

    private fun notifyUpdated(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "App-Update", NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Musikplayer aktualisiert")
                .setContentText("Version ${Updater.installedName(ctx)} ist installiert – tippen zum Öffnen.")
                .setContentIntent(open).setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(NOTE_ID, n)
        } catch (e: Exception) { /* keine Berechtigung für Meldungen – egal */ }
    }

    companion object {
        private const val CHANNEL = "app_update"
        private const val NOTE_ID = 4711
    }
}
