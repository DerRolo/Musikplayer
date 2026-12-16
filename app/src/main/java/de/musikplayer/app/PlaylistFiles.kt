package de.musikplayer.app

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Syncthing-Modus: Playlists als Dateien im gemeinsamen Ordner – „<Syncthing-Ordner>/Playlists/<Name>.m3u8“.
 * Syncthing bringt sie auf den PC (und in jeden anderen Player); am PC geänderte Dateien liest die App wieder ein.
 * Wer zuletzt geändert hat, gilt (Zeitstempel der Datei). Löscht man eine Playlist in der App, wird auch ihre Datei entfernt
 * (sonst käme sie beim nächsten Einlesen als „vom PC übernommen“ zurück); Syncthing hebt sie im Papierkorb auf.
 */
object PlaylistFiles {
    const val MARK_ID = "#MUSIKPLAYER-ID:"
    const val MARK_TYPE = "#MUSIKPLAYER-TYPE:"
    const val MARK_PIN = "#MUSIKPLAYER-PIN:"
    /** Hersteller der Playlist (leer/fehlt = eigene). */
    const val MARK_OWNER = "#MUSIKPLAYER-OWNER:"
    /** Name der Hersteller-Playlist, von der diese Kopie stammt (Folgen). */
    const val MARK_FROM = "#MUSIKPLAYER-FROM:"

    /** Löschmarken der anderen Geräte (aus „.musikplayer/<Gerät>.json“): Kennung → Name, Zeitpunkt. */
    @Volatile var remoteDeleted: Map<String, Pair<String, Long>> = emptyMap()

    /**
     * Wann wurde diese Playlist gelöscht (hier oder auf einem anderen Gerät)? Mit Kennung genau, ohne Kennung (ältere/fremde Datei)
     * über den Namen. null = nie.
     */
    fun deletedAt(markId: String?, name: String): Long? {
        val all = Store.plDeleted.entries + remoteDeleted.entries
        return if (markId != null) all.filter { it.key == markId }.maxOfOrNull { it.value.second }
        else all.filter { it.value.first.equals(name, ignoreCase = true) }.maxOfOrNull { it.value.second }
    }

    /** Zuletzt hier geändert/angelegt (Kennung = Zeitpunkt der Erstellung). */
    private fun lastLocalChange(p: Playlist): Long =
        maxOf(Store.plStamps[p.id] ?: 0L, p.lastAdded, p.id.toLongOrNull() ?: 0L)

    /**
     * Auf einem anderen Gerät gelöscht und hier seitdem nicht mehr geändert → hier auch löschen.
     * Wurde sie hier nach der Löschung noch geändert, bleibt sie (neuer gewinnt). true = etwas gelöscht.
     */
    fun applyRemoteDeletions(ctx: Context): Boolean {
        var changed = false
        for (p in Store.playlists.toList()) {
            if (p.id == FAV_ID) continue
            val t = remoteDeleted[p.id]?.second ?: continue
            if (t <= lastLocalChange(p)) continue
            AppLog.i("Playlists", "„${p.name}“ auf einem anderen Gerät gelöscht – hier auch entfernt")
            File(File(ctx.filesDir, "covers"), "${p.id}.jpg").delete()
            remove(p)
            Store.markPlaylistDeleted(ctx, p.id, p.name, t)
            Store.deletePlaylist(ctx, p.id)
            changed = true
        }
        return changed
    }

    /** Inhalt, der zuletzt geschrieben/gelesen wurde (je Playlist) – nur bei Änderung neu schreiben. */
    private val written = HashMap<String, String>()

    fun root(): File = Store.syncFolder.takeIf { it.isNotBlank() }?.let { File(it) }
        ?: File(Environment.getExternalStorageDirectory(), "Music")

    private fun dir(): File = File(root(), "Playlists")

    private fun fileFor(p: Playlist): File {
        val safe = p.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "Playlist" }
        return File(dir(), "$safe.m3u8")
    }

    /** Playlist in der App gelöscht: ihre Datei(en) im Ordner „Playlists“ (gleiche Kennung oder gleicher Name) mit entfernen. */
    fun remove(p: Playlist) {
        if (Store.syncMode != 1) return
        written.remove(p.id)
        try {
            val own = fileFor(p)
            dir().listFiles { x -> x.isFile && x.extension.lowercase() in setOf("m3u8", "m3u") }?.forEach { f ->
                val id = try { f.useLines { l -> l.take(6).firstOrNull { it.startsWith(MARK_ID) } }?.removePrefix(MARK_ID)?.trim() } catch (e: Exception) { null }
                if (id == p.id || (id == null && f.name.equals(own.name, true))) f.delete()
            }
        } catch (e: Exception) { }
    }

    /** Alle Playlists schreiben, deren Inhalt sich geändert hat (nur im Syncthing-Modus). */
    fun exportAll(ctx: Context) {
        if (Store.syncMode != 1) return
        val d = dir()
        if (!d.isDirectory && !d.mkdirs()) return
        val byPath = Library.allTracks.associateBy { it.path }
        for (p in Store.playlists) {
            val sb = StringBuilder("#EXTM3U\n")
            // eigene Kennzeichen: dieselbe Playlist (auch nach Umbenennen), Hörbuch/Lieblingssongs, fixiert –
            // damit der PC (auch ohne Handy) und eine Neuinstallation sie richtig einordnen; andere Player überlesen das
            sb.append(MARK_ID).append(p.id).append('\n')
            sb.append(MARK_TYPE).append(if (p.id == FAV_ID) "fav" else if (p.audio) "audio" else "music").append('\n')
            if (p.pinned) sb.append(MARK_PIN).append("1\n")
            if (p.owner.isNotBlank()) sb.append(MARK_OWNER).append(p.owner.replace('\n', ' ')).append('\n')
            if (p.followOf.isNotBlank()) sb.append(MARK_FROM).append(p.followOf.replace('\n', ' ')).append('\n')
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
            // umbenannt: alte Datei mit derselben Kennung wegräumen (sonst gäbe es die Playlist doppelt bzw. sie würde zurückbenannt)
            d.listFiles { x -> x.isFile && x.extension.lowercase() in setOf("m3u8", "m3u") && x.name != file.name && !x.name.contains(".sync-conflict-") }?.forEach { old ->
                val oldId = try { old.useLines { l -> l.take(6).firstOrNull { it.startsWith(MARK_ID) } }?.removePrefix(MARK_ID)?.trim() } catch (e: Exception) { null }
                if (oldId == p.id) old.delete()
            }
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
        val all = d.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("m3u8", "m3u") } ?: return false
        // Syncthing-Konflikte („… .sync-conflict-… .m3u8“) sind keine eigenen Playlists: unten zusammenführen
        val files = all.filter { !it.name.contains(".sync-conflict-") }
        val conflicts = all.filter { it.name.contains(".sync-conflict-") }
        val byPath = Library.allTracks.associateBy { it.path.lowercase() }
        val byName = Library.allTracks.groupBy { it.fileName.lowercase() }
        // Zeile → Pfad. Unbekannte Dateien (noch nicht angekommen, gerade umbenannt) NICHT weglassen – sonst schrumpft die Playlist
        // und die gekürzte Fassung geht per Sync zurück an alle Geräte. Sie bleiben als Pfad stehen und erscheinen, sobald die Datei da ist.
        fun resolve(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
            val rel = line.replace('\\', '/')
            val abs = (if (rel.startsWith("/")) File(rel) else File(d, rel)).canonicalFile
            byPath[abs.path.lowercase()]?.path ?: byName[abs.name.lowercase()]?.singleOrNull()?.path ?: Store.resolve(abs.path)
        }.distinct()
        var changed = applyRemoteDeletions(ctx)
        for (f in files) {
            val name = f.nameWithoutExtension
            val head = try { f.useLines { l -> l.take(6).toList() } } catch (e: Exception) { emptyList() }
            val markId = head.firstOrNull { it.startsWith(MARK_ID) }?.removePrefix(MARK_ID)?.trim()
            val markType = head.firstOrNull { it.startsWith(MARK_TYPE) }?.removePrefix(MARK_TYPE)?.trim()
            // Gelöscht (hier oder anderswo) und die Datei ist nicht neuer als die Löschung: Datei weg, nicht wieder anlegen.
            // Ist die Datei neuer (danach noch geändert/neu angelegt), gilt sie – die Löschmarke fällt dann weg.
            val del = if (markId == FAV_ID) null else deletedAt(markId, name)
            if (del != null) {
                if (f.lastModified() <= del + 2000) {
                    if (Store.playlists.none { it.id == markId }) { try { f.delete() } catch (e: Exception) { }; continue }
                } else markId?.let { Store.clearPlaylistDeleted(ctx, it) }
            }
            // erst nach Kennung (gleiche Playlist, auch umbenannt), dann nach Name
            val pl = markId?.let { id -> Store.playlists.firstOrNull { it.id == id } } ?: Store.playlists.firstOrNull { it.name.equals(name, ignoreCase = true) }
            val stamp = pl?.let { Store.plStamps[it.id] } ?: 0L
            if (pl != null && f.lastModified() <= stamp + 1000) continue
            val text = try { f.readText() } catch (e: Exception) { continue }
            val paths = resolve(text)
            // neu: Art aus dem Kennzeichen übernehmen – Hörbücher bleiben Hörbücher
            val id = pl?.id ?: Store.createPlaylist(ctx, name, audio = markType == "audio").id
            val pinMark = head.any { it.startsWith(MARK_PIN) }
            val ownerMark = head.firstOrNull { it.startsWith(MARK_OWNER) }?.removePrefix(MARK_OWNER)?.trim().orEmpty()
            if (pl == null && pinMark) Store.setPinned(ctx, id, true)
            val fromMark = head.firstOrNull { it.startsWith(MARK_FROM) }?.removePrefix(MARK_FROM)?.trim().orEmpty()
            if (pl == null && ownerMark.isNotEmpty()) Store.setOwner(ctx, id, ownerMark)
            if (pl == null && fromMark.isNotEmpty()) Store.setFollowOf(ctx, id, fromMark)
            // am PC geändert: umbenannt (gleiche Kennung, anderer Dateiname), Hörbuch/Playlist, fixiert
            if (pl != null && pl.id != FAV_ID) {
                if (markId == pl.id && !pl.name.equals(name, ignoreCase = true)) { Store.renamePlaylist(ctx, pl.id, name); changed = true }
                if (markType == "audio" && !pl.audio || markType == "music" && pl.audio) { Store.setAudio(ctx, pl.id, markType == "audio"); changed = true }
                if (head.any { it.startsWith(MARK_TYPE) } && pinMark != pl.pinned) { Store.setPinned(ctx, pl.id, pinMark); changed = true }
                if (head.any { it.startsWith(MARK_TYPE) } && ownerMark != pl.owner) { Store.setOwner(ctx, pl.id, ownerMark); changed = true }
                if (head.any { it.startsWith(MARK_TYPE) } && fromMark != pl.followOf) { Store.setFollowOf(ctx, pl.id, fromMark); changed = true }
            }
            if (pl == null || pl.trackPaths != paths) { Store.setPlaylistPaths(ctx, id, paths); changed = true }
            written[id] = text
            Store.setPlStamp(ctx, id, f.lastModified())
        }
        // Konflikt-Fassungen: Lieder, die nur dort stehen, hinten an die Playlist anhängen (nichts geht verloren), dann die Datei wegräumen
        for (f in conflicts) {
            try {
                val text = f.readText()
                val head = text.lines().take(6)
                val markId = head.firstOrNull { it.startsWith(MARK_ID) }?.removePrefix(MARK_ID)?.trim()
                val baseName = f.name.substringBefore(".sync-conflict-")
                val pl = markId?.let { id -> Store.playlists.firstOrNull { it.id == id } } ?: Store.playlists.firstOrNull { it.name.equals(baseName, ignoreCase = true) }
                if (pl != null) {
                    val extra = resolve(text).filter { it !in pl.trackPaths }
                    if (extra.isNotEmpty()) { Store.setPlaylistPaths(ctx, pl.id, pl.trackPaths + extra); changed = true; AppLog.i("Playlists", "Sync-Konflikt „${pl.name}“: ${extra.size} Lieder zurückgeholt") }
                }
                f.delete()
            } catch (e: Exception) { AppLog.w("Playlists", "Konflikt-Datei ${f.name}", e) }
        }
        return changed
    }
}
