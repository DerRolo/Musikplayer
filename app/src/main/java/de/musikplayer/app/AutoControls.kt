package de.musikplayer.app

import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand

/**
 * Android Auto: eigene Tasten neben Play/Weiter/Zurück – Herz, Zufall, Wiederholen, Songradio
 * und bei Vorschlägen „Nicht mehr vorschlagen“. Sie gelten nur fürs Auto (nicht für die Benachrichtigung am Smartphone).
 * Zufall/Wiederholen laufen über die App (je Liste gemerkt, wie dort); ist die App zu, macht es der Dienst selbst.
 * Größe und Aussehen der Tasten legt Android Auto fest – die App liefert nur die Symbole.
 */
object AutoControls {
    const val FAV = "mp.auto.fav"
    const val SHUFFLE = "mp.auto.shuffle"
    const val REPEAT = "mp.auto.repeat"
    const val RADIO = "mp.auto.radio"
    const val DISLIKE = "mp.auto.dislike"
    val ALL = listOf(FAV, SHUFFLE, REPEAT, RADIO, DISLIKE)

    private val AUTO_PACKAGES = setOf(
        "com.google.android.projection.gearhead",   // Android Auto
        "com.google.android.carassistant",
        "com.android.car.media",                    // Android Automotive
        "com.google.android.apps.automotive.media"
    )

    fun isAuto(c: MediaSession.ControllerInfo): Boolean = c.packageName in AUTO_PACKAGES

    private fun cmd(a: String) = SessionCommand(a, Bundle.EMPTY)

    private fun button(a: String, label: String, icon: Int) =
        CommandButton.Builder().setSessionCommand(cmd(a)).setDisplayName(label).setIconResId(icon).build()

    /** Wiederholen-Stufe wie in der App: 0 aus, 1 Liste, 2 Lied, 3 nur dieses Lied. */
    private fun repeatOf(p: Player): Int = if (PlayOnce.on) 3 else when (p.repeatMode) {
        Player.REPEAT_MODE_ALL -> 1; Player.REPEAT_MODE_ONE -> 2; else -> 0
    }

    /** Tasten für den jetzigen Stand (Herz an/aus, Zufall an/aus, Wiederholen-Stufe, Vorschlag ja/nein). */
    fun layout(p: Player): List<CommandButton> {
        val item = p.currentMediaItem
        val t = item?.let { Library.trackOf(it) }
        val out = ArrayList<CommandButton>()
        if (t != null) {
            val fav = Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths?.contains(Store.resolve(t.path)) == true
            out += button(FAV, if (fav) "Aus Lieblingssongs entfernen" else "Zu Lieblingssongs", if (fav) R.drawable.ic_auto_fav else R.drawable.ic_auto_fav_off)
        }
        if (Autoplay.isAuto(item)) {
            // Vorschlag: kein Zufall/Wiederholen (wie in der App), dafür „Nicht mehr vorschlagen“
            out += button(DISLIKE, "Nicht mehr vorschlagen", R.drawable.ic_auto_block)
        } else {
            val k = modeKeyOf(contextOf(item))
            val sh = Store.modeOf(k).first
            out += button(SHUFFLE, if (sh) "Zufall aus" else "Zufall an", if (sh) R.drawable.ic_auto_shuffle_on else R.drawable.ic_auto_shuffle)
            val r = repeatOf(p)
            out += button(REPEAT, when (r) { 1 -> "Liste wiederholen"; 2 -> "Lied wiederholen"; 3 -> "Nur dieses Lied"; else -> "Wiederholen aus" },
                when (r) { 1 -> R.drawable.ic_auto_repeat_on; 2 -> R.drawable.ic_auto_repeat_one; 3 -> R.drawable.ic_auto_play_once; else -> R.drawable.ic_auto_repeat })
        }
        if (t != null) out += button(RADIO, "Songradio", R.drawable.ic_auto_radio)
        return out
    }

    /**
     * Taste gedrückt. [startList] spielt eine fertige Liste (für das Songradio ohne offene App).
     * true = erledigt.
     */
    fun handle(ctx: Context, p: Player, action: String, startList: (List<Track>, String) -> Unit): Boolean {
        val item = p.currentMediaItem
        val t = item?.let { Library.trackOf(it) }
        when (action) {
            FAV -> {
                t ?: return false
                Store.toggleFavorite(ctx, t.path)
                Jam.onLibraryChanged?.invoke()
                Devices.onPlaylistsChanged?.invoke()
            }
            SHUFFLE -> Devices.onShuffle?.invoke() ?: shuffleHere(ctx, p)
            REPEAT -> Devices.onRepeat?.invoke() ?: run {
                val nx = (repeatOf(p) + 1) % 4
                p.repeatMode = when (nx) { 1 -> Player.REPEAT_MODE_ALL; 2 -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
                PlayOnce.on = nx == 3
                val k = modeKeyOf(contextOf(item))
                Store.setMode(ctx, k, Store.modeOf(k).first, nx)
            }
            RADIO -> {
                t ?: return false
                Devices.onRadio?.invoke(t.id) ?: run {
                    // ohne offene App: Liste im Hintergrund bilden, dann abspielen
                    val c = "radio:${t.id}"
                    val main = android.os.Handler(android.os.Looper.getMainLooper())
                    Thread {
                        val first = Autoplay.pick(listOf(t), setOf(t.id), n = 15, source = c)
                        val more = Autoplay.pick(listOf(t, t) + first, setOf(t.id) + first.map { it.id }, n = 35, source = c)
                        main.post { startList(listOf(t) + first + more, c) }
                    }.apply { isDaemon = true; start() }
                }
            }
            DISLIKE -> {
                if (!Autoplay.isAuto(item) || t == null) return false
                Devices.onDislike?.invoke() ?: run {
                    Store.setAutoDislike(ctx, contextOf(item) ?: "all", t.path, true)
                    p.seekToNextMediaItem()
                }
            }
            else -> return false
        }
        return true
    }

    /** Zufall ohne offene App: wie in der App das laufende Lied stehen lassen und den Rest mischen bzw. zurück zur Reihenfolge. */
    private fun shuffleHere(ctx: Context, p: Player) {
        val item = p.currentMediaItem ?: return
        val context = contextOf(item)
        val k = modeKeyOf(context)
        val on = !Store.modeOf(k).first
        Store.setMode(ctx, k, on, Store.modeOf(k).second)
        p.shuffleModeEnabled = false
        val cur = p.currentMediaItemIndex
        val count = p.mediaItemCount
        if (cur < 0 || count == 0) return
        val head = (0 until cur).map { p.getMediaItemAt(it) }
        val tail = (cur + 1 until count).map { p.getMediaItemAt(it) }
        if (on) {
            val pool = (head + tail).shuffled()
            if (pool.isEmpty()) return
            p.replaceMediaItems(cur + 1, count, pool)
            if (head.isNotEmpty()) p.removeMediaItems(0, cur)
        } else {
            val list = context?.let { Library.tracksFor(it) }.orEmpty()
            val curT = Library.trackOf(item) ?: return
            val pos = list.indexOfFirst { it.id == curT.id }
            if (pos < 0) return
            val before = list.take(pos).map { Library.mediaItem(it, context!!) }
            val after = list.drop(pos + 1).map { Library.mediaItem(it, context!!) }
            p.replaceMediaItems(cur + 1, count, after)
            if (cur > 0) p.removeMediaItems(0, cur)
            if (before.isNotEmpty()) p.addMediaItems(0, before)
        }
    }
}
