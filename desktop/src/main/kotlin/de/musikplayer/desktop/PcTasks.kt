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
    val running: Boolean get() = PcSoundPrints.running || PcSoundFeels.running || PcGenres.running || PcTags.running || PcAdjust.running || PcIdentityCheck.running

    fun toggle() {
        paused = !paused
        AppLog.i("Hintergrund", if (paused) "Hintergrundaufgaben angehalten" else "Hintergrundaufgaben fortgesetzt")
    }

    /** Es wird gerade viel synchronisiert (mehr als 3 Dateien oder 5 MB): Hintergrundaufgaben warten so lange. */
    val syncPause: Boolean get() = Activity.live?.let { it.connected && (it.needItems + it.phoneNeedItems > 3 || it.phoneNeedBytes > 5_000_000L) } == true

    suspend fun gate() { while (paused || syncPause) delay(1000) }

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
            .put("mb", (PcGenres.running && !PcGenres.netDown) || PcTags.running || PcIdentityCheck.running)
            .put("id", o(PcIdentityCheck.running, (PcIdentityCheck.total - PcIdentityCheck.done).coerceAtLeast(0), PcIdentityCheck.total,
                PcIdentityCheck.computedRun, PcIdentityCheck.adoptedRun))
    }

    /** Gesamtübersicht (gleicher Aufbau wie am Smartphone): je Aufgabe [fertig, gesamt, läuft]. */
    fun overviewJson(): org.json.JSONObject {
        val tr = PcLibrary.tracks
        fun a(d: Int, t: Int, run: Boolean) = org.json.JSONArray().put(d).put(t).put(run)
        val o = org.json.JSONObject()
        try { o.put("ids", a(tr.count { PcSoundPrints.of(it) != null }, tr.size, PcSoundPrints.running)) } catch (e: Exception) { }
        try { o.put("feel", a(tr.count { PcSoundFeels.of(it) != null }, tr.size, PcSoundFeels.running)) } catch (e: Exception) { }
        try { o.put("genres", a((tr.size - PcGenres.countNew()).coerceAtLeast(0), tr.size, PcGenres.running)) } catch (e: Exception) { }
        try { val (d, t) = PcTags.progress(); o.put("tags", a(d, t, PcTags.running)) } catch (e: Exception) { }
        try { o.put("idcheck", a(PcIdentityCheck.checkedCount(), PcIdentityCheck.eligible().size, PcIdentityCheck.running)) } catch (e: Exception) { }
        try { o.put("adjust", a(PcAdjust.currentCount(), tr.size, PcAdjust.running)) } catch (e: Exception) { }
        return o.put("count", tr.size)
    }

    /** Eine geteilte Aufgabe des anderen Geräts (aus [workJson]). */
    class Work(val run: Boolean, val rem: Int, val tot: Int, val calc: Int, val took: Int) {
        companion object {
            fun of(o: org.json.JSONObject?): Work? = o?.let { Work(it.optBoolean("run"), it.optInt("rem"), it.optInt("tot"), it.optInt("calc"), it.optInt("took")) }
        }
    }
}
