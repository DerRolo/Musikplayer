package de.musikplayer.app

/**
 * Interpret und Titel sicherer bestimmen – ohne jedes Lied einzeln anzusehen.
 * (Gleiche Datei am PC: desktop/…/Identity.kt – Änderungen bitte dort mitziehen.)
 *
 * Typische Fehler bei Musik aus dem Netz:
 *  - Im Interpreten steht der YouTube-Kanal: „johnlegendVEVO“, „Adele - Topic“, „RihannaOfficial“.
 *  - Der echte Interpret steckt im Titel/Dateinamen: „John Legend - What Christmas Means to Me“.
 *  - Derselbe Interpret in anderer Schreibweise („johnlegend“ statt „John Legend“).
 *
 * [resolve] erkennt diese Muster und vergleicht mit den Interpreten, die es in deiner Bibliothek schon gibt.
 * Ergebnis mit Sicherheit (0–100): ab [SURE] gilt es in der App sofort (nur angezeigt, die Datei bleibt, bis du übernimmst).
 */
object Identity {
    const val SURE = 90

    /** Kanal-Zusätze am Ende eines Interpreten-Tags. */
    private val CHANNEL = Regex("(?i)(?:\\s*-\\s*topic|\\s*vevo|\\s*official(?:\\s*(?:music|channel|video|tv))?|\\s*music\\s*official|\\s*-\\s*official)\\s*$")
    /** „Interpret - Titel“ (Interpret 2–40 Zeichen, kein Strich in Klammern). */
    private val DASH = Regex("^(?:\\d{1,3}\\s*[.\\-_ ]+\\s*)?(.{2,40}?)\\s+[-–—]\\s+(\\S.*)$")

    /** Nur Buchstaben und Ziffern, klein, ohne Akzente: „John Legend“ = „johnlegend“. */
    fun compact(s: String): String = Names.fold(s).filter { it.isLetterOrDigit() }

    /** „johnlegendVEVO“ → „johnlegend“; null = kein Kanal-Zusatz. */
    fun stripChannel(a: String): String? {
        val t = a.trim()
        val s = CHANNEL.replace(t, "").trim().trimEnd('-', ' ')
        return if (s != t && s.length >= 2) s else null
    }

    /** „X - Y“ → (X, Y), Klammern zählen nicht. */
    fun splitDash(s: String): Pair<String, String>? {
        val m = DASH.find(Names.maskBrackets(Names.tidy(s).replace('_', ' '))) ?: return null
        val a = Names.unmask(m.groupValues[1]).trim(); val b = Names.unmask(m.groupValues[2]).trim()
        return if (a.any { it.isLetter() } && b.isNotEmpty()) a to b else null
    }

    /** Bekannte Interpreten der Bibliothek: Kurzform → schönste Schreibweise (häufigste, mit Leerzeichen bevorzugt). */
    class Known(names: Collection<String>) {
        private val map = HashMap<String, String>()
        init {
            val counts = names.filter { it.isNotBlank() && it != UNKNOWN_ARTIST }.groupingBy { it }.eachCount()
            for ((name, n) in counts) {
                val c = compact(name); if (c.length < 2) continue
                val cur = map[c]
                if (cur == null) { map[c] = name; continue }
                val cn = counts[cur] ?: 0
                // mehr Lieder gewinnt; bei Gleichstand die Schreibweise mit Leerzeichen / Großbuchstaben
                if (n > cn || (n == cn && (name.count { it == ' ' } > cur.count { it == ' ' } || name.count { it.isUpperCase() } > cur.count { it.isUpperCase() }))) map[c] = name
            }
        }
        operator fun get(c: String): String? = map[c]
    }

    /** Ergebnis: Interpret, ggf. Titel (ohne den Interpreten vorn), Sicherheit 0–100, Grund (für Aufräumen). */
    data class Result(val artist: String, val title: String?, val score: Int, val reason: String)

    /**
     * [tag] = Interpret aus dem Tag (null = keiner), [titleTag] = Titel-Tag, [base] = Dateiname ohne Endung.
     * null = nichts zu verbessern.
     */
    fun resolve(tag: String?, titleTag: String, base: String, known: Known): Result? {
        val dashes = listOfNotNull(splitDash(base), splitDash(titleTag))
        val ch = tag?.let { stripChannel(it) }
        if (ch != null) {
            val c = compact(ch)
            val d = dashes.firstOrNull { compact(it.first) == c }
            known[c]?.let { k -> return Result(k, d?.second, 95, "Kanal-Name „$tag“ → $k") }
            if (d != null) return Result(d.first, d.second, 95, "Kanal-Name „$tag“ → ${d.first} (aus dem Namen)")
            return Result(ch, null, 75, "Kanal-Name „$tag“ gekürzt")
        }
        if (tag == null) {
            for (d in dashes) known[compact(d.first)]?.let { k -> return Result(k, d.second, 90, "Interpret aus dem Namen „${d.first}“") }
            return null
        }
        // gleicher Interpret, andere Schreibweise („johnlegend“ → „John Legend“)
        val k = known[compact(tag)]
        if (k != null && k != tag) return Result(k, null, 92, "Schreibweise „$tag“ → $k")
        return null
    }
}
