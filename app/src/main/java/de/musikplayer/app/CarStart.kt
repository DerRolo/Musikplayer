package de.musikplayer.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/** Start playback when the phone connects to Android Auto, even if the app is closed. */
object CarStart {
    private fun prefs(c: Context) = c.getSharedPreferences("carstart", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", false) && allowed(c)
    fun set(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()
    fun allowed(c: Context) = Build.VERSION.SDK_INT < 31 ||
        c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Headphones, speakers and watches never start Android Auto: skip them (unknown devices stay in, so no car is missed). */
    fun maybeCar(intent: Intent): Boolean {
        @Suppress("DEPRECATION")
        val d = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return true
        val c = try { d.bluetoothClass } catch (e: SecurityException) { null } ?: return true
        val major = c.majorDeviceClass
        if (major != BluetoothClass.Device.Major.AUDIO_VIDEO && major != BluetoothClass.Device.Major.UNCATEGORIZED) return false
        return when (c.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES, BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO, BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> false
            else -> true
        }
    }

    /** Same query as androidx.car.app CarConnection: 2 = Android Auto projection. */
    fun projecting(c: Context): Boolean = try {
        c.contentResolver.query(Uri.parse("content://androidx.car.app.connection"), arrayOf("CarConnectionState"), null, null, null)
            ?.use { it.moveToFirst() && it.getInt(0) == 2 } ?: false
    } catch (e: Exception) { false }
}

/** Bluetooth connect is one of the few events that may start a closed app. */
class CarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED || !CarStart.enabled(context) || !CarStart.maybeCar(intent)) return
        try { context.startForegroundService(Intent(context, CarStartService::class.java)) }
        catch (e: Exception) { AppLog.e("Android Auto", "Autostart", e) }
    }
}

/** Waits briefly for Android Auto (headphones never report it), then starts playback and quits. */
class CarStartService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var tries = 0

    private val check = object : Runnable {
        override fun run() {
            when {
                CarStart.projecting(this@CarStartService) -> play()
                ++tries < 60 -> handler.postDelayed(this, 1000)
                else -> stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("carstart", "Autostart im Auto", NotificationManager.IMPORTANCE_MIN))
        startForeground(
            7301, Notification.Builder(this, "carstart")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Suche Android Auto")
                .build()
        )
        handler.removeCallbacks(check)
        tries = 0
        handler.post(check)
        return START_NOT_STICKY
    }

    private fun play() {
        val future = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        future.addListener({
            PlaybackService.instance?.resumeForCar(play = true)
            // give the playback service time to move to the foreground itself
            handler.postDelayed({ MediaController.releaseFuture(future); stopSelf() }, 8000)
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
