package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.json.JSONObject
import java.io.File

/**
 * PC ohne Handy: Ist kein Handy verbunden (oder passt die Verbindungs-Version nicht), spielt der PC seine eigene Musik
 * aus dem Musikordner – gleiche Oberfläche (Bibliothek, Interpreten, Playlists aus „Playlists“ (.m3u8), großer Player),
 * eigene Warteschlange. Was nur das Handy kann (Bearbeiten, Herz, Songradio, Vorschläge, Handy-Playlists ändern), meldet sich freundlich ab.
 */
object Local {
    /**
     * Spielt der PC gerade seine eigene Musik? Dann bleibt er dabei, auch wenn das Handy wieder auftaucht –
     * gewechselt wird erst mit „Übers Handy weiter“ (oben) oder wenn die Warteschlange zu Ende ist.
     */
    var sticky by mutableStateOf(false)
        private set

    /** Gilt gerade „ohne Handy“? */
    val on: Boolean get() = sticky || !PhoneLink.connected || PhoneLink.versionMismatch() != null

    /** Warum ohne Handy (für die Anzeige oben). */
    val reason: String get() = when {
        Prefs.phones.isEmpty() -> "Kein Handy gekoppelt"
        !PhoneLink.connected -> "Handy nicht verbunden"
        else -> "Handy-App passt nicht zu dieser PC-Version"
    }

    /** Spielt der PC gerade selbst (die Wiedergabe gehört [Local])? */
    @Volatile var owns = false
        private set

    var state by mutableStateOf<PState?>(null)
        private set

    // ---------- Bibliothek aus dem Musikordner ----------

    private var libFor: List<PcTrack>? = null
    private var plTick by mutableStateOf(0)
    private var libTick = -1
    private var lib: RLibrary? = null

    val library: RLibrary?
        get() {
            val src = PcLibrary.tracks
            val tick = plTick * 100_000 + LocalPlays.tick
            if (src !== libFor || tick != libTick || lib == null) { lib = build(src); libFor = src; libTick = tick }
            return lib
        }

    fun reload() { PcLibrary.rescan { plTick++ } }

    private fun rt(p: PcTrack) = RTrack(p.id, p.title, p.artist, p.album, p.durationMs, LocalPlays.of(p.rel), p.modified, "", p.fileName, p.size)

    /** Ein Lied zählt als gehört, wenn es zu Ende lief oder mindestens 30 s lang (wie am Handy). */
    private var countedSeq = -1L
    private fun countCurrent() {
        if (countedSeq == seq) return
        countedSeq = seq
        cur()?.let { LocalPlays.count(it) }
    }

    private fun build(src: List<PcTrack>): RLibrary {
        val tracks = src.map { rt(it) }
        return RLibrary(tracks, playlists())
    }

    /** Playlists aus „<Musikordner>/Playlists“ (.m3u8) (wie am Handy, Pfade relativ). Nur lesen. */
    private fun playlists(): List<RPlaylist> {
        val dir = PcLibrary.dir?.let { File(it, "Playlists") }?.takeIf { it.isDirectory } ?: return emptyList()
        val files = dir.listFiles { f -> f.extension.lowercase() in setOf("m3u8", "m3u") }?.sortedBy { it.name.lowercase() } ?: return emptyList()
        val byRel = PcLibrary.tracks.associateBy { it.rel.lowercase() }
        return files.map { f ->
            // Kennzeichen vom Handy: Hörbuch / Lieblingssongs / fixiert (ältere Dateien ohne: normale Playlist)
            val head = try { f.useLines { l -> l.take(6).toList() } } catch (e: Exception) { emptyList() }
            val type = head.firstOrNull { it.startsWith(PcPlaylists.MARK_TYPE) }?.removePrefix(PcPlaylists.MARK_TYPE)?.trim()
            val pinned = head.any { it.startsWith(PcPlaylists.MARK_PIN) }
            val ids = try {
                f.readLines(Charsets.UTF_8).map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { line ->
                    val target = File(line.replace('/', File.separatorChar)).let { if (it.isAbsolute) it else File(dir, it.path) }.canonicalFile
                    PcLibrary.relOf(target)?.let { byRel[it.lowercase()]?.id }
                }
            } catch (e: Exception) { emptyList() }
            RPlaylist("file:" + f.name, f.nameWithoutExtension, type == "audio", type == "fav", ids, pinned)
        }
    }

    // ---------- Wiedergabe ----------

    private var order = listOf<Long>()      // Reihenfolge wie gewählt
    private var queue = listOf<Long>()      // aktuelle Reihenfolge (ggf. gemischt)
    private var index = 0
    private var shuffle = false
    private var repeat = 0                  // wie am Handy: 0 aus, 2 Liste, 1 Lied, 3 nur dieses Lied
    /** Ab hier laufen Vorschläge (Liste zu Ende, Wiederholen aus) – wie am Handy. */
    private var autoFrom = -1
    private val disliked = HashSet<Long>()
    private var lastPrevAt = 0L
    private var playing = false
    private var seq = 1L shl 40   // eigener Bereich, damit sich nichts mit den Nummern vom Handy überschneidet
    private var pausedAt = 0L
    private var ctx = ""

    private fun cur(): PcTrack? = queue.getOrNull(index)?.let { PcLibrary.byId(it) }

    private fun publish() {
        val t = cur()
        val up = queue.drop(index).take(100).mapNotNull { id -> PcLibrary.byId(id)?.let { rt(it) } }
        state = PState(
            ready = true, track = t?.let { rt(it) }, playing = playing && t != null,
            pos = if (PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt, clipS = 0L, clipE = 0L,
            shuffle = shuffle, repeat = repeat, out = Prefs.pcId, outName = "Dieser PC", jam = false, fav = false,
            vol = Prefs.volume, queue = up, seq = seq, name = "Dieser PC", addrs = emptyList(), receivedAt = System.currentTimeMillis(),
            ver = BuildInfo.VERSION,
            auto = autoFrom in 0..index, autoPl = srcPlaylist()?.name, autoIn = srcPlaylist()?.trackIds?.contains(queue.getOrNull(index)) == true,
            autoFrom = if (autoFrom in 0..index) (srcPlaylist()?.name ?: "deiner Bibliothek") else null,
            ctx = ctx, ctxName = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) }?.name.orEmpty() else ""
        )
    }

    private fun load(play: Boolean, startMs: Long = 0L) {
        if (owns && PhoneLink.engine.positionMs >= 30_000) countCurrent()
        val t = cur() ?: run { stop(); return }
        val f = PcLibrary.fileOf(t)
        if (f == null || !f.isFile) { PhoneLink.message = "Datei fehlt: ${t.fileName}"; playing = false; publish(); return }
        seq++
        owns = true
        sticky = true
        playing = play
        PhoneLink.engine.volume = Prefs.volume
        PhoneLink.engine.fade = 1f
        PhoneLink.engine.load(f.absolutePath, startMs, 0L, play, seq)
        publish()
    }

    fun stop() {
        if (owns) PhoneLink.engine.stop()
        owns = false; playing = false
        publish()
    }

    /** „Übers Handy weiter“: eigene Wiedergabe beenden, ab jetzt gilt wieder das Handy. */
    fun handBack() {
        if (owns) { pausedAt = PhoneLink.engine.positionMs; PhoneLink.engine.stop() }
        owns = false; playing = false; sticky = false
        publish()
    }

    /**
     * Handy ist weg (App zu, kein Netz, deinstalliert …): Warteschlange und Stelle übernehmen, soweit die Lieder auf dem PC liegen.
     * Spielte die Musik hier am PC, geht sie ohne Pause weiter; spielte sie am Handy, steht sie hier bereit (▶ drücken).
     */
    fun adopt(ps: PState?, enginePos: Long, engineWasActive: Boolean) {
        if (ps == null || owns) { publish(); return }
        val src = ps.queue.ifEmpty { listOfNotNull(ps.track) }
        val ids = src.mapNotNull { r -> PcLibrary.find(r.title, r.artist, r.durationMs, r.fileName, r.size)?.id }.distinct()
        if (ids.isEmpty()) { publish(); return }
        val cur = ps.track?.let { r -> PcLibrary.find(r.title, r.artist, r.durationMs, r.fileName, r.size)?.id }
        order = ids; queue = ids; shuffle = false
        index = cur?.let { ids.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        val sameSong = cur != null && queue.getOrNull(index) == cur
        val pcOut = ps.out == Prefs.pcId
        val pos = when {
            !sameSong -> 0L
            pcOut && engineWasActive -> enginePos
            ps.playing -> ps.pos + (System.currentTimeMillis() - ps.receivedAt).coerceAtMost(15_000)
            else -> ps.pos
        }.coerceIn(0L, maxOf(0L, (ps.track?.durationMs ?: 0L) - 1000))
        pausedAt = pos
        if (pcOut && ps.playing) {
            load(true, pos)
            PhoneLink.message = "Handy nicht mehr verbunden – der PC spielt selbst weiter"
        } else {
            if (pcOut) PhoneLink.engine.stop()
            playing = false
            publish()
            PhoneLink.message = "Handy nicht mehr verbunden – ▶ spielt hier am PC weiter"
        }
    }

    fun volumeChanged() = publish()

    /** Lied zu Ende (vom Abspieler). */
    fun onEnded(tok: Long) {
        if (tok != seq) return
        countCurrent()
        when {
            repeat == 1 -> load(true)
            // „Nur dieses Lied“: danach Stopp
            repeat == 3 -> { playing = false; pausedAt = 0L; publish() }
            index + 1 < queue.size -> { index++; load(true) }
            repeat == 2 && queue.isNotEmpty() -> { if (shuffle) queue = queue.shuffled(); index = 0; load(true) }
            // Liste zu Ende, Wiederholen aus: ähnliche Musik (Vorschläge) wie am Handy
            addSuggestions() -> { index++; load(true) }
            else -> { playing = false; pausedAt = 0L; owns = false; sticky = false; publish() }
        }
    }

    private fun playlistFiles(o: JSONObject) {
        fun strs(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
        val ids = o.optJSONArray("ids")?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
        val pls = library?.playlists.orEmpty()
        val dir = PcPlaylists.dir() ?: run { PhoneLink.message = "Erst einen Musikordner wählen"; return }
        fun fileOf(id: String) = File(dir, id.removePrefix("file:"))
        try {
            when (o.optString("a")) {
                "plSet" -> {
                    for (id in strs("add")) { val p = pls.firstOrNull { it.id == id } ?: continue; PcPlaylists.writeIds(fileOf(id), (p.trackIds + ids).distinct()) }
                    for (id in strs("rem")) { val p = pls.firstOrNull { it.id == id } ?: continue; PcPlaylists.writeIds(fileOf(id), p.trackIds.filter { it !in ids }) }
                    o.optString("new").trim().takeIf { it.isNotEmpty() }?.let { n -> PcPlaylists.fileFor(n)?.let { PcPlaylists.writeIds(it, ids, o.optBoolean("audio")) } }
                    PhoneLink.message = "Playlists gespeichert"
                }
                "plNew" -> PcPlaylists.fileFor(o.optString("name"))?.let { if (!it.exists()) PcPlaylists.writeIds(it, emptyList(), o.optBoolean("audio")) }
                "plRename" -> { val to = PcPlaylists.fileFor(o.optString("name")); if (to != null && !to.exists()) fileOf(o.optString("pl")).renameTo(to) }
                "plDelete" -> {
                    val f = fileOf(o.optString("pl"))
                    val d = java.awt.Desktop.getDesktop()
                    if (d.isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) d.moveToTrash(f) else f.delete()
                }
            }
        } catch (e: Exception) { PhoneLink.message = "Ging nicht: ${e.message}" }
    }

    /** Playlist, aus der gerade gespielt wird (für „Ähnlich wie …“ und „+ zur Playlist“). */
    private fun srcPlaylist(): RPlaylist? = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) } else null

    /**
     * Vorschläge ohne Handy: ähnliche Musik aus dem eigenen Ordner – erst dieselben Interpreten wie in der Liste,
     * dann Lieder aus denselben Ordnern, dann Zufall; nichts, was gerade lief oder abgelehnt wurde. true = welche angehängt.
     */
    private fun addSuggestions(): Boolean {
        if (repeat != 0) return false
        val all = PcLibrary.tracks
        if (all.isEmpty()) return false
        val seeds = (if (autoFrom >= 0) queue.take(autoFrom) else queue).takeLast(30).mapNotNull { PcLibrary.byId(it) }
        val have = queue.toHashSet() + disliked
        val artists = seeds.map { it.artist.lowercase() }.filter { it.isNotBlank() }.toSet()
        val folders = seeds.map { it.rel.substringBeforeLast('/', "").substringBefore('/') }.filter { it.isNotEmpty() }.toSet()
        val pool = all.filter { it.id !in have }
        val byArtist = pool.filter { it.artist.lowercase() in artists }.shuffled()
        val byFolder = pool.filter { it.rel.substringBefore('/') in folders && it.artist.lowercase() !in artists }.shuffled()
        val pick = (byArtist.take(5) + byFolder.take(3) + pool.shuffled().take(10)).distinctBy { it.id }.take(10).map { it.id }
        if (pick.isEmpty()) return false
        if (autoFrom < 0) autoFrom = queue.size
        queue = queue + pick
        return true
    }

    /** Gleiche Befehle wie ans Handy ([PhoneLink.cmd]); was ohne Handy nicht geht, wird gemeldet. */
    fun cmd(o: JSONObject) {
        val e = PhoneLink.engine
        when (o.optString("cmd")) {
            "toggle" -> {
                if (cur() == null) return
                if (!e.active || !owns) load(true, pausedAt)
                else { playing = !playing; e.setPaused(!playing); if (!playing) pausedAt = e.positionMs }
            }
            "play" -> if (!e.active || !owns) load(true, pausedAt) else { playing = true; e.setPaused(false) }
            "pause" -> { playing = false; e.setPaused(true); pausedAt = e.positionMs }
            // wie am Handy: bei „Lied wiederholen“ spielen Weiter und Zurück dasselbe Lied von vorn
            "next" -> when {
                repeat == 1 -> load(true)
                index + 1 < queue.size -> { index++; load(true) }
                repeat == 2 && queue.isNotEmpty() -> { index = 0; load(true) }
                repeat == 0 && addSuggestions() -> { index++; load(true) }
                else -> PhoneLink.message = "Ende der Warteschlange"
            }
            "prev" -> {
                // zweimal kurz hintereinander = wirklich ein Lied zurück
                val quick = System.currentTimeMillis() - lastPrevAt < 3000
                lastPrevAt = System.currentTimeMillis()
                when {
                    repeat == 1 -> load(true)
                    (e.active && e.positionMs > 3000 && !quick) || index == 0 -> if (e.active && owns) e.seek(0) else load(playing)
                    else -> { index--; load(true) }
                }
            }
            "dislike" -> {
                queue.getOrNull(index)?.let { disliked += it }
                if (index + 1 < queue.size || addSuggestions()) { index++; load(true) }
            }
            "autoAdd" -> {
                val p = srcPlaylist(); val id = queue.getOrNull(index)
                if (p == null || id == null) PhoneLink.message = "Keine Playlist zum Hinzufügen"
                else { cmd(JSONObject().put("cmd", "act").put("a", "plSet").put("ids", org.json.JSONArray(listOf(id))).put("add", org.json.JSONArray(listOf(p.id)))); PhoneLink.message = "Zu „${p.name}“ hinzugefügt" }
            }
            "seek" -> { val ms = o.optLong("ms"); if (e.active && owns) e.seek(ms) else { pausedAt = ms; load(false, ms) } }
            "jump" -> { val i = (index + o.optInt("i")).coerceIn(0, (queue.size - 1).coerceAtLeast(0)); index = i; load(true) }
            "shuffle" -> {
                shuffle = !shuffle
                val now = queue.getOrNull(index)
                queue = if (shuffle) listOfNotNull(now) + (queue.filter { it != now }).shuffled() else order
                index = now?.let { queue.indexOf(it).coerceAtLeast(0) } ?: 0
            }
            // Aus → Liste wiederholen → Lied wiederholen → Nur dieses Lied → Aus (wie am Handy); Vorschläge fallen dabei weg
            "repeat" -> {
                repeat = when (repeat) { 0 -> 2; 2 -> 1; 1 -> 3; else -> 0 }
                if (repeat != 0 && autoFrom >= 0) { queue = queue.take(maxOf(index + 1, autoFrom)); autoFrom = -1 }
                PhoneLink.message = when (repeat) { 2 -> "Liste wiederholen"; 1 -> "Lied wiederholen"; 3 -> "Nur dieses Lied – danach Stopp"; else -> "Wiederholen aus" }
            }
            "playList" -> {
                val a = o.optJSONArray("ids") ?: return
                val ids = List(a.length()) { a.optLong(it) }.filter { PcLibrary.byId(it) != null }
                if (ids.isEmpty()) { PhoneLink.message = "Diese Lieder liegen nicht auf diesem PC"; return }
                order = ids; queue = ids; shuffle = false; ctx = o.optString("ctx"); autoFrom = -1
                index = o.optInt("index").coerceIn(0, ids.lastIndex)
                load(true)
            }
            "act" -> when (o.optString("a")) {
                "next", "queue" -> {
                    val a = o.optJSONArray("ids")
                    val ids = if (a == null) emptyList() else List(a.length()) { a.optLong(it) }.filter { PcLibrary.byId(it) != null }
                    if (ids.isEmpty()) return
                    if (queue.isEmpty()) { order = ids; queue = ids; index = 0; load(true); return }
                    val at = if (o.optString("a") == "next") index + 1 else queue.size
                    queue = queue.take(at) + ids + queue.drop(at); order = order + ids
                    PhoneLink.message = if (o.optString("a") == "next") "Als Nächstes eingereiht" else "Zur Warteschlange hinzugefügt"
                }
                // Playlists ohne Handy = Dateien im Ordner „Playlists“
                "plSet", "plNew", "plRename", "plDelete" -> { playlistFiles(o); plTick++ }
                "plPin", "plAudio" -> PhoneLink.message = "Geht nur mit verbundenem Handy"
                "aradio" -> {
                    val artist = o.optString("artist")
                    val ids = PcLibrary.tracks.filter { it.artist == artist }.map { it.id }.shuffled()
                    if (ids.isEmpty()) return
                    order = ids; queue = ids; index = 0; shuffle = false; load(true)
                    PhoneLink.message = "Interpreten-Radio · $artist"
                }
                else -> PhoneLink.message = "Geht nur mit verbundenem Handy"
            }
            "out" -> PhoneLink.message = "Ohne Handy spielt die Musik hier am PC"
            else -> PhoneLink.message = "Geht nur mit verbundenem Handy"
        }
        publish()
    }

    init { publish() }
}

/** Cover ohne Handy: Bild im Ordner (cover/folder/front.jpg/png) oder das in der Datei eingebettete Bild. */
object LocalCovers {
    private val NAMES = listOf("cover", "folder", "front", "albumart")

    fun load(id: Long, px: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val t = PcLibrary.byId(id) ?: return null
        val f = PcLibrary.fileOf(t) ?: return null
        val bytes = folderImage(f.parentFile) ?: (if (f.extension.equals("mp3", true)) apic(f) else null) ?: embedded(f) ?: return null
        return try {
            val img = org.jetbrains.skia.Image.makeFromEncoded(bytes)
            // groß genug, aber nicht riesig (Speicher)
            if (img.width <= px * 2) img.toComposeImageBitmap0() else scaled(img, px * 2)
        } catch (e: Exception) { null }
    }

    private fun org.jetbrains.skia.Image.toComposeImageBitmap0() = this.toComposeImageBitmap()

    private fun scaled(img: org.jetbrains.skia.Image, w: Int): androidx.compose.ui.graphics.ImageBitmap {
        val h = (img.height.toLong() * w / img.width).toInt().coerceAtLeast(1)
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
        surface.canvas.drawImageRect(img, org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat()))
        return surface.makeImageSnapshot().toComposeImageBitmap0()
    }

    /** Hat die Datei ein Bild (eingebettet in MP3 oder cover.jpg daneben)? Schnell, für Vergleiche. */
    fun hasCover(f: File): Boolean = folderImage(f.parentFile) != null || (f.extension.equals("mp3", true) && apic(f) != null)

    /** Bild einer beliebigen Datei (z. B. im Eingang) – wie [load], nur ohne Bibliothek. */
    fun loadFile(f: File, px: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val bytes = folderImage(f.parentFile) ?: (if (f.extension.equals("mp3", true)) apic(f) else null) ?: embedded(f) ?: return null
        return try {
            val img = org.jetbrains.skia.Image.makeFromEncoded(bytes)
            if (img.width <= px * 2) img.toComposeImageBitmap0() else scaled(img, px * 2)
        } catch (e: Exception) { null }
    }

    private fun folderImage(dir: File?): ByteArray? {
        val files = dir?.listFiles() ?: return null
        val f = files.firstOrNull { it.isFile && it.nameWithoutExtension.lowercase() in NAMES && it.extension.lowercase() in setOf("jpg", "jpeg", "png") } ?: return null
        return try { f.readBytes() } catch (e: Exception) { null }
    }

    /** MP3: Bild direkt aus dem ID3v2-Tag (APIC/PIC) lesen – schnell und zuverlässig. */
    private fun apic(f: File): ByteArray? = try {
        java.io.RandomAccessFile(f, "r").use { r ->
            val h = ByteArray(10); r.readFully(h)
            if (h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return null
            val ver = h[3].toInt()
            val size = ((h[6].toInt() and 0x7F) shl 21) or ((h[7].toInt() and 0x7F) shl 14) or ((h[8].toInt() and 0x7F) shl 7) or (h[9].toInt() and 0x7F)
            if (size <= 0 || size > 40_000_000) return null
            val tag = ByteArray(size); r.readFully(tag)
            var i = 0
            val idLen = if (ver == 2) 3 else 4
            val hdrLen = if (ver == 2) 6 else 10
            while (i + hdrLen < size) {
                val id = String(tag, i, idLen, Charsets.ISO_8859_1)
                if (id[0] == 0.toChar()) break
                val len = if (ver == 2) ((tag[i + 3].toInt() and 0xFF) shl 16) or ((tag[i + 4].toInt() and 0xFF) shl 8) or (tag[i + 5].toInt() and 0xFF)
                else if (ver == 4) ((tag[i + 4].toInt() and 0x7F) shl 21) or ((tag[i + 5].toInt() and 0x7F) shl 14) or ((tag[i + 6].toInt() and 0x7F) shl 7) or (tag[i + 7].toInt() and 0x7F)
                else ((tag[i + 4].toInt() and 0xFF) shl 24) or ((tag[i + 5].toInt() and 0xFF) shl 16) or ((tag[i + 6].toInt() and 0xFF) shl 8) or (tag[i + 7].toInt() and 0xFF)
                val start = i + hdrLen
                if (len <= 0 || start + len > size) break
                if (id == "APIC" || id == "PIC") {
                    var j = start
                    val enc = tag[j].toInt(); j++
                    if (id == "PIC") j += 3 else { while (j < start + len && tag[j] != 0.toByte()) j++; j++ }
                    j++ // Bildart
                    // Beschreibung bis zur Null (UTF-16: zwei Nullen)
                    if (enc == 1 || enc == 2) { while (j + 1 < start + len && !(tag[j] == 0.toByte() && tag[j + 1] == 0.toByte())) j += 2; j += 2 }
                    else { while (j < start + len && tag[j] != 0.toByte()) j++; j++ }
                    if (j < start + len) return tag.copyOfRange(j, start + len)
                }
                i = start + len
            }
            null
        }
    } catch (e: Exception) { null }

    /** Eingebettetes Bild (MP3 APIC, M4A covr, FLAC PICTURE) über FFmpeg als erstes Bild lesen. */
    private fun embedded(f: File): ByteArray? = try {
        val g = org.bytedeco.javacv.FFmpegFrameGrabber(f)
        try {
            g.start()
            val fr = g.grabImage()
            val bi = fr?.let { org.bytedeco.javacv.Java2DFrameConverter().convert(it) }
            if (bi == null) null else java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(bi, "png", it) }.toByteArray()
        } finally { try { g.stop(); g.release() } catch (e: Exception) { } }
    } catch (e: Throwable) { null }
}

/**
 * Höranzahl ohne Handy: was der PC selbst spielt, wird hier gezählt ([pending]) und beim nächsten Verbinden aufs Handy
 * addiert. [base] = Stand vom Handy (zuletzt verbunden), damit der PC dieselben Zahlen zeigt. Mit Handy zählt das Handy.
 */
object LocalPlays {
    private val file = File(Prefs.dir, "plays.json")
    private val base = HashMap<String, Int>()
    private val pending = HashMap<String, Int>()
    var tick by mutableStateOf(0)
        private set
    @Volatile private var sending = false

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                o.optJSONObject("base")?.let { b -> for (k in b.keys()) base[k] = b.optInt(k) }
                o.optJSONObject("pending")?.let { b -> for (k in b.keys()) pending[k] = b.optInt(k) }
            }
        } catch (e: Exception) { }
    }

    @Synchronized private fun save() {
        try { file.writeText(JSONObject().put("base", JSONObject(base as Map<*, *>)).put("pending", JSONObject(pending as Map<*, *>)).toString()) } catch (e: Exception) { }
    }

    @Synchronized fun of(rel: String): Int = (base[rel] ?: 0) + (pending[rel] ?: 0)

    @Synchronized fun count(t: PcTrack) { pending[t.rel] = (pending[t.rel] ?: 0) + 1; save(); tick++ }

    /** Zahlen vom Handy übernehmen (gleiche Datei = gleicher Name und Größe). */
    fun learn(lib: RLibrary) {
        val byFile = PcLibrary.tracks.groupBy { it.fileName.lowercase() }
        synchronized(this) {
            for (t in lib.tracks) {
                val c = byFile[t.fileName.lowercase()] ?: continue
                val p = c.firstOrNull { it.size == t.size } ?: c.first()
                base[p.rel] = t.plays
            }
            save()
        }
        tick++
    }

    /** Ohne Handy Gehörtes ans Handy schicken (dort dazugerechnet), dann hier leeren. */
    fun upload() {
        if (sending || Local.on || !PhoneLink.connected) return
        val items = synchronized(this) { pending.toMap() }
        if (items.isEmpty()) return
        val p = PhoneLink.phone() ?: return
        val a = PhoneLink.address ?: return
        val arr = org.json.JSONArray()
        for ((rel, n) in items) {
            val t = PcLibrary.tracks.firstOrNull { it.rel == rel } ?: continue
            arr.put(JSONObject().put("f", t.fileName).put("s", t.size).put("t", t.title).put("a", t.artist).put("d", t.durationMs).put("n", n))
        }
        sending = true
        Thread {
            try {
                val res = PhoneLink.httpPost(a, "/c/cmd", p, JSONObject().put("cmd", "act").put("a", "plays").put("items", arr).toString(), 8000)
                if (res.first in 200..299) synchronized(this) {
                    for ((rel, n) in items) { val left = (pending[rel] ?: 0) - n; if (left > 0) pending[rel] = left else pending.remove(rel); base[rel] = (base[rel] ?: 0) + n }
                    save()
                }
            } catch (e: Exception) { } finally { sending = false }
        }.start()
    }
}
