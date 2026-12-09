package de.musikplayer.app

import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * App-Update direkt aus den GitHub-Releases des Projekts (wie sie der Workflow baut: Tag „v1.0.<Nummer>“ + APK).
 * Beim Start (abschaltbar in Optionen → App-Update) wird im Hintergrund nachgesehen; gibt es eine neuere Nummer,
 * erscheint „Update bereit“ mit „Installieren“. Die App lädt die APK und öffnet den normalen Android-Installer;
 * dort bestätigt man einmal „Aktualisieren“. Voraussetzung: jede Version mit demselben Schlüssel signiert (debug.keystore).
 * Voraussetzung: Das Repository ist öffentlich (sonst liefert GitHub ohne Anmeldung keine Releases).
 */
object Updater {

    data class Release(val tag: String, val number: Int, val notes: String, val apkUrl: String, val size: Long) {
        /** Anzeige-Version, z. B. „1.3“ aus dem Tag „v1.3-build.105“ (alte Tags „v1.0.102“ bleiben „1.0.102“). */
        val name: String get() = tag.removePrefix("v").substringBefore("-build")
        /** „1.9“ – oder „1.8 · Build 121“, wenn der Name gleich der installierten Version ist (sonst wirkt es wie dieselbe). */
        fun label(installedName: String): String = if (name == installedName) "$name · Build $number" else name
    }

    /** Gefundenes neueres Update (null = keins bzw. noch nicht gesucht). */
    var available by mutableStateOf<Release?>(null)
        private set
    /** Status für die Anzeige (z. B. „Suche …“, Fehlermeldung). */
    var status by mutableStateOf<String?>(null)
    /** Download-Fortschritt 0..1, -1 = kein Download. */
    var progress by mutableStateOf(-1f)
        private set
    /** „Später“ gewählt: für diese Version in dieser Sitzung nicht mehr nachfragen. */
    var dismissedTag by mutableStateOf<String?>(null)
    /** „Installieren“ getippt: erst einmal warnen (siehe UpdateConfirmHost), dann ohne weiteres Tippen installieren. */
    var confirmFor by mutableStateOf<Release?>(null)
    const val ACTION_RESULT = "de.musikplayer.app.UPDATE_RESULT"

    /** Statt gleich [install]: einmal die Warnung zeigen. */
    fun ask(rel: Release) { confirmFor = rel }
    private var checkedThisStart = false

    fun installedNumber(ctx: Context): Int = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
    } catch (e: Exception) { 0 }

    fun installedName(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }

    fun repo(ctx: Context): String = try { ctx.getString(R.string.update_repo) } catch (e: Exception) { "" }

    /** Einmal pro App-Start automatisch (wenn eingeschaltet). */
    suspend fun checkOnStart(ctx: Context) {
        if (checkedThisStart || !Store.autoUpdate) return
        checkedThisStart = true
        check(ctx, manual = false)
    }

    /** Neueste Version auf GitHub abfragen. [manual] = vom Nutzer angestoßen (dann auch „Kein Update“ melden). */
    suspend fun check(ctx: Context, manual: Boolean) {
        val repo = repo(ctx)
        if (repo.isBlank()) { if (manual) status = "Diese Version wurde ohne GitHub-Angabe gebaut – Update-Suche nicht möglich."; return }
        if (manual) status = "Suche nach Updates …"
        val r: Result<Release?> = withContext<Result<Release?>>(Dispatchers.IO) {
            try {
                val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "Musikplayer-App")
                c.connectTimeout = 8000; c.readTimeout = 10000
                try {
                    when (c.responseCode) {
                        200 -> {}
                        404 -> return@withContext Result.failure<Release?>(Exception("Keine Releases gefunden – ist das Repository öffentlich?"))
                        else -> return@withContext Result.failure<Release?>(Exception("GitHub antwortet nicht (Code ${c.responseCode})"))
                    }
                    val o = JSONObject(c.inputStream.use { String(it.readBytes()) })
                    val tag = o.optString("tag_name")
                    // Build-Nummer = Zahl nach dem letzten Punkt („v1.3-build.105“ → 105). So erkennen auch ältere
                    // App-Versionen, die nur diese Regel kennen, das neue Update.
                    val num = tag.substringAfterLast('.').filter { it.isDigit() }.toIntOrNull() ?: 0
                    val assets = o.optJSONArray("assets")
                    var url = ""; var size = 0L
                    if (assets != null) for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".apk", true)) { url = a.optString("browser_download_url"); size = a.optLong("size"); break }
                    }
                    if (url.isEmpty()) Result.success(null) else Result.success(Release(tag, num, o.optString("body").trim(), url, size))
                } finally { c.disconnect() }
            } catch (e: Exception) { Result.failure(Exception("Keine Verbindung zu GitHub")) }
        }
        val rel = r.getOrNull()
        val err = r.exceptionOrNull()
        when {
            err != null -> { if (manual) status = err.message }
            rel != null && rel.number > installedNumber(ctx) -> {
                available = rel
                // Wurde genau dieses Update schon installiert, läuft aber noch die alte Version? Dann ist die Installation
                // nicht durchgelaufen (abgebrochen, anderer Schlüssel, zu wenig Speicher) – das sagen statt still nochmal anbieten.
                status = if (Store.updateTried == rel.number) "Die letzte Installation wurde nicht abgeschlossen – bitte nochmal „Installieren“ und im Android-Installer bis zum Ende bestätigen." else null
            }
            else -> {
                available = null
                if (Store.updateTried != 0 && Store.updateTried <= installedNumber(ctx)) Store.setUpdateTried(ctx, 0)
                if (manual) status = "Du hast die neueste Version (${installedName(ctx)} · Build ${installedNumber(ctx)})."
            }
        }
    }

    /** Herunterladen und an Android zur Installation übergeben. */
    suspend fun install(ctx: Context, rel: Release) {
        val app = ctx.applicationContext
        // Android verlangt einmalig die Erlaubnis „Unbekannte Apps installieren“ für diese App
        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
            status = "Bitte erlaube „Apps aus dieser Quelle installieren“ und tippe dann nochmal auf „Installieren“."
            val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { app.startActivity(i) } catch (e: Exception) { }
            return
        }
        status = "Lade Version ${rel.name} …"
        progress = 0f
        val file = apkFile(app)
        val ok = withContext(Dispatchers.IO) {
            try {
                val c = URL(rel.apkUrl).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Musikplayer-App")
                c.connectTimeout = 10000; c.readTimeout = 30000
                try {
                    if (c.responseCode != 200) return@withContext false
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: rel.size
                    c.inputStream.use { inp ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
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
        Store.setUpdateTried(app, rel.number)
        // Ab Android 12 darf sich eine App selbst ohne Nachfrage aktualisieren (Sitzung mit „keine Bestätigung nötig“).
        // Verlangt Android doch eine Bestätigung, kommt genau ein System-Dialog; scheitert es (z. B. Hersteller-Sperre),
        // geht es automatisch mit dem normalen Android-Installer weiter (siehe UpdateReceiver). Die Erlaubnis
        // „Apps aus dieser Quelle“ ist oben schon geprüft – daran brach früher der Weg über Sitzungen auf Xiaomi ab.
        if (!withContext(Dispatchers.IO) { installSession(app) }) installClassic(app)
    }

    /** APK in eine Installations-Sitzung schreiben und abschicken; Ergebnis kommt im [UpdateReceiver]. */
    private fun installSession(app: Context): Boolean {
        val file = apkFile(app)
        var id = -1
        val pi = app.packageManager.packageInstaller
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(app.packageName)
            params.setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            id = pi.createSession(params)
            pi.openSession(id).use { s ->
                s.openWrite("update.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out, 256 * 1024) }; s.fsync(out) }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val cb = PendingIntent.getBroadcast(app, 7101, Intent(app, UpdateReceiver::class.java).setAction(ACTION_RESULT), flags)
                status = "Wird installiert … Die App schließt sich gleich kurz, deine Daten bleiben."
                s.commit(cb.intentSender)
            }
            AppLog.i("Update", "Installation gestartet (ohne Nachfrage: ${Build.VERSION.SDK_INT >= 31})")
            true
        } catch (e: Exception) {
            AppLog.w("Update", "Installations-Sitzung ging nicht – normaler Installer", e)
            if (id >= 0) try { pi.abandonSession(id) } catch (x: Exception) { }
            false
        }
    }

    private fun apkFile(ctx: Context) = File(ctx.applicationContext.cacheDir, "update.apk")

    /** Heruntergeladene APK mit dem normalen Android-Installer öffnen (zeigt „Installieren“ wie im Dateimanager). */
    fun installClassic(ctx: Context): Boolean {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { android.os.Handler(android.os.Looper.getMainLooper()).post { installClassic(ctx) }; return true }
        val app = ctx.applicationContext
        val file = apkFile(app)
        if (!file.isFile || file.length() == 0L) { status = "Update-Datei fehlt – bitte nochmal auf „Installieren“ tippen."; return false }
        return try {
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(i)
            status = "Fertig geladen – bestätige jetzt „Aktualisieren“. Die App schließt sich dabei kurz, deine Daten bleiben."
            true
        } catch (e: Exception) {
            status = "Android-Installer ließ sich nicht öffnen. Lade die APK unter github.com/${repo(app)}/releases und öffne sie."
            false
        }
    }
}
