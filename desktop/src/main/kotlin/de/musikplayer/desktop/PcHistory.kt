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
        // Alben, Interpreten, Genres (gleiche Kennungen wie am Smartphone) – für die Startseite
        ctx.startsWith("album:") -> "album"
        ctx.startsWith("a:") -> "artist"
        ctx.startsWith("g:") -> "genre"
        // Rolo-AI-Mixe und Mixe für heute (vom Musikplayer erzeugt)
        ctx.startsWith("rolo:") || ctx.startsWith("day:") -> "mix"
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

    /** Ein Lied beginnt. [userSkip] = das vorige wurde von Hand weitergeschaltet; [auto] = es ist ein Vorschlag. */
    fun played(rel: String, ctx: String, userSkip: Boolean, auto: Boolean = false) {
        val now = System.currentTimeMillis()
        synchronized(this) {
            plays.lastOrNull()?.let { if (userSkip && now - it.time < 30_000) it.skipped = true }
            plays += Play(rel, now, if (auto) AUTO else ctx, false)
            while (plays.size > 4000) plays.removeAt(0)
            val i = ctxs.indexOfFirst { it.ctx == ctx }
            if (i >= 0) { val c = ctxs.removeAt(i); ctxs.add(0, Ctx(c.ctx, c.label, c.kind, c.rels, now)) }
        }
        tick++; save()
    }

    fun recent(): List<Ctx> = synchronized(this) {
        // eigene Liste plus „Zuletzt gehört“ der anderen Geräte (Playlist, Album, Interpret, Genre) – die neuere Zeit zählt
        val merged = ArrayList<Ctx>(ctxs)
        for (o in otherCtxs.values.flatten()) {
            val i = merged.indexOfFirst { it.ctx == o.ctx }
            if (i < 0) merged += o
            else if (merged[i].last < o.last) { val m = merged[i]; merged[i] = Ctx(m.ctx, m.label, m.kind, m.rels, o.last) }
        }
        merged.sortByDescending { it.last }
        merged
    }
    fun ctx(ctx: String): Ctx? = synchronized(this) { ctxs.firstOrNull { it.ctx == ctx } }
    fun remove(ctx: String) { synchronized(this) { ctxs.removeAll { it.ctx == ctx } }; tick++; save() }
    fun lastOf(ctx: String): Long = synchronized(this) {
        maxOf(ctxs.firstOrNull { it.ctx == ctx }?.last ?: 0L, otherCtxs.values.flatten().filter { it.ctx == ctx }.maxOfOrNull { it.last } ?: 0L)
    }
    @Volatile private var otherCtxs: Map<String, List<Ctx>> = emptyMap()
    private val otherCtxStamps = HashMap<String, Long>()
    private var exportedCtxSig = ""
    private val SHARED_KINDS = setOf("playlist", "album", "artist", "genre")

    fun recentRels(n: Int = 150): List<String> = synchronized(this) {
        val seen = HashSet<String>(); val out = ArrayList<String>()
        for (p in plays.asReversed()) { if (seen.add(p.rel)) out += p.rel; if (out.size >= n) break }
        out
    }

    // ---------- Hörverhalten des Smartphones (über den Sync-Ordner) ----------

    /** Kennzeichen für Vorschläge im Verlauf (wie am Smartphone). */
    const val AUTO = "auto"
    @Volatile private var others: Map<String, List<Play>> = emptyMap()
    private val otherStamps = HashMap<String, Long>()
    private var exportedSig = ""
    private var exportedAt = 0L
    private fun allLists(): List<List<Play>> = listOf<List<Play>>(plays) + others.values

    /**
     * Beim Abgleich: Hörverlauf der anderen Geräte lesen („.musikplayer/hist/<Gerät>.txt“) und den eigenen dort ablegen –
     * so lernen die Vorschläge hier auch von dem, was am Smartphone lief, und umgekehrt.
     */
    fun syncShared() {
        val dir = PcShared.dir()?.let { File(it, "hist") } ?: return
        try {
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") && f.name != Prefs.pcId + ".txt" && !f.name.contains("sync-conflict") }.orEmpty()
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
                        list += Play(p[0], p[1].toLongOrNull() ?: return@forEachLine, if (flag and 2 != 0) AUTO else "", flag and 1 != 0)
                    }
                }
                next[f.name] = list; otherStamps[f.name] = f.lastModified(); n += list.size
            }
            others = next
            if (n > 0) TransferLog.add("Hörverlauf vom Smartphone", n)
        } catch (e: Exception) { }
        // „Zuletzt gehört“ (Listen) austauschen: lesen …
        try {
            val cf = dir.listFiles { f -> f.isFile && f.name.endsWith(".ctx") && f.name != Prefs.pcId + ".ctx" && !f.name.contains("sync-conflict") }.orEmpty()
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
                val f = File(dir, Prefs.pcId + ".ctx"); val tmp = File(dir, f.name + ".tmp")
                tmp.bufferedWriter().use { w ->
                    w.write("C1\n")
                    for (c in mine) w.write(c.ctx.replace('\t', ' ') + "\t" + c.label.replace('\t', ' ').replace('\n', ' ') + "\t" + c.kind + "\t" + c.last + "\n")
                }
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
                exportedCtxSig = sig
            }
        } catch (e: Exception) { }
        try {
            val snapshot = synchronized(this) { plays.toList() }
            val sig = "${snapshot.size}:${snapshot.lastOrNull()?.time}:${snapshot.count { it.skipped }}"
            if (sig == exportedSig || System.currentTimeMillis() - exportedAt < 120_000) return
            dir.mkdirs()
            val f = File(dir, Prefs.pcId + ".txt"); val tmp = File(dir, f.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write("H1\n")
                for (p in snapshot) {
                    val flag = (if (p.skipped) 1 else 0) or (if (p.ctx == AUTO) 2 else 0)
                    w.write(p.rel + "\t" + p.time + "\t" + flag + "\n")
                }
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            exportedSig = sig; exportedAt = System.currentTimeMillis()
        } catch (e: Exception) { }
    }

    fun playedSince(ms: Long): Set<String> = synchronized(this) {
        val from = System.currentTimeMillis() - ms
        allLists().flatMap { l -> l.asReversed().takeWhile { it.time >= from }.map { it.rel } }.toHashSet()
    }

    fun skipCounts(): Map<String, Int> = synchronized(this) {
        HashMap<String, Int>().also { m -> allLists().forEach { l -> l.filter { it.skipped }.forEach { m.merge(it.rel, 1, Int::plus) } } }
    }

    /** Vorschläge, die nicht übersprungen wurden (Pfad → wie oft, alle Geräte; zuletzt gehörte zuerst). */
    fun likedSuggestions(): Map<String, Int> = synchronized(this) {
        val m = LinkedHashMap<String, Int>()
        allLists().flatMap { l -> l.filter { it.ctx == AUTO && !it.skipped } }.sortedByDescending { it.time }.forEach { m.merge(it.rel, 1, Int::plus) }
        m
    }

    /** In derselben Hör-Sitzung (ohne Pause über 30 Min.) wie [seeds] gehört – Pfad → Anzahl (alle Geräte). */
    fun coListened(seeds: Set<String>): Map<String, Int> = synchronized(this) {
        val out = HashMap<String, Int>()
        for (list in allLists()) {
            var session = ArrayList<Play>()
            fun flush() { if (session.any { it.rel in seeds }) session.filter { !it.skipped && it.rel !in seeds }.forEach { out.merge(it.rel, 1, Int::plus) }; session = ArrayList() }
            var last = 0L
            for (p in list) { if (p.time - last > 30 * 60_000L) flush(); session += p; last = p.time }
            flush()
        }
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
 * Dazu Klang ([SoundFeel]: Tempo, Energie, Helligkeit, Takt), gepasste Vorschläge als Geschmack und passende Übergänge.
 * Unter den Besten wird gewichtet gelost, höchstens 2 je Interpret. Hörverlauf und Klangprofile kommen von beiden Geräten.
 */
object PcSuggest {
    /** Angezeigte Empfehlungen je Playlist („p:<id>“, Lied-IDs) – dieselben laufen nach dem Ende weiter. */
    val recs = androidx.compose.runtime.mutableStateMapOf<String, List<Long>>()

    private const val LIKED_W = 0.35

    private fun idf(counts: Map<String, Int>, n: Int): Map<String, Double> = counts.mapValues { ln((n + 1.0) / (it.value + 1.0)) + 0.2 }

    private class Feat(val key: Int, val at: Long, val genresOf: Map<Long, Set<String>>, val termsOf: Map<Long, Set<String>>, val gIdf: Map<String, Double>, val tIdf: Map<String, Double>)
    @Volatile private var featCache: Feat? = null
    /** Genres/Schlagwörter aller Lieder – einmal gerechnet und höchstens 10 Minuten gemerkt (vorher bei jedem Mix neu). */
    private fun features(all: List<RTrack>): Feat {
        val key = System.identityHashCode(all) * 31 + all.size
        featCache?.takeIf { it.key == key && System.currentTimeMillis() - it.at < 600_000 }?.let { return it }
        val genresOf = HashMap<Long, Set<String>>(all.size); val termsOf = HashMap<Long, Set<String>>(all.size)
        val gCount = HashMap<String, Int>(); val tCount = HashMap<String, Int>()
        for (t in all) {
            val g = t.genres.map { it.lowercase() }.toHashSet(); genresOf[t.id] = g; g.forEach { gCount.merge(it, 1, Int::plus) }
            val w = PcTags.termsOf(t.artist, t.album); termsOf[t.id] = w; w.forEach { tCount.merge(it, 1, Int::plus) }
        }
        return Feat(key, System.currentTimeMillis(), genresOf, termsOf, idf(gCount, all.size), idf(tCount, all.size)).also { featCache = it }
    }

    fun pick(lib: RLibrary, seeds: List<RTrack>, exclude: Set<Long>, n: Int): List<Long> {
        val t0 = System.currentTimeMillis()
        val all = lib.tracks
        if (all.isEmpty() || seeds.isEmpty()) return emptyList()
        val audio = lib.playlists.filter { it.audio }.flatMap { it.trackIds }.toHashSet()
        val free = all.filter { it.id !in exclude && it.id !in audio && it.durationMs in 30_000L..1_200_000L }
        val feat = features(all)
        val genresOf = feat.genresOf; val termsOf = feat.termsOf; val gIdf = feat.gIdf; val tIdf = feat.tIdf
        val pool = free.filterNot { Season.blocked(it.title, it.album, genresOf[it.id].orEmpty(), termsOf[it.id].orEmpty()) }
        if (pool.isEmpty()) return emptyList()

        val seedIds = seeds.map { it.id }.toHashSet()
        val seedRels = seeds.map { it.rel }.toHashSet()
        val seedG = HashMap<String, Double>(); val seedT = HashMap<String, Double>()
        seeds.forEachIndexed { i, s ->
            val w = 0.6 + 0.4 * (i + 1) / seeds.size
            genresOf[s.id].orEmpty().forEach { seedG.merge(it, w, Double::plus) }
            termsOf[s.id].orEmpty().forEach { seedT.merge(it, w, Double::plus) }
        }
        val seedArtists = seeds.map { it.artist }.filter { it.isNotBlank() }.toHashSet()

        // gepasste Vorschläge (nicht übersprungen): schwach mit ins Profil
        val liked = PcHistory.likedSuggestions()
        val byRel = all.associateBy { it.rel }
        val likedTracks = liked.keys.asSequence().filter { it !in seedRels }.mapNotNull { byRel[it] }.take(15).toList()
        for (l in likedTracks) {
            genresOf[l.id].orEmpty().forEach { seedG.merge(it, LIKED_W, Double::plus) }
            termsOf[l.id].orEmpty().forEach { seedT.merge(it, LIKED_W, Double::plus) }
        }
        // Klang der Startlieder (jüngste mehr) und der gepassten Vorschläge
        fun feelOf(t: RTrack): SoundFeel.Feel? = PcSoundFeels.of(t.rel, t.size)
        val seedFeels = ArrayList<Pair<SoundFeel.Feel, Double>>()
        seeds.forEachIndexed { i, s -> feelOf(s)?.let { seedFeels += it to (0.6 + 0.4 * (i + 1) / seeds.size) } }
        likedTracks.forEach { l -> feelOf(l)?.let { seedFeels += it to LIKED_W } }
        val seedFeelW = seedFeels.sumOf { it.second }
        fun sound(t: RTrack): Double? {
            if (seedFeels.isEmpty()) return null
            val f = feelOf(t) ?: return null
            return seedFeels.sumOf { (sf, w) -> w * SoundFeel.similarity(sf, f) } / seedFeelW
        }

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
            sound(t)?.let { snd -> s += 4.0 * (snd - 0.55) }
            liked[t.rel]?.let { s += 0.6 * ln(1.0 + it) }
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
        var prev: RTrack = seeds.last()
        while (out.size < n && left.isNotEmpty()) {
            // Übergang: das nächste Lied soll zum vorigen passen
            val prevFeel = feelOf(prev)
            val idx = left.indices.maxByOrNull { k ->
                val tr = prevFeel?.let { pf -> feelOf(left[k].first)?.let { SoundFeel.similarity(pf, it) } } ?: 0.5
                (left[k].second + 0.3) * (0.55 + rnd.nextDouble()) * (0.5 + tr)
            } ?: break
            val t = left.removeAt(idx).first
            val c = perArtist[t.artist] ?: 0
            if (c >= 2 && t.artist.isNotBlank()) continue
            perArtist[t.artist] = c + 1
            out += t.id
            prev = t
        }
        AppLog.i("Vorschläge", "${out.size} für ${seeds.size} Startlieder in ${System.currentTimeMillis() - t0} ms")
        return out
    }
}
