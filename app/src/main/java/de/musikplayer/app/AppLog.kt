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
