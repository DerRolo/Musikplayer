package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.system.exitProcess

/**
 * Updates der PC-App aus denselben GitHub-Releases wie die Handy-App (dort liegt zusätzlich „Musikplayer-PC-….msi“).
 * Vergleich über die Build-Nummer am Ende des Tags („v1.5-build.120“ → 120). Installieren: MSI laden, Windows-Installer
 * starten (er ersetzt die alte Version, Einstellungen bleiben), App beenden und danach neu öffnen.
 */
object Updater {
    data class Release(val tag: String, val number: Int, val msiUrl: String, val size: Long, val notes: String) {
        val name: String get() = tag.removePrefix("v").substringBefore("-build")
    }

    var available by mutableStateOf<Release?>(null)
        private set
    var status by mutableStateOf<String?>(null)
    var progress by mutableStateOf(-1f)
        private set

    suspend fun check(manual: Boolean) {
        if (BuildInfo.REPO.isBlank()) { if (manual) status = "Diese Version kennt ihr GitHub-Repository nicht (lokaler Build)."; return }
        val rel = withContext(Dispatchers.IO) {
            try {
                val c = URL("https://api.github.com/repos/${BuildInfo.REPO}/releases/latest").openConnection() as HttpURLConnection
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "Musikplayer-PC")
                c.connectTimeout = 8000; c.readTimeout = 10000
                try {
                    if (c.responseCode != 200) return@withContext null
                    val o = JSONObject(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
                    val tag = o.optString("tag_name")
                    val num = tag.substringAfterLast('.').filter { it.isDigit() }.toIntOrNull() ?: 0
                    val assets = o.optJSONArray("assets")
                    var url = ""; var size = 0L
                    if (assets != null) for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".msi", true)) { url = a.optString("browser_download_url"); size = a.optLong("size"); break }
                    }
                    if (url.isEmpty()) null else Release(tag, num, url, size, o.optString("body"))
                } finally { c.disconnect() }
            } catch (e: Exception) { null }
        }
        if (rel != null && rel.number > BuildInfo.BUILD) { available = rel; if (manual) status = null }
        else { available = null; if (manual) status = if (rel == null) "Keine PC-Version im neuesten Release gefunden (oder kein Internet)." else "Du hast die neueste Version (${BuildInfo.VERSION})." }
    }

    suspend fun install(rel: Release) {
        status = "Lade Version ${rel.name} …"
        progress = 0f
        val file = File(System.getProperty("java.io.tmpdir"), "Musikplayer-Update.msi")
        val ok = withContext(Dispatchers.IO) {
            try {
                val c = URL(rel.msiUrl).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Musikplayer-PC")
                c.connectTimeout = 10000; c.readTimeout = 30000
                try {
                    if (c.responseCode != 200) return@withContext false
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: rel.size
                    c.inputStream.use { inp ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(256 * 1024)
                            var done = 0L
                            while (true) {
                                val n = inp.read(buf); if (n < 0) break
                                out.write(buf, 0, n); done += n
                                if (total > 0) withContext(Dispatchers.Main) { progress = (done.toFloat() / total).coerceIn(0f, 1f) }
                            }
                        }
                    }
                    total <= 0 || file.length() == total
                } finally { c.disconnect() }
            } catch (e: Exception) { false }
        }
        progress = -1f
        if (!ok) { status = "Download fehlgeschlagen – bitte nochmal versuchen."; return }
        status = "Installiere … die App startet danach neu."
        try {
            // jpackage setzt den Pfad der laufenden Musikplayer.exe
            val exe = System.getProperty("jpackage.app-path")
            // Kleine Batch-Datei: warten, bis diese App zu ist, installieren, wieder starten
            val bat = File(System.getProperty("java.io.tmpdir"), "Musikplayer-Update.cmd")
            bat.writeText(
                "@echo off\r\n" +
                    "timeout /t 2 /nobreak >nul\r\n" +
                    "msiexec /i \"${file.absolutePath}\" /passive\r\n" +
                    (if (exe != null) "start \"\" \"$exe\"\r\n" else "")
            )
            ProcessBuilder("cmd", "/c", bat.absolutePath).start()
            PhoneLink.engine.stop()
            exitProcess(0)
        } catch (e: Exception) {
            status = "Installer ließ sich nicht starten: ${e.message}. Datei: ${file.absolutePath}"
        }
    }
}
