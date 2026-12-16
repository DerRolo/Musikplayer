package de.musikplayer.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Playlist-Dateien im PC-Musikordner (Unterordner „Playlists“, .m3u8): damit Handy-Playlists auch am PC und in anderen Playern (VLC, USB im Auto) gehen.
 * Es kommen nur Lieder hinein, die auch am PC liegen (gefunden wie beim Abgleich).
 */
object PcPlaylists {
    fun dir(): File? = PcLibrary.dir?.let { File(it, "Playlists") }

    /** Playlist-Datei mit Liedern aus dem PC-Musikordner schreiben (Pfade relativ, wie am Handy). */
    const val MARK_ID = "#MUSIKPLAYER-ID:"
    const val MARK_TYPE = "#MUSIKPLAYER-TYPE:"
    const val MARK_PIN = "#MUSIKPLAYER-PIN:"
    /** Hersteller der Playlist (fehlt = eigene). */
    const val MARK_OWNER = "#MUSIKPLAYER-OWNER:"
    /** Name der Hersteller-Playlist, von der diese Kopie stammt (Folgen). */
    const val MARK_FROM = "#MUSIKPLAYER-FROM:"

    fun writeIds(f: File, ids: List<Long>, audio: Boolean = false) {
        val d = f.parentFile.apply { mkdirs() }
        val lines = StringBuilder("#EXTM3U\n")
        // Kennzeichen vom Handy behalten (Kennung, Hörbuch, fixiert) – neue Datei: Art setzen
        val old = if (f.isFile) try { f.useLines { l -> l.take(6).filter { it.startsWith("#MUSIKPLAYER-") }.toList() } } catch (e: Exception) { emptyList() } else emptyList()
        if (old.isNotEmpty()) old.forEach { lines.append(it).append('\n') } else lines.append(MARK_TYPE).append(if (audio) "audio" else "music").append('\n')
        for (id in ids) {
            val t = PcLibrary.byId(id) ?: continue
            val file = PcLibrary.fileOf(t) ?: continue
            val path = try { file.relativeTo(d).path.replace('\\', '/') } catch (e: Exception) { file.absolutePath }
            lines.append("#EXTINF:").append(t.durationMs / 1000).append(',').append(listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ")).append('\n')
            lines.append(path).append('\n')
        }
        f.writeText(lines.toString(), Charsets.UTF_8)
    }

    /** Kennzeichen in einer Playlist-Datei ändern (Hörbuch/Playlist, fixiert) – Lieder bleiben, wie sie sind. */
    fun setMarks(f: File, type: String? = null, pin: Boolean? = null, owner: String? = null) {
        if (!f.isFile) return
        val lines = f.readLines(Charsets.UTF_8).toMutableList()
        val head = lines.takeWhile { it.startsWith("#EXTM3U") || it.startsWith("#MUSIKPLAYER-") || it.isBlank() }.size
        if (type != null) {
            val i = (0 until head).firstOrNull { lines[it].startsWith(MARK_TYPE) }
            if (i != null) lines[i] = MARK_TYPE + type else lines.add(if (lines.firstOrNull()?.startsWith("#EXTM3U") == true) 1 else 0, MARK_TYPE + type)
        }
        if (pin != null) {
            val h = lines.takeWhile { it.startsWith("#EXTM3U") || it.startsWith("#MUSIKPLAYER-") || it.isBlank() }.size
            val i = (0 until h).firstOrNull { lines[it].startsWith(MARK_PIN) }
            if (pin && i == null) lines.add(h, MARK_PIN + "1")
            if (!pin && i != null) lines.removeAt(i)
        }
        if (owner != null) {
            val h = lines.takeWhile { it.startsWith("#EXTM3U") || it.startsWith("#MUSIKPLAYER-") || it.isBlank() }.size
            (0 until h).firstOrNull { lines[it].startsWith(MARK_OWNER) }?.let { lines.removeAt(it) }
            val h2 = lines.takeWhile { it.startsWith("#EXTM3U") || it.startsWith("#MUSIKPLAYER-") || it.isBlank() }.size
            if (owner.isNotBlank()) lines.add(h2, MARK_OWNER + owner.trim().replace(Regex("[\\r\\n]+"), " "))
        }
        f.writeText(lines.joinToString("\n") + "\n", Charsets.UTF_8)
    }

    /**
     * Folgen: Kopie einer Hersteller-Playlist in die eigenen Playlists (ohne Kennung, Hersteller und Fixierung).
     * Der Name bekommt „ (Kopie)“, weil Playlists über den Dateinamen zusammengehören – gleicher Name hieße: Original wird überschrieben.
     */
    fun follow(f: File): File? {
        if (!f.isFile) return null
        val dir = f.parentFile ?: return null
        val base = f.nameWithoutExtension
        var to = File(dir, "$base (Kopie).${f.extension}")
        var n = 2
        while (to.exists()) { to = File(dir, "$base (Kopie $n).${f.extension}"); n++ }
        val lines = f.readLines(Charsets.UTF_8).filterNot { it.startsWith(MARK_ID) || it.startsWith(MARK_OWNER) || it.startsWith(MARK_PIN) || it.startsWith(MARK_FROM) }.toMutableList()
        // merkt das Original: das Smartphone übernimmt dessen Bild, und das Original wird in der Suche nicht mehr doppelt gezeigt
        lines.add(if (lines.firstOrNull()?.startsWith("#EXTM3U") == true) 1 else 0, MARK_FROM + base)
        to.writeText(lines.joinToString("\n") + "\n", Charsets.UTF_8)
        return to
    }

    fun fileFor(name: String): File? = dir()?.let { File(it, name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "Playlist" } + ".m3u8") }

    /** Schreibt „<Musikordner>/<Name>.m3u8“. Ergebnis: (geschrieben, fehlen am PC); null = kein Musikordner. */
    fun export(name: String, tracks: List<RTrack>): Pair<Int, Int>? {
        val root = PcLibrary.dir ?: return null
        // wie am Handy: „<Musikordner>/Playlists/<Name>.m3u8“, Pfade relativ dazu („../Interpret/Lied.mp3“)
        val dir = File(root, "Playlists").apply { mkdirs() }
        val lines = StringBuilder("#EXTM3U\n")
        var ok = 0; var missing = 0
        for (t in tracks) {
            val p = PcLibrary.find(t.title, t.artist, t.durationMs, t.fileName, t.size)
            val f = p?.let { PcLibrary.fileOf(it) }
            if (f == null) { missing++; continue }
            val path = if (f.absolutePath.startsWith(root.absolutePath + File.separator, ignoreCase = true)) f.relativeTo(dir).path.replace('\\', '/') else f.absolutePath
            lines.append("#EXTINF:").append(t.durationMs / 1000).append(',').append(listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ")).append('\n')
            lines.append(path).append('\n')
            ok++
        }
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "Playlist" }
        File(dir, "$safe.m3u8").writeText(lines.toString(), Charsets.UTF_8)
        return ok to missing
    }
}
