package de.musikplayer.app

import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.ln

/**
 * „Danach ähnliche Musik“ (wie Autoplay bei Spotify): Ist die Liste fast zu Ende (Wiederholen aus, kein Jam,
 * kein „Nur dieses Lied“), hängt der Wiedergabe-Dienst rechtzeitig ~10 passende Lieder an – damit es lückenlos weitergeht.
 * Passend = gleiche Genres wie die letzten Lieder, dazu Interpret, Favoriten und wie oft gehört; Zufall gegen Eintönigkeit.
 * Läuft im Dienst, also auch bei geschlossener App und wenn die Musik am PC spielt.
 */
object Autoplay {
    const val CTX = "auto"
    private const val BATCH = 10
    /** Zuletzt von Autoplay angehängte Lieder: nicht gleich wieder vorschlagen. */
    private val recent = ArrayDeque<String>()
    /** Schon für dieses Lied an dieser Stelle angehängt? (verhindert Schleifen, wenn nur wenig passt) */
    private var lastKey = ""

    fun isAuto(m: MediaItem?): Boolean = m?.mediaMetadata?.extras?.getBoolean("auto") == true

    fun attach(ctx: Context, player: ExoPlayer) {
        val app = ctx.applicationContext
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { reshuffleBeforeWrap(player); check(app, player) }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = check(app, player)
            // Wiederholen an: angehängte Vorschläge sofort wieder weg – sonst liefen sie mit in der Schleife
            override fun onRepeatModeChanged(repeatMode: Int) { if (repeatMode != Player.REPEAT_MODE_OFF) strip(player) else check(app, player) }
        })
    }

    /** Vorschläge hinter dem laufenden Lied entfernen (Wiederholen bzw. „Nur dieses Lied“ eingeschaltet). */
    fun strip(p: Player) {
        val cur = p.currentMediaItemIndex
        if (cur < 0) return
        for (i in p.mediaItemCount - 1 downTo cur + 1) if (isAuto(p.getMediaItemAt(i))) p.removeMediaItem(i)
        lastKey = ""
    }

    /**
     * „Liste wiederholen“ mit Zufall: Beim letzten Lied wird der Rest neu gemischt, damit die nächste Runde
     * eine neue Reihenfolge hat – und nicht mit dem Lied beginnt, das gerade lief.
     */
    private fun reshuffleBeforeWrap(p: Player) {
        if (p.repeatMode != Player.REPEAT_MODE_ALL) return
        val cur = p.currentMediaItemIndex
        val n = p.mediaItemCount
        if (cur != n - 1 || n < 3) return
        val curItem = p.currentMediaItem ?: return
        if (!Store.modeOf(modeKeyOf(contextOf(curItem))).first) return
        val head = (0 until cur).map { p.getMediaItemAt(it) }.shuffled().toMutableList()
        // gleiches Lied nicht direkt hintereinander
        if (head.size > 1 && head[0].mediaId.substringAfterLast(':') == curItem.mediaId.substringAfterLast(':')) {
            val j = head.indexOfFirst { it.mediaId.substringAfterLast(':') != curItem.mediaId.substringAfterLast(':') }
            if (j > 0) { val t = head[0]; head[0] = head[j]; head[j] = t }
        }
        p.replaceMediaItems(0, cur, head)
    }

    /** Wie viele Lieder kommen nach dem aktuellen noch (in der echten Reihenfolge, auch bei Zufall)? Höchstens [max]. */
    private fun remaining(p: Player, max: Int): Int {
        val tl = p.currentTimeline
        if (tl.isEmpty) return 0
        var i = p.currentMediaItemIndex
        var n = 0
        while (n < max) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            n++
        }
        return n
    }

    private fun check(app: Context, p: ExoPlayer) {
        if (!Store.autoplay || p.repeatMode != Player.REPEAT_MODE_OFF || PlayOnce.on || Jam.active) return
        val cur = p.currentMediaItem ?: return
        // nur für Lieder aus der eigenen Bibliothek (nicht für von außen geöffnete Dateien)
        if (!cur.mediaId.startsWith("t:")) return
        // Hörprobe in „Stille & Lautstärke“: nur die Liste, keine Vorschläge
        if (cur.mediaId.startsWith("t:adj:")) return
        if (remaining(p, 2) >= 2) return
        val key = cur.mediaId + "#" + p.currentMediaItemIndex + "#" + p.mediaItemCount
        if (key == lastKey) return
        lastKey = key
        val seeds = (maxOf(0, p.currentMediaItemIndex - 4)..p.currentMediaItemIndex).mapNotNull { Library.trackOf(p.getMediaItemAt(it)) }
        if (seeds.isEmpty()) return
        // Herkunft der Vorschläge (die Playlist/Liste, die gerade zu Ende geht); nach Hörbüchern keine Vorschläge
        val source = contextOf(cur) ?: "all"
        if (source.startsWith("p:") && Store.playlists.any { it.id == source.substring(2) && it.audio }) return
        val inQueue = HashSet<Long>()
        for (i in 0 until p.mediaItemCount) p.getMediaItemAt(i).mediaId.substringAfterLast(':').toLongOrNull()?.let { inQueue += it }
        val picks = pick(seeds, inQueue, source = source)
        if (picks.isEmpty()) return
        picks.forEach { recent.addLast(it.path); if (recent.size > 300) recent.removeFirst() }
        p.addMediaItems(picks.map { t ->
            val m = Library.mediaItem(t, CTX)
            val b = Bundle(m.mediaMetadata.extras ?: Bundle()).apply { putBoolean("auto", true); putString("from", source) }
            m.buildUpon().setMediaMetadata(m.mediaMetadata.buildUpon().setExtras(b).build()).build()
        })
    }

    /** Auswahl: Punkte für gemeinsame Genres, Interpret, Favorit, Beliebtheit; dann gewichteter Zufall, höchstens 2 je Interpret. */
    fun pick(seeds: List<Track>, exclude: Set<Long>, n: Int = BATCH, source: String = "all"): List<Track> {
        // „Gefällt mir nicht“ nach dieser Liste: deutlich seltener, aber nicht nie
        val disliked = Store.autoDislike[source].orEmpty()
        val seedGenres = HashMap<String, Int>()
        seeds.forEach { s -> Genres.of(s).forEach { g -> seedGenres.merge(g.lowercase(), 1, Int::plus) } }
        val seedArtists = seeds.map { it.artist }.toSet()
        val audiobook = Store.playlists.filter { it.audio }.flatMap { it.trackPaths }.toHashSet()
        val fav = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.toHashSet() ?: emptySet()
        val recentSet = recent.toHashSet()
        val rnd = java.util.Random()
        val scored = Library.tracks.asSequence()
            .filter { it.id !in exclude && it.path !in audiobook && it.path !in recentSet && it.durationMs in 30_000L..1_200_000L }
            .map { t ->
                val g = Genres.of(t).sumOf { seedGenres[it.lowercase()] ?: 0 }
                var score = g * 3.0
                if (t.artist in seedArtists && t.artist != UNKNOWN_ARTIST) score += 1.5
                if (t.path in fav) score += 1.0
                score += 0.3 * ln(1.0 + (Store.playCounts[t.path] ?: 0))
                if (t.path in disliked) score *= 0.15
                t to score
            }
            // ohne passendes Genre nur, wenn sonst zu wenig da ist
            .toList()
        val good = scored.filter { it.second >= 3.0 }.ifEmpty { scored }
        val out = ArrayList<Track>()
        val perArtist = HashMap<String, Int>()
        val pool = good.toMutableList()
        while (out.size < n && pool.isNotEmpty()) {
            // gewichteter Zufall: bessere Treffer öfter, aber nicht immer dieselben
            val weights = pool.map { (it.second + 0.5) * (0.5 + rnd.nextDouble()) }
            val idx = weights.indices.maxByOrNull { weights[it] } ?: break
            val t = pool.removeAt(idx).first
            val c = perArtist[t.artist] ?: 0
            if (c >= 2) continue
            perArtist[t.artist] = c + 1
            out += t
        }
        return out
    }
}
