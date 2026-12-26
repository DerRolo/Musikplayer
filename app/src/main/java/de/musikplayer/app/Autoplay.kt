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

    /** Angezeigte Empfehlungen je Playlist („p:<id>“): dieselbe Liste, die nach dem Ende weiterläuft. Nur bis zum App-Ende. */
    val recs = androidx.compose.runtime.mutableStateMapOf<String, List<Track>>()

    /** Empfehlungen erzeugen bzw. neu laden; die bisher gezeigten kommen dabei nicht gleich wieder. */
    fun loadRecs(source: String, list: List<Track>) {
        val old = recs[source].orEmpty()
        val new = try { pick(list.shuffled().take(25), (list + old).map { it.id }.toSet(), source = source) } catch (e: Exception) { emptyList() }
        if (new.isNotEmpty()) recs[source] = new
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
        val last = (maxOf(0, p.currentMediaItemIndex - 4)..p.currentMediaItemIndex).mapNotNull { Library.trackOf(p.getMediaItemAt(it)) }
        if (last.isEmpty()) return
        // Herkunft der Vorschläge (die Playlist/Liste, die gerade zu Ende geht); nach Hörbüchern keine Vorschläge
        val source = contextOf(cur) ?: "all"
        if (source.startsWith("p:") && Store.playlists.any { it.id == source.substring(2) && it.audio }) return
        // Die ganze Liste prägt den Geschmack mit (nicht nur die letzten 5 Lieder): bis zu 20 weitere aus der Warteschlange davor
        val earlier = (0 until maxOf(0, p.currentMediaItemIndex - 4)).map { p.getMediaItemAt(it) }.filter { !isAuto(it) }
            .shuffled().take(20).mapNotNull { Library.trackOf(it) }
        val seeds = (earlier + last).distinctBy { it.path }
        val inQueue = HashSet<Long>()
        for (i in 0 until p.mediaItemCount) p.getMediaItemAt(i).mediaId.substringAfterLast(':').toLongOrNull()?.let { inQueue += it }
        // Auswählen im Hintergrund (bei 5.000 Liedern ein Moment Rechnen) – die Wiedergabe soll dabei nicht stocken
        val keyNow = key
        Thread {
            // erst die angezeigten Empfehlungen in ihrer Reihenfolge, danach neue
            val shown = try { Suggest.stillOk(recs[source].orEmpty().filter { it.id !in inQueue }, source) } catch (e: Exception) { emptyList() }
            val picks = shown.ifEmpty { try { pick(seeds, inQueue, source = source) } catch (e: Exception) { AppLog.w("Vorschläge", "Auswahl fehlgeschlagen", e); emptyList() } }
            if (source.startsWith("p:") && picks.isNotEmpty()) recs.getOrPut(source) { picks }
            if (picks.isEmpty()) return@Thread
            main.post {
                // inzwischen Wiederholen an, Liste gewechselt o. Ä.: nichts anhängen
                if (lastKey != keyNow || p.repeatMode != Player.REPEAT_MODE_OFF || !Store.autoplay) return@post
                synchronized(recent) { picks.forEach { recent.addLast(it.path); if (recent.size > 300) recent.removeFirst() } }
                p.addMediaItems(picks.map { t ->
                    val m = Library.mediaItem(t, CTX)
                    val b = Bundle(m.mediaMetadata.extras ?: Bundle()).apply { putBoolean("auto", true); putString("from", source) }
                    m.buildUpon().setMediaMetadata(m.mediaMetadata.buildUpon().setExtras(b).build()).build()
                })
            }
        }.apply { name = "Vorschlaege"; isDaemon = true; start() }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Auswahl der Vorschläge – siehe [Suggest] (Genres, Schlagwörter, deine Playlists, dein Hörverhalten). Kürzlich angehängte nicht gleich wieder. */
    fun pick(seeds: List<Track>, exclude: Set<Long>, n: Int = BATCH, source: String = "all"): List<Track> {
        val recentSet = synchronized(recent) { recent.toHashSet() }
        val ex = exclude + Library.tracks.filter { it.path in recentSet }.map { it.id }
        return Suggest.pick(seeds, ex, n, source)
    }
}
