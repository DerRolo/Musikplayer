package de.musikplayer.app

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Internes Protokoll (Log) der App – gleich aufgebaut wie am PC.
 * Zeilen gehen in „logs/app.log“ (App-Speicher); wird die Datei größer als 1 MB, wird sie zu „app.old.log“ (die vorige fällt weg).
 * So bleiben höchstens ~2 MB, ältere Einträge werden nach und nach überschrieben. Abstürze werden mitgeschrieben.
 * Herunterladen: Optionen › Update › Protokoll (eigenes und – wenn verbunden – das des PCs, zwei Dateien).
 */
object AppLog {
    private const val MAX = 1_000_000L
    @Volatile private var dir: File? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "AppLog").apply { isDaemon = true } }
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY)
    /** Zeilen vor dem Start (noch kein Speicherort) – werden beim Start nachgeschrieben. */
    private val early = ArrayList<String>()

    private fun cur() = dir?.let { File(it, "app.log") }
    private fun old() = dir?.let { File(it, "app.old.log") }

    /** Einmal je Prozess (Activity und Dienste rufen es auf). */
    fun init(ctx: Context, from: String) {
        val first = synchronized(this) {
            if (dir != null) false else { dir = File(ctx.applicationContext.filesDir, "logs").apply { mkdirs() }; true }
        }
        if (!first) { i("Start", "$from gestartet"); return }
        i("Start", "App ${Updater.installedName(ctx)} (Build ${Updater.installedNumber(ctx)}) · $from · ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, ex ->
            // direkt schreiben, nicht über den Hintergrund-Thread – sonst geht es beim Absturz verloren
            append(line("E", "Absturz", "Thread ${t.name}", ex))
            prev?.uncaughtException(t, ex)
        }
        val pending = synchronized(early) { early.toList().also { early.clear() } }
        if (pending.isNotEmpty()) io.execute { pending.forEach { append(it) } }
        val app = ctx.applicationContext
        io.execute { try { logPastAnrs(app) } catch (x: Throwable) { } }
        startHangWatch()
    }

    /**
     * „App reagiert nicht“ (ANR) beim letzten Mal: Android hebt den Grund auf (ab Android 11). Beim Start ins Protokoll schreiben –
     * mit der Stelle, an der der Hauptfaden hing. Jede Meldung nur einmal.
     */
    private fun logPastAnrs(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
        val seenFile = File(dir ?: return, "anr_seen")
        val seen = try { seenFile.readText().trim().toLong() } catch (x: Exception) { 0L }
        var newest = seen
        for (info in am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)) {
            if (info.reason != android.app.ApplicationExitInfo.REASON_ANR || info.timestamp <= seen) continue
            newest = maxOf(newest, info.timestamp)
            val trace = try { info.traceInputStream?.bufferedReader()?.use { it.readText() } } catch (x: Exception) { null }
            // nur der Hauptfaden („main“) – der Rest ist für die Ursache meist unwichtig
            val main = trace?.let { t ->
                val i = t.indexOf("\"main\""); if (i < 0) null else t.substring(i).substringBefore("\n\n").lines().take(60).joinToString("\n")
            }
            append(line("E", "Hänger", "App reagierte nicht (ANR) um ${synchronized(fmt) { fmt.format(Date(info.timestamp)) }}: ${info.description ?: ""}\n${main ?: "(keine Ablaufspur)"}", null))
        }
        if (newest > seen) try { seenFile.writeText(newest.toString()) } catch (x: Exception) { }
    }

    /**
     * Wächter: Hängt der Hauptfaden länger als 3 s (Android meldet ab 5 s „reagiert nicht“), wird festgehalten, wo –
     * einmal je Hänger, dazu wie lange es insgesamt dauerte. Kostet praktisch nichts (ein kurzer Auftrag alle 1,5 s). Gemessen in „Laufzeit ohne Tiefschlaf“, damit ein schlafendes Handy nicht als Hänger zählt.
     */
    private fun startHangWatch() {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread({
            val answered = java.util.concurrent.atomic.AtomicLong(0L)
            var asked = 0L
            var reportedFor = -1L
            while (true) {
                try {
                    val a = answered.get()
                    if (a >= asked) {
                        if (reportedFor == asked) append(line("W", "Hänger", "Hauptfaden wieder frei nach ${(a - asked) / 1000.0} s", null))
                        asked = android.os.SystemClock.uptimeMillis()
                        main.post { answered.set(android.os.SystemClock.uptimeMillis()) }
                    } else {
                        val waiting = android.os.SystemClock.uptimeMillis() - asked
                        if (waiting > 3000 && reportedFor != asked) {
                            reportedFor = asked
                            val st = android.os.Looper.getMainLooper().thread.stackTrace.take(40).joinToString("\n") { "    at $it" }
                            append(line("W", "Hänger", "Hauptfaden reagiert seit ${waiting / 1000} s nicht – hier hängt er:\n$st", null))
                        }
                    }
                    Thread.sleep(1500)
                } catch (x: Throwable) { }
            }
        }, "HangWatch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }

    fun i(tag: String, msg: String) = write("I", tag, msg, null)
    fun w(tag: String, msg: String, e: Throwable? = null) = write("W", tag, msg, e)
    fun e(tag: String, msg: String, e: Throwable? = null) = write("E", tag, msg, e)

    private fun line(level: String, tag: String, msg: String, e: Throwable?): String {
        val sb = StringBuilder().append(synchronized(fmt) { fmt.format(Date()) }).append(' ').append(level).append(" [").append(tag).append("] ").append(msg)
        if (e != null) sb.append('\n').append(StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString().trimEnd())
        return sb.append('\n').toString()
    }

    private fun write(level: String, tag: String, msg: String, e: Throwable?) {
        val l = line(level, tag, msg, e)
        if (dir == null) { synchronized(early) { if (early.size < 200) early += l }; return }
        try { io.execute { append(l) } } catch (x: Exception) { }
    }

    @Synchronized private fun append(l: String) {
        val c = cur() ?: return
        try {
            if (c.length() > MAX) { old()?.delete(); old()?.let { c.renameTo(it) } }
            c.appendText(l, Charsets.UTF_8)
        } catch (x: Exception) { }
    }

    /** Ganzes Protokoll (ältere Datei zuerst). */
    fun text(): String {
        val f = java.util.concurrent.CompletableFuture<String>()
        return try {
            io.execute { f.complete(synchronized(this) { (old()?.takeIf { it.isFile }?.readText() ?: "") + (cur()?.takeIf { it.isFile }?.readText() ?: "") }) }
            f.get(5, java.util.concurrent.TimeUnit.SECONDS)
        } catch (x: Exception) { "" }
    }

    /**
     * Protokoll des Smartphones und – wenn ein PC erreichbar ist – des PCs in „Downloads“ speichern (zwei Dateien).
     * Gibt eine kurze Meldung zurück. Nicht auf dem Haupt-Thread aufrufen.
     */
    fun saveBoth(ctx: Context): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMANY).format(Date())
        val own = "Musikplayer-Log-Smartphone-$stamp.txt"
        val pcText = SyncActivity.pcLog()
        val a = ProtocolExport.saveText(ctx, own, "text/plain", text())
        if (a == null) return "Protokoll konnte nicht gespeichert werden"
        if (pcText == null) return "Gespeichert in Downloads: $own (PC nicht erreichbar – nur Smartphone)"
        val pcName = "Musikplayer-Log-PC-$stamp.txt"
        return if (ProtocolExport.saveText(ctx, pcName, "text/plain", pcText) != null) "Gespeichert in Downloads: $own und $pcName"
        else "Gespeichert in Downloads: $own (PC-Protokoll ließ sich nicht speichern)"
    }
}
