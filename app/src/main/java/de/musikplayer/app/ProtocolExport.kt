package de.musikplayer.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Protokoll (Sync-Verlauf und Syncthing-Zeilen) als Textdatei: in „Downloads“ speichern bzw. teilen. */
object ProtocolExport {
    fun build(ctx: Context): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY)
        val sb = StringBuilder()
        sb.append("# Musikplayer – Protokoll\n\n")
        sb.append("Erstellt: ").append(fmt.format(Date())).append('\n')
        sb.append("Version: ").append(Updater.installedName(ctx)).append(" (Build ").append(Updater.installedNumber(ctx)).append(")\n")
        sb.append("Gerät: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", Android ").append(Build.VERSION.RELEASE).append("\n")
        sb.append("Sync: ").append(if (Store.syncMode == 1) "Syncthing" else "Abgleich").append(", Automatik ").append(if (Store.autoSync) "an" else "aus").append("\n\n")
        sb.append("## Verlauf (neueste zuerst)\n\n")
        for (e in SyncActivity.log) sb.append("- ").append(fmt.format(Date(e.time))).append("  ").append(e.text).append('\n')
        sb.append("\n## Syncthing\n\n```\n")
        for (l in SyncEngine.lastLog()) sb.append(l).append('\n')
        sb.append("```\n")
        // App-Protokoll dazu: Hänger („App reagiert nicht“ mit Ablaufspur), Fehler, Ladezeiten beim Start – sonst fehlt genau das zum Beheben
        val app = try { AppLog.text().lines() } catch (e: Exception) { emptyList() }
        val hangs = app.withIndex().filter { (_, l) -> l.contains("Hänger") || l.contains(" E [") }.flatMap { (i, _) -> app.subList(i, minOf(app.size, i + 25)) }.distinct()
        if (hangs.isNotEmpty()) { sb.append("\n## Hänger und Fehler\n\n```\n"); hangs.takeLast(400).forEach { sb.append(it).append('\n') }; sb.append("```\n") }
        sb.append("\n## App-Protokoll (letzte 300 Zeilen)\n\n```\n")
        app.takeLast(300).forEach { sb.append(it).append('\n') }
        sb.append("```\n")
        return sb.toString()
    }

    /**
     * Text als Datei in „Downloads“ (Android 10+; darunter in den App-Ordner unter „Download“). Gibt den Namen zurück, null = ging nicht.
     */
    fun saveText(ctx: Context, name: String, mime: String, text: String): String? {
        val app = ctx.applicationContext
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download")
                }
                val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
                app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: return null
            } else {
                @Suppress("DEPRECATION")
                val d = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                File(d, name).apply { parentFile?.mkdirs(); writeText(text) }
            }
            name
        } catch (e: Exception) { AppLog.w("Protokoll", "Speichern ging nicht: $name", e); null }
    }

    /** Speichert in „Downloads“ (Android 10+) oder öffnet sonst die Teilen-Auswahl. Gibt eine kurze Meldung zurück. */
    fun save(ctx: Context): String {
        val app = ctx.applicationContext
        val name = "Musikplayer-Protokoll-" + SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMANY).format(Date()) + ".md"
        val text = build(app)
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/markdown")
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download")
                }
                val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("kein Ziel")
                app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                "Protokoll gespeichert: Downloads/$name"
            } else {
                val f = File(app.cacheDir, name); f.writeText(text)
                val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", f)
                val i = Intent(Intent.ACTION_SEND).setType("text/markdown").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                app.startActivity(Intent.createChooser(i, "Protokoll").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Protokoll bereit zum Teilen"
            }
        } catch (e: Exception) { "Protokoll konnte nicht gespeichert werden" }
    }
}
