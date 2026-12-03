package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * Reinhören in „Stille & Lautstärke“: eigener Player, nur die angezeigte (gefilterte) Liste.
 * Kein Zufall, kein Wiederholen, keine Vorschläge – am Ende der Liste ist Schluss. „Weiter“ spielt das nächste Lied der Liste.
 * [adjusted]: nachher (mit Schnitt und Lautstärke) oder vorher (Original).
 */
object AdjustPreview {
    private val engine = AudioEngine()
    private var tok = 0L
    private var list: List<PcTrack> = emptyList()
    private var index = 0

    var adjusted by mutableStateOf(true)
    /** Lied, das gerade läuft/pausiert (null = nichts). */
    var current by mutableStateOf<PcTrack?>(null)
        private set
    var paused by mutableStateOf(false)
        private set

    init { engine.onEnded = { t -> if (t == tok) onEnded() } }

    private fun stopOthers() {
        try { if (Local.isPlaying) Local.cmd(JSONObject().put("cmd", "pause")) } catch (e: Exception) { }
        try { if (PhoneLink.state?.playing == true) PhoneLink.cmd("pause") } catch (e: Exception) { }
        try { Preview.stop() } catch (e: Exception) { }
    }

    /** Liste ab [from] abspielen. */
    fun play(tracks: List<PcTrack>, from: Int) {
        if (tracks.isEmpty()) return
        list = tracks; index = from.coerceIn(0, tracks.size - 1)
        stopOthers(); load()
    }

    private fun load(startOverride: Long? = null, endOverride: Long? = null, gainOverride: Float? = null) {
        val t = list.getOrNull(index) ?: run { stop(); return }
        val f = PcLibrary.fileOf(t)
        if (f == null || !f.isFile) { stop(); return }
        current = t; paused = false
        engine.volume = PhoneLink.volume()
        engine.fade = 1f
        val clip = if (adjusted) PcAdjust.clip(t) else null
        engine.gain = gainOverride ?: if (adjusted) PcAdjust.gainOf(t) else 1f
        engine.load(f.absolutePath, startOverride ?: clip?.first ?: 0L, endOverride ?: clip?.second ?: 0L, true, ++tok)
    }

    /** Ein Lied mit eigenen Werten hören (Feinschnitt): ab [from] bis [to] (0 = Ende), mit Verstärkung [gainDb]. */
    fun playRaw(t: PcTrack, from: Long, to: Long, gainDb: Double) {
        list = listOf(t); index = 0
        stopOthers(); load(from, to, Math.pow(10.0, gainDb / 20.0).toFloat().coerceIn(0.05f, 8f))
    }

    fun toggle() { if (current == null) return; paused = !paused; engine.setPaused(paused) }
    fun next() { if (index + 1 < list.size) { index++; load() } else stop() }
    fun prev() { if (engine.positionMs > 3000 || index == 0) load() else { index--; load() } }
    fun position(): Long = engine.positionMs

    /** Modus wechseln (vorher/nachher): dasselbe Lied neu starten. */
    fun setMode(after: Boolean) { adjusted = after; if (current != null) load() }

    private fun onEnded() { if (index + 1 < list.size) { index++; load() } else stop() }

    fun stop() { engine.stop(); current = null; paused = false }
}
