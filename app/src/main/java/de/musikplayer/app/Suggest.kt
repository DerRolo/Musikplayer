package de.musikplayer.app

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Vorschläge („Danach ähnliche Musik“ und Songradio): Welche Lieder passen zu den letzten gehörten ([seeds])?
 *
 * Jedes Lied der Bibliothek bekommt Punkte aus mehreren Hinweisen – wie bei Streamingdiensten, nur mit deinen eigenen Daten:
 *  1. Genres gemeinsam – seltene Genres zählen mehr als Allerweltsgenres („Pop“).
 *  2. Schlagwörter gemeinsam (erweiterte Textsuche: Stimmung, Filmtitel, Szene …) – ebenfalls nach Seltenheit gewichtet.
 *  3. Deine Playlists: Lieder, die mit den Startliedern in denselben Playlists stehen, und Interpreten, die du mit ihnen zusammen sammelst.
 *  4. Dein Hörverhalten: was du in denselben Hör-Sitzungen gehört hast; oft gehörte Lieder und Favoriten etwas öfter.
 *  5. Gleicher Interpret – ein bisschen, damit es nicht eintönig wird (höchstens 2 je Interpret).
 * Abzüge: oft übersprungen, „gefällt mir nicht“, gerade erst gehört. Unter den besten ~60 wird gewichtet gelost,
 * damit nicht jedes Mal dasselbe kommt.
 */
object Suggest {
    /** Seltenheit: log(Anzahl Lieder / Lieder mit diesem Merkmal). */
    private fun idf(counts: Map<String, Int>, n: Int): Map<String, Double> = counts.mapValues { ln((n + 1.0) / (it.value + 1.0)) + 0.2 }

    fun pick(seeds: List<Track>, exclude: Set<Long>, n: Int, source: String): List<Track> {
        val t0 = System.currentTimeMillis()
        val all = Library.tracks
        if (all.isEmpty() || seeds.isEmpty()) return emptyList()
        val audiobook = Store.playlists.filter { it.audio }.flatMap { it.trackPaths }.toHashSet()
        val pool = all.filter { it.id !in exclude && it.path !in audiobook && it.durationMs in 30_000L..1_200_000L }
        if (pool.isEmpty()) return emptyList()

        // ---- Merkmale aller Lieder (einmal je Aufruf) ----
        val genresOf = HashMap<String, Set<String>>(all.size)
        val termsOf = HashMap<String, Set<String>>(all.size)
        val gCount = HashMap<String, Int>(); val tCount = HashMap<String, Int>()
        for (t in all) {
            val g = Genres.of(t).map { it.lowercase() }.toHashSet(); genresOf[t.path] = g; g.forEach { gCount.merge(it, 1, Int::plus) }
            val w = Tags.termsOf(t.artist, t.albumName); termsOf[t.path] = w; w.forEach { tCount.merge(it, 1, Int::plus) }
        }
        val gIdf = idf(gCount, all.size); val tIdf = idf(tCount, all.size)

        // ---- Startlieder: Profil (Genres, Schlagwörter, Interpreten) ----
        val seedPaths = seeds.map { it.path }.toHashSet()
        val seedG = HashMap<String, Double>(); val seedT = HashMap<String, Double>()
        seeds.forEachIndexed { i, s ->
            // jüngste Startlieder zählen etwas mehr
            val w = 0.6 + 0.4 * (i + 1) / seeds.size
            genresOf[s.path].orEmpty().forEach { seedG.merge(it, w, Double::plus) }
            termsOf[s.path].orEmpty().forEach { seedT.merge(it, w, Double::plus) }
        }
        val seedArtists = seeds.map { it.artist }.filter { it != UNKNOWN_ARTIST && it.isNotBlank() }.toHashSet()

        // ---- Deine Playlists: gleiche Liste = passt zusammen ----
        val pairTracks = HashMap<String, Int>()
        val pairArtists = HashMap<String, Double>()
        val artistOf = all.associate { it.path to it.artist }
        for (p in Store.playlists) {
            if (p.audio || p.trackPaths.size < 2) continue
            val paths = p.trackPaths
            val hits = paths.count { it in seedPaths }
            // Lieblingssongs ist eine Sammlung aller Richtungen: schwächer
            val weight = if (p.id == FAV_ID) 0.3 else 1.0
            if (hits > 0) paths.forEach { if (it !in seedPaths) pairTracks.merge(it, max(1, (hits * weight).toInt()), Int::plus) }
            val arts = paths.mapNotNull { artistOf[it] }.filter { it != UNKNOWN_ARTIST }.toHashSet()
            if (arts.any { it in seedArtists }) {
                // je kleiner die Playlist, desto aussagekräftiger
                val w = weight / sqrt(arts.size.toDouble())
                arts.forEach { if (it !in seedArtists) pairArtists.merge(it, w, Double::plus) }
            }
        }
        val maxPair = (pairTracks.values.maxOrNull() ?: 1).toDouble()
        val maxArt = pairArtists.values.maxOrNull() ?: 1.0

        // ---- Hörverhalten ----
        val co = History.coListened(seedPaths)
        val maxCo = (co.values.maxOrNull() ?: 1).toDouble()
        val skips = History.skipCounts()
        val justHeard = History.playedSince(3 * 3600_000L)
        val disliked = Store.autoDislike[source].orEmpty()
        val fav = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.toHashSet() ?: emptySet()
        val seedGNorm = seedG.values.sum().coerceAtLeast(1.0)
        val seedTNorm = seedT.values.sum().coerceAtLeast(1.0)

        val scored = pool.map { t ->
            val g = genresOf[t.path].orEmpty().sumOf { (seedG[it] ?: 0.0) * (gIdf[it] ?: 0.0) } / seedGNorm
            val w = termsOf[t.path].orEmpty().sumOf { (seedT[it] ?: 0.0) * (tIdf[it] ?: 0.0) } / seedTNorm
            var s = 4.0 * g + 3.0 * w
            s += 3.0 * ((pairTracks[t.path] ?: 0) / maxPair)
            s += 2.0 * ((pairArtists[t.artist] ?: 0.0) / maxArt)
            s += 2.5 * ((co[t.path] ?: 0) / maxCo)
            if (t.artist in seedArtists) s += 1.2
            if (t.path in fav) s += 0.5
            s += 0.25 * ln(1.0 + (Store.playCounts[t.path] ?: 0))
            val sk = skips[t.path] ?: 0
            if (sk > 0) s *= 1.0 / (1.0 + 0.6 * sk)
            if (t.path in disliked) s *= 0.15
            if (t.path in justHeard) s *= 0.2
            t to s
        }.sortedByDescending { it.second }

        // Unter den Besten losen (gewichtet), höchstens 2 je Interpret
        val top = scored.take(max(60, n * 4)).filter { it.second > 0.0 }.ifEmpty { scored.take(max(60, n * 4)) }
        val rnd = java.util.Random()
        val out = ArrayList<Track>()
        val perArtist = HashMap<String, Int>()
        val left = top.toMutableList()
        while (out.size < n && left.isNotEmpty()) {
            val idx = left.indices.maxByOrNull { (left[it].second + 0.3) * (0.55 + rnd.nextDouble()) } ?: break
            val t = left.removeAt(idx).first
            val c = perArtist[t.artist] ?: 0
            if (c >= 2 && t.artist != UNKNOWN_ARTIST) continue
            perArtist[t.artist] = c + 1
            out += t
        }
        AppLog.i("Vorschläge", "${out.size} für ${seeds.size} Startlieder (${source}) in ${System.currentTimeMillis() - t0} ms · bester Wert %.2f".format(scored.firstOrNull()?.second ?: 0.0))
        return out
    }
}
