package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Die PC-App ist eigenständig: eigene Bibliothek (Musikordner), eigene Playlists (Dateien im Ordner „Playlists“),
 * eigene Wiedergabe und Bearbeiten direkt am PC (gemeinsame Daten im Sync-Ordner, siehe [PcShared]).
 * Das Handy ist nur ein Zusatz: es liefert Namensvorschläge und erkannte Genres, und die Wiedergabe lässt sich
 * zwischen PC und Handy hin- und herschieben. Nur wenn das Handy HIER ausgibt oder der PC das Handy steuert ([remote]),
 * gilt der Stand des Handys.
 */
object Local {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Der PC steuert gerade die Wiedergabe am Handy (Ausgabe „Handy“ am PC gewählt). */
    var controlPhone by mutableStateOf(false)

    /** Stand des Handys gilt: es gibt hier aus, oder der PC steuert es. */
    val remote: Boolean get() = PhoneLink.connected && PhoneLink.versionMismatch() == null && (PhoneLink.phoneCasting || controlPhone)

    /** Der PC spielt selbst (Normalfall). */
    val on: Boolean get() = !remote

    /** Spielt der PC gerade selbst (die Wiedergabe gehört [Local])? */
    @Volatile var owns = false
        private set

    var state by mutableStateOf<PState?>(null)
        private set

    /** Erhöht, wenn sich ein Cover geändert hat (Bild neu laden). */
    var coverGen by mutableStateOf(0)

    // ---------- Bibliothek aus dem Musikordner ----------

    private var libFor: List<PcTrack>? = null
    private var plTick by mutableStateOf(0)
    private var libTick = -1L
    private var lib: RLibrary? = null
    private var libPhone: RLibrary? = null
    /** Gleiche Lieder auf PC und Handy (gleicher Pfad im Sync-Ordner). */
    private val pcToPhone = HashMap<Long, Long>()
    private val phoneToPc = HashMap<Long, Long>()
    fun phoneIdOf(pcId: Long): Long? = synchronized(pcToPhone) { pcToPhone[pcId] }
    fun pcIdOf(phoneId: Long): Long? = synchronized(pcToPhone) { phoneToPc[phoneId] }

    /** Gesperrte Lieder (aus den gemeinsamen Daten) – für „Entsperren“. */
    var blocked: List<RTrack> = emptyList()
        private set

    val library: RLibrary?
        get() {
            val src = PcLibrary.tracks
            val phone = PhoneLink.phoneLib
            val tick = plTick.toLong() * 1_000_000_000L + LocalPlays.tick.toLong() * 100_000L + PcShared.tick + PcGenres.tick.toLong() * 10_000_000_000_000L + BookFolders.tick.toLong() * 7_919L
            if (src !== libFor || tick != libTick || phone !== libPhone || lib == null) {
                lib = build(src, phone); libFor = src; libTick = tick; libPhone = phone
            }
            return lib
        }

    fun reload() {
        scope.launch { withContext(Dispatchers.IO) { PcShared.reload() } }
        PcLibrary.rescan { plTick++ }
    }

    private fun rt(p: PcTrack): RTrack = library?.byId?.get(p.id)
        ?: RTrack(p.id, p.title, p.artist, p.album, p.durationMs, LocalPlays.of(p.rel), p.modified, "", p.fileName, p.size, rel = p.rel)

    /** Ein Lied zählt als gehört, wenn es zu Ende lief oder mindestens 30 s lang (wie am Handy). */
    private var countedSeq = -1L
    private fun countCurrent() {
        if (countedSeq == seq) return
        countedSeq = seq
        cur()?.let { LocalPlays.count(it) }
    }

    /**
     * Bibliothek aus den eigenen Dateien. Darüber die gemeinsamen Daten (Interpret, Album, Genres, gesperrt – zuletzt geändert gewinnt)
     * und, wenn das Handy verbunden ist, dessen Zusatzangaben (Namensvorschläge, erkannte Genres, Höranzahl).
     */
    private fun build(src: List<PcTrack>, phone: RLibrary?): RLibrary {
        val byRel = phone?.tracks?.filter { it.rel.isNotEmpty() }?.associateBy { it.rel.lowercase() }.orEmpty()
        synchronized(pcToPhone) {
            pcToPhone.clear(); phoneToPc.clear()
            for (p in src) byRel[p.rel.lowercase()]?.let { pcToPhone[p.id] = it.id; phoneToPc[it.id] = p.id }
        }
        val pls = playlists(src, phone)
        val favIds = pls.filter { it.favorites }.flatMap { it.trackIds }.toHashSet()
        val out = ArrayList<RTrack>(src.size)
        val bl = ArrayList<RTrack>()
        val bk = ArrayList<RTrack>()
        // Hörbuch statt Musik: von Hand markiert oder steckt in einem Hörbuch (wie am Smartphone)
        val inBooks = pls.filter { it.audio }.flatMap { it.trackIds }.toHashSet()
        // Namensvorschläge: vom Smartphone, wenn verbunden; sonst am PC selbst berechnet (gleiche Logik)
        PcProposals.update(src)
        // Interpret sicherer bestimmen (wie am Smartphone, siehe Identity): Kanal-Namen („johnlegendVEVO“), „Interpret - Titel“,
        // Schreibweisen; dazu die Gegenprüfung des Smartphones (MusicBrainz) aus den gemeinsamen Daten. Nur angezeigt – die Datei bleibt.
        val known = Identity.Known(src.map { it.artist }.filter { it.isNotBlank() && Identity.stripChannel(it) == null } +
            src.mapNotNull { PcShared.of(it.rel)?.artist })
        for (p in src) {
            val sh = PcShared.of(p.rel)
            val ph = byRel[p.rel.lowercase()]
            val own = if (ph == null) PcProposals.of(p.rel) else null
            var artist = sh?.artist?.ifBlank { null } ?: p.artist
            var title = p.title
            if (sh?.artist.isNullOrBlank()) {
                val res = Identity.resolve(p.artist.ifBlank { null }, p.title, p.fileName.substringBeforeLast('.'), known)
                val weak = p.artist.isBlank() || (res != null && res.score < Identity.SURE)
                if (res != null && res.score >= Identity.SURE) {
                    artist = res.artist
                    res.title?.let { tt -> title = Names.clean(tt, artist, false).ifBlank { tt } }
                }
                // Gegenprüfung vom Smartphone: ersetzt nur einen unsicheren Interpreten
                PcShared.checkedArtist(p.rel)?.let { (a, s) -> if (weak && s >= Identity.SURE) artist = known[Identity.compact(a)] ?: a }
            }
            val genres = sh?.genres ?: ph?.genres?.takeIf { it.isNotEmpty() } ?: PcGenres.genres(p.rel).takeIf { it.isNotEmpty() } ?: PhoneExtras.genres(p.rel)
            val plays = maxOf(ph?.plays ?: 0, PcShared.phonePlays(p.rel), LocalPlays.baseOf(p.rel)) + LocalPlays.pendingOf(p.rel)
            val t = RTrack(
                p.id, title, artist, sh?.album ?: p.album, p.durationMs, plays, p.modified,
                genres.joinToString(" · "), p.fileName, p.size,
                ph?.proposal ?: own?.name, ph?.proposalUnsure ?: own?.unsure ?: false, ph?.proposalTaken ?: own?.taken ?: false, p.id in favIds, genres,
                sh?.genres != null || ph?.genresManual == true, p.rel, sh?.more.orEmpty()
            )
            if ((sh?.blocked ?: 0) != 0) bl += t else if (sh?.book == true || p.id in inBooks || BookFolders.covers(p.rel)) bk += t else out += t
        }
        blocked = bl
        return RLibrary(out, pls, bk)
    }

    /**
     * Playlists aus „<Musikordner>/Playlists“ (.m3u8, wie am Handy, Pfade relativ) – Syncthing hält sie mit dem Handy gleich.
     * Gibt es dort (noch) keine Dateien, die des Handys (soweit die Lieder hier liegen).
     */
    private val recycledPl = HashSet<String>()

    private fun mergeConflict(f: File) {
        try {
            val base = File(f.parentFile, f.name.substringBefore(".sync-conflict-") + "." + f.extension)
            if (!base.isFile) { f.renameTo(base); return }
            val have = base.readLines(Charsets.UTF_8).map { it.trim().removePrefix("\uFEFF") }
            val known = have.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.lowercase() }.toHashSet()
            val extra = f.readLines(Charsets.UTF_8).map { it.trim().removePrefix("\uFEFF") }.filter { it.isNotEmpty() && !it.startsWith("#") && it.lowercase() !in known }
            if (extra.isNotEmpty()) {
                base.writeText((have + extra).joinToString("\n") + "\n", Charsets.UTF_8)
                AppLog.i("Playlists", "Sync-Konflikt „${base.nameWithoutExtension}“: ${extra.size} Lieder zurückgeholt")
            }
            Recycle.sendOne(f)
        } catch (e: Exception) { AppLog.w("Playlists", "Konflikt-Datei ${f.name}", e) }
    }

    private fun playlists(src: List<PcTrack>, phone: RLibrary?): List<RPlaylist> {
        val dir = PcLibrary.dir?.let { File(it, "Playlists") }?.takeIf { it.isDirectory }
        // Syncthing-Konflikte zuerst zusammenführen: Lieder, die nur in der Konflikt-Fassung stehen, hinten anhängen – nichts geht verloren
        dir?.listFiles { f -> f.name.contains(".sync-conflict-") && f.extension.lowercase() in setOf("m3u8", "m3u") }?.forEach { mergeConflict(it) }
        val files = dir?.listFiles { f -> f.extension.lowercase() in setOf("m3u8", "m3u") && !f.name.contains(".sync-conflict-") }?.sortedBy { it.name.lowercase() }.orEmpty()
        if (dir == null || files.isEmpty()) {
            return phone?.playlists?.map { pl -> pl.copy(trackIds = pl.trackIds.mapNotNull { pcIdOf(it) }, phoneId = pl.id) }.orEmpty()
        }
        val byRel = src.associateBy { it.rel.lowercase() }
        return files.mapIndexedNotNull { i, f ->
            // Kennzeichen vom Handy: Kennung, Hörbuch / Lieblingssongs / fixiert (ältere Dateien ohne: normale Playlist)
            val head = try { f.useLines { l -> l.take(6).toList() } } catch (e: Exception) { emptyList() }
            val markId = head.firstOrNull { it.startsWith(PcPlaylists.MARK_ID) }?.removePrefix(PcPlaylists.MARK_ID)?.trim()
            val type = head.firstOrNull { it.startsWith(PcPlaylists.MARK_TYPE) }?.removePrefix(PcPlaylists.MARK_TYPE)?.trim()
            // Gelöscht (am Smartphone oder hier) und die Datei ist nicht neuer als die Löschung: in den Papierkorb, nicht anzeigen.
            // Wurde sie danach noch geändert, gilt sie weiter (neuer gewinnt).
            val del = if (type == "fav") null else PcShared.playlistDeletedAt(markId, f.nameWithoutExtension)
            if (del != null) {
                if (f.lastModified() <= del + 2000) {
                    if (f.path !in recycledPl) { recycledPl += f.path; Recycle.sendOne(f); AppLog.i("Playlists", "„${f.nameWithoutExtension}“ wurde gelöscht – Datei entfernt") }
                    return@mapIndexedNotNull null
                } else markId?.let { PcShared.clearPlaylistDeleted(it) }
            }
            val pinned = head.any { it.startsWith(PcPlaylists.MARK_PIN) }
            val owner = head.firstOrNull { it.startsWith(PcPlaylists.MARK_OWNER) }?.removePrefix(PcPlaylists.MARK_OWNER)?.trim().orEmpty()
            val saved = head.any { it.startsWith(PcPlaylists.MARK_SAVED) }
            val ids = try {
                f.readLines(Charsets.UTF_8).map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { line ->
                    val target = File(line.replace('/', File.separatorChar)).let { if (it.isAbsolute) it else File(dir, it.path) }.canonicalFile
                    PcLibrary.relOf(target)?.let { byRel[it.lowercase()]?.id }
                }
            } catch (e: Exception) { emptyList() }
            val ph = phone?.playlists?.let { l -> markId?.let { m -> l.firstOrNull { it.id == m } } ?: l.firstOrNull { it.name.equals(f.nameWithoutExtension, true) } }
            RPlaylist("file:" + f.name, f.nameWithoutExtension, type == "audio", type == "fav", ids, pinned,
                ph?.coverStamp ?: 0L, ph?.useRank ?: i, ph?.id.orEmpty(),
                maxOf(ph?.lastPlayed ?: 0L, PhoneExtras.lastPlayed(ph?.id)),
                // zuletzt hinzugefügt: Angabe vom Smartphone, sonst wann die Datei zuletzt geändert wurde (Syncthing behält die Zeit bei)
                maxOf(ph?.lastAdded ?: 0L, PhoneExtras.lastAdded(ph?.id)).takeIf { it > 0 } ?: f.lastModified(), markId.orEmpty(), owner, saved)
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
    /** Von Hand eingereihte Lieder: queue[qStart + 1 until qEnd]. Sie bleiben beim Start einer anderen Liste erhalten (Regeln: QueueBlock.kt). */
    private var qStart = 0
    private var qEnd = 0
    private fun keptQueue(): List<Long> = QueueBlock.kept(queue, index, qStart, qEnd)
    private fun setBlock(r: QueueBlock.Res) { queue = r.queue; order = r.order; index = r.index; qStart = r.qStart; qEnd = r.qEnd; autoFrom = r.autoFrom }
    private fun withKept(kept: List<Long>) = setBlock(QueueBlock.withKept(queue, order, index, autoFrom, kept))
    private val disliked = HashSet<Long>()
    private var lastPrevAt = 0L
    private var playing = false
    private var seq = 1L shl 40   // eigener Bereich, damit sich nichts mit den Nummern vom Handy überschneidet
    private var pausedAt = 0L
    private var ctx = ""
    private var ctxLabel = ""
    /** Das nächste Lied kommt per Hand (Weiter, Antippen) – für „übersprungen“ im Verlauf. */
    private var userSkip = false

    // Sleep-Timer und Ausklingen (wie am Handy)
    private var sleepAt = 0L
    private var fadeStart = 0L
    private var fadeEnd = 0L
    private var curFade = 1f
    private var timerJob: kotlinx.coroutines.Job? = null

    private fun cur(): PcTrack? = queue.getOrNull(index)?.let { PcLibrary.byId(it) }

    private fun publish() {
        val t = cur()
        val up = queue.drop(index).take(100).mapNotNull { id -> PcLibrary.byId(id)?.let { rt(it) } }
        val now = System.currentTimeMillis()
        val track = t?.let { rt(it) }
        state = PState(
            ready = true, track = track, playing = playing && t != null,
            pos = if (PhoneLink.engine.active && owns) PhoneLink.engine.positionMs else pausedAt, clipS = 0L, clipE = 0L,
            shuffle = shuffle, repeat = repeat, out = Prefs.pcId, outName = "Dieser PC", jam = false, fav = track?.fav == true,
            vol = Prefs.volume, queue = up, seq = seq, name = "Dieser PC", addrs = emptyList(), receivedAt = now,
            ver = BuildInfo.VERSION,
            auto = autoFrom in 0..index, autoPl = srcPlaylist()?.name, autoIn = srcPlaylist()?.trackIds?.contains(queue.getOrNull(index)) == true,
            autoFrom = if (autoFrom in 0..index) (srcPlaylist()?.name ?: ctxLabel.ifBlank { "deiner Bibliothek" }) else null,
            sleepMs = if (sleepAt > 0) (sleepAt - now).coerceAtLeast(0) else 0L,
            fadeMs = if (fadeEnd > 0) (fadeEnd - now).coerceAtLeast(0) else 0L,
            fadePct = (curFade * 100).toInt(),
            proto = PhoneLink.PROTO,
            ctx = ctx, ctxName = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) }?.name.orEmpty() else ctxLabel
        )
    }

    private fun load(play: Boolean, startMs: Long = 0L) {
        if (owns && PhoneLink.engine.positionMs >= 30_000) countCurrent()
        val t = cur() ?: run { stop(); return }
        ensureBookSaver()
        val f = PcLibrary.fileOf(t)
        if (f == null || !f.isFile) { PhoneLink.message = "Datei fehlt: ${t.fileName}"; playing = false; publish(); return }
        seq++
        owns = true
        playing = play
        PhoneLink.engine.volume = Prefs.volume
        PhoneLink.engine.fade = curFade
        // Stille überspringen / Lautstärke angleichen (nur beim Abspielen)
        val clip = PcAdjust.clip(t)
        PhoneLink.engine.gain = PcAdjust.gainOf(t)
        val from = if (clip != null && startMs < clip.first) clip.first else startMs
        PhoneLink.engine.load(f.absolutePath, from, clip?.second ?: 0L, play, seq)
        // Verlauf: ein Lied beginnt (nicht beim Fortsetzen mitten im Lied)
        // Vorschläge (hinter der Liste angehängt) als solche merken: nicht übersprungen = hat gepasst
        if (play && startMs < 1000) { PcHistory.played(t.rel, ctx, userSkip, auto = autoFrom in 0..index); userSkip = false }
        publish()
    }

    fun stop() {
        if (owns) PhoneLink.engine.stop()
        owns = false; playing = false
        publish()
    }

    /** Das Handy übernimmt (gibt hier aus bzw. wird gesteuert): eigene Wiedergabe anhalten, Warteschlange bleibt. */
    fun release() {
        if (owns) { pausedAt = PhoneLink.engine.positionMs; PhoneLink.engine.stop() }
        owns = false; playing = false
        publish()
    }

    /** Nummer eines Handy-Lieds am PC (gleicher Pfad, sonst gleiche Datei/gleicher Titel). */
    private fun pcOf(r: RTrack): Long? = pcIdOf(r.id) ?: PcLibrary.find(r.title, r.artist, r.durationMs, r.fileName, r.size)?.id

    /**
     * Wiedergabe vom Handy übernehmen (Handy weg, oder „Ausgabe: Dieser PC“): Warteschlange und Stelle, soweit die Lieder auf dem PC liegen.
     * [playHere] = gleich hier weiterspielen; sonst spielt es nur weiter, wenn es eben schon am PC lief.
     */
    fun adopt(ps: PState?, enginePos: Long, engineWasActive: Boolean, playHere: Boolean = false): Boolean {
        if (ps == null) { publish(); return false }
        if (owns && !playHere) { publish(); return false }
        val src = ps.queue.ifEmpty { listOfNotNull(ps.track) }
        val ids = src.mapNotNull { pcOf(it) }.distinct()
        if (ids.isEmpty()) { publish(); return false }
        val cur = ps.track?.let { pcOf(it) }
        order = ids; queue = ids; shuffle = false; autoFrom = -1
        ctx = ""; ctxLabel = ps.ctxName
        repeat = ps.repeat.coerceIn(0, 3)
        index = cur?.let { ids.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        qStart = if (ps.qn > 0) index else 0
        qEnd = if (ps.qn > 0) minOf(index + 1 + ps.qn, queue.size) else 0
        val sameSong = cur != null && queue.getOrNull(index) == cur
        val pcOut = ps.out == Prefs.pcId
        val pos = when {
            !sameSong -> 0L
            pcOut && engineWasActive -> enginePos
            ps.playing -> ps.pos + (System.currentTimeMillis() - ps.receivedAt).coerceAtMost(15_000)
            else -> ps.pos
        }.coerceIn(0L, maxOf(0L, (ps.track?.durationMs ?: 0L) - 1000))
        pausedAt = pos
        when {
            playHere -> load(ps.playing, pos)
            pcOut && ps.playing -> { load(true, pos); PhoneLink.message = "Smartphone nicht mehr verbunden – der PC spielt selbst weiter" }
            else -> {
                if (pcOut) PhoneLink.engine.stop()
                playing = false
                publish()
                PhoneLink.message = "Smartphone nicht mehr verbunden – ▶ spielt hier am PC weiter"
            }
        }
        return true
    }

    /** „Ausgabe: Dieser PC“, während der PC das Handy steuert: Musik hierher holen, Handy anhalten. */
    fun takeFromPhone() {
        val ps = PhoneLink.phoneRaw
        controlPhone = false
        if (ps != null && adopt(ps, 0L, false, playHere = true)) {
            PhoneLink.phoneCmd(JSONObject().put("cmd", "pause"))
            PhoneLink.message = "Spielt jetzt hier am PC"
        } else PhoneLink.message = "Diese Lieder liegen nicht auf diesem PC"
    }

    /** „Ausgabe: Handy“: eigene Warteschlange ans Handy geben (gleiche Stelle), danach steuert der PC das Handy. */
    fun pushToPhone() {
        val ids = queue.mapNotNull { phoneIdOf(it) }
        val now = queue.getOrNull(index)?.let { phoneIdOf(it) }
        if (ids.isEmpty()) {
            // nichts in der Warteschlange: einfach das Handy steuern
            if (queue.isEmpty()) { controlPhone = true; return }
            PhoneLink.message = "Diese Lieder liegen (noch) nicht auf dem Smartphone"; return
        }
        val pos = if (owns && PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt
        val wasPlaying = playing
        val qn = keptQueue().count { phoneIdOf(it) != null }
        val plPhone = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) }?.phoneId.orEmpty() else ""
        release()
        controlPhone = true
        val list = arrayListOf(
            JSONObject().put("cmd", "playList").put("ids", JSONArray(ids)).put("index", now?.let { ids.indexOf(it) }?.coerceAtLeast(0) ?: 0)
                .put("ctx", if (plPhone.isNotEmpty()) "p:$plPhone" else "pc").put("qn", qn)
        )
        if (pos > 1000) list += JSONObject().put("cmd", "seek").put("ms", pos)
        if (!wasPlaying) list += JSONObject().put("cmd", "pause")
        PhoneLink.phoneCmds(list)
        PhoneLink.message = "Spielt jetzt am Smartphone"
    }

    fun volumeChanged() = publish()

    // ---------- Letzter Stand: beim nächsten Start steht das zuletzt Gehörte im Mini-Player (pausiert, ▶ spielt an der Stelle weiter) ----------

    private val sessionFile get() = File(Prefs.dir, "session.json")
    private var sessionRestored = false
    private var sessionSaved = ""
    private var sessionJob: kotlinx.coroutines.Job? = null

    private fun sessionJson(): String? {
        if (queue.isEmpty()) return null
        val rels = { l: List<Long> -> JSONArray(l.mapNotNull { PcLibrary.byId(it)?.rel }) }
        val pos = if (owns && PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt
        // höchstens 1000 Lieder rund um das laufende merken
        val from = (index - 200).coerceAtLeast(0)
        val q = queue.subList(from, minOf(queue.size, from + 1000))
        return JSONObject().put("q", rels(q)).put("i", index - from).put("pos", pos).put("ctx", ctx).put("label", ctxLabel)
            .put("sh", shuffle).put("rep", repeat).put("qn", keptQueue().size).put("o", rels(if (order.size <= 1000) order else q)).toString()
    }

    /** Stand merken (alle paar Sekunden und beim Beenden). */
    fun saveSession() {
        val s = try { sessionJson() } catch (e: Exception) { null } ?: return
        if (s == sessionSaved) return
        sessionSaved = s
        try { val tmp = File(sessionFile.path + ".tmp"); tmp.writeText(s); if (!tmp.renameTo(sessionFile)) { sessionFile.delete(); tmp.renameTo(sessionFile) } } catch (e: Exception) { }
    }

    /** Nach dem ersten Einlesen des Musikordners: zuletzt Gehörtes laden (ohne abzuspielen). */
    fun restoreSession() {
        if (sessionJob == null) sessionJob = scope.launch { while (true) { delay(5000); if (sessionRestored) saveSession() } }
        if (sessionRestored || PcLibrary.tracks.isEmpty()) return
        sessionRestored = true
        if (queue.isNotEmpty()) return
        try {
            val f = sessionFile; if (!f.isFile) return
            val o = JSONObject(f.readText())
            val byRel = PcLibrary.tracks.associateBy { it.rel.lowercase() }
            fun ids(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.optString(it) }.mapNotNull { byRel[it.lowercase()]?.id }
            val qa = o.optJSONArray("q")
            val want = qa?.optString(o.optInt("i"))?.lowercase()
            val q = ids(qa)
            if (q.isEmpty()) return
            queue = q; order = ids(o.optJSONArray("o")).ifEmpty { q }
            index = want?.let { w -> q.indexOfFirst { PcLibrary.byId(it)?.rel?.lowercase() == w } }?.takeIf { it >= 0 } ?: 0
            qStart = if (o.optInt("qn") > 0) index else 0
            qEnd = minOf(index + 1 + o.optInt("qn"), queue.size)
            ctx = o.optString("ctx"); ctxLabel = o.optString("label"); shuffle = o.optBoolean("sh"); repeat = o.optInt("rep").coerceIn(0, 3); autoFrom = -1
            pausedAt = if (cur()?.rel?.lowercase() == want) o.optLong("pos").coerceAtLeast(0L) else 0L
            playing = false; owns = false
            publish()
            AppLog.i("Wiedergabe", "Letzten Stand geladen: ${q.size} Lieder, bei ${pausedAt / 1000} s")
        } catch (e: Exception) { AppLog.e("Wiedergabe", "Letzten Stand laden", e) }
    }

    // ---------- Hörbücher: Stand merken, dort weiterhören ----------

    private fun bookKey(): String? = srcPlaylist()?.takeIf { it.audio }?.let { PcBooks.keyOf(it) }
    private var bookJob: kotlinx.coroutines.Job? = null

    /** Startstelle für ein Hörbuch: springt ggf. zum gemerkten Kapitel ([fromStart]) und liefert die Stelle darin (sonst 0). */
    private fun bookResume(ids: List<Long>, fromStart: Boolean): Long {
        val key = bookKey() ?: return 0L
        val m = PcBooks.resumable(key) ?: return 0L
        val at = ids.indexOfFirst { PcLibrary.byId(it)?.rel.equals(m.rel, ignoreCase = true) }
        if (at < 0) return 0L
        if (fromStart && !shuffle) index = at
        val t = cur() ?: return 0L
        if (!t.rel.equals(m.rel, ignoreCase = true)) return 0L
        if (m.posMs < 3000 || (t.durationMs > 0 && m.posMs > t.durationMs - 3000)) return 0L
        AppLog.i("Hörbücher", "Weiter bei ${m.posMs / 1000} s")
        return m.posMs
    }

    /** Alle paar Sekunden den Stand des laufenden Hörbuchs merken (auch wenn die App plötzlich beendet wird). */
    private fun ensureBookSaver() {
        if (bookJob?.isActive == true) return
        bookJob = scope.launch {
            while (true) {
                delay(5000)
                val key = bookKey() ?: continue
                val t = cur() ?: continue
                if (!owns) continue
                val pos = if (PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt
                withContext(Dispatchers.IO) { PcBooks.save(key, t.rel, pos) }
            }
        }
    }

    /** „Von vorne hören“ (Hörbuch-Menü). */
    fun restartBook(p: RPlaylist) {
        PcBooks.clear(PcBooks.keyOf(p))
        cmd(JSONObject().put("cmd", "playList").put("ids", JSONArray(p.trackIds)).put("index", 0).put("ctx", "p:${p.id}").put("fresh", true))
    }

    /** Lied zu Ende (vom Abspieler). */
    fun onEnded(tok: Long) {
        if (tok != seq) return
        countCurrent()
        // letztes Kapitel eines Hörbuchs zu Ende: nächstes Mal von vorne
        if (index + 1 >= queue.size && repeat == 0) bookKey()?.let { PcBooks.clear(it) }
        when {
            repeat == 1 -> load(true)
            // „Nur dieses Lied“: danach Stopp
            repeat == 3 -> { playing = false; pausedAt = 0L; publish() }
            index + 1 < queue.size -> { index++; load(true) }
            repeat == 2 && ownerList() && addSuggestions() -> { index++; load(true) }
            repeat == 2 && queue.isNotEmpty() -> { if (shuffle) queue = queue.shuffled(); index = 0; qStart = 0; qEnd = 0; load(true) }
            // Liste zu Ende, Wiederholen aus: ähnliche Musik (Vorschläge) wie am Handy
            addSuggestions() -> { index++; load(true) }
            else -> { playing = false; pausedAt = 0L; owns = false; publish() }
        }
    }

    // ---------- Playlists = Dateien ----------

    private fun plFile(id: String): File? = PcPlaylists.dir()?.let { File(it, id.removePrefix("file:")) }

    private fun playlistFiles(o: JSONObject) {
        fun strs(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
        val ids = o.optJSONArray("ids")?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
        val pls = library?.playlists.orEmpty()
        if (PcPlaylists.dir() == null) { PhoneLink.message = "Erst einen Musikordner wählen"; return }
        try {
            when (o.optString("a")) {
                "plSet" -> {
                    for (id in strs("add")) { val p = pls.firstOrNull { it.id == id } ?: continue; plFile(id)?.let { PcPlaylists.writeIds(it, (p.trackIds + ids).distinct()) } }
                    for (id in strs("rem")) { val p = pls.firstOrNull { it.id == id } ?: continue; plFile(id)?.let { PcPlaylists.writeIds(it, p.trackIds.filter { x -> x !in ids }) } }
                    o.optString("new").trim().takeIf { it.isNotEmpty() }?.let { n ->
                        PcPlaylists.fileFor(n)?.let { f ->
                            PcPlaylists.writeIds(f, ids, o.optBoolean("audio"))
                            // Import mit Hersteller: gleich als Hersteller-Playlist anlegen
                            o.optString("owner").trim().takeIf { it.isNotEmpty() }?.let { ow -> PcPlaylists.setMarks(f, owner = ow) }
                        }
                    }
                    PhoneLink.message = "Playlists gespeichert"
                }
                "plMove" -> {
                    val p = pls.firstOrNull { it.id == o.optString("pl") } ?: return
                    val l = p.trackIds.toMutableList()
                    val from = l.indexOf(ids.getOrNull(0)); val to = l.indexOf(ids.getOrNull(1))
                    if (from >= 0 && to >= 0) plFile(p.id)?.let { l.add(to, l.removeAt(from)); PcPlaylists.writeIds(it, l) }
                }
                "plNew" -> PcPlaylists.fileFor(o.optString("name"))?.let { if (!it.exists()) PcPlaylists.writeIds(it, emptyList(), o.optBoolean("audio")) }
                // Umbenennen = Datei umbenennen; die Kennung darin bleibt, so erkennt das Handy die Playlist wieder
                "plRename" -> {
                    val to = PcPlaylists.fileFor(o.optString("name")); val from = plFile(o.optString("pl"))
                    if (to == null || from == null) return
                    if (to.exists() && !to.path.equals(from.path, true)) { PhoneLink.message = "Name schon vergeben"; return }
                    if (!from.renameTo(to)) PhoneLink.message = "Umbenennen ging nicht"
                }
                "plDelete" -> {
                    val f = plFile(o.optString("pl")) ?: return
                    val markId = try { f.useLines { l -> l.take(6).firstOrNull { it.startsWith(PcPlaylists.MARK_ID) } }?.removePrefix(PcPlaylists.MARK_ID)?.trim() } catch (e: Exception) { null }
                    if (!Recycle.sendOne(f)) PhoneLink.message = "Playlist ließ sich nicht löschen"
                    // Löschmarke: das Smartphone löscht sie dann auch, und eine ältere Kopie kommt nicht zurück
                    else PcShared.markPlaylistDeleted(markId ?: ("file:" + f.name), f.nameWithoutExtension)
                }
                "plPin" -> plFile(o.optString("pl"))?.let { PcPlaylists.setMarks(it, pin = o.optBoolean("on")) }
                "plAudio" -> plFile(o.optString("pl"))?.let { PcPlaylists.setMarks(it, type = if (o.optBoolean("on")) "audio" else "music") }
                "plOwner" -> plFile(o.optString("pl"))?.let { PcPlaylists.setMarks(it, owner = o.optString("owner")) }
                "plSaved" -> plFile(o.optString("pl"))?.let { PcPlaylists.setMarks(it, saved = o.optBoolean("on")) }
            }
        } catch (e: Exception) { PhoneLink.message = "Ging nicht: ${e.message}" }
    }

    /** Herz an/aus = in der Lieblingssongs-Datei (fehlt sie, wird sie angelegt – mit der Kennung, die das Handy kennt). */
    fun toggleFav(ids: List<Long>) {
        val pcIds = ids.filter { PcLibrary.byId(it) != null }
        if (pcIds.isEmpty()) { PhoneLink.message = "Lied liegt nicht auf diesem PC"; return }
        val fav = library?.playlists?.firstOrNull { it.favorites }
        val f = fav?.let { plFile(it.id) } ?: PcPlaylists.fileFor("Lieblingssongs") ?: run { PhoneLink.message = "Erst einen Musikordner wählen"; return }
        if (fav == null && !f.exists()) try {
            f.parentFile.mkdirs()
            f.writeText("#EXTM3U\n${PcPlaylists.MARK_ID}fav\n${PcPlaylists.MARK_TYPE}fav\n", Charsets.UTF_8)
        } catch (e: Exception) { }
        val cur = fav?.trackIds.orEmpty()
        val allIn = pcIds.all { it in cur }
        try {
            PcPlaylists.writeIds(f, if (allIn) cur.filter { it !in pcIds } else (cur + pcIds).distinct())
            PhoneLink.favToast(!allIn) { toggleFav(pcIds) }
        } catch (e: Exception) { PhoneLink.message = "Ging nicht: ${e.message}" }
        plTick++
        publish()
    }

    // ---------- Bearbeiten direkt am PC ----------

    /** Bearbeiten ohne Handy: Dateiname am PC, sonst gemeinsame Daten ([PcShared]) – das Handy übernimmt es über den Sync-Ordner. */
    fun edit(op: String, ids: List<Long>, value: String, values: List<String>?) {
        val tracks = ids.mapNotNull { PcLibrary.byId(it) }
        if (tracks.isEmpty()) { PhoneLink.message = "Lied liegt nicht auf diesem PC"; return }
        val rels = tracks.map { it.rel }
        val v = value.trim()
        if (PcShared.dir() == null) { PhoneLink.message = "Erst einen Musikordner wählen"; return }
        when (op) {
            "rename" -> rename(tracks[0], v)
            // Name ändern und optional in den Interpreten-Ordner verschieben (values[0] = Interpret)
            "renamemove" -> rename(tracks[0], v, values?.firstOrNull()?.takeIf { it.isNotBlank() })
            // Alben: erstes = Hauptalbum, weitere = zusätzliche Alben
            "albums" -> {
                val l = values.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                PcShared.set(rels) { it.copy(album = l.firstOrNull() ?: "", more = l.drop(1)) }
                PhoneLink.message = if (l.isEmpty()) "Album aufgelöst" else "Alben gesetzt"
            }
            "artist" -> { if (v.isEmpty()) { PhoneLink.message = "Interpret fehlt"; return }; PcShared.set(rels) { it.copy(artist = v) }; PhoneLink.message = "Interpret gesetzt" }
            // leer = kein Album (wie am Handy „Album auflösen“)
            "album" -> { PcShared.set(rels) { it.copy(album = v) }; PhoneLink.message = if (v.isEmpty()) "Album aufgelöst" else "Album gesetzt" }
            // ohne Liste = wieder automatisch
            "genres" -> { PcShared.set(rels) { it.copy(genres = values?.filter { g -> g.isNotBlank() }) }; PhoneLink.message = "Genres gesetzt" }
            "block" -> { PcShared.set(rels) { it.copy(blocked = 2) }; PhoneLink.message = if (tracks.size == 1) "Gesperrt: ${tracks[0].title}" else "${tracks.size} Lieder gesperrt" }
            "book" -> { PcShared.set(rels) { it.copy(book = true) }; PhoneLink.message = (if (tracks.size == 1) "Als Hörbuch markiert: ${tracks[0].title}" else "${tracks.size} als Hörbuch markiert") + " – nur noch bei den Hörbüchern" }
            "unbook" -> { PcShared.set(rels) { it.copy(book = false) }; PhoneLink.message = "Wieder Musik: ${tracks.size}" }
            "unblock" -> { PcShared.set(rels) { it.copy(blocked = 0) }; PhoneLink.message = "Entsperrt" }
            "fav" -> toggleFav(ids)
            "cover" -> setCover(rels, v)
            else -> PhoneLink.message = "Unbekannt"
        }
        publish()
    }

    /** Cover aus dem Netz laden und in „.musikplayer/covers“ ablegen (das Handy holt es von dort). */
    private fun setCover(rels: List<String>, url: String) {
        if (url.isEmpty()) { PhoneLink.message = "Bild fehlt"; return }
        PhoneLink.message = "Cover wird geladen …"
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                try {
                    val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 15000
                    c.setRequestProperty("User-Agent", "Musikplayer/1")
                    val bytes = try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
                    if (bytes.size < 500) null else {
                        val n = java.util.UUID.randomUUID().toString() + ".jpg"
                        PcShared.coverFile(n)?.let { f -> f.parentFile.mkdirs(); f.writeBytes(bytes); n }
                    }
                } catch (e: Exception) { null }
            }
            if (name == null) { PhoneLink.message = "Cover ließ sich nicht laden"; return@launch }
            PcShared.set(rels) { it.copy(cover = name) }
            coverGen++
            PhoneLink.message = "Cover gesetzt"
        }
    }

    /** Dateiname ändern (wie am Handy „Name übernehmen“); Playlists, Höranzahl und gemeinsame Daten ziehen mit. */
    /**
     * Aufräumen in einem Rutsch: je Lied neuer Name (null = bleibt), Interpret fest zuordnen (null = bleibt), optional in den
     * Interpreten-Ordner verschieben. Am Ende einmal neu einlesen (nicht nach jeder Datei). Das gerade laufende Lied wird
     * übersprungen (Windows sperrt die offene Datei) – Rückgabe: (geändert, übersprungen).
     */
    suspend fun bulk(items: List<Triple<Long, String?, String?>>, move: Boolean, progress: (Int, Int) -> Unit = { _, _ -> }): Pair<Int, Int> {
        if (PcShared.dir() == null) { PhoneLink.message = "Erst einen Musikordner wählen"; return 0 to items.size }
        val playingId = if (owns) cur()?.id else null
        var done = 0; var skipped = 0
        val byId = PcLibrary.tracks.associateBy { it.id }
        // Interpreten zuerst (in den gemeinsamen Daten; ziehen beim Umbenennen mit)
        val withArtist = items.filter { it.third != null }.mapNotNull { (id, _, a) -> byId[id]?.let { it.rel to a!! } }
        for ((a, l) in withArtist.groupBy({ it.second }, { it.first })) PcShared.set(l) { it.copy(artist = a) }
        for ((i, x) in items.withIndex()) {
            val (id, name, artist) = x
            // Fenster bleibt bedienbar und der Balken läuft (Umbenennen geschieht hier im Hauptfaden, wie sonst auch)
            if (i % 5 == 0) { progress(i, items.size); kotlinx.coroutines.yield() }
            val t = byId[id]
            if (t == null) { skipped++; continue }
            val wantMove = move && (artist ?: PcShared.of(t.rel)?.artist?.ifBlank { null }) != null
            if (name == null && !wantMove) { if (artist != null) done++; continue }
            if (id == playingId) { skipped++; continue }
            val base = name ?: t.fileName.substringBeforeLast('.')
            if (rename(t, base, if (wantMove) (artist ?: PcShared.of(t.rel)?.artist) else null, batch = true)) done++ else skipped++
        }
        progress(items.size, items.size)
        // erst fertig melden, wenn die Liste neu eingelesen ist (sonst stünden die alten Namen noch da)
        PcLibrary.rescanAwait()
        plTick++; publish()
        PhoneLink.message = "$done Lieder übernommen" + if (skipped > 0) " · $skipped übersprungen (läuft gerade oder Datei in Benutzung)" else ""
        return done to skipped
    }

    private fun rename(t: PcTrack, value: String, moveToArtist: String? = null, batch: Boolean = false): Boolean {
        val f = PcLibrary.fileOf(t) ?: run { if (!batch) PhoneLink.message = "Datei fehlt"; return false }
        val base = value.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').trim()
        if (base.isEmpty()) { if (!batch) PhoneLink.message = "Name fehlt"; return false }
        // optional in den Ordner des Interpreten (unter dem Musikordner) verschieben
        val targetDir = if (moveToArtist != null) {
            // mehrere Interpreten: Ordner des ersten („A; B“ → „A“) – die Datei liegt nur einmal, die App zeigt sie bei allen
            val folder = Names.artistParts(moveToArtist).first().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').trim()
            if (folder.isEmpty()) f.parentFile else File(PcLibrary.rootOf(t) ?: f.parentFile, folder).also { it.mkdirs() }
        } else f.parentFile
        var to = File(targetDir, base + if (f.extension.isEmpty()) "" else "." + f.extension)
        if (to.path == f.path) return batch
        val caseOnly = to.path.equals(f.path, true)
        // Name schon vergeben (anderer Interpret, gleicher Titel): Hausstempel „~2“, in der App unsichtbar
        if (to.exists() && !caseOnly) {
            var n = 2
            while (n < 1000) {
                val c = File(targetDir, Names.stamped(Names.fileBaseName(base), f.extension, n))
                if (c.path.equals(f.path, true)) return batch
                if (!c.exists()) { to = c; break }
                n++
            }
            if (to.exists()) { if (!batch) PhoneLink.message = "Umbenennen ging nicht"; return false }
        }
        // läuft das Lied gerade hier: kurz loslassen (Windows sperrt offene Dateien), danach an derselben Stelle weiter
        val isCur = owns && cur()?.id == t.id
        val pos = if (isCur) PhoneLink.engine.positionMs else 0L
        val wasPlaying = playing
        if (isCur) PhoneLink.engine.stop()
        val ok = if (caseOnly) {
            val tmp = File(f.parentFile, ".mp-umbenennen-" + System.nanoTime())
            f.renameTo(tmp) && tmp.renameTo(to)
        } else f.renameTo(to)
        if (!ok) {
            if (!batch) PhoneLink.message = "Umbenennen ging nicht (Datei in Benutzung?)"
            if (isCur) load(wasPlaying, pos)
            return false
        }
        // Songtext daneben mitnehmen
        File(f.parentFile, f.nameWithoutExtension + ".lrc").takeIf { it.isFile }?.renameTo(File(targetDir, to.nameWithoutExtension + ".lrc"))
        val newRel = PcLibrary.relOf(to) ?: return false
        PcShared.recordMove(t.rel, newRel)
        PcMoves.moved(t.rel, newRel)
        LocalPlays.rekey(t.rel, newRel)
        Inbox.remapPlaylists(t.rel, newRel)
        val newId = PcLibrary.idFor(newRel)
        queue = queue.map { if (it == t.id) newId else it }
        order = order.map { if (it == t.id) newId else it }
        if (batch) return true
        PcLibrary.rescan {
            plTick++
            if (isCur) load(wasPlaying, pos) else publish()
        }
        PhoneLink.message = if (moveToArtist != null && targetDir != f.parentFile) "Datei verschoben und gespeichert" else "Dateiname geändert"
        return true
    }

    /** Playlist, aus der gerade gespielt wird (für „Ähnlich wie …“ und „+ zur Playlist“). */
    private fun srcPlaylist(): RPlaylist? = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) } else null

    private fun ownerList() = srcPlaylist()?.let { it.owner.isNotBlank() && !it.audio } == true

    /**
     * Vorschläge am PC: ähnliche Musik aus dem eigenen Ordner – erst dieselben Interpreten wie in der Liste, dann gleiche Genres,
     * dann Lieder aus denselben Ordnern, dann Zufall; nichts, was gerade lief, gesperrt ist oder abgelehnt wurde. true = welche angehängt.
     */
    private fun addSuggestions(): Boolean {
        if (repeat != 0 && !(repeat == 2 && ownerList())) return false
        val lib = library ?: return false
        if (lib.tracks.isEmpty()) return false
        // Startlieder: die letzten 5 plus bis zu 20 aus der Liste davor (die ganze Liste prägt den Geschmack mit)
        val base = (if (autoFrom >= 0) queue.take(autoFrom) else queue)
        val last = base.takeLast(5)
        val seeds = (base.dropLast(5).shuffled().take(20) + last).distinct().mapNotNull { lib.byId[it] }
        // erst die angezeigten Empfehlungen in ihrer Reihenfolge, danach neue
        val used = queue.toHashSet() + disliked
        val musicIds = lib.tracks.map { it.id }.toHashSet()
        val pick = PcSuggest.recs[ctx].orEmpty().filter { id ->
            val t = lib.byId[id]
            t != null && id !in used && id in musicIds && (t.rel.isBlank() || !Taste.isExcluded(t.rel)) && !Season.blocked(t.title, t.album, t.genres, emptyList())
        }.ifEmpty { PcSuggest.pick(lib, seeds, used, 10) }
        if (ctx.startsWith("p:") && pick.isNotEmpty()) PcSuggest.recs.getOrPut(ctx) { pick }
        if (pick.isEmpty()) return false
        if (autoFrom < 0) autoFrom = queue.size
        repeat = 0
        queue = queue + pick
        return true
    }

    // ---------- Sleep-Timer / Ausklingen ----------

    private fun startTimers() {
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            while (sleepAt > 0 || fadeEnd > 0) {
                val now = System.currentTimeMillis()
                var f = 1f
                if (sleepAt > 0) {
                    val left = sleepAt - now
                    // die letzten 20 s sanft leiser
                    f = minOf(f, (left / 20_000f).coerceIn(0f, 1f))
                    if (left <= 0) { sleepAt = 0; pauseNow(); f = 1f }
                }
                if (fadeEnd > 0) {
                    val left = fadeEnd - now
                    f = minOf(f, (left.toFloat() / (fadeEnd - fadeStart).coerceAtLeast(1)).coerceIn(0f, 1f))
                    if (left <= 0) { fadeEnd = 0; pauseNow(); f = 1f }
                }
                curFade = f
                if (owns) PhoneLink.engine.fade = f
                publish()
                delay(500)
            }
            curFade = 1f
            if (owns) PhoneLink.engine.fade = 1f
            publish()
        }
    }

    /** Spielt der PC gerade selbst? */
    val isPlaying: Boolean get() = playing

    /**
     * Beim Verbinden spielt nur der PC: Das Handy übernimmt still Warteschlange und Stelle, die Ausgabe bleibt der PC.
     * Am Handy erscheint so sofort der Mini-Player; der PC spielt (über den Stand des Handys) nahtlos weiter.
     */
    /** true = ans Handy gegeben; false = (noch) nicht möglich (z. B. Lieder dort noch nicht zuzuordnen). */
    fun shareWithPhone(): Boolean {
        if (!owns || !playing) return true
        val ids = queue.mapNotNull { phoneIdOf(it) }
        val now = queue.getOrNull(index)?.let { phoneIdOf(it) } ?: return false
        if (ids.isEmpty()) return false
        val plPhone = if (ctx.startsWith("p:")) library?.playlists?.firstOrNull { it.id == ctx.substring(2) }?.phoneId.orEmpty() else ""
        val pos = if (PhoneLink.engine.active) PhoneLink.engine.positionMs else pausedAt
        PhoneLink.phoneCmds(listOf(
            JSONObject().put("cmd", "playList").put("ids", JSONArray(ids)).put("index", ids.indexOf(now).coerceAtLeast(0))
                .put("ctx", if (plPhone.isNotEmpty()) "p:$plPhone" else "pc").put("toPc", true).put("pos", pos).put("play", true)
        ))
        return true
    }

    /** Handy-Nummer des Lieds, das hier gerade dran ist (für den nahtlosen Wechsel an die gleiche Stelle). */
    fun currentPhoneId(): Long? = queue.getOrNull(index)?.let { phoneIdOf(it) }

    /** Das Handy hat übernommen (dort wurde gestartet): hier anhalten, Stelle bleibt. */
    fun yieldToPhone() { pauseNow(); publish() }

    private fun pauseNow() {
        val e = PhoneLink.engine
        if (owns && e.active) { pausedAt = e.positionMs; e.setPaused(true) }
        playing = false
    }

    /** Gleiche Befehle wie ans Handy ([PhoneLink.cmd]) – alles läuft hier am PC. */
    fun cmd(o: JSONObject) {
        Previews.onCommand(o.optString("cmd"))
        val e = PhoneLink.engine
        when (o.optString("cmd")) {
            "toggle" -> {
                if (cur() == null) return
                if (!e.active || !owns) load(true, pausedAt)
                else { playing = !playing; e.setPaused(!playing); if (!playing) pausedAt = e.positionMs }
            }
            "play" -> if (!e.active || !owns) load(true, pausedAt) else { playing = true; e.setPaused(false) }
            "pause" -> { playing = false; if (owns) { e.setPaused(true); pausedAt = e.positionMs } }
            // wie am Handy: bei „Lied wiederholen“ spielen Weiter und Zurück dasselbe Lied von vorn
            "next" -> {
                userSkip = true
                when {
                    repeat == 1 -> load(true)
                    index + 1 < queue.size -> { index++; load(true) }
                    repeat == 2 && ownerList() && addSuggestions() -> { index++; load(true) }
                    repeat == 2 && queue.isNotEmpty() -> { index = 0; qStart = 0; qEnd = 0; load(true) }
                    repeat == 0 && addSuggestions() -> { index++; load(true) }
                    else -> { userSkip = false; PhoneLink.message = "Ende der Warteschlange" }
                }
            }
            "prev" -> {
                // zweimal kurz hintereinander = wirklich ein Lied zurück
                val quick = System.currentTimeMillis() - lastPrevAt < 3000
                lastPrevAt = System.currentTimeMillis()
                when {
                    repeat == 1 -> load(true)
                    (e.active && owns && e.positionMs > 3000 && !quick) || index == 0 -> if (e.active && owns) e.seek(0) else load(playing)
                    else -> { index--; load(true) }
                }
            }
            "dislike" -> {
                userSkip = true
                queue.getOrNull(index)?.let { disliked += it }
                if (index + 1 < queue.size || addSuggestions()) { index++; load(true) }
            }
            "autoAdd" -> {
                val p = srcPlaylist(); val id = queue.getOrNull(index)
                if (p == null || id == null) PhoneLink.message = "Keine Playlist zum Hinzufügen"
                else {
                    val inIt = id in p.trackIds
                    val k = if (inIt) "rem" else "add"
                    playlistFiles(JSONObject().put("a", "plSet").put("ids", JSONArray(listOf(id))).put(k, JSONArray(listOf(p.id))))
                    plTick++
                    PhoneLink.message = if (inIt) "Aus „${p.name}“ entfernt" else "Zu „${p.name}“ hinzugefügt"
                }
            }
            "fav" -> queue.getOrNull(index)?.let { toggleFav(listOf(it)) }
            "seek" -> { val ms = o.optLong("ms"); if (e.active && owns) e.seek(ms) else { pausedAt = ms; load(false, ms) } }
            "jump" -> { userSkip = true; val i = (index + o.optInt("i")).coerceIn(0, (queue.size - 1).coerceAtLeast(0)); index = i; load(true) }
            "shuffle" -> {
                shuffle = !shuffle
                Prefs.setUi("shuffle." + pcModeKey(ctx), if (shuffle) 1 else 0)
                val now = queue.getOrNull(index)
                // von Hand Eingereihtes bleibt direkt hinter dem laufenden Lied
                setBlock(QueueBlock.toggleShuffle(queue, order, index, qStart, qEnd, autoFrom, shuffle))
            }
            // Aus → Liste wiederholen → Lied wiederholen → Nur dieses Lied → Aus (wie am Handy); Vorschläge fallen dabei weg
            "repeat" -> {
                repeat = when (repeat) { 0 -> 2; 2 -> 1; 1 -> 3; else -> 0 }
                Prefs.setUi("rep." + pcModeKey(ctx), repeat)
                if (repeat != 0 && autoFrom >= 0) { queue = queue.take(maxOf(index + 1, autoFrom)); autoFrom = -1 }
                PhoneLink.message = when (repeat) { 2 -> "Liste wiederholen"; 1 -> "Lied wiederholen"; 3 -> "Nur dieses Lied – danach Stopp"; else -> "Wiederholen aus" }
            }
            "playList" -> {
                val a = o.optJSONArray("ids") ?: return
                val all = List(a.length()) { a.optLong(it) }
                val ids = all.filter { PcLibrary.byId(it) != null }
                if (ids.isEmpty()) { PhoneLink.message = "Diese Lieder liegen nicht auf diesem PC"; return }
                val kept = keptQueue()
                // Angeklicktes Lied über seine Id suchen, nicht über die Nummer (fehlen hier Lieder, verschiebt sich sonst alles)
                val want = all.getOrNull(o.optInt("index"))?.let { ids.indexOf(it) } ?: 0
                if (want < 0) { PhoneLink.message = "Dieses Lied liegt (noch) nicht auf diesem PC"; return }
                order = ids; queue = ids; shuffle = false; ctx = o.optString("ctx"); ctxLabel = ""; autoFrom = -1
                // gemerkter Stand dieser Liste gilt (Wiederholen, und Zufall wenn der Aufruf keinen Wert mitgibt)
                repeat = Prefs.ui("rep." + pcModeKey(ctx), 0).coerceIn(0, 3)
                // Hersteller-Playlist mit Vorschlägen: am Ende geht es mit Empfehlungen weiter statt von vorn (wie am Handy)
                if (repeat == 2 && ownerList()) repeat = 0
                val sh = if (o.has("sh")) o.optBoolean("sh") else Prefs.ui("shuffle." + pcModeKey(ctx), 0) == 1
                index = want.coerceIn(0, ids.lastIndex)
                // ▶ mit Zufall-Schalter: das Startlied vorn, der Rest gemischt
                if (sh) { val now = ids[index]; shuffle = true; queue = listOf(now) + ids.filter { it != now }.shuffled(); index = 0 }
                withKept(kept)
                if (ctx.startsWith("p:")) srcPlaylist()?.let { p -> PcHistory.started(ctx, p.name, emptyList()) }
                // Album, Interpret, Genre: auch in den Verlauf (Startseite oben, wie am Smartphone)
                when (PcHistory.kindOf(ctx)) {
                    "album" -> ctxLabel = ctx.removePrefix("album:").substringAfter(':')
                    "artist" -> ctxLabel = ctx.removePrefix("a:")
                    "genre" -> ctxLabel = ctx.removePrefix("g:")
                    "mix" -> ctxLabel = GenLists.get(ctx)?.name.orEmpty()
                }
                if (ctxLabel.isNotBlank() && !ctx.startsWith("p:")) PcHistory.started(ctx, ctxLabel, ids.mapNotNull { PcLibrary.byId(it)?.rel })
                // Hörbuch: dort weiter, wo man aufgehört hat (beim Start von vorn oder beim Antippen dieses Kapitels)
                val resumeAt = bookResume(ids, o.optInt("index") == 0)
                load(true, resumeAt)
            }
            // Songradio: dieses Lied, danach ähnliche Musik aus dem eigenen Ordner
            // Songradio: dieses Lied und ~50 passende (zwei Schritte, damit es sich stimmig weiterentwickelt);
            // die Liste steht im Verlauf und öffnet sich als eigene Seite („appinterne Playlist“)
            "radio" -> {
                val id = o.optLong("id")
                val lib = library ?: return
                val t = lib.byId[id] ?: run { PhoneLink.message = "Lied liegt nicht auf diesem PC"; return }
                val first = PcSuggest.pick(lib, listOf(t), disliked + id, 15)
                val more = PcSuggest.pick(lib, listOf(t, t) + first.mapNotNull { lib.byId[it] }, disliked + id + first, 35)
                val ids = listOf(id) + first + more
                val kept = keptQueue()
                order = ids; queue = ids; index = 0; shuffle = false; repeat = 0
                ctx = "radio:$id"; ctxLabel = "Songradio · ${t.title}"; autoFrom = ids.size
                withKept(kept)
                PcHistory.started(ctx, ctxLabel, ids.mapNotNull { lib.byId[it]?.rel })
                load(true)
                if (o.optBoolean("show", true)) { Nav.history = ctx; Nav.page = Page.Playlists; Nav.playerOpen = false }
                PhoneLink.message = "Songradio · ${t.title}"
            }
            "act" -> when (o.optString("a")) {
                "next", "queue" -> {
                    val a = o.optJSONArray("ids")
                    val ids = if (a == null) emptyList() else List(a.length()) { a.optLong(it) }.filter { PcLibrary.byId(it) != null }
                    if (ids.isEmpty()) return
                    if (queue.isEmpty()) { order = ids; queue = ids; index = 0; qStart = 0; qEnd = 0; load(true); return }
                    // „Als Nächstes“ vor, „Warteschlange“ hinter die schon eingereihten Lieder (vor die Vorschläge)
                    setBlock(QueueBlock.enqueue(queue, order, index, qStart, qEnd, autoFrom, ids, o.optString("a") == "next"))
                    PhoneLink.message = if (o.optString("a") == "next") "Als Nächstes eingereiht" else "Zur Warteschlange hinzugefügt"
                }
                // Playlists = Dateien im Ordner „Playlists“ (Syncthing bringt sie aufs Handy)
                "plSet", "plMove", "plNew", "plRename", "plDelete", "plPin", "plAudio", "plOwner", "plSaved" -> { playlistFiles(o); plTick++ }
                "fav" -> {
                    val a = o.optJSONArray("ids")
                    toggleFav(if (a == null) emptyList() else List(a.length()) { a.optLong(it) })
                }
                "aradio" -> {
                    val artist = o.optString("artist")
                    val ids = library?.tracks.orEmpty().filter { it.artist == artist }.map { it.id }.shuffled()
                    if (ids.isEmpty()) return
                    val kept = keptQueue()
                    order = ids; queue = ids; index = 0; shuffle = false; autoFrom = -1
                    ctx = "aradio:$artist"; ctxLabel = "Interpreten-Radio · $artist"
                    withKept(kept)
                    library?.let { lib -> PcHistory.started(ctx, ctxLabel, ids.mapNotNull { lib.byId[it]?.rel }) }
                    load(true)
                    PhoneLink.message = "Interpreten-Radio · $artist"
                }
                "sleep" -> {
                    val min = o.optInt("min", Prefs.sleepMinutes).coerceAtLeast(1)
                    sleepAt = System.currentTimeMillis() + min * 60_000L; startTimers()
                    PhoneLink.message = "Sleep-Timer: $min Min."
                }
                "sleepOff" -> { sleepAt = 0; PhoneLink.message = "Sleep-Timer aus" }
                "fade" -> {
                    val min = o.optInt("min", Prefs.fadeMinutes).coerceAtLeast(1)
                    fadeStart = System.currentTimeMillis(); fadeEnd = fadeStart + min * 60_000L; startTimers()
                    PhoneLink.message = "Klingt in $min Min. aus"
                }
                "fadeOff" -> { fadeEnd = 0; PhoneLink.message = "Ausklingen beendet" }
                else -> {}
            }
            "out" -> {}
            else -> {}
        }
        publish()
    }

    init {
        publish()
        // gemeinsame Daten regelmäßig neu lesen (Änderungen vom Handy kommen per Syncthing)
        scope.launch {
            while (true) {
                withContext(Dispatchers.IO) { try { PcShared.reload() } catch (e: Exception) { } }
                // Stille & Lautstärke mit dem Smartphone teilen (außerhalb der Sperre von PcShared)
                withContext(Dispatchers.IO) { try { PcMeasShare.sync() } catch (e: Exception) { } }
                withContext(Dispatchers.IO) { try { PcIdentityCheck.syncShared() } catch (e: Exception) { } }
                withContext(Dispatchers.IO) { try { AlbumOk.syncShared() } catch (e: Exception) { } }
                withContext(Dispatchers.IO) { try { BookFolders.syncShared() } catch (e: Exception) { } }
                // Geschmack (ausgeschlossen, „passt hier nicht rein“, Stimmungs-Einschätzung) mit dem Smartphone teilen
                withContext(Dispatchers.IO) { try { Taste.syncShared() } catch (e: Exception) { } }
                delay(30_000)
            }
        }
    }
}

/**
 * Cover am PC: zuerst ein selbst gesetztes (gemeinsame Daten, „.musikplayer/covers“ – am PC oder Handy gewählt),
 * dann ein Bild im Ordner (cover/folder/front.jpg/png), dann das in der Datei eingebettete Bild.
 */
object LocalCovers {
    private val NAMES = listOf("cover", "folder", "front", "albumart")

    private fun shared(t: PcTrack): ByteArray? = try {
        PcShared.of(t.rel)?.cover?.let { PcShared.coverFile(it) }?.takeIf { it.isFile }?.readBytes()
    } catch (e: Exception) { null }

    fun load(id: Long, px: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val t = PcLibrary.byId(id) ?: return null
        val f = PcLibrary.fileOf(t) ?: return null
        val bytes = shared(t) ?: folderImage(f.parentFile) ?: (if (f.extension.equals("mp3", true)) apic(f) else null) ?: embedded(f) ?: return null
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
 * Höranzahl am PC: was der PC selbst spielt, wird hier gezählt ([pending]) und beim nächsten Verbinden aufs Handy
 * addiert (dort zusammengezählt). [base] = Stand vom Handy (zuletzt verbunden bzw. aus den gemeinsamen Daten).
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
        // im Hintergrund schreiben, damit die Anzeige nicht auf die Festplatte wartet
        val txt = try { JSONObject().put("base", JSONObject(base as Map<*, *>)).put("pending", JSONObject(pending as Map<*, *>)).toString() } catch (e: Exception) { return }
        Thread { try { synchronized(file) { file.writeText(txt) } } catch (e: Exception) { } }.also { it.isDaemon = true }.start()
    }
    @Synchronized private fun saveOld() {
        try { file.writeText(JSONObject().put("base", JSONObject(base as Map<*, *>)).put("pending", JSONObject(pending as Map<*, *>)).toString()) } catch (e: Exception) { }
    }

    @Synchronized fun of(rel: String): Int = (base[rel] ?: 0) + (pending[rel] ?: 0)
    @Synchronized fun baseOf(rel: String): Int = base[rel] ?: 0
    @Synchronized fun pendingOf(rel: String): Int = pending[rel] ?: 0

    /** Lied umbenannt/verschoben (am PC oder Handy): Zahlen mitnehmen. */
    fun rekey(from: String, to: String) {
        if (from == to) return
        synchronized(this) {
            val b = base.remove(from); val p = pending.remove(from)
            if (b == null && p == null) return
            if (b != null) base[to] = maxOf(b, base[to] ?: 0)
            if (p != null) pending[to] = (pending[to] ?: 0) + p
            save()
        }
        tick++
    }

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
        if (sending || !PhoneLink.connected) return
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

/**
 * Vom Handy erkannte Genres (✦), am PC gemerkt – damit sie auch ohne verbundenes Handy da sind.
 * Selbst gesetzte Genres stehen in den gemeinsamen Daten ([PcShared]).
 */
object PhoneExtras {
    private val file = File(Prefs.dir, "phone_genres.json")
    private val genres = HashMap<String, List<String>>()

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                for (k in o.keys()) o.optJSONArray(k)?.let { a -> genres[k] = List(a.length()) { a.optString(it) } }
            }
        } catch (e: Exception) { }
    }

    @Synchronized fun genres(rel: String): List<String> = genres[rel.lowercase()].orEmpty()

    /** Wann das Smartphone eine Playlist zuletzt gespielt hat (gemerkt, auch ohne Verbindung). */
    private val lastPl = HashMap<String, Long>()
    @Synchronized fun lastPlayed(phoneId: String?): Long = phoneId?.let { lastPl[it] } ?: 0L
    private val lastAd = HashMap<String, Long>()
    @Synchronized fun lastAdded(phoneId: String?): Long = phoneId?.let { lastAd[it] } ?: 0L

    fun learn(lib: RLibrary) {
        synchronized(this) {
            var changed = false
            for (t in lib.tracks) {
                if (t.rel.isEmpty() || t.genres.isEmpty()) continue
                val k = t.rel.lowercase()
                if (genres[k] != t.genres) { genres[k] = t.genres; changed = true }
            }
            for (p in lib.playlists) {
                if (p.lastPlayed > (lastPl[p.id] ?: 0L)) lastPl[p.id] = p.lastPlayed
                if (p.lastAdded > (lastAd[p.id] ?: 0L)) lastAd[p.id] = p.lastAdded
            }
            if (!changed) return
            try { file.writeText(JSONObject().also { o -> for ((k, v) in genres) o.put(k, JSONArray(v)) }.toString()) } catch (e: Exception) { }
        }
    }
}
