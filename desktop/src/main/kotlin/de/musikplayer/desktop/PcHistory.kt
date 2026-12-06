package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Verlauf am PC (wie am Smartphone): zuletzt gehörte Listen (Playlists, Songradios, Interpreten-Radios) mit ihren Liedern
 * und die einzelnen Lieder (mit „übersprungen“). Bleibt über einen Neustart erhalten. Lieder werden über den Pfad gemerkt.
 */
object PcHistory {
    class Ctx(val ctx: String, val label: String, val kind: String, val rels: List<String>, val last: Long)
    class Play(val rel: String, val time: Long, val ctx: String, var skipped: Boolean)

    private val file = File(Prefs.dir, "history.json")
    private val ctxs = ArrayList<Ctx>()
    private val plays = ArrayList<Play>()
    var tick by mutableStateOf(0)
        private set

    init {
        try {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                o.optJSONArray("ctx")?.let { a -> for (i in 0 until a.length()) { val x = a.optJSONObject(i) ?: continue
                    val r = x.optJSONArray("r")?.let { ra -> List(ra.length()) { ra.optString(it) } }.orEmpty()
                    ctxs += Ctx(x.optString("c"), x.optString("l"), x.optString("k"), r, x.optLong("t")) } }
                o.optJSONArray("plays")?.let { a -> for (i in 0 until a.length()) { val x = a.optJSONArray(i) ?: continue
                    plays += Play(x.optString(0), x.optLong(1), x.optString(2), x.optInt(3) == 1) } }
            }
        } catch (e: Exception) { AppLog.w("Verlauf", "Verlauf ließ sich nicht lesen", e) }
    }

    private var saveQueued = false
    private val saver = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "HistorySave").apply { isDaemon = true } }
    private fun save() {
        synchronized(this) { if (saveQueued) return; saveQueued = true }
        saver.schedule({
            val text = synchronized(this) {
                saveQueued = false
                JSONObject()
                    .put("ctx", JSONArray().also { a -> ctxs.forEach { c -> a.put(JSONObject().put("c", c.ctx).put("l", c.label).put("k", c.kind).put("r", JSONArray(c.rels)).put("t", c.last)) } })
                    .put("plays", JSONArray().also { a -> plays.forEach { p -> a.put(JSONArray().put(p.rel).put(p.time).put(p.ctx).put(if (p.skipped) 1 else 0)) } })
                    .toString()
            }
            try { val tmp = File(file.path + ".tmp"); tmp.writeText(text); if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) } } catch (e: Exception) { }
        }, 1500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    fun kindOf(ctx: String): String? = when {
        ctx.startsWith("p:") -> "playlist"
        ctx.startsWith("radio:") -> "radio"
        ctx.startsWith("aradio:") -> "aradio"
        else -> null
    }

    /** Eine Liste wurde gestartet: nach vorn (Radios mit ihrer neuen Liederliste). */
    fun started(ctx: String, label: String, rels: List<String>) {
        val kind = kindOf(ctx) ?: return
        synchronized(this) {
            val old = ctxs.firstOrNull { it.ctx == ctx }
            ctxs.removeAll { it.ctx == ctx }
            val keep = if (kind == "playlist") old?.rels ?: emptyList() else rels.take(300)
            ctxs.add(0, Ctx(ctx, label, kind, keep, System.currentTimeMillis()))
            while (ctxs.size > 40) ctxs.removeAt(ctxs.lastIndex)
        }
        tick++; save()
    }

    /** Ein Lied beginnt. [userSkip] = das vorige wurde von Hand weitergeschaltet. */
    fun played(rel: String, ctx: String, userSkip: Boolean) {
        val now = System.currentTimeMillis()
        synchronized(this) {
            plays.lastOrNull()?.let { if (userSkip && now - it.time < 30_000) it.skipped = true }
            plays += Play(rel, now, ctx, false)
            while (plays.size > 4000) plays.removeAt(0)
            val i = ctxs.indexOfFirst { it.ctx == ctx }
            if (i >= 0) { val c = ctxs.removeAt(i); ctxs.add(0, Ctx(c.ctx, c.label, c.kind, c.rels, now)) }
        }
        tick++; save()
    }

    fun recent(): List<Ctx> = synchronized(this) { ctxs.toList() }
    fun ctx(ctx: String): Ctx? = synchronized(this) { ctxs.firstOrNull { it.ctx == ctx } }
    fun remove(ctx: String) { synchronized(this) { ctxs.removeAll { it.ctx == ctx } }; tick++; save() }
    fun lastOf(ctx: String): Long = synchronized(this) { ctxs.firstOrNull { it.ctx == ctx }?.last ?: 0L }

    fun recentRels(n: Int = 150): List<String> = synchronized(this) {
        val seen = HashSet<String>(); val out = ArrayList<String>()
        for (p in plays.asReversed()) { if (seen.add(p.rel)) out += p.rel; if (out.size >= n) break }
        out
    }

    fun playedSince(ms: Long): Set<String> = synchronized(this) {
        val from = System.currentTimeMillis() - ms
        plays.asReversed().takeWhile { it.time >= from }.map { it.rel }.toHashSet()
    }

    fun skipCounts(): Map<String, Int> = synchronized(this) { HashMap<String, Int>().also { m -> plays.filter { it.skipped }.forEach { m.merge(it.rel, 1, Int::plus) } } }

    /** In derselben Hör-Sitzung (ohne Pause über 30 Min.) wie [seeds] gehört – Pfad → Anzahl. */
    fun coListened(seeds: Set<String>): Map<String, Int> = synchronized(this) {
        val out = HashMap<String, Int>()
        var session = ArrayList<Play>()
        fun flush() { if (session.any { it.rel in seeds }) session.filter { !it.skipped && it.rel !in seeds }.forEach { out.merge(it.rel, 1, Int::plus) }; session = ArrayList() }
        var last = 0L
        for (p in plays) { if (p.time - last > 30 * 60_000L) flush(); session += p; last = p.time }
        flush()
        out
    }

    fun remap(from: String, to: String) {
        synchronized(this) {
            for (i in plays.indices) { val p = plays[i]; if (p.rel == from) plays[i] = Play(to, p.time, p.ctx, p.skipped) }
            for (i in ctxs.indices) { val c = ctxs[i]; if (from in c.rels) ctxs[i] = Ctx(c.ctx, c.label, c.kind, c.rels.map { if (it == from) to else it }, c.last) }
        }
        save()
    }
}

/**
 * Vorschläge am PC – gleiche Idee wie am Smartphone ([de.musikplayer.app.Suggest]): Punkte aus Genres und Schlagwörtern
 * (seltene zählen mehr), deinen Playlists (stehen zusammen, gleiche Interpreten), deinem Hörverhalten (gleiche Sitzung,
 * oft gehört, Favorit) und ein wenig gleicher Interpret; Abzüge für oft übersprungen, abgelehnt und gerade erst gehört.
 * Unter den Besten wird gewichtet gelost, höchstens 2 je Interpret.
 */
object PcSuggest {
    private fun idf(counts: Map<String, Int>, n: Int): Map<String, Double> = counts.mapValues { ln((n + 1.0) / (it.value + 1.0)) + 0.2 }

    fun pick(lib: RLibrary, seeds: List<RTrack>, exclude: Set<Long>, n: Int): List<Long> {
        val t0 = System.currentTimeMillis()
        val all = lib.tracks
        if (all.isEmpty() || seeds.isEmpty()) return emptyList()
        val audio = lib.playlists.filter { it.audio }.flatMap { it.trackIds }.toHashSet()
        val pool = all.filter { it.id !in exclude && it.id !in audio && it.durationMs in 30_000L..1_200_000L }
        if (pool.isEmpty()) return emptyList()

        val genresOf = HashMap<Long, Set<String>>(all.size); val termsOf = HashMap<Long, Set<String>>(all.size)
        val gCount = HashMap<String, Int>(); val tCount = HashMap<String, Int>()
        for (t in all) {
            val g = t.genres.map { it.lowercase() }.toHashSet(); genresOf[t.id] = g; g.forEach { gCount.merge(it, 1, Int::plus) }
            val w = PcTags.termsOf(t.artist, t.album); termsOf[t.id] = w; w.forEach { tCount.merge(it, 1, Int::plus) }
        }
        val gIdf = idf(gCount, all.size); val tIdf = idf(tCount, all.size)

        val seedIds = seeds.map { it.id }.toHashSet()
        val seedRels = seeds.map { it.rel }.toHashSet()
        val seedG = HashMap<String, Double>(); val seedT = HashMap<String, Double>()
        seeds.forEachIndexed { i, s ->
            val w = 0.6 + 0.4 * (i + 1) / seeds.size
            genresOf[s.id].orEmpty().forEach { seedG.merge(it, w, Double::plus) }
            termsOf[s.id].orEmpty().forEach { seedT.merge(it, w, Double::plus) }
        }
        val seedArtists = seeds.map { it.artist }.filter { it.isNotBlank() }.toHashSet()

        val pairTracks = HashMap<Long, Int>(); val pairArtists = HashMap<String, Double>()
        for (p in lib.playlists) {
            if (p.audio || p.trackIds.size < 2) continue
            val weight = if (p.favorites) 0.3 else 1.0
            val hits = p.trackIds.count { it in seedIds }
            if (hits > 0) p.trackIds.forEach { if (it !in seedIds) pairTracks.merge(it, max(1, (hits * weight).toInt()), Int::plus) }
            val arts = p.trackIds.mapNotNull { lib.byId[it]?.artist }.filter { it.isNotBlank() }.toHashSet()
            if (arts.any { it in seedArtists }) { val w = weight / sqrt(arts.size.toDouble()); arts.forEach { if (it !in seedArtists) pairArtists.merge(it, w, Double::plus) } }
        }
        val maxPair = (pairTracks.values.maxOrNull() ?: 1).toDouble()
        val maxArt = pairArtists.values.maxOrNull() ?: 1.0
        val co = PcHistory.coListened(seedRels); val maxCo = (co.values.maxOrNull() ?: 1).toDouble()
        val skips = PcHistory.skipCounts()
        val justHeard = PcHistory.playedSince(3 * 3600_000L)
        val gN = seedG.values.sum().coerceAtLeast(1.0); val tN = seedT.values.sum().coerceAtLeast(1.0)

        val scored = pool.map { t ->
            var s = 4.0 * genresOf[t.id].orEmpty().sumOf { (seedG[it] ?: 0.0) * (gIdf[it] ?: 0.0) } / gN +
                3.0 * termsOf[t.id].orEmpty().sumOf { (seedT[it] ?: 0.0) * (tIdf[it] ?: 0.0) } / tN
            s += 3.0 * ((pairTracks[t.id] ?: 0) / maxPair)
            s += 2.0 * ((pairArtists[t.artist] ?: 0.0) / maxArt)
            s += 2.5 * ((co[t.rel] ?: 0) / maxCo)
            if (t.artist in seedArtists) s += 1.2
            if (t.fav) s += 0.5
            s += 0.25 * ln(1.0 + t.plays)
            val sk = skips[t.rel] ?: 0
            if (sk > 0) s *= 1.0 / (1.0 + 0.6 * sk)
            if (t.rel in justHeard) s *= 0.2
            t to s
        }.sortedByDescending { it.second }
        val top = scored.take(max(60, n * 4)).filter { it.second > 0.0 }.ifEmpty { scored.take(max(60, n * 4)) }
        val rnd = java.util.Random()
        val out = ArrayList<Long>(); val perArtist = HashMap<String, Int>()
        val left = top.toMutableList()
        while (out.size < n && left.isNotEmpty()) {
            val idx = left.indices.maxByOrNull { (left[it].second + 0.3) * (0.55 + rnd.nextDouble()) } ?: break
            val t = left.removeAt(idx).first
            val c = perArtist[t.artist] ?: 0
            if (c >= 2 && t.artist.isNotBlank()) continue
            perArtist[t.artist] = c + 1
            out += t.id
        }
        AppLog.i("Vorschläge", "${out.size} für ${seeds.size} Startlieder in ${System.currentTimeMillis() - t0} ms")
        return out
    }
}
