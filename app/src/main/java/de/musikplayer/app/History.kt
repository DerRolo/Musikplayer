package de.musikplayer.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Verlauf: was zuletzt gehört wurde – Listen (Playlists, Songradios, Alben, Interpreten, Genres) mit ihren Liedern
 * und die einzelnen Lieder (mit „übersprungen“). Bleibt über einen Neustart erhalten.
 * Dient dem Bereich „Zuletzt gehört“, der Sortierung „Zuletzt gehört“ und den Vorschlägen (Hörverhalten).
 */
object History {
    /** Eine gehörte Liste. [paths] = die Lieder, wie sie gestartet wurden (beim Songradio die erzeugte Liste). */
    class Ctx(val ctx: String, val label: String, val kind: String, val paths: List<String>, val last: Long)
    /** Ein gehörtes Lied; [skipped] = nach weniger als 30 s weitergeschaltet. */
    class Play(val path: String, val time: Long, val ctx: String, var skipped: Boolean)

    private const val MAX_CTX = 40
    private const val MAX_PLAYS = 4000
    private const val MAX_PATHS = 300

    private val ctxs = ArrayList<Ctx>()
    private val plays = ArrayList<Play>()
    private var file: File? = null
    @Volatile private var loaded = false

    /** Ändert sich bei jeder Änderung (für die Anzeige). */
    var tick by mutableIntStateOf(0)
        private set

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.applicationContext.filesDir, "history.json"); file = f
        try {
            if (!f.isFile) return
            val o = JSONObject(f.readText())
            o.optJSONArray("ctx")?.let { a ->
                for (i in 0 until a.length()) { val x = a.optJSONObject(i) ?: continue
                    val p = x.optJSONArray("p")?.let { pa -> List(pa.length()) { pa.optString(it) } }.orEmpty()
                    ctxs += Ctx(x.optString("c"), x.optString("l"), x.optString("k"), p, x.optLong("t")) }
            }
            o.optJSONArray("plays")?.let { a ->
                for (i in 0 until a.length()) { val x = a.optJSONArray(i) ?: continue
                    plays += Play(x.optString(0), x.optLong(1), x.optString(2), x.optInt(3) == 1) }
            }
        } catch (e: Exception) { AppLog.w("Verlauf", "Verlauf ließ sich nicht lesen", e) }
    }

    private var saveQueued = false
    private val saver = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "HistorySave").apply { isDaemon = true } }

    /** Gebündelt im Hintergrund speichern. */
    private fun save() {
        synchronized(this) { if (saveQueued) return; saveQueued = true }
        saver.schedule({
            val text = synchronized(this) {
                saveQueued = false
                JSONObject()
                    .put("ctx", JSONArray().also { a -> ctxs.forEach { c -> a.put(JSONObject().put("c", c.ctx).put("l", c.label).put("k", c.kind).put("p", JSONArray(c.paths)).put("t", c.last)) } })
                    .put("plays", JSONArray().also { a -> plays.forEach { p -> a.put(JSONArray().put(p.path).put(p.time).put(p.ctx).put(if (p.skipped) 1 else 0)) } })
                    .toString()
            }
            try { file?.let { f -> val tmp = File(f.path + ".tmp"); tmp.writeText(text); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } } } catch (e: Exception) { }
        }, 1500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    /** Art einer Liste (für Symbol und Verhalten), null = nicht im Verlauf (Bibliothek, Ordner, Hörproben …). */
    fun kindOf(ctx: String): String? = when {
        ctx.startsWith("p:") -> "playlist"
        ctx.startsWith("radio:") -> "radio"
        ctx.startsWith("aradio:") -> "aradio"
        ctx.startsWith("album:") -> "album"
        ctx.startsWith("a:") -> "artist"
        ctx.startsWith("g:") -> "genre"
        else -> null
    }

    private fun labelOf(ctx: String): String = when {
        ctx.startsWith("p:") -> Store.playlists.firstOrNull { it.id == ctx.substring(2) }?.name ?: "Playlist"
        ctx.startsWith("radio:") -> "Songradio · " + (Library.tracks.firstOrNull { it.id == ctx.substring(6).toLongOrNull() }?.title ?: "")
        ctx.startsWith("aradio:") -> "Interpreten-Radio · " + ctx.substring(7)
        ctx.startsWith("album:") -> ctx.substringAfterLast(':')
        ctx.startsWith("a:") -> ctx.substring(2)
        ctx.startsWith("g:") -> ctx.substring(2)
        else -> ctx
    }

    /** Eine Liste wurde gestartet: nach vorn im Verlauf (gleiche Liste nur einmal; Songradio mit seiner neuen Liederliste). */
    fun started(ctx: String, tracks: List<Track>, label: String? = null) {
        val kind = kindOf(ctx) ?: return
        synchronized(this) {
            val old = ctxs.firstOrNull { it.ctx == ctx }
            ctxs.removeAll { it.ctx == ctx }
            // Playlists, Alben, Interpreten: Lieder kommen immer frisch aus der Bibliothek; Radios behalten ihre erzeugte Liste
            val paths = if (kind == "radio" || kind == "aradio") tracks.map { it.path }.take(MAX_PATHS) else old?.paths ?: emptyList()
            ctxs.add(0, Ctx(ctx, label ?: labelOf(ctx), kind, paths, System.currentTimeMillis()))
            while (ctxs.size > MAX_CTX) ctxs.removeAt(ctxs.lastIndex)
        }
        tick++; save()
    }

    /** Ein Lied hat zu spielen begonnen. [userSkip] = das vorige wurde von Hand weitergeschaltet. */
    fun played(path: String, ctx: String, userSkip: Boolean) {
        val now = System.currentTimeMillis()
        synchronized(this) {
            // das vorige Lied: nach weniger als 30 s von Hand weiter = übersprungen
            plays.lastOrNull()?.let { if (userSkip && now - it.time < 30_000) it.skipped = true }
            plays += Play(path, now, ctx, false)
            while (plays.size > MAX_PLAYS) plays.removeAt(0)
            // die Liste, aus der es kommt, rückt nach vorn (auch wenn sie nicht neu gestartet wurde)
            val i = ctxs.indexOfFirst { it.ctx == ctx }
            if (i > 0) { val c = ctxs.removeAt(i); ctxs.add(0, Ctx(c.ctx, c.label, c.kind, c.paths, now)) }
            else if (i == 0) { val c = ctxs[0]; ctxs[0] = Ctx(c.ctx, c.label, c.kind, c.paths, now) }
        }
        tick++; save()
    }

    /** Zuletzt gehörte Listen (neueste zuerst). Gelöschte Playlists fallen weg. */
    fun recent(): List<Ctx> = synchronized(this) {
        // Eigene Liste plus das, was auf den anderen Geräten zuletzt gehört wurde (Playlist, Album, Interpret, Genre) – die jeweils neuere Zeit zählt
        val merged = ArrayList<Ctx>(ctxs)
        for (o in otherCtxs.values.flatten()) {
            val i = merged.indexOfFirst { it.ctx == o.ctx }
            if (i < 0) merged += o
            else if (merged[i].last < o.last) { val m = merged[i]; merged[i] = Ctx(m.ctx, m.label, m.kind, m.paths, o.last) }
        }
        merged.sortByDescending { it.last }
        merged.filter { !it.ctx.startsWith("p:") || Store.playlists.any { p -> p.id == it.ctx.substring(2) } }.map {
            // Playlist umbenannt: aktueller Name
            if (it.kind == "playlist") Ctx(it.ctx, labelOf(it.ctx), it.kind, it.paths, it.last) else it
        }
    }

    fun ctx(ctx: String): Ctx? = synchronized(this) { ctxs.firstOrNull { it.ctx == ctx } }

    /** Zuletzt gehörte Lieder (neueste zuerst, jedes nur einmal). */
    fun recentTracks(n: Int = 100): List<Pair<String, Long>> = synchronized(this) {
        val seen = HashSet<String>(); val out = ArrayList<Pair<String, Long>>()
        for (p in plays.asReversed()) { if (seen.add(p.path)) out += p.path to p.time; if (out.size >= n) break }
        out
    }

    /** Wann eine Playlist zuletzt lief (0 = nie) – für „Zuletzt gehört“. */
    fun lastOfPlaylist(id: String): Long = synchronized(this) {
        maxOf(ctxs.firstOrNull { it.ctx == "p:$id" }?.last ?: 0L, otherCtxs.values.flatten().filter { it.ctx == "p:$id" }.maxOfOrNull { it.last } ?: 0L)
    }

    // ---------- Hörverhalten der anderen Geräte (über den Sync-Ordner) ----------

    /** Gehörtes auf den anderen Geräten (PC …): Datei → Lieder. Fließt in die Vorschläge ein, nicht in „Zuletzt gehört“. */
    @Volatile private var others: Map<String, List<Play>> = emptyMap()
    private val otherStamps = HashMap<String, Long>()
    private var exportedSig = ""
    private var exportedAt = 0L
    /** „Zuletzt gehört“ der anderen Geräte (Datei „<Gerät>.ctx“): nur Listen, die hier aus der Bibliothek auffindbar sind. */
    @Volatile private var otherCtxs: Map<String, List<Ctx>> = emptyMap()
    private val otherCtxStamps = HashMap<String, Long>()
    private var exportedCtxSig = ""
    private val SHARED_KINDS = setOf("playlist", "album", "artist", "genre")

    /** Eigenes und das der anderen Geräte – für die Vorschläge. */
    private fun allLists(): List<List<Play>> = listOf<List<Play>>(plays) + others.values

    /**
     * Beim Abgleich: Hörverlauf der anderen Geräte lesen („.musikplayer/hist/<Gerät>.txt“) und den eigenen dort ablegen.
     * So kennt das Smartphone, was am PC gehört wurde, und umgekehrt – die Vorschläge lernen von beiden.
     */
    fun syncShared(root: File, deviceId: String) {
        val dir = File(root, ".musikplayer/hist")
        // lesen (nur geänderte Dateien)
        try {
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") && f.name != "$deviceId.txt" && !f.name.contains("sync-conflict") }.orEmpty()
            val next = HashMap(others)
            next.keys.retainAll(files.map { it.name }.toSet())
            var n = 0
            for (f in files) {
                if (otherStamps[f.name] == f.lastModified() && next.containsKey(f.name)) continue
                val list = ArrayList<Play>()
                f.bufferedReader().use { r ->
                    if (r.readLine() != "H1") return@use
                    r.forEachLine { l ->
                        val p = l.split('\t'); if (p.size < 3) return@forEachLine
                        val flag = p[2].toIntOrNull() ?: 0
                        list += Play(File(root, p[0]).path, p[1].toLongOrNull() ?: return@forEachLine, if (flag and 2 != 0) Autoplay.CTX else "", flag and 1 != 0)
                    }
                }
                next[f.name] = list; otherStamps[f.name] = f.lastModified(); n += list.size
            }
            others = next
            if (n > 0) TransferLog.add("Hörverlauf vom anderen Gerät", n)
        } catch (e: Exception) { }
        // „Zuletzt gehört“ (Listen) mit den anderen Geräten austauschen: lesen …
        try {
            val cf = dir.listFiles { f -> f.isFile && f.name.endsWith(".ctx") && f.name != "$deviceId.ctx" && !f.name.contains("sync-conflict") }.orEmpty()
            val next = HashMap(otherCtxs)
            next.keys.retainAll(cf.map { it.name }.toSet())
            var changed = otherCtxs.keys != next.keys
            for (f in cf) {
                if (otherCtxStamps[f.name] == f.lastModified() && next.containsKey(f.name)) continue
                val list = ArrayList<Ctx>()
                f.bufferedReader().use { r ->
                    if (r.readLine() != "C1") return@use
                    r.forEachLine { l ->
                        val p = l.split('\t'); if (p.size < 4) return@forEachLine
                        if (p[2] in SHARED_KINDS) list += Ctx(p[0], p[1], p[2], emptyList(), p[3].toLongOrNull() ?: return@forEachLine)
                    }
                }
                next[f.name] = list; otherCtxStamps[f.name] = f.lastModified(); changed = true
            }
            if (changed) { otherCtxs = next; tick++ }
        } catch (e: Exception) { }
        // … und die eigenen ablegen (nur bei Änderung)
        try {
            val mine = synchronized(this) { ctxs.filter { it.kind in SHARED_KINDS }.take(20) }
            val sig = mine.joinToString("|") { it.ctx + "@" + it.last }
            if (sig != exportedCtxSig) {
                dir.mkdirs()
                val f = File(dir, "$deviceId.ctx"); val tmp = File(dir, f.name + ".tmp")
                tmp.bufferedWriter().use { w ->
                    w.write("C1\n")
                    for (c in mine) w.write(c.ctx.replace('\t', ' ') + "\t" + c.label.replace('\t', ' ').replace('\n', ' ') + "\t" + c.kind + "\t" + c.last + "\n")
                }
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
                exportedCtxSig = sig
            }
        } catch (e: Exception) { }
        // schreiben (wenn sich etwas geändert hat, höchstens alle 2 Minuten)
        try {
            val pre = root.path + "/"
            val snapshot = synchronized(this) { plays.toList() }
            val sig = "${snapshot.size}:${snapshot.lastOrNull()?.time}:${snapshot.count { it.skipped }}"
            if (sig == exportedSig || System.currentTimeMillis() - exportedAt < 120_000) return
            dir.mkdirs()
            val f = File(dir, "$deviceId.txt"); val tmp = File(dir, f.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write("H1\n")
                for (p in snapshot) {
                    if (!p.path.startsWith(pre)) continue
                    val flag = (if (p.skipped) 1 else 0) or (if (p.ctx == Autoplay.CTX) 2 else 0)
                    w.write(p.path.substring(pre.length) + "\t" + p.time + "\t" + flag + "\n")
                }
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            exportedSig = sig; exportedAt = System.currentTimeMillis()
        } catch (e: Exception) { }
    }

    /** Für die Vorschläge: in den letzten [ms] gehörte Lieder (alle Geräte). */
    fun playedSince(ms: Long): Set<String> = synchronized(this) {
        val from = System.currentTimeMillis() - ms
        allLists().flatMap { l -> l.asReversed().takeWhile { it.time >= from }.map { it.path } }.toHashSet()
    }

    /** Für die Vorschläge: wie oft ein Lied übersprungen wurde (Pfad → Anzahl, alle Geräte). */
    fun skipCounts(): Map<String, Int> = synchronized(this) {
        val m = HashMap<String, Int>(); allLists().forEach { l -> l.filter { it.skipped }.forEach { m.merge(it.path, 1, Int::plus) } }; m
    }

    /**
     * Für die Vorschläge: Vorschläge, die du nicht übersprungen hast (Pfad → wie oft, alle Geräte) – sie haben gepasst.
     * [recent] = die zuletzt so gehörten zuerst (für das Geschmacksprofil).
     */
    fun likedSuggestions(): Map<String, Int> = synchronized(this) {
        val m = LinkedHashMap<String, Int>()
        allLists().flatMap { l -> l.filter { it.ctx == Autoplay.CTX && !it.skipped } }.sortedByDescending { it.time }
            .forEach { m.merge(it.path, 1, Int::plus) }
        m
    }

    /**
     * Für die Vorschläge: Lieder, die du in derselben Hör-Sitzung (ohne Pause über 30 Min.) wie [seeds] gehört hast – Pfad → Anzahl.
     * So lernt die App, was du gern zusammen hörst – auch aus dem, was am PC lief.
     */
    fun coListened(seeds: Set<String>): Map<String, Int> = synchronized(this) {
        val out = HashMap<String, Int>()
        for (list in allLists()) {
            var session = ArrayList<Play>()
            fun flush() {
                if (session.any { it.path in seeds }) session.filter { !it.skipped && it.path !in seeds }.forEach { out.merge(it.path, 1, Int::plus) }
                session = ArrayList()
            }
            var last = 0L
            for (p in list) {
                if (p.time - last > 30 * 60_000L) flush()
                session += p; last = p.time
            }
            flush()
        }
        out
    }

    /** Umbenannte/verschobene Dateien nachziehen. */
    fun remap(map: Map<String, String>) {
        if (map.isEmpty()) return
        synchronized(this) {
            for (i in plays.indices) { val p = plays[i]; map[p.path]?.let { n -> plays[i] = Play(n, p.time, p.ctx, p.skipped) } }
            for (i in ctxs.indices) { val c = ctxs[i]; if (c.paths.any { it in map }) ctxs[i] = Ctx(c.ctx, c.label, c.kind, c.paths.map { map[it] ?: it }, c.last) }
        }
        tick++; save()
    }

    /** Eintrag aus dem Verlauf entfernen. */
    fun remove(ctx: String) { synchronized(this) { ctxs.removeAll { it.ctx == ctx } }; tick++; save() }
}
