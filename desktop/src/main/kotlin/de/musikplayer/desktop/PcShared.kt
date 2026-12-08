package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Gemeinsame App-Daten im Sync-Ordner („.musikplayer/<Geräte-Id>.json“) – Gegenstück zu SharedData am Handy.
 * Der PC schreibt nur seine eigene Datei, liest die des Handys; pro Lied gilt, was zuletzt geändert wurde.
 * Dadurch hat der PC Interpret-/Album-Zuordnungen, Genres, gesperrte Lieder, Cover und die Höranzahl auch ohne Handy,
 * und was am PC bearbeitet wird, kommt per Syncthing aufs Handy.
 */
object PcShared {
    class E(val artist: String?, val album: String?, val genres: List<String>?, val blocked: Int, val cover: String?, val t: Long, val plays: Int = 0, val more: List<String>? = null,
            /** von Hand als Hörbuch markiert (statt Musik) – unabhängig vom Sperren */
            val book: Boolean = false) {
        fun toJson(): JSONObject = JSONObject().put("a", artist ?: JSONObject.NULL).put("al", album ?: JSONObject.NULL)
            .put("g", genres?.let { JSONArray(it) } ?: JSONObject.NULL).put("b", blocked).put("cv", cover ?: JSONObject.NULL).put("p", plays).put("t", t).put("al2", more?.let { JSONArray(it) } ?: JSONObject.NULL)
            .put("bk", book)
        fun copy(artist: String? = this.artist, album: String? = this.album, genres: List<String>? = this.genres, blocked: Int = this.blocked, cover: String? = this.cover, more: List<String>? = this.more, book: Boolean = this.book) =
            E(artist, album, genres, blocked, cover, System.currentTimeMillis(), plays, more, book)
        companion object {
            fun from(x: JSONObject) = E(
                x.optString("a").takeIf { x.has("a") && !x.isNull("a") }, x.optString("al").takeIf { x.has("al") && !x.isNull("al") },
                x.optJSONArray("g")?.let { g -> List(g.length()) { g.optString(it) } }, x.optInt("b"),
                x.optString("cv").takeIf { x.has("cv") && !x.isNull("cv") }, x.optLong("t"), x.optInt("p"),
                x.optJSONArray("al2")?.let { a -> List(a.length()) { a.optString(it) } }, x.optBoolean("bk")
            )
        }
    }

    /** Geändert → Bibliothek neu aufbauen. */
    var tick by mutableStateOf(0)
        private set

    private val own = HashMap<String, E>()
    private val others = HashMap<String, E>()

    /** Namen-Filter (Texte, die aus Namen entfernt werden) – geteilt mit dem Smartphone, die zuletzt geänderte Liste gilt. */
    @Volatile var strip: List<String> = emptyList()
        private set
    @Volatile private var stripT = 0L

    /** Namen-Filter am PC ändern (wird gespeichert und geteilt; das Smartphone übernimmt die neuere Liste). */
    @Synchronized
    fun setStrip(list: List<String>) {
        strip = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        stripT = System.currentTimeMillis()
        writeOwn()
        tick++
    }
    /** Am Smartphone selbst benannte Lieder (Pfade, klein geschrieben) – dafür gibt es keinen Namensvorschlag. */
    @Volatile private var named: Set<String> = emptySet()
    fun userNamed(rel: String): Boolean = rel.lowercase() in named

    /** Gegenprüfung des Interpreten vom Smartphone (MusicBrainz): Pfad (klein) → (Interpret, Sicherheit). */
    @Volatile private var checked: Map<String, Pair<String, Int>> = emptyMap()
    fun checkedArtist(rel: String): Pair<String, Int>? = checked[rel.lowercase()]
        ?: PcIdentityCheck.of(rel)?.takeIf { it.artist.isNotBlank() && !it.rejected && it.key.startsWith("v2|") }?.let { it.artist to it.score }

    /** Ändert sich, sobald irgendwo ein Interpret anders gesetzt ist (Namensvorschläge neu berechnen). */
    @Synchronized fun artistsKey(): Int = own.entries.sumOf { (k, e) -> (k + e.artist).hashCode() } + others.entries.sumOf { (k, e) -> (k + e.artist).hashCode() }
    private val moves = ArrayList<JSONObject>()
    private var movesApplied = 0L

    /** Löschmarken für Playlists: hier gelöscht (own) und auf anderen Geräten (others) – Kennung → Name, Zeitpunkt. */
    private val ownDel = HashMap<String, Pair<String, Long>>()
    @Volatile private var othersDel: Map<String, Pair<String, Long>> = emptyMap()

    /** Playlist hier gelöscht: Marke setzen, damit sie auf dem Smartphone auch verschwindet und nicht zurückkommt. */
    @Synchronized
    fun markPlaylistDeleted(id: String, name: String) {
        val now = System.currentTimeMillis()
        ownDel[id] = name to now
        val keep = now - 180L * 24 * 3600 * 1000
        ownDel.entries.removeIf { it.value.second < keep }
        writeOwn()
    }

    /** Wann wurde diese Playlist gelöscht (hier oder anderswo)? Mit Kennung genau, sonst über den Namen. null = nie. */
    @Synchronized
    fun playlistDeletedAt(markId: String?, name: String): Long? {
        val all = ownDel.entries + othersDel.entries
        return if (markId != null) all.filter { it.key == markId }.maxOfOrNull { it.value.second }
        else all.filter { it.value.first.equals(name, ignoreCase = true) }.maxOfOrNull { it.value.second }
    }

    @Synchronized
    fun clearPlaylistDeleted(id: String) { if (ownDel.remove(id) != null) writeOwn() }

    /** Hörbuch-Stand hat sich geändert: eigene Datei neu schreiben (höchstens alle 20 s, damit Syncthing nicht ständig überträgt). */
    @Volatile private var booksWritten = 0L
    fun booksChanged() {
        val now = System.currentTimeMillis()
        if (now - booksWritten < 20_000) return
        booksWritten = now
        synchronized(this) { writeOwn() }
    }

    private fun readDel(o: JSONObject, into: MutableMap<String, Pair<String, Long>>) {
        o.optJSONObject("plDel")?.let { j ->
            for (k in j.keys()) j.optJSONObject(k)?.let { x -> val t = x.optLong("t"); if (t > (into[k]?.second ?: 0L)) into[k] = x.optString("n") to t }
        }
    }
    private var loadedFor: String? = null

    fun dir(): File? = PcLibrary.dir?.let { File(it, ".musikplayer") }
    private fun ownFile(): File? = dir()?.let { File(it, Prefs.pcId + ".json") }
    fun coverFile(name: String): File? = dir()?.let { File(File(it, "covers"), name) }

    /** Alles neu lesen (Start, alle 30 s, nach Sync). */
    @Synchronized
    fun reload() {
        try { AdjShared.reload() } catch (e: Exception) { }
        // Vorschläge: Hörverlauf und Klangprofile mit dem Smartphone teilen
        try { PcHistory.syncShared() } catch (e: Exception) { }
        try { PcSoundFeels.sync() } catch (e: Exception) { }
        try { PcTags.syncShared() } catch (e: Exception) { }
        try { PcGenres.syncShared() } catch (e: Exception) { }
        val d = dir() ?: return
        if (loadedFor != d.path) {
            own.clear(); moves.clear(); ownDel.clear(); loadedFor = d.path
            try {
                ownFile()?.takeIf { it.isFile }?.let { f ->
                    val o = JSONObject(f.readText())
                    o.optJSONObject("tracks")?.let { tr -> for (k in tr.keys()) own[k] = E.from(tr.getJSONObject(k)) }
                    o.optJSONArray("moves")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { moves += it } }
                    movesApplied = o.optLong("movesApplied")
                    o.optJSONArray("strip")?.let { a -> strip = List(a.length()) { a.optString(it) }; stripT = o.optLong("stripT", 0L) }
                    readDel(o, ownDel)
                }
            } catch (e: Exception) { }
        }
        val fresh = HashMap<String, E>()
        var newestMove = movesApplied
        val remap = HashMap<String, String>()
        var newStrip: Pair<List<String>, Long>? = null
        val newNamed = HashSet<String>()
        val newChecked = HashMap<String, Pair<String, Int>>()
        val newDel = HashMap<String, Pair<String, Long>>()
        val books = ArrayList<JSONObject>()
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".json") && x.name != Prefs.pcId + ".json" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val o = try { JSONObject(f.readText()) } catch (e: Exception) { continue }
            readDel(o, newDel)
            o.optJSONObject("books")?.let { books += it }
            // Namen-Filter: die zuletzt geänderte Liste (auch Löschungen)
            o.optJSONArray("strip")?.let { a -> val t = o.optLong("stripT", 0L); if (newStrip == null || t > newStrip!!.second) newStrip = List(a.length()) { a.optString(it) } to t }
            o.optJSONArray("named")?.let { a -> for (i in 0 until a.length()) newNamed += a.optString(i).lowercase() }
            o.optJSONObject("ids")?.let { m -> for (k in m.keys()) m.optJSONObject(k)?.let { x -> newChecked[k.lowercase()] = x.optString("a") to x.optInt("s") } }
            o.optJSONObject("tracks")?.let { tr ->
                for (k in tr.keys()) { val e = E.from(tr.getJSONObject(k)); val cur = fresh[k.lowercase()]; if (cur == null || e.t > cur.t) fresh[k.lowercase()] = e }
            }
            o.optJSONArray("moves")?.let { a ->
                for (i in 0 until a.length()) { val m = a.optJSONObject(i) ?: continue; val t = m.optLong("t")
                    if (t > movesApplied) { if (!m.optBoolean("merge")) remap[m.optString("from")] = m.optString("to"); if (t > newestMove) newestMove = t } }
            }
        }
        // Umbenennungen am Handy: eigene Angaben und Höranzahl mitnehmen
        if (remap.isNotEmpty()) {
            for ((a, b) in remap) { own.remove(a)?.let { own[b] = it }; LocalPlays.rekey(a, b); PcMoves.moved(a, b) }
            movesApplied = newestMove
            writeOwn()
        }
        val coversBefore = others.values.map { it.cover }.hashCode()
        if (others.isNotEmpty()) TransferLog.add("Lied-Angaben (Namen, Genres, Cover, Sperren)", fresh.count { (k, e) -> others[k]?.t != e.t })
        TransferLog.add("Umbenannte/verschobene Dateien", remap.size)
        others.clear(); others.putAll(fresh)
        newStrip?.let { (l, t) ->
            val list = l.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val adopt = t > stripT || (stripT == 0L && strip.isEmpty() && list.isNotEmpty())
            if (adopt) {
                if (list != strip) TransferLog.add("Namen-Filter (Wörter, die aus Namen entfernt werden)", 1)
                strip = list; stripT = t; writeOwn()
            }
        }
        named = newNamed
        checked = newChecked
        othersDel = newDel
        PcBooks.importOthers(books)
        if (others.values.map { it.cover }.hashCode() != coversBefore) Local.coverGen++
        tick++
    }

    /** Was für dieses Lied gilt: das zuletzt Geänderte von PC und Handy. */
    @Synchronized
    fun of(rel: String): E? {
        val a = own[rel]; val b = others[rel.lowercase()]
        return when { a == null -> b; b == null -> a; a.t >= b.t -> a; else -> b }
    }

    /** Höranzahl laut Handy (zuletzt gemeldet). */
    @Synchronized
    fun phonePlays(rel: String): Int = others[rel.lowercase()]?.plays ?: 0

    /** Am PC ändern (wird sofort gespeichert und per Syncthing verteilt). */
    @Synchronized
    fun set(rels: Collection<String>, change: (E) -> E) {
        for (r in rels) { val cur = of(r) ?: E(null, null, null, 0, null, 0L); own[r] = change(cur) }
        writeOwn()
        tick++
    }

    /** Duplikat gelöscht: dem Smartphone sagen, dass Playlists/Lieblingssongs/Höranzahl aufs behaltene Lied übergehen ([toRel] null = Eintrag entfernen). */
    @Synchronized
    fun recordMerge(fromRel: String, toRel: String?) {
        moves += JSONObject().put("from", fromRel).put("to", toRel ?: "").put("merge", true).put("t", System.currentTimeMillis())
        while (moves.size > 500) moves.removeAt(0)
        own.remove(fromRel)
        writeOwn()
    }

    @Synchronized
    fun recordMove(fromRel: String, toRel: String) {
        moves += JSONObject().put("from", fromRel).put("to", toRel).put("t", System.currentTimeMillis())
        // groß genug für „alle übernehmen“ im Aufräumen (sonst fielen alte Verschiebungen raus, bevor das Handy sie liest)
        while (moves.size > 5000) moves.removeAt(0)
        own.remove(fromRel)?.let { own[toRel] = it }
        writeOwn()
    }

    private fun writeOwn() {
        val f = ownFile() ?: return
        try {
            f.parentFile.mkdirs()
            val tr = JSONObject(); for ((k, v) in own) tr.put(k, v.toJson())
            f.writeText(JSONObject().put("device", Prefs.pcId).put("name", Prefs.pcName).put("tracks", tr).put("moves", JSONArray(moves))
                .put("movesApplied", movesApplied).put("books", PcBooks.export())
                .put("strip", JSONArray(strip)).put("stripT", stripT)
                .put("plDel", JSONObject().also { j -> for ((k, v) in ownDel) j.put(k, JSONObject().put("n", v.first).put("t", v.second)) }).toString())
        } catch (e: Exception) { }
    }
}
