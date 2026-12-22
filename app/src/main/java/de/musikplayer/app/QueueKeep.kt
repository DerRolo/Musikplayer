package de.musikplayer.app

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.json.JSONArray

/** Die Warteschlange (von Hand eingereihte Lieder): bleibt wie bei Spotify beim Start einer anderen Liste und beim Beenden der App erhalten. */
object QueueKeep {
    fun isQueued(m: MediaItem) = m.mediaMetadata.extras?.getBoolean("queued", false) == true

    fun flag(m: MediaItem): MediaItem {
        // vorhandene Zusatzdaten (z. B. Jam-Herkunft) behalten
        val b = Bundle(m.mediaMetadata.extras ?: Bundle()).apply { putBoolean("queued", true) }
        return m.buildUpon().setMediaMetadata(m.mediaMetadata.buildUpon().setExtras(b).build()).build()
    }

    /** Eingereihte Lieder direkt hinter dem laufenden. */
    fun after(p: Player): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        var i = p.currentMediaItemIndex + 1
        if (p.currentMediaItemIndex < 0) return out
        while (i < p.mediaItemCount && isQueued(p.getMediaItemAt(i))) { out += p.getMediaItemAt(i); i++ }
        return out
    }

    /** [kept] direkt hinter das Startlied ([index]) der neuen Liste setzen. */
    fun insert(items: List<MediaItem>, index: Int, kept: List<MediaItem>): List<MediaItem> =
        if (kept.isEmpty()) items else items.take(index + 1) + kept + items.drop(index + 1)

    private fun prefs(c: Context) = c.getSharedPreferences("queuekeep", Context.MODE_PRIVATE)

    /** Eingereihtes merken (nicht bei leerem Player: beim Wegwischen der App soll es bleiben). */
    fun save(c: Context, p: Player) {
        if (p.mediaItemCount == 0) return
        val a = JSONArray()
        for (m in after(p)) Library.trackOf(m)?.let { a.put(it.path) }
        val s = a.toString()
        val e = prefs(c).edit()
        if (prefs(c).getString("q", "") != s) e.putString("q", s)
        if (prefs(c).getBoolean("closed", false)) e.putBoolean("closed", false)
        e.apply()
    }

    /** Mini-Player bewusst geschlossen: Warteschlange weg, beim nächsten Öffnen nichts wieder laden. */
    fun clear(c: Context) = prefs(c).edit().remove("q").putBoolean("closed", true).apply()
    fun closed(c: Context) = prefs(c).getBoolean("closed", false)

    fun restored(c: Context): List<MediaItem> {
        val s = prefs(c).getString("q", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).mapNotNull { i ->
                val want = Store.resolve(a.optString(i))
                Library.allTracks.firstOrNull { it.path == want }?.let { flag(Library.mediaItem(it, "q")) }
            }
        } catch (e: Exception) { emptyList() }
    }
}
