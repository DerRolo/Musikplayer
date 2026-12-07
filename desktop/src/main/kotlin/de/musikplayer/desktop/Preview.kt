package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Reinhören im Abgleich: spielt ein Lied kurz hier am PC – Lieder vom PC direkt aus dem Musikordner, Lieder vom Handy
 * über die Verbindung. Läuft gerade Musik, wird sie vorher angehalten. Eigener Player, die normale Wiedergabe bleibt unberührt.
 */
object Preview {
    private val engine = AudioEngine()
    private var tok = 0L

    /** Was gerade vorgehört wird: „pc:Id“ bzw. „ph:Id“ (null = nichts). */
    var playing by mutableStateOf<String?>(null)
        private set
    /** Titel des Liedes, das vorgehört wird (für die Anzeige in der Player-Leiste). */
    var title by mutableStateOf<String?>(null)
        private set

    init { engine.onEnded = { t -> if (t == tok) { playing = null; title = null } } }

    /** [onPc] = Lied liegt am PC (sonst auf dem Handy). Startet bei längeren Liedern etwas später, damit man gleich etwas hört. */
    fun toggle(id: Long, onPc: Boolean, durationMs: Long) {
        val key = (if (onPc) "pc:" else "ph:") + id
        if (playing == key) { stop(); return }
        val url = if (onPc) PcLibrary.byId(id)?.let { PcLibrary.fileOf(it) }?.absolutePath else PhoneLink.fileUrl(id)
        if (url == null) return
        // laufende Musik anhalten, damit sich nichts überlagert
        if (PhoneLink.state?.playing == true) PhoneLink.cmd("pause")
        engine.volume = PhoneLink.volume()
        val start = if (durationMs > 90_000) minOf(30_000L, durationMs / 4) else 0L
        engine.load(url, start, 0L, true, ++tok)
        playing = key
        title = if (onPc) PcLibrary.byId(id)?.let { it.title.ifBlank { it.fileName } }
            else PhoneLink.phoneLib?.byId?.get(id)?.title ?: "Lied vom Smartphone"
    }

    /** Beliebige Datei vorhören (z. B. im Eingang) – ab einem Drittel, da ist meist schon der Refrain. [key] kennzeichnet, was läuft. */
    fun toggleFile(key: String, f: java.io.File, durationMs: Long) {
        if (playing == key) { stop(); return }
        if (PhoneLink.state?.playing == true) PhoneLink.cmd("pause")
        engine.volume = PhoneLink.volume()
        engine.load(f.absolutePath, (durationMs / 3).coerceAtLeast(0), 0L, true, ++tok)
        playing = key
        title = f.nameWithoutExtension
    }

    fun stop() {
        engine.stop()
        playing = null; title = null
    }

    /** Vorhören beenden und warten, bis die Datei frei ist – vor dem Verschieben oder Löschen (sonst „ließ sich nicht verschieben“). */
    fun release() {
        engine.stopAndWait()
        playing = null; title = null
    }
}

/**
 * Alle Hörproben (Reinhören im Abgleich/Eingang/Import/Duplikate und in „Stille & Lautstärke“) laufen in eigenen Playern.
 * Damit nie unbemerkt etwas im Hintergrund läuft: beim Start normaler Wiedergabe werden sie beendet,
 * und solange eine läuft, zeigt die Player-Leiste sie mit Stopp-Taste an.
 */
object Previews {
    val active: Boolean get() = Preview.playing != null || AdjustPreview.current != null
    /** Was gerade vorgehört wird (null = nichts). */
    val label: String? get() = AdjustPreview.current?.let { it.title.ifBlank { it.fileName } + if (AdjustPreview.paused) " (pausiert)" else "" }
        ?: Preview.playing?.let { Preview.title ?: "Hörprobe" }
    fun stopAll() {
        try { Preview.stop() } catch (e: Exception) { }
        try { AdjustPreview.stop() } catch (e: Exception) { }
    }
    /** Befehle, die die normale Wiedergabe starten (alles außer Pause, Lautstärke, Playlist-Aktionen …). */
    private val STARTS = setOf("play", "toggle", "next", "prev", "playList", "radio", "jump", "dislike")
    fun onCommand(cmd: String) { if (cmd in STARTS && active) stopAll() }
}
