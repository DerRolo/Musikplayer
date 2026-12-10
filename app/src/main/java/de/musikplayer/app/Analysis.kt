package de.musikplayer.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/**
 * Hintergrund-Analyse: Klang-IDs, Genres und Schlagwörter.
 *
 * - Mit „Im Hintergrund analysieren“ (Standard an) läuft das auch bei geschlossener App weiter – als eigener Dienst mit
 *   Fortschritt in der Benachrichtigung. Ist alles fertig, beendet sich der Dienst selbst.
 * - Musik geht immer vor: Die rechenintensiven Klang-IDs pausieren, solange du die App bedienst (bis ~20 s nach dem letzten Tippen).
 *   Genres und Schlagwörter warten fast nur aufs Internet und laufen weiter.
 * - „Nur beim Laden“: bei geschlossener App nur, wenn das Handy lädt. „Pause“ (Benachrichtigung oder Optionen) hält alles an.
 * - Gespeichert wird laufend; nach einem Neustart geht es dort weiter.
 */
object Analysis {
    /** Von Hand angehalten (Pause in der Benachrichtigung oder in den Optionen). */
    var paused by mutableStateOf(false)
    /** Grund, warum gerade gewartet wird (für die Anzeige), null = läuft. */
    var waiting by mutableStateOf<String?>(null)
        private set

    /**
     * Entwickleroption „Volle Last“: Hintergrund-Analysen ohne Bremse, auch bei geschlossener App und ohne Laden – gilt nur, bis die App
     * ganz beendet wird (wird nicht gespeichert). Sonst arbeiten die rechenintensiven Schritte absichtlich gedrosselt (Pause nach jedem Lied).
     */
    var fullLoad by mutableStateOf(false)

    /** Nach einem rechenintensiven Schritt (Dauer [workMs]): ohne „Volle Last“ etwa genauso lange ruhen – schont Akku, Wärme und die Wiedergabe. */
    suspend fun pace(workMs: Long) { if (!fullLoad) delay(workMs.coerceIn(150L, 1500L)) }

    @Volatile private var lastTouch = 0L
    @Volatile var visible = false
    @Volatile private var appCtx: Context? = null
    @Volatile private var chargingAt = 0L
    @Volatile private var chargingVal = false

    /** Jede Berührung in der App (aus MainActivity). */
    fun touched() { lastTouch = System.currentTimeMillis() }

    /** In den Optionen (Einstellungen, Prüf-Seiten …): Bedienen dort bremst die Analyse nicht – nur Bibliothek, Player, Playlists. */
    @Volatile var inOptions = false
    private val userActive: Boolean get() = visible && !inOptions && System.currentTimeMillis() - lastTouch < 20_000

    /** Darf gerade gearbeitet werden (ohne Rücksicht aufs Bedienen)? Für [KeepAwake]. */
    fun mayWorkInBackground(): Boolean = reason(false) == null

    private fun charging(): Boolean {
        val now = System.currentTimeMillis()
        if (now - chargingAt < 30_000) return chargingVal
        chargingAt = now
        val c = appCtx ?: return true
        chargingVal = try {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val s = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL
        } catch (e: Exception) { true }
        return chargingVal
    }

    /** Warum gerade nicht gearbeitet werden soll (null = weiter). [heavy] = rechenintensiv (Klang-IDs). */
    private fun reason(heavy: Boolean): String? = when {
        paused -> "Angehalten"
        SyncActivity.bigTransfer -> "Pausiert, solange synchronisiert wird – danach wird zuerst übernommen, was der PC schon hat"
        !visible && !Store.bgAnalysis && !fullLoad -> "Wartet, bis die App wieder offen ist"
        !visible && Store.bgOnlyCharging && !charging() && !fullLoad -> "Wartet aufs Laden"
        heavy && userActive -> "Pausiert, solange du die App bedienst"
        else -> null
    }

    /** In jeder Analyse-Schleife vor dem nächsten Schritt: wartet, solange pausiert werden soll. */
    suspend fun gate(heavy: Boolean = false) {
        var r = reason(heavy)
        if (r == null) return
        while (r != null) {
            waiting = r
            delay(1500)
            r = reason(heavy)
        }
        waiting = null
    }

    /** Läuft gerade irgendeine Analyse? */
    val running: Boolean get() = SoundPrints.running || SoundFeels.running || Genres.running || Tags.running || IdentityCheck.running

    /**
     * Analysen starten (nach dem App-Start, nach neuen Liedern): Klang-IDs, Genres (wenn automatisch an), Schlagwörter.
     * Mit „Im Hintergrund analysieren“ zusätzlich der Dienst, damit es auch bei geschlossener App weitergeht.
     */
    fun kick(ctx: Context, soundDelayMs: Long = 0L) {
        val app = ctx.applicationContext
        appCtx = app
        KeepAwake.start(app)
        SoundPrints.start(app, soundDelayMs)
        SoundFeels.start(app, soundDelayMs)
        Genres.detect(app)
        Tags.init(app)
        Tags.start()
        IdentityCheck.start(app)
        if (Store.bgAnalysis || fullLoad) AnalysisService.start(app)
    }

    /** Schalter in den Optionen geändert. */
    fun settingsChanged(ctx: Context) {
        val app = ctx.applicationContext
        appCtx = app
        if (Store.bgAnalysis || fullLoad) { if (running) AnalysisService.start(app) } else AnalysisService.stop(app)
    }

    fun attach(ctx: Context) { appCtx = ctx.applicationContext }

    /**
     * Stand der geteilten Aufgaben fürs andere Gerät (gemeinsame Anzeige): je Aufgabe läuft?, noch offen, Gesamt,
     * selbst berechnet und vom anderen Gerät übernommen (in diesem Durchgang).
     */
    fun workJson(): org.json.JSONObject {
        fun o(run: Boolean, rem: Int, tot: Int, calc: Int, took: Int) = org.json.JSONObject()
            .put("run", run).put("rem", rem).put("tot", tot).put("calc", calc).put("took", took)
        return org.json.JSONObject()
            .put("sp", o(SoundPrints.running, SoundPrints.remaining, SoundPrints.batchTotal, SoundPrints.computedRun, SoundPrints.adoptedRun))
            .put("sf", o(SoundFeels.running && SoundFeels.batchTotal > 0, (SoundFeels.batchTotal - SoundFeels.batchDone).coerceAtLeast(0), SoundFeels.batchTotal,
                SoundFeels.computedRun, SoundFeels.adoptedRun))
            .put("gn", o(Genres.running && Genres.total > 0, (Genres.total - Genres.done).coerceAtLeast(0), Genres.total, 0, 0))
            // sucht gerade bei MusicBrainz (und wartet nicht nur auf den PC)
            .put("mb", (Genres.running || Tags.running || IdentityCheck.running) && !MusicBrainzGenres.waitingForPc)
    }

    /**
     * Gesamtübersicht (für beide Geräte gleich aufgebaut): je Aufgabe [fertig, gesamt, läuft].
     * Etwas aufwendiger – nur abfragen, solange die Übersicht offen ist.
     */
    fun overviewJson(ctx: Context): org.json.JSONObject {
        val app = ctx.applicationContext
        val tr = Library.tracks
        fun a(d: Int, t: Int, run: Boolean) = org.json.JSONArray().put(d).put(t).put(run)
        val o = org.json.JSONObject()
        try { SoundPrints.load(app); o.put("ids", a(tr.count { SoundPrints.of(it) != null }, tr.size, SoundPrints.running)) } catch (e: Exception) { }
        try { o.put("feel", a(SoundFeels.knownCount(app, tr), tr.size, SoundFeels.running)) } catch (e: Exception) { }
        try { o.put("genres", a(Genres.checkedCount(app, tr), tr.size, Genres.running)) } catch (e: Exception) { }
        try { Tags.init(app); val (d, t) = Tags.progress(); o.put("tags", a(d, t, Tags.running)) } catch (e: Exception) { }
        try { IdentityCheck.load(app); val (d, t) = IdentityCheck.coverage(); o.put("idcheck", a(d, t, IdentityCheck.running)) } catch (e: Exception) { }
        try { AdjustShared.init(app); o.put("adjust", a(tr.count { Trim.known(it) && AdjustShared.lufsOf(it) != null }, tr.size, false)) } catch (e: Exception) { }
        return o.put("count", tr.size)
    }

    /** Kurzer Stand für Anzeige und Benachrichtigung (eine Zeile je laufender Analyse). */
    fun lines(): List<String> {
        val out = ArrayList<String>()
        if (SoundPrints.running) out += "Klang-IDs: ${SoundPrints.batchDone} von ${SoundPrints.batchTotal}"
        if (SoundFeels.running && SoundFeels.batchTotal > 0) out += "Klangprofile: ${SoundFeels.batchDone} von ${SoundFeels.batchTotal}"
        if (Genres.running) out += if (Genres.total > 0) "Genres: ${Genres.done} von ${Genres.total}" else (Genres.info ?: "Genres …")
        if (Tags.running) out += Tags.info ?: "Schlagwörter …"
        if (IdentityCheck.running) out += if (IdentityCheck.total > 0) "Interpret prüfen: ${IdentityCheck.done} von ${IdentityCheck.total}" else "Interpret prüfen …"
        return out
    }
}

/** Der Dienst zur Hintergrund-Analyse (siehe [Analysis]). Beendet sich selbst, wenn nichts mehr zu tun ist. */
class AnalysisService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    @Volatile private var alive = false

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this, "Analyse-Dienst")
        Analysis.attach(this)
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hintergrund-Analyse", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Fortschritt von Klang-IDs, Genres und Schlagwörtern"
                setShowBadge(false)
            })
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTE_ID, build(), type)
        running = true
        alive = true
        AppLog.i("Analyse", "Hintergrund-Analyse gestartet")
        Thread {
            val started = System.currentTimeMillis()
            var idle = 0
            while (alive) {
                try { NotificationManagerCompat.from(this).notify(NOTE_ID, build()) } catch (e: SecurityException) { } catch (e: Exception) { }
                // Fertig: einige Sekunden lang nichts mehr zu tun (nach einer kurzen Anlaufzeit) → Ergebnis zeigen und beenden
                idle = if (Analysis.running) 0 else idle + 1
                if (idle >= 3 && System.currentTimeMillis() - started > 20_000) { finish(); break }
                try { Thread.sleep(2000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; name = "AnalysisNote"; start() }
    }

    private fun pi(code: Int, action: String) = PendingIntent.getService(this, code, Intent(this, AnalysisService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(): android.app.Notification {
        val lines = Analysis.lines().ifEmpty { listOf("Bereitet vor …") }
        val state = Analysis.waiting
        val open = PendingIntent.getActivity(this, 8, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (state != null) "Analyse · $state" else "Musikplayer analysiert")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .addAction(0, if (Analysis.paused) "Fortsetzen" else "Pause", pi(9, if (Analysis.paused) ACTION_RESUME else ACTION_PAUSE))
        when {
            SoundPrints.running && SoundPrints.batchTotal > 0 -> b.setProgress(SoundPrints.batchTotal, SoundPrints.batchDone, false)
            Genres.running && Genres.total > 0 -> b.setProgress(Genres.total, Genres.done, false)
            else -> b.setProgress(0, 0, true)
        }
        return b.build()
    }

    /** Alles erledigt: kurze Meldung (verschwindet von selbst) und Dienst beenden. */
    private fun finish() {
        val parts = ArrayList<String>()
        if (SoundPrints.total > 0) parts += "Klang-IDs ${SoundPrints.done} von ${SoundPrints.total}"
        Genres.result?.let { parts += it.removePrefix("Fertig · ") }
        val (a, al) = Tags.counts()
        if (a + al > 0) parts += "Schlagwörter für $a Interpreten, $al Alben"
        val text = parts.joinToString(" · ").ifEmpty { "Nichts mehr zu tun" }
        AppLog.i("Analyse", "Fertig: $text")
        try {
            NotificationManagerCompat.from(this).notify(DONE_ID, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Analyse fertig").setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true).setSilent(true).setTimeoutAfter(15_000)
                .setPriority(NotificationCompat.PRIORITY_LOW).build())
        } catch (e: Exception) { }
        alive = false
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> { Analysis.paused = true; AppLog.i("Analyse", "Angehalten") }
            ACTION_RESUME -> { Analysis.paused = false; AppLog.i("Analyse", "Fortgesetzt") }
        }
        try { NotificationManagerCompat.from(this).notify(NOTE_ID, build()) } catch (e: Exception) { }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        alive = false
        running = false
        try { NotificationManagerCompat.from(this).cancel(NOTE_ID) } catch (e: Exception) { }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "analysis"
        private const val NOTE_ID = 4721
        private const val DONE_ID = 4722
        private const val ACTION_PAUSE = "de.musikplayer.app.ANALYSIS_PAUSE"
        private const val ACTION_RESUME = "de.musikplayer.app.ANALYSIS_RESUME"

        /** Läuft der Dienst gerade (dann zeigt die Sync-Benachrichtigung die Klang-IDs nicht noch einmal)? */
        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            if (running) return
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, AnalysisService::class.java)) }
            catch (e: Exception) { AppLog.w("Analyse", "Dienst ließ sich nicht starten – läuft nur bei offener App", e) }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, AnalysisService::class.java)) } catch (e: Exception) { }
        }
    }
}
