package de.musikplayer.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Syncthing am PC: läuft es, welcher Ordner wird geteilt, ist der Papierkorb (Dateiversionierung) an?
 * Liest Adresse und API-Schlüssel aus Syncthings config.xml und spricht nur mit diesem PC (localhost).
 * Außerdem: Papierkorb „.stversions“ ansehen und Lieder daraus zurückholen.
 */
object Syncthing {
    const val DOWNLOAD = "https://syncthing.net/downloads/"
    const val DAYS = 30

    data class Folder(val id: String, val label: String, val path: String, val versioning: String, val days: Int)
    data class Status(val installed: Boolean, val running: Boolean, val folder: Folder?, val error: String? = null)

    private fun configFile(): File? {
        val home = System.getProperty("user.home")
        val cands = listOfNotNull(
            System.getenv("LOCALAPPDATA")?.let { File(it, "Syncthing/config.xml") },
            File(home, "AppData/Local/Syncthing/config.xml"),
            File(home, ".local/state/syncthing/config.xml"),
            File(home, ".config/syncthing/config.xml")
        )
        return cands.firstOrNull { it.isFile }
    }

    private fun gui(): Triple<String, String, Boolean>? {
        val xml = configFile()?.readText() ?: return null
        val gui = Regex("<gui[^>]*>([\\s\\S]*?)</gui>").find(xml) ?: return null
        val tls = Regex("tls=\"true\"").containsMatchIn(gui.value.substringBefore('>'))
        val addr = Regex("<address>([^<]+)</address>").find(gui.groupValues[1])?.groupValues?.get(1) ?: "127.0.0.1:8384"
        val key = Regex("<apikey>([^<]+)</apikey>").find(gui.groupValues[1])?.groupValues?.get(1) ?: return null
        return Triple(addr.replace("0.0.0.0", "127.0.0.1"), key, tls)
    }

    private fun call(method: String, path: String, body: String? = null): String? {
        val (addr, key, tls) = gui() ?: return null
        val c = URL((if (tls) "https://" else "http://") + addr + path).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection) trustLocal(c)
        c.connectTimeout = 2000; c.readTimeout = 5000
        c.requestMethod = if (method == "PATCH") "POST" else method
        if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        c.setRequestProperty("X-API-Key", key)
        try {
            if (body != null) {
                c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            if (c.responseCode !in 200..299) return null
            return c.inputStream.use { String(it.readBytes()) }
        } finally { c.disconnect() }
    }

    /** Syncthing-Oberfläche hat ein eigenes Zertifikat – nur für localhost vertrauen. */
    private fun trustLocal(c: HttpsURLConnection) {
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(a: Array<X509Certificate>, b: String) {}
            override fun checkServerTrusted(a: Array<X509Certificate>, b: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ctx = SSLContext.getInstance("TLS"); ctx.init(null, tm, null)
        c.sslSocketFactory = ctx.socketFactory
        c.hostnameVerifier = HostnameVerifier { h, _ -> h == "127.0.0.1" || h == "localhost" }
    }

    /** Stand für den gewählten Ordner [dir]. */
    fun status(dir: String?): Status {
        val installed = configFile() != null
        if (!installed) return Status(false, false, null)
        val text = try { call("GET", "/rest/config/folders") } catch (e: Exception) { null } ?: return Status(true, false, null)
        val arr = try { JSONArray(text) } catch (e: Exception) { return Status(true, true, null, "Antwort nicht lesbar") }
        val want = dir?.let { File(it).absolutePath.trimEnd('\\', '/').lowercase() }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val p = File(o.optString("path")).absolutePath.trimEnd('\\', '/').lowercase()
            if (want != null && p == want) {
                val v = o.optJSONObject("versioning")
                return Status(true, true, Folder(o.optString("id"), o.optString("label"), o.optString("path"), v?.optString("type").orEmpty(),
                    v?.optJSONObject("params")?.optString("cleanoutDays")?.toIntOrNull() ?: 0))
            }
        }
        return Status(true, true, null)
    }

    /** Papierkorb für den Ordner einschalten: gelöschte/ersetzte Dateien 30 Tage in „.stversions“ aufheben. */
    fun enableTrash(f: Folder): Boolean = try {
        val body = JSONObject().put("versioning", JSONObject().put("type", "trashcan").put("params", JSONObject().put("cleanoutDays", DAYS.toString())))
        call("PATCH", "/rest/config/folders/" + java.net.URLEncoder.encode(f.id, "UTF-8"), body.toString()) != null
    } catch (e: Exception) { false }

    /** Eine Datei im Syncthing-Papierkorb. [orig] = Ziel beim Zurückholen. */
    data class Trashed(val file: File, val orig: File, val name: String, val deleted: Long)

    /** Inhalt von „<Ordner>/.stversions“ (neueste zuerst, höchstens 500). */
    fun trash(dir: String?): List<Trashed> {
        val root = dir?.let { File(it) } ?: return emptyList()
        val vdir = File(root, ".stversions")
        if (!vdir.isDirectory) return emptyList()
        val out = ArrayList<Trashed>()
        vdir.walkTopDown().filter { it.isFile }.forEach { f ->
            // Papierkorb-Art: gleiche Pfade wie im Ordner; andere Arten hängen „~JJJJMMTT-hhmmss“ an
            val rel = f.relativeTo(vdir).path
            val clean = rel.replace(Regex("~\\d{8}-\\d{6}(?=\\.[^.\\\\/]+$|$)"), "")
            out += Trashed(f, File(root, clean), File(clean).name, f.lastModified())
        }
        return out.sortedByDescending { it.deleted }.take(500)
    }

    /** Zurück an den alten Ort (nur wenn dort nichts liegt). */
    fun restore(t: Trashed): Boolean {
        if (t.orig.exists()) return false
        t.orig.parentFile?.mkdirs()
        return t.file.renameTo(t.orig)
    }
}
