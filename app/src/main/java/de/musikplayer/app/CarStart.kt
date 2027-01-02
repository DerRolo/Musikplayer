package de.musikplayer.app

import android.Manifest
import android.app.Notification
import android.app.UiModeManager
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
import android.content.res.Configuration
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
        when (c.majorDeviceClass) {
            BluetoothClass.Device.Major.WEARABLE, BluetoothClass.Device.Major.PERIPHERAL,
            BluetoothClass.Device.Major.HEALTH, BluetoothClass.Device.Major.TOY -> return false
        }
        return when (c.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES, BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO, BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> false
            else -> true
        }
    }

    /** Same query as androidx.car.app CarConnection: 2 = Android Auto projection. */
    fun projecting(c: Context): Boolean {
        val provider = try {
            c.contentResolver.query(Uri.parse("content://androidx.car.app.connection"), arrayOf("CarConnectionState"), null, null, null)
                ?.use { it.moveToFirst() && it.getInt(0) == 2 } ?: false
        } catch (e: Exception) { false }
        // zweite Quelle: Auto-Modus des Telefons
        return provider || (c.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }

    /** Merkt, was beim letzten Verbinden passiert ist (wird in den Optionen angezeigt und im App-Protokoll). */
    fun note(c: Context, msg: String) {
        AppLog.i("Android Auto", msg)
        val t = java.text.SimpleDateFormat("dd.MM. HH:mm", java.util.Locale.GERMANY).format(java.util.Date())
        prefs(c).edit().putString("last", "$t · $msg").apply()
    }
    fun last(c: Context): String? = prefs(c).getString("last", null)
}

/** Bluetooth connect is one of the few events that may start a closed app. */
class CarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED || !CarStart.enabled(context)) return
        if (!CarStart.maybeCar(intent)) { AppLog.i("Android Auto", "Bluetooth-Gerät ignoriert (Kopfhörer, Box oder Uhr)"); return }
        CarStart.note(context, "Bluetooth verbunden – warte auf Android Auto")
        try { context.startForegroundService(Intent(context, CarStartService::class.java)) }
        catch (e: Exception) { CarStart.note(context, "Dienst konnte nicht starten (${e.javaClass.simpleName})"); AppLog.e("Android Auto", "Autostart", e) }
    }
}

/** Waits briefly for Android Auto (headphones never report it), then starts playback and quits. */
class CarStartService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var tries = 0

    private val check = object : Runnable {
        override fun run() {
            when {
                CarStart.projecting(this@CarStartService) -> { CarStart.note(this@CarStartService, "Android Auto erkannt (nach $tries s) – Wiedergabe startet"); play() }
                ++tries < 60 -> handler.postDelayed(this, 1000)
                else -> { CarStart.note(this@CarStartService, "Android Auto nach 60 s nicht erkannt – abgebrochen"); stopSelf() }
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
            PlaybackService.instance?.resumeForCar(play = true) ?: CarStart.note(this, "Wiedergabe-Dienst nicht bereit")
            // Android Auto startet kurz danach gern die zuletzt benutzte App: dann noch einmal abspielen
            for (ms in longArrayOf(4000, 9000)) handler.postDelayed({ PlaybackService.instance?.retryAfterFocusLoss() }, ms)
            // give the playback service time to move to the foreground itself
            handler.postDelayed({ MediaController.releaseFuture(future); stopSelf() }, 12_000)
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
