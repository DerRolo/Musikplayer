package de.musikplayer.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Nach dem Update (MY_PACKAGE_REPLACED): kurze Meldung „Aktualisiert – tippen zum Öffnen“, da Android die App dabei beendet.
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                AppLog.i("Update", "Aktualisiert auf ${Updater.installedName(ctx)} (Build ${Updater.installedNumber(ctx)})")
                notifyUpdated(ctx)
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
