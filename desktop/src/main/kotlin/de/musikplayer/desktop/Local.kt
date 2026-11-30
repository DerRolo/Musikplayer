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
            val tick = plTick
            if (src !== libFor || tick != libTick || lib == null) { lib = build(src); libFor = src; libTick = tick }
            return lib
        }

    fun reload() { PcLibrary.rescan { plTick++ } }

    private fun rt(p: PcTrack) = RTrack(p.id, p.title, p.artist, p.album, p.durationMs, 0, p.modified, "", p.fileName, p.size)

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
            val ids = try {
                f.readLines(Charsets.UTF_8).map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { line ->
                    val target = File(line.replace('/', File.separatorChar)).let { if (it.isAbsolute) it else File(dir, it.path) }.canonicalFile
                    PcLibrary.relOf(target)?.let { byRel[it.lowercase()]?.id }
                }
            } catch (e: Exception) { emptyList() }
            RPlaylist("file:" + f.name, f.nameWithoutExtension, false, false, ids)
        }
    }

    // ---------- Wiedergabe ----------

    private var order = listOf<Long>()      // Reihenfolge wie gewählt
    private var queue = listOf<Long>()      // aktuelle Reihenfolge (ggf. gemischt)
    private var index = 0
    private var shuffle = false
    private var repeat = 0                  // 0 aus, 2 alle, 1 eins (wie am Handy)
    private var playing = false
    private var seq = 1L shl 40   // eigener Bereich, damit sich nichts mit den Nummern vom Handy überschneidet
    private var pausedAt = 0L

    private fun cur(): PcTrack? = queue.getOrNull(index)?.let { PcLibrary.byId(it) }

    private fun publish() {
        val t = cur()
        val up = queue.drop(index).take(100).mapNotNull { id -> PcLibrary.byId(id)?.let { rt(it) } }
        state = PState(
            ready = true, track = t?.let { rt(it) }, playing = playing && t != null,
            pos = if (PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt, clipS = 0L, clipE = 0L,
            shuffle = shuffle, repeat = repeat, out = Prefs.pcId, outName = "Dieser PC", jam = false, fav = false,
            vol = Prefs.volume, queue = up, seq = seq, name = "Dieser PC", addrs = emptyList(), receivedAt = System.currentTimeMillis(),
            ver = BuildInfo.VERSION
        )
    }

    private fun load(play: Boolean, startMs: Long = 0L) {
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
        when {
            repeat == 1 -> load(true)
            index + 1 < queue.size -> { index++; load(true) }
            repeat == 2 && queue.isNotEmpty() -> { if (shuffle) queue = queue.shuffled(); index = 0; load(true) }
            else -> { playing = false; pausedAt = 0L; owns = false; sticky = false; publish() }
        }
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
            "next" -> when {
                index + 1 < queue.size -> { index++; load(true) }
                repeat == 2 && queue.isNotEmpty() -> { index = 0; load(true) }
                else -> PhoneLink.message = "Ende der Warteschlange"
            }
            "prev" -> if (e.active && e.positionMs > 3000 || index == 0) { if (e.active && owns) e.seek(0) else load(playing) } else { index--; load(true) }
            "seek" -> { val ms = o.optLong("ms"); if (e.active && owns) e.seek(ms) else { pausedAt = ms; load(false, ms) } }
            "jump" -> { val i = (index + o.optInt("i")).coerceIn(0, (queue.size - 1).coerceAtLeast(0)); index = i; load(true) }
            "shuffle" -> {
                shuffle = !shuffle
                val now = queue.getOrNull(index)
                queue = if (shuffle) listOfNotNull(now) + (queue.filter { it != now }).shuffled() else order
                index = now?.let { queue.indexOf(it).coerceAtLeast(0) } ?: 0
            }
            "repeat" -> repeat = when (repeat) { 0 -> 2; 2 -> 1; else -> 0 }
            "playList" -> {
                val a = o.optJSONArray("ids") ?: return
                val ids = List(a.length()) { a.optLong(it) }.filter { PcLibrary.byId(it) != null }
                if (ids.isEmpty()) { PhoneLink.message = "Diese Lieder liegen nicht auf diesem PC"; return }
                order = ids; queue = ids; shuffle = false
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
        val bytes = folderImage(f.parentFile) ?: embedded(f) ?: return null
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

    private fun folderImage(dir: File?): ByteArray? {
        val files = dir?.listFiles() ?: return null
        val f = files.firstOrNull { it.isFile && it.nameWithoutExtension.lowercase() in NAMES && it.extension.lowercase() in setOf("jpg", "jpeg", "png") } ?: return null
        return try { f.readBytes() } catch (e: Exception) { null }
    }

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
