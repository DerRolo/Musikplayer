package de.musikplayer.desktop

import java.io.File

/**
 * Dateien in den Windows-Papierkorb legen – ohne Windows-Fenster („Möchten Sie … löschen?“, Fortschritt), damit das
 * Durchklicken im Eingang nicht unterbrochen wird. Viele Dateien gehen in einem Rutsch. Fehler kommen als Liste zurück.
 */
object Recycle {
    private val windows = System.getProperty("os.name").orEmpty().lowercase().contains("win")

    /** Gibt die Dateien zurück, die sich NICHT in den Papierkorb legen ließen (nicht vorhandene zählen als erledigt). */
    fun send(files: List<File>): List<File> {
        val todo = files.filter { it.exists() }
        if (todo.isEmpty()) return emptyList()
        if (windows) viaPowerShell(todo)?.let { return it }
        return todo.filter { !viaDesktop(it) }
    }

    fun sendOne(f: File): Boolean = send(listOf(f)).isEmpty()

    /** Windows: Papierkorb über .NET (UIOption.OnlyErrorDialogs = nur bei Fehlern ein Fenster). null = PowerShell ging nicht. */
    private fun viaPowerShell(todo: List<File>): List<File>? = try {
        val list = File.createTempFile("mp-papierkorb", ".txt")
        try {
            list.writeText(todo.joinToString("\n") { it.absolutePath }, Charsets.UTF_8)
            val script = "\$i=0; Add-Type -AssemblyName Microsoft.VisualBasic; " +
                "foreach(\$p in [System.IO.File]::ReadAllLines('" + list.absolutePath.replace("'", "''") + "', [System.Text.Encoding]::UTF8)){ " +
                "try{ [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile(\$p,'OnlyErrorDialogs','SendToRecycleBin'); Write-Output ('OK '+\$i) }" +
                "catch{ Write-Output ('ERR '+\$i) }; \$i++ }"
            val pb = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-Command", script)
            pb.redirectErrorStream(true)
            val p = pb.start()
            val text = p.inputStream.bufferedReader().readText()
            p.waitFor()
            val ok = Regex("OK (\\d+)").findAll(text).map { it.groupValues[1].toInt() }.toSet()
            if (ok.isEmpty() && !text.contains("ERR")) null // PowerShell hat nichts gemeldet → anderer Weg
            else todo.filterIndexed { i, f -> i !in ok && f.exists() }
        } finally { list.delete() }
    } catch (e: Exception) { null }

    private fun viaDesktop(f: File): Boolean = try {
        if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) java.awt.Desktop.getDesktop().moveToTrash(f)
        else f.delete()
    } catch (e: Exception) { false }
}
