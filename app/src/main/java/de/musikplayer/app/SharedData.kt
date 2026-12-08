package de.musikplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Gemeinsame App-Daten im Sync-Ordner: „<Ordner>/.musikplayer/<Geräte-Id>.json“. Jedes Gerät schreibt nur seine eigene Datei
 * (so gibt es nie Konflikte), liest die der anderen und übernimmt pro Lied, was dort NEUER geändert wurde (zuletzt geändert gewinnt).
 * Ändern Handy und PC verschiedene Dinge, gilt beides. Inhalt je Lied (Pfad relativ zum Ordner):
 * Interpret- und Album-Zuordnung, Genres von Hand, gesperrt, Höranzahl, Zeitpunkt der letzten Änderung. Dazu Verschiebungen/Umbenennungen.
 */
object SharedData {
    private const val DIR = ".musikplayer"

    private class E(val artist: String?, val album: String?, val genres: List<String>?, val blocked: Int, val plays: Int, val cover: String?, val book: Boolean = false) {
        /** nur was „gemeinsam“ ist – Höranzahl ändert den Zeitpunkt nicht */
        fun key() = listOf(artist, album, genres?.joinToString("\u0001"), blocked, cover).let { if (book) it + "bk" else it }.joinToString("\u0002")
    }

    /** rel → (Inhalt-Schlüssel, Zeitpunkt) – was zuletzt geschrieben bzw. übernommen wurde */
    private val stamps = HashMap<String, Pair<String, Long>>()
    private var loaded = false
    private var lastWritten = ""
    private var movesApplied = 0L

    private fun stampFile(ctx: Context) = File(ctx.filesDir, "shared_stamps.json")

    private fun loadStamps(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val o = JSONObject(stampFile(ctx).readText())
            o.optJSONObject("s")?.let { s -> for (k in s.keys()) { val a = s.getJSONArray(k); stamps[k] = a.getString(0) to a.getLong(1) } }
            movesApplied = o.optLong("m")
            o.optJSONArray("mv")?.let { a -> Store.sharedMoves = (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
        } catch (e: Exception) { }
    }

    private fun saveStamps(ctx: Context) {
        try {
            val s = JSONObject(); for ((k, v) in stamps) s.put(k, JSONArray().put(v.first).put(v.second))
            stampFile(ctx).writeText(JSONObject().put("s", s).put("m", movesApplied).put("mv", JSONArray(Store.sharedMoves)).toString())
        } catch (e: Exception) { }
    }

    private fun rel(root: File, path: String): String? = if (path.startsWith(root.path + "/")) path.substring(root.path.length + 1) else null

    private fun current(): Map<String, E> {
        val root = PlaylistFiles.root()
        val out = HashMap<String, E>()
        for (t in Library.allTracks) {
            val r = rel(root, t.path) ?: continue
            val b = if (t.path in Store.blockedTracks) 1 else if (t.path in Store.softBlockedTracks) 2 else 0
            val e = E(Store.trackArtists[t.path], Store.trackAlbums[t.path], Store.trackGenres[t.path], b, Store.playCounts[t.path] ?: 0, Store.trackCovers[t.path], t.path in Store.bookTracks)
            if (e.artist != null || e.album != null || e.genres != null || e.blocked != 0 || e.plays > 0 || e.cover != null || e.book || stamps.containsKey(r)) out[r] = e
        }
        return out
    }

    /**
     * Abgleichen: erst Neueres der anderen Geräte übernehmen, dann die eigene Datei schreiben.
     * true = hier hat sich etwas geändert (Bibliothek neu laden).
     */
    @Synchronized
    fun sync(ctx: Context): Boolean {
        if (Store.syncMode != 1) return false
        loadStamps(ctx)
        val root = PlaylistFiles.root()
        val dir = File(root, DIR)
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val changed = importOthers(ctx, root, dir)
        exportMine(ctx, dir)
        saveStamps(ctx)
        // Vorschläge: Hörverlauf und Klangprofile mit den anderen Geräten teilen (jedes Gerät ergänzt das andere)
        try { History.load(ctx); History.syncShared(root, Store.deviceId) } catch (e: Exception) { }
        try { SoundFeels.sync(ctx) } catch (e: Exception) { }
        // Schnitte und Lautstärke je Lied (eigene Datei „.cut“)
        try { Tags.init(ctx); Tags.syncShared() } catch (e: Exception) { }
        try { Genres.syncShared(ctx) } catch (e: Exception) { }
        val adj = try { AdjustShared.sync(ctx) } catch (e: Exception) { false }
        // Stille & Lautstärke: Messwerte mit dem PC teilen („.meas“)
        try { MeasShare.sync(ctx) } catch (e: Exception) { }
        // Interpret prüfen: Ergebnisse mit dem PC teilen („.idcheck“)
        try { IdentityCheck.syncShared(ctx) } catch (e: Exception) { }
        // Album prüfen: Entscheidungen („Getrennt lassen“, „Album behalten“) mit dem PC teilen
        try { AlbumOk.syncShared() } catch (e: Exception) { }
        // Hörbuch-Ordner mit dem PC teilen; geändert → Bibliothek neu filtern
        val books = try { BookFolders.syncShared() } catch (e: Exception) { false }
        // Geschmack (ausgeschlossen, „passt hier nicht rein“, Stimmungs-Einschätzung) mit dem PC teilen
        try { Taste.syncShared() } catch (e: Exception) { }
        return changed || adj || books
    }

    private fun importOthers(ctx: Context, root: File, dir: File): Boolean {
        val mine = Store.deviceId + ".json"
        val now = current()
        var changed = false
        var trackN = 0
        val artists = HashMap<String, String?>(); val albums = HashMap<String, String?>(); val genres = HashMap<String, List<String>?>()
        val block = ArrayList<String>(); val soft = ArrayList<String>(); val unblock = ArrayList<String>()
        val bookOn = ArrayList<String>(); val bookOff = ArrayList<String>()
        val moves = HashMap<String, String>()
        val merges = HashMap<String, String?>()
        val covers = HashMap<String, String?>()
        var newestMove = movesApplied
        val plDel = HashMap<String, Pair<String, Long>>()
        val books = ArrayList<JSONObject>()
        var strip: Pair<List<String>, Long>? = null
        for (f in dir.listFiles { x -> x.isFile && x.name.endsWith(".json") && x.name != mine && !x.name.contains("sync-conflict") }.orEmpty()) {
            val o = try { JSONObject(f.readText()) } catch (e: Exception) { continue }
            // Namen-Filter: die zuletzt geänderte Liste gilt (auch Löschungen)
            o.optJSONArray("strip")?.let { a -> val t = o.optLong("stripT", 0L); if (strip == null || t > strip!!.second) strip = List(a.length()) { a.optString(it) } to t }
            // Hörbücher: wo man am anderen Gerät aufgehört hat
            o.optJSONObject("books")?.let { books += it }
            // Löschmarken für Playlists (am anderen Gerät gelöscht)
            o.optJSONObject("plDel")?.let { j ->
                for (k in j.keys()) j.optJSONObject(k)?.let { x ->
                    val t = x.optLong("t"); if (t > (plDel[k]?.second ?: 0L)) plDel[k] = x.optString("n") to t
                }
            }
            // Umbenennungen/Verschiebungen am anderen Gerät: Pfade hier nachziehen (Playlists, Höranzahl …)
            o.optJSONArray("moves")?.let { a ->
                for (i in 0 until a.length()) {
                    val m = a.optJSONObject(i) ?: continue
                    val t = m.optLong("t"); if (t <= movesApplied) continue
                    // Duplikat gelöscht (am anderen Gerät): Zuordnungen aufs behaltene Lied übertragen statt Pfade umschreiben
                    if (m.optBoolean("merge")) merges[File(root, m.optString("from")).path] = m.optString("to").ifBlank { null }?.let { File(root, it).path }
                    else moves[File(root, m.optString("from")).path] = File(root, m.optString("to")).path
                    if (t > newestMove) newestMove = t
                }
            }
            val tr = o.optJSONObject("tracks") ?: continue
            for (r in tr.keys()) {
                val x = tr.optJSONObject(r) ?: continue
                val t = x.optLong("t")
                val mineStamp = stamps[r]?.second ?: 0L
                if (t <= mineStamp) continue
                val path = File(root, r).path
                val e = E(x.optString("a").takeIf { x.has("a") && !x.isNull("a") }, x.optString("al").takeIf { x.has("al") && !x.isNull("al") },
                    x.optJSONArray("g")?.let { g -> List(g.length()) { g.optString(it) } }, x.optInt("b"), 0,
                    x.optString("cv").takeIf { x.has("cv") && !x.isNull("cv") }, x.optBoolean("bk"))
                val cur = now[r]
                if (cur == null || cur.key() != e.key()) {
                    if (cur?.artist != e.artist) artists[path] = e.artist
                    if (cur?.album != e.album) albums[path] = e.album
                    if (cur?.genres != e.genres) genres[path] = e.genres
                    if ((cur?.blocked ?: 0) != e.blocked) when (e.blocked) { 1 -> block += path; 2 -> soft += path; else -> unblock += path }
                    if ((cur?.book ?: false) != e.book) (if (e.book) bookOn else bookOff) += path
                    // Cover vom anderen Gerät: Bild aus „.musikplayer/covers“ zu den eigenen Covers kopieren
                    if (cur?.cover != e.cover) covers[path] = e.cover?.let { n ->
                        val src = File(dir, "covers/$n"); val dst = File(File(ctx.filesDir, "trackcovers").apply { mkdirs() }, n)
                        try { if (!dst.isFile && src.isFile) src.copyTo(dst); if (dst.isFile) n else null } catch (ex: Exception) { null }
                    }
                    changed = true; trackN++
                }
                stamps[r] = e.key() to t
            }
        }
        PlaylistFiles.remoteDeleted = plDel
        BookMarks.load(ctx); BookMarks.importOthers(root, books)
        if (plDel.isNotEmpty() && PlaylistFiles.applyRemoteDeletions(ctx)) changed = true
        // übernommene Verschiebungen nicht selbst wieder melden (sonst hin und her)
        if (moves.isNotEmpty()) { Store.remapPaths(ctx, moves, record = false); changed = true }
        if (merges.isNotEmpty()) { Store.transferAssignments(ctx, merges); changed = true; AppLog.i("Duplikate", "Vom PC gelöscht: ${merges.size} – Zuordnungen aufs behaltene Lied übertragen") }
        movesApplied = newestMove
        for ((p, a) in artists) Store.setTrackArtist(ctx, p, a)
        for ((p, a) in albums) if (a == null) Store.setAlbum(ctx, listOf(p), null) else if (a.isEmpty()) Store.setNoAlbum(ctx, listOf(p), true) else Store.setAlbum(ctx, listOf(p), a)
        if (genres.isNotEmpty()) Store.setTrackGenres(ctx, genres)
        if (bookOn.isNotEmpty()) Store.markBooks(ctx, bookOn, true)
        if (bookOff.isNotEmpty()) Store.markBooks(ctx, bookOff, false)
        if (unblock.isNotEmpty()) Store.unblockTracks(ctx, unblock)
        if (block.isNotEmpty()) Store.blockTracks(ctx, block)
        if (soft.isNotEmpty()) Store.softBlockTracks(ctx, soft)
        for ((p, n) in covers) Store.setTrackCover(ctx, listOf(p), n)
        TransferLog.add("Lied-Angaben (Namen, Genres, Cover, Sperren)", trackN)
        TransferLog.add("Umbenannte/verschobene Dateien", moves.size)
        if (covers.isNotEmpty()) try { Art.invalidate() } catch (e: Exception) { }
        // Namen-Filter vom anderen Gerät: neuer geändert (oder hier noch keiner) → übernehmen und Namen neu berechnen
        strip?.let { (l, t) ->
            val list = l.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val adopt = t > Store.stripStamp || (Store.stripStamp == 0L && Store.stripStrings.isEmpty() && list.isNotEmpty())
            if (adopt && list != Store.stripStrings) {
                Store.setStripStrings(ctx, list, t); changed = true
                TransferLog.add("Namen-Filter (Wörter, die aus Namen entfernt werden)", 1)
            } else if (adopt && t > Store.stripStamp) Store.setStripStrings(ctx, list, t)
        }
        return changed
    }

    private fun exportMine(ctx: Context, dir: File) {
        val now = System.currentTimeMillis()
        val tracks = JSONObject()
        for ((r, e) in current()) {
            val prev = stamps[r]
            val t = if (prev != null && prev.first == e.key()) prev.second else now
            stamps[r] = e.key() to t
            // eigenes Cover für die anderen Geräte in den Sync-Ordner legen (einmal)
            e.cover?.let { n ->
                val dst = File(dir, "covers/$n")
                if (!dst.isFile) try { File(File(ctx.filesDir, "trackcovers"), n).takeIf { it.isFile }?.copyTo(dst.apply { parentFile?.mkdirs() }) } catch (ex: Exception) { }
            }
            tracks.put(r, JSONObject().put("a", e.artist ?: JSONObject.NULL).put("al", e.album ?: JSONObject.NULL)
                .put("g", e.genres?.let { JSONArray(it) } ?: JSONObject.NULL).put("b", e.blocked).put("p", e.plays)
                .put("cv", e.cover ?: JSONObject.NULL).put("bk", e.book).put("t", t))
        }
        // Für die Namensvorschläge am PC: eigene Streichwörter und selbst benannte Lieder (dort dann kein Vorschlag)
        val root = PlaylistFiles.root()
        val named = JSONArray(Store.userNamed.mapNotNull { rel(root, it) }.sorted())
        val text = JSONObject().put("device", Store.deviceId).put("name", "Smartphone").put("tracks", tracks).put("moves", JSONArray(Store.sharedMoves))
            .put("strip", JSONArray(Store.stripStrings)).put("stripT", Store.stripStamp).put("named", named).put("ids", checkedIds(root))
            .put("books", BookMarks.export(root))
            .put("plDel", JSONObject().also { j -> for ((k, v) in Store.plDeleted) j.put(k, JSONObject().put("n", v.first).put("t", v.second)) }).toString()
        if (text == lastWritten) return
        try {
            val f = File(dir, Store.deviceId + ".json")
            if (!f.isFile || f.readText() != text) f.writeText(text)
            lastWritten = text
        } catch (e: Exception) { }
    }

    /** Gegenprüfung des Interpreten (MusicBrainz) für den PC: Pfad → {a: Interpret, s: Sicherheit}. */
    private fun checkedIds(root: File): JSONObject {
        val o = JSONObject()
        for (t in Library.allTracks) {
            val r = IdentityCheck.of(t.path) ?: continue
            if (r.artist.isEmpty() || r.score < 60 || !r.key.startsWith("v2|")) continue
            val rp = rel(root, t.path) ?: continue
            o.put(rp, JSONObject().put("a", r.artist).put("s", r.score))
        }
        return o
    }
}
