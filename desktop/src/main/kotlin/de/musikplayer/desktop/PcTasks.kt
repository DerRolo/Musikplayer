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

    /** Stand der geteilten Aufgaben fürs Smartphone (gemeinsame Anzeige) – gleicher Aufbau wie dort. */
    fun workJson(): org.json.JSONObject {
        fun o(run: Boolean, rem: Int, tot: Int, calc: Int, took: Int) = org.json.JSONObject()
            .put("run", run).put("rem", rem).put("tot", tot).put("calc", calc).put("took", took)
        return org.json.JSONObject()
            .put("sp", o(PcSoundPrints.running, (PcSoundPrints.batchTotal - PcSoundPrints.batchDone).coerceAtLeast(0), PcSoundPrints.batchTotal,
                PcSoundPrints.computedRun, PcSoundPrints.adoptedRun))
            .put("sf", o(PcSoundFeels.running && PcSoundFeels.batchTotal > 0, (PcSoundFeels.batchTotal - PcSoundFeels.batchDone).coerceAtLeast(0), PcSoundFeels.batchTotal,
                PcSoundFeels.computedRun, PcSoundFeels.adoptedRun))
            .put("gn", o(PcGenres.running, (PcGenres.batchTotal - PcGenres.batchDone).coerceAtLeast(0), PcGenres.batchTotal,
                PcGenres.fromWeb + PcGenres.fromFile, PcGenres.fromPhone))
            // sucht gerade bei MusicBrainz: dann wartet das Smartphone (gleicher Internetanschluss, 1 Anfrage je Sekunde)
            .put("mb", (PcGenres.running && !PcGenres.netDown) || PcTags.running)
    }

    /** Eine geteilte Aufgabe des anderen Geräts (aus [workJson]). */
    class Work(val run: Boolean, val rem: Int, val tot: Int, val calc: Int, val took: Int) {
        companion object {
            fun of(o: org.json.JSONObject?): Work? = o?.let { Work(it.optBoolean("run"), it.optInt("rem"), it.optInt("tot"), it.optInt("calc"), it.optInt("took")) }
        }
    }
}
