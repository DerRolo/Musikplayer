package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.URLEncoder
import java.security.SecureRandom
import javax.swing.SwingUtilities

/**
 * Kopplung: Der PC zeigt einen QR-Code mit seinen Adressen und einem Einmal-Code. Das Handy scannt ihn und meldet
 * sich hier (HTTP, Port [PORT]) mit Id, Name, Schlüssel und seinen Adressen. Der Server läuft nur, solange das
 * Kopplungsfenster offen ist. Windows fragt beim ersten Mal, ob die App ins Netz darf → „Zulassen“ (privates Netz).
 */
object Pairing {
    const val PORT = 47830

    private var server: HttpServer? = null
    var secret by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Name des Handys nach erfolgreicher Kopplung. */
    var paired by mutableStateOf<String?>(null)
        private set

    fun open() {
        paired = null; error = null
        secret = newSecret()
        if (server != null) return
        try {
            val s = HttpServer.create(InetSocketAddress(PORT), 8)
            s.createContext("/pair") { ex ->
                val body = try { String(ex.requestBody.readBytes(), Charsets.UTF_8) } catch (e: Exception) { "" }
                val res = handle(body)
                val bytes = res.toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            s.executor = null
            s.start()
            server = s
        } catch (e: Exception) {
            error = "Port $PORT ist belegt oder gesperrt (${e.message}). Läuft die App zweimal?"
        }
    }

    fun close() {
        server?.stop(0)
        server = null
    }

    private fun handle(body: String): JSONObject {
        val o = try { JSONObject(body) } catch (e: Exception) { return JSONObject().put("ok", false).put("error", "Ungültige Anfrage") }
        if (o.optString("secret").uppercase() != secret || secret.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "Code passt nicht – am PC den aktuellen Code verwenden.")
        }
        val addrs = o.optJSONArray("addrs") ?: JSONArray()
        val phone = Phone(
            o.optString("id"), o.optString("name").ifBlank { "Handy" }, o.optString("key"), o.optInt("port", 47820),
            List(addrs.length()) { addrs.optString(it) }.filter { it.isNotBlank() }
        )
        if (phone.id.isBlank() || phone.key.isBlank()) return JSONObject().put("ok", false).put("error", "Antwort unvollständig")
        SwingUtilities.invokeLater {
            Prefs.upsertPhone(phone)
            Prefs.activePhone = phone.id
            Prefs.save()
            PhoneLink.reset()
            paired = phone.name
            secret = newSecret() // Code nur einmal gültig
        }
        return JSONObject().put("ok", true).put("id", Prefs.pcId).put("name", Prefs.pcName)
    }

    private fun newSecret(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = SecureRandom()
        return (1..6).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    /** Inhalt des QR-Codes (das Handy liest ihn mit Devices.parsePair). */
    fun qrText(): String {
        val hosts = PhoneLink.myAddresses().joinToString(",")
        return "musikplayer-pair:1?h=$hosts&p=$PORT&s=$secret&n=" + URLEncoder.encode(Prefs.pcName, "UTF-8")
    }

    fun qrMatrix(text: String): BitMatrix =
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1))
}
