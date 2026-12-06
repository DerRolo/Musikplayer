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
    class E(val artist: String?, val album: String?, val genres: List<String>?, val blocked: Int, val cover: String?, val t: Long, val plays: Int = 0, val more: List<String>? = null) {
        fun toJson(): JSONObject = JSONObject().put("a", artist ?: JSONObject.NULL).put("al", album ?: JSONObject.NULL)
            .put("g", genres?.let { JSONArray(it) } ?: JSONObject.NULL).put("b", blocked).put("cv", cover ?: JSONObject.NULL).put("p", plays).put("t", t).put("al2", more?.let { JSONArray(it) } ?: JSONObject.NULL)
        fun copy(artist: String? = this.artist, album: String? = this.album, genres: List<String>? = this.genres, blocked: Int = this.blocked, cover: String? = this.cover, more: List<String>? = this.more) =
            E(artist, album, genres, blocked, cover, System.currentTimeMillis(), plays, more)
        companion object {
            fun from(x: JSONObject) = E(
                x.optString("a").takeIf { x.has("a") && !x.isNull("a") }, x.optString("al").takeIf { x.has("al") && !x.isNull("al") },
                x.optJSONArray("g")?.let { g -> List(g.length()) { g.optString(it) } }, x.optInt("b"),
                x.optString("cv").takeIf { x.has("cv") && !x.isNull("cv") }, x.optLong("t"), x.optInt("p"),
                x.optJSONArray("al2")?.let { a -> List(a.length()) { a.optString(it) } }
            )
        }
    }

    /** Geändert → Bibliothek neu aufbauen. */
    var tick by mutableStateOf(0)
        private set

    private val own = HashMap<String, E>()
    private val others = HashMap<String, E>()

    /** Eigene Streichwörter des Smartphones (für die Namensvorschläge am PC). */
    @Volatile var strip: List<String> = emptyList()
        private set
    /** Am Smartphone selbst benannte Lieder (Pfade, klein geschrieben) – dafür gibt es keinen Namensvorschlag. */
    @Volatile private var named: Set<String> = emptySet()
    fun userNamed(rel: String): Boolean = rel.lowercase() in named

    /** Gegenprüfung des Interpreten vom Smartphone (MusicBrainz): Pfad (klein) → (Interpret, Sicherheit). */
    @Volatile private var checked: Map<String, Pair<String, Int>> = emptyMap()
    fun checkedArtist(rel: String): Pair<String, Int>? = checked[rel.lowercase()]

    /** Ändert sich, sobald irgendwo ein Interpret anders gesetzt ist (Namensvorschläge neu berechnen). */
    @Synchronized fun artistsKey(): Int = own.entries.sumOf { (k, e) -> (k + e.artist).hashCode() } + others.entries.sumOf { (k, e) -> (k + e.artist).hashCode() }
    private val moves = ArrayList<JSONObject>()
    private var movesApplied = 0L
    private var loadedFor: String? = null

    fun dir(): File? = PcLibrary.dir?.let { File(it, ".musikplayer") }
    private fun ownFile(): File? = dir()?.let { File(it, Prefs.pcId + ".json") }
    fun coverFile(name: String): File? = dir()?.let { File(File(it, "covers"), name) }

    /** Alles neu lesen (Start, alle 30 s, nach Sync). */
    @Synchronized
    fun reload() {
        try { AdjShared.reload() } catch (e: Exception) { }
        try { PcTags.syncShared() } catch (e: Exception) { }
        try { PcGenres.syncShared() } catch (e: Exception) { }
        val d = dir() ?: return
        if (loadedFor != d.path) {
            own.clear(); moves.clear(); loadedFor = d.path
            try {
                ownFile()?.takeIf { it.isFile }?.let { f ->
                    val o = JSONObject(f.readText())
                    o.optJSONObject("tracks")?.let { tr -> for (k in tr.keys()) own[k] = E.from(tr.getJSONObject(k)) }
                    o.optJSONArray("moves")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { moves += it } }
                    movesApplied = o.optLong("movesApplied")
                }
            } catch (e: Exception) { }
        }
        val fresh = HashMap<String, E>()
        var newestMove = movesApplied
        val remap = HashMap<String, String>()
        var newStrip: List<String>? = null
        val newNamed = HashSet<String>()
        val newChecked = HashMap<String, Pair<String, Int>>()
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".json") && x.name != Prefs.pcId + ".json" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val o = try { JSONObject(f.readText()) } catch (e: Exception) { continue }
            o.optJSONArray("strip")?.let { a -> newStrip = (newStrip.orEmpty() + List(a.length()) { a.optString(it) }).distinct() }
            o.optJSONArray("named")?.let { a -> for (i in 0 until a.length()) newNamed += a.optString(i).lowercase() }
            o.optJSONObject("ids")?.let { m -> for (k in m.keys()) m.optJSONObject(k)?.let { x -> newChecked[k.lowercase()] = x.optString("a") to x.optInt("s") } }
            o.optJSONObject("tracks")?.let { tr ->
                for (k in tr.keys()) { val e = E.from(tr.getJSONObject(k)); val cur = fresh[k.lowercase()]; if (cur == null || e.t > cur.t) fresh[k.lowercase()] = e }
            }
            o.optJSONArray("moves")?.let { a ->
                for (i in 0 until a.length()) { val m = a.optJSONObject(i) ?: continue; val t = m.optLong("t")
                    if (t > movesApplied) { remap[m.optString("from")] = m.optString("to"); if (t > newestMove) newestMove = t } }
            }
        }
        // Umbenennungen am Handy: eigene Angaben und Höranzahl mitnehmen
        if (remap.isNotEmpty()) {
            for ((a, b) in remap) { own.remove(a)?.let { own[b] = it }; LocalPlays.rekey(a, b) }
            movesApplied = newestMove
            writeOwn()
        }
        val coversBefore = others.values.map { it.cover }.hashCode()
        if (others.isNotEmpty()) TransferLog.add("Lied-Angaben (Namen, Genres, Cover, Sperren)", fresh.count { (k, e) -> others[k]?.t != e.t })
        TransferLog.add("Umbenannte/verschobene Dateien", remap.size)
        others.clear(); others.putAll(fresh)
        newStrip?.let { strip = it }
        named = newNamed
        checked = newChecked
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

    @Synchronized
    fun recordMove(fromRel: String, toRel: String) {
        moves += JSONObject().put("from", fromRel).put("to", toRel).put("t", System.currentTimeMillis())
        while (moves.size > 500) moves.removeAt(0)
        own.remove(fromRel)?.let { own[toRel] = it }
        writeOwn()
    }

    private fun writeOwn() {
        val f = ownFile() ?: return
        try {
            f.parentFile.mkdirs()
            val tr = JSONObject(); for ((k, v) in own) tr.put(k, v.toJson())
            f.writeText(JSONObject().put("device", Prefs.pcId).put("name", Prefs.pcName).put("tracks", tr).put("moves", JSONArray(moves))
                .put("movesApplied", movesApplied).toString())
        } catch (e: Exception) { }
    }
}
