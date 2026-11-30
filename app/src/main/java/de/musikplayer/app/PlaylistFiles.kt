package de.musikplayer.app

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Syncthing-Modus: Playlists als Dateien im gemeinsamen Ordner – „<Syncthing-Ordner>/Playlists/<Name>.m3u8“.
 * Syncthing bringt sie auf den PC (und in jeden anderen Player); am PC geänderte Dateien liest die App wieder ein.
 * Wer zuletzt geändert hat, gilt (Zeitstempel der Datei). Gelöscht wird hier nie eine Playlist.
 */
object PlaylistFiles {
    /** Inhalt, der zuletzt geschrieben/gelesen wurde (je Playlist) – nur bei Änderung neu schreiben. */
    private val written = HashMap<String, String>()

    fun root(): File = Store.syncFolder.takeIf { it.isNotBlank() }?.let { File(it) }
        ?: File(Environment.getExternalStorageDirectory(), "Music")

    private fun dir(): File = File(root(), "Playlists")

    private fun fileFor(p: Playlist): File {
        val safe = p.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "Playlist" }
        return File(dir(), "$safe.m3u8")
    }

    /** Alle Playlists schreiben, deren Inhalt sich geändert hat (nur im Syncthing-Modus). */
    fun exportAll(ctx: Context) {
        if (Store.syncMode != 1) return
        val d = dir()
        if (!d.isDirectory && !d.mkdirs()) return
        val byPath = Library.allTracks.associateBy { it.path }
        for (p in Store.playlists) {
            val sb = StringBuilder("#EXTM3U\n")
            for (path in p.trackPaths) {
                val f = File(path)
                if (!f.path.startsWith(root().path + "/")) continue // nur Lieder im gemeinsamen Ordner
                val t = byPath[path]
                sb.append("#EXTINF:").append((t?.durationMs ?: 0) / 1000).append(',')
                    .append(listOfNotNull(t?.artist?.takeIf { it != UNKNOWN_ARTIST }, t?.title).joinToString(" - ")).append('\n')
                sb.append(f.relativeTo(d).path).append('\n')
            }
            val text = sb.toString()
            val file = fileFor(p)
            if (written[p.id] == text && file.isFile) continue
            if (file.isFile && file.readText() == text) { written[p.id] = text; continue }
            try {
                file.writeText(text)
                written[p.id] = text
                Store.setPlStamp(ctx, p.id, file.lastModified())
            } catch (e: Exception) { }
        }
    }

    /**
     * Am PC (oder woanders) geänderte Playlist-Dateien einlesen: neuer als zuletzt gesehen → Inhalt übernehmen;
     * Datei ohne Playlist → neue Playlist. true = etwas geändert.
     */
    fun importChanged(ctx: Context): Boolean {
        if (Store.syncMode != 1) return false
        val d = dir()
        val files = d.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("m3u8", "m3u") } ?: return false
        val byPath = Library.allTracks.associateBy { it.path.lowercase() }
        val byName = Library.allTracks.groupBy { it.fileName.lowercase() }
        var changed = false
        for (f in files) {
            val name = f.nameWithoutExtension
            val pl = Store.playlists.firstOrNull { it.name.equals(name, ignoreCase = true) }
            val stamp = pl?.let { Store.plStamps[it.id] } ?: 0L
            if (pl != null && f.lastModified() <= stamp + 1000) continue
            val text = try { f.readText() } catch (e: Exception) { continue }
            val paths = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { line ->
                val rel = line.replace('\\', '/')
                val abs = (if (rel.startsWith("/")) File(rel) else File(d, rel)).canonicalFile
                byPath[abs.path.lowercase()]?.path ?: byName[abs.name.lowercase()]?.singleOrNull()?.path
            }
            val id = pl?.id ?: Store.createPlaylist(ctx, name).id
            if (pl == null || pl.trackPaths != paths) { Store.setPlaylistPaths(ctx, id, paths); changed = true }
            written[id] = text
            Store.setPlStamp(ctx, id, f.lastModified())
        }
        return changed
    }
}
