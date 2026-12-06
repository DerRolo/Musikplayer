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
        ctxs.filter { !it.ctx.startsWith("p:") || Store.playlists.any { p -> p.id == it.ctx.substring(2) } }.map {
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
    fun lastOfPlaylist(id: String): Long = synchronized(this) { ctxs.firstOrNull { it.ctx == "p:$id" }?.last ?: 0L }

    /** Für die Vorschläge: in den letzten [ms] gehörte Lieder. */
    fun playedSince(ms: Long): Set<String> = synchronized(this) {
        val from = System.currentTimeMillis() - ms
        plays.asReversed().takeWhile { it.time >= from }.map { it.path }.toHashSet()
    }

    /** Für die Vorschläge: wie oft ein Lied übersprungen wurde (Pfad → Anzahl). */
    fun skipCounts(): Map<String, Int> = synchronized(this) {
        val m = HashMap<String, Int>(); plays.filter { it.skipped }.forEach { m.merge(it.path, 1, Int::plus) }; m
    }

    /**
     * Für die Vorschläge: Lieder, die du in derselben Hör-Sitzung (ohne Pause über 30 Min.) wie [seeds] gehört hast – Pfad → Anzahl.
     * So lernt die App, was du gern zusammen hörst.
     */
    fun coListened(seeds: Set<String>): Map<String, Int> = synchronized(this) {
        val out = HashMap<String, Int>()
        var session = ArrayList<Play>()
        fun flush() {
            if (session.any { it.path in seeds }) session.filter { !it.skipped && it.path !in seeds }.forEach { out.merge(it.path, 1, Int::plus) }
            session = ArrayList()
        }
        var last = 0L
        for (p in plays) {
            if (p.time - last > 30 * 60_000L) flush()
            session += p; last = p.time
        }
        flush()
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
