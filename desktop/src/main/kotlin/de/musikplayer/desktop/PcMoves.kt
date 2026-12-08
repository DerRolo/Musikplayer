package de.musikplayer.desktop

/**
 * Eine Datei im Musikordner wurde umbenannt oder verschoben (hier oder am Smartphone): alles, was je Lied gespeichert ist,
 * zieht mit – Klang-ID und Klangprofil, Genres, Hörverlauf, Stille & Lautstärke (Messung und Entscheidung).
 * Eine Stelle für alle, damit beim Umbenennen nichts verloren geht.
 */
object PcMoves {
    fun moved(from: String, to: String) {
        if (from.equals(to, ignoreCase = false)) return
        try { PcSoundPrints.remap(from, to) } catch (e: Exception) { }   // nimmt das Klangprofil mit
        try { PcGenres.remap(from, to) } catch (e: Exception) { }
        try { PcHistory.remap(from, to) } catch (e: Exception) { }
        try { PcAdjust.remap(from, to) } catch (e: Exception) { }
        try { AdjShared.remap(from, to) } catch (e: Exception) { }
        try { PcIdentityCheck.moved(from, to) } catch (e: Exception) { }
    }
}
