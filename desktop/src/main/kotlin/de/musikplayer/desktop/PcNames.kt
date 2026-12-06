package de.musikplayer.desktop

import java.io.File

/**
 * Namensvorschläge direkt am PC – gleiche Logik wie am Smartphone ([Names]): Titel aus dem Dateinamen bereinigt
 * (Tracknummern, Interpret vorne, „Interpret - Album - 01 - Titel“, eigene Streichwörter vom Smartphone),
 * daraus der Dateiname. Ist das Smartphone verbunden, gilt dessen Vorschlag; sonst dieser.
 */
object PcProposals {
    data class P(val name: String, val unsure: Boolean, val taken: Boolean)

    private var forList: List<PcTrack>? = null
    private var forStrip: List<String> = emptyList()
    private var forArtists = 0
    private var map: Map<String, P> = emptyMap()

    private val ALBUM_IN_NAME = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.+?)\\s*\\((\\d{4})\\)\\s*-\\s*(.+?)\\s*-\\s*(.+)$")
    private val ALBUM_NUMBERED = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.+?)\\s+-\\s+(.+?)\\s+-\\s+\\d{1,2}\\s*[.\\-]?\\s*-?\\s*(.+)$")

    private fun knownArtist(a: String?): String? {
        val t = a?.trim().orEmpty()
        return if (t.isEmpty() || t == "<unknown>" || t.equals("unknown", true) || t.equals("unbekannt", true)) null else Names.cleanArtist(t)
    }

    /** „Interpret (1993) - Album - Titel“ oder „Interpret - Album - 01 - Titel“ → Titel; nur wenn der Interpret stimmt (wie am Smartphone). */
    private fun titleFromAlbumPattern(base: String, artist: String?): String? {
        val ar = Names.fold(artist ?: return null).filter { it.isLetterOrDigit() }
        if (ar.isEmpty()) return null
        val b = Names.maskBrackets(Names.tidy(base).replace('_', ' '))
        fun same(x: String): Boolean {
            val a = Names.fold(x).filter { it.isLetterOrDigit() }
            return a.isNotEmpty() && (a == ar || a.contains(ar) || ar.contains(a))
        }
        ALBUM_IN_NAME.find(b)?.let { m -> if (same(m.groupValues[1])) return Names.unmask(m.groupValues[4].trim()) }
        ALBUM_NUMBERED.find(b)?.let { m -> if (same(m.groupValues[1])) return Names.unmask(m.groupValues[3].trim()) }
        return null
    }

    /** Vorschläge neu berechnen, wenn sich die Liederliste, Interpreten-Angaben oder die Streichwörter geändert haben. */
    @Synchronized
    fun update(src: List<PcTrack>) {
        val strip = PcShared.strip
        val artistsKey = PcShared.artistsKey()
        if (src === forList && strip == forStrip && artistsKey == forArtists) return
        forList = src; forStrip = strip; forArtists = artistsKey
        Names.extraStrip = strip
        val t0 = System.currentTimeMillis()
        val numbered = src.groupBy { it.rel.substringBeforeLast('/', "") }
            .mapValues { (_, l) -> Names.folderIsNumbered(l.map { it.fileName.substringBeforeLast('.') }) }
        val out = HashMap<String, P>()
        // gleiche Interpreten-Erkennung wie in der Bibliothek (Kanal-Namen, „Interpret - Titel“), damit der Vorschlag den Interpreten vorn weglässt
        val known = Identity.Known(src.map { it.artist }.filter { it.isNotBlank() && Identity.stripChannel(it) == null })
        for (p in src) {
            try {
                // am Smartphone selbst benannt (dort kein Vorschlag): hier auch keiner
                if (PcShared.userNamed(p.rel)) continue
                val base = p.fileName.substringBeforeLast('.')
                val shArtist = PcShared.of(p.rel)?.artist?.ifBlank { null }
                val res = if (shArtist == null) Identity.resolve(p.artist.ifBlank { null }, p.title, base, known)?.takeIf { it.score >= Identity.SURE } else null
                val artist = knownArtist(shArtist ?: res?.artist ?: p.artist)
                val title = titleFromAlbumPattern(base, artist)?.let { Names.clean(it, artist, false) }
                    ?: Names.clean(base, artist, numbered[p.rel.substringBeforeLast('/', "")] == true).ifBlank { Names.clean(p.title, artist, false) }
                val pr = Names.fileBaseName(title)
                if (pr.isBlank() || pr == base || pr == Names.unstamp(base)) continue
                val f = PcLibrary.fileOf(p)
                val ext = p.fileName.substringAfterLast('.', "")
                val name = pr + if (ext.isEmpty()) "" else ".$ext"
                val taken = f?.parentFile?.let { d -> !name.equals(f.name, true) && File(d, name).exists() } == true
                out[p.rel] = P(pr, Names.unsure(base, pr), taken)
            } catch (e: Exception) { }
        }
        map = out
        AppLog.i("Namen", "Namensvorschläge berechnet: ${out.size} von ${src.size} Liedern (${System.currentTimeMillis() - t0} ms)")
    }

    @Synchronized fun of(rel: String): P? = map[rel]
}
