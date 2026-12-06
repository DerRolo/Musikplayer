package de.musikplayer.desktop

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Internes Protokoll (Log) der PC-App – gleich aufgebaut wie am Smartphone.
 * Zeilen gehen in „app.log“; wird die Datei größer als 1 MB, wird sie zu „app.old.log“ (die vorige fällt weg).
 * So bleiben höchstens ~2 MB, ältere Einträge werden nach und nach überschrieben. Abstürze werden mitgeschrieben.
 */
object AppLog {
    private const val MAX = 1_000_000L
    private val dir = File(Prefs.dir, "logs").apply { mkdirs() }
    private val cur = File(dir, "app.log")
    private val old = File(dir, "app.old.log")
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "AppLog").apply { isDaemon = true } }
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.GERMANY)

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
        try { io.execute { append(l) } } catch (x: Exception) { }
    }

    @Synchronized private fun append(l: String) {
        try {
            if (cur.length() > MAX) { old.delete(); cur.renameTo(old) }
            cur.appendText(l, Charsets.UTF_8)
        } catch (x: Exception) { }
    }

    /** Start: Kopfzeile und Absturz-Mitschnitt (danach läuft der normale Absturz weiter). */
    fun start() {
        i("Start", "PC-App ${BuildInfo.VERSION} (Build ${BuildInfo.BUILD}) · ${System.getProperty("os.name")} ${System.getProperty("os.version")} · Java ${System.getProperty("java.version")}")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, ex ->
            // direkt schreiben, nicht über den Hintergrund-Thread – sonst geht es beim Absturz verloren
            append(line("E", "Absturz", "Thread ${t.name}", ex))
            prev?.uncaughtException(t, ex)
        }
    }

    /** Ganzes Protokoll (ältere Datei zuerst). */
    fun text(): String {
        val f = java.util.concurrent.CompletableFuture<String>()
        try {
            io.execute { f.complete(synchronized(this) { (if (old.isFile) old.readText() else "") + (if (cur.isFile) cur.readText() else "") }) }
            return f.get(5, java.util.concurrent.TimeUnit.SECONDS)
        } catch (x: Exception) { return "" }
    }

    /**
     * Protokoll von PC und – wenn verbunden – vom Smartphone in „Downloads“ speichern (zwei Dateien) und den Ordner öffnen.
     * Gibt eine kurze Meldung zurück.
     */
    fun saveBoth(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMANY).format(Date())
        val down = File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))
        return try {
            val pc = File(down, "Musikplayer-Log-PC-$stamp.txt")
            pc.writeText(text(), Charsets.UTF_8)
            val phoneText = if (PhoneLink.connected) PhoneLink.phoneLog() else null
            val phone = phoneText?.let { File(down, "Musikplayer-Log-Smartphone-$stamp.txt").apply { writeText(it, Charsets.UTF_8) } }
            try { java.awt.Desktop.getDesktop().open(down) } catch (x: Exception) { }
            if (phone != null) "Gespeichert in Downloads: ${pc.name} und ${phone.name}"
            else "Gespeichert in Downloads: ${pc.name}" + if (PhoneLink.connected) " (Smartphone-Protokoll nicht erreichbar)" else " (Smartphone nicht verbunden – nur PC)"
        } catch (x: Exception) { "Protokoll konnte nicht gespeichert werden" }
    }
}
