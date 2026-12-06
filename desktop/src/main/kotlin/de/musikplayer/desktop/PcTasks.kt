package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Hintergrundaufgaben am PC (Klang-IDs, Genres, Schlagwörter, Stille & Lautstärke): gemeinsame Pause.
 * Jede Aufgabe ruft vor dem nächsten Schritt [gate] auf; der Stand bleibt gespeichert, „Fortsetzen“ macht dort weiter.
 */
object PcTasks {
    var paused by mutableStateOf(false)
        private set

    /** Läuft gerade irgendeine Hintergrundaufgabe? */
    val running: Boolean get() = PcSoundPrints.running || PcSoundFeels.running || PcGenres.running || PcTags.running || PcAdjust.running

    fun toggle() {
        paused = !paused
        AppLog.i("Hintergrund", if (paused) "Hintergrundaufgaben angehalten" else "Hintergrundaufgaben fortgesetzt")
    }

    suspend fun gate() { while (paused) delay(1000) }
}
