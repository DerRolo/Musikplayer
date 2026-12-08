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
    /** Tags, die eher Uploader/Kanal/Sammlung sind als ein Interpret („7clouds Christmas Music“, „Lyrics Channel“, „Trap Nation“). */
    private val CHANNELISH = Regex("(?i)\\b(music|musik|records?|recordings|lyrics?|channel|tv|hits|playlists?|radio|media|entertainment|official|songs|vibes|sounds|nation|network|studios?|label|uploads?|archive|collection|mixes|compilation|various|world|gaming|games|series|productions?|vintage|vinyl|oldies|tunes|club|vault|soundtracks?|ost|memory lane)\\b")
    /** Gast-Interpreten im Titel: „… feat. X“, „ft. X“, „(with X)“. */
    private val FEAT = Regex("(?i)\\b(?:feat\\.?|ft\\.?|featuring|with)\\s+(.+)$")

    /** „Titel - Remastered 2011“, „Titel - Live“: kein Interpret hinter dem Strich, sondern ein Fassungs-Vermerk. */
    private val VERSION = Regex("(?i)\\b(part|parte|from|piano|guitar|orchestral|remaster(ed)?|remix|edit|live|version|ver|mix|acoustic|instrumental|mono|stereo|demo|bonus|extended|unplugged|reprise|interlude|intro|outro|karaoke|cover|slowed|reverb(ed)?|sped|nightcore|beat|excerpt|re-?recorded|soundtrack|ost|theme|trailer|score|\\d{4})\\b")
    /** Uploader-Namen statt Interpret: ein Wort mit Ziffern, „_“, „.“, Binnen-Großbuchstaben oder ganz klein („The78Prof“, „xDisneyQueen“, „dino4ever“, „Anxious_“). */
    private fun looksLikeUser(tag: String): Boolean {
        val t = tag.trim()
        if (t.isEmpty() || t.contains(' ') || t.contains(';')) return false
        val letters = t.count { it.isLetter() }
        if (letters < 3) return false
        return t.any { it.isDigit() } || t.contains('_') || t.contains('.') ||
            (t.drop(1).any { it.isUpperCase() } && t.drop(1).any { it.isLowerCase() } && !t.drop(1).all { !it.isLetter() || it.isUpperCase() }) ||
            t.all { !it.isLetter() || it.isLowerCase() }
    }
    /** Ohne Klammer-Zusätze: „Hans Zimmer (Kung Fu Panda Soundtrack)“ → „Hans Zimmer“. */
    private fun core(s: String) = s.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ").replace(Regex("\\s+"), " ").trim()
    /** „1946 Freddie Slack“, „1946 version Sons Of The Pioneers“, „1958 HITS ARCHIVE Stood Up“ → ohne Jahr davor. */
    private fun noYear(s: String) = s.replace(Regex("(?i)^(?:19|20)\\d\\d\\s+(?:version\\s+|hits archive\\s+)?"), "").trim()

    /**
     * Titel zu einem Namen „X - Y“, wenn einer der beiden Teile [artist] ist: „Mr. Sandman - The Chordettes“ → „Mr. Sandman“,
     * „1949 Doris Day - Here Comes Santa Claus“ → „Here Comes Santa Claus“. null = passt nicht.
     */
    fun titleFor(base: String, artist: String): String? {
        val d = splitDash(base) ?: return null
        val a = compact(artist).ifEmpty { return null }
        return when {
            compact(noYear(d.first)) == a -> d.second
            compact(core(d.second)) == a -> d.first
            else -> null
        }
    }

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
        private val songs = HashMap<String, Int>()
        init {
            val counts = names.filter { it.isNotBlank() && it != UNKNOWN_ARTIST }.groupingBy { it }.eachCount()
            for ((name, n) in counts) { val c = compact(name); songs[c] = (songs[c] ?: 0) + n }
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
        /** Wie viele Lieder diesen Interpreten (Kurzform) haben. */
        fun count(c: String): Int = songs[c] ?: 0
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
        // Im Namen steht vorn ein anderer Interpret als im Tag („Frank Sinatra - Santa Claus …“, Tag „7clouds Christmas Music“)
        conflict(tag, dashes, known)?.let { return it }
        // gleicher Interpret, andere Schreibweise („johnlegend“ → „John Legend“)
        val k = known[compact(tag)]
        if (k != null && k != tag) return Result(k, null, 92, "Schreibweise „$tag“ → $k")
        return null
    }

    /**
     * Name „X - Y“ passt nicht zum Tag-Interpreten. Sicher (ab [SURE]) nur, wenn X ein Interpret deiner Bibliothek ist UND der Tag
     * nach Kanal/Sammlung aussieht oder im Namen nur als Gast vorkommt. Sonst ein Vorschlag zum Prüfen (unter [SURE], ändert nichts von selbst).
     * Kein Widerspruch: X oder Y ist der Tag-Interpret (auch einer von mehreren), oder X enthält ihn („A & B“).
     */
    private fun conflict(tag: String, dashes: List<Pair<String, String>>, known: Known): Result? {
        val parts = Names.artistParts(tag).map { compact(it) }.filter { it.length >= 2 }
        if (parts.isEmpty()) return null
        fun isTag(x: String): Boolean { val c = compact(x); return c.isNotEmpty() && parts.any { p -> p == c || (p.length >= 4 && c.contains(p)) || (c.length >= 4 && p.contains(c)) } }
        val d = dashes.firstOrNull() ?: return null
        val guest = FEAT.find(Names.fold(d.second))?.let { m -> val g = compact(m.groupValues[1]); parts.any { it.length >= 3 && g.contains(it) } } == true
        // Tag-Interpret steht vorn, oder hinten als Interpret („Never Thought - Ja Rule & Ashanti“) – kein Widerspruch. Nur als Gast („feat.“) zählt nicht.
        if (dashes.any { isTag(it.first) || compact(core(it.second)) in parts }) return null
        if (!guest && dashes.any { dd -> val c = compact(core(dd.second)); parts.any { it.length >= 4 && c.contains(it) } }) return null
        val x = noYear(d.first); val y = d.second
        val xKnown = known[compact(core(x))]
        val yKnown = known[compact(core(y))]
        // „Titel - Slowed & Reverb“, „Titel - Remastered 2011“: hinter dem Strich nur ein Fassungs-Vermerk (Klammern zählen nicht mit)
        val yCore = core(y)
        if (xKnown == null && yKnown == null && VERSION.containsMatchIn(yCore) && (yCore.split(' ').size <= 4 || VERSION.find(yCore)?.range?.first == 0)) return null
        // „Album - 01 - Titel“: vorn steht ein Album, kein Interpret
        if (xKnown == null && Regex("^\\d{1,3}\\s*[-.]").containsMatchIn(y)) return null
        val channel = CHANNELISH.containsMatchIn(tag) || looksLikeUser(tag)
        // Tag ist ein echter Interpret mit vielen Liedern bei dir (Bee Gees, Eric Clapton …) und vorn steht niemand Bekanntes: dem Tag glauben
        if (xKnown == null && !channel && known.count(compact(tag)) >= 5) return null
        // „Memory - Kenji Kawai (Ip Man 4 OST)“, „Mad About The Boy (1944) - Helen Forrest“: hinten steht der Interpret
        val yIsArtist = Regex("(?i)[(\\[][^)\\]]*\\b(ost|soundtrack|score)\\b[^)\\]]*[)\\]]").containsMatchIn(y) || Regex("\\((?:19|20)\\d\\d\\)").containsMatchIn(x)
        if (xKnown == null && yKnown == null && channel && yIsArtist && yCore.isNotEmpty()) return Result(yCore, x, 80, "Name „Titel - Interpret“: hinten steht „$yCore“, Tag „$tag“ ist ein Kanal")
        return when {
            xKnown != null && guest -> Result(xKnown, y, 93, "„$tag“ ist im Namen nur Gast, vorn steht „$x“")
            xKnown != null && channel -> Result(xKnown, y, 93, "Tag „$tag“ ist ein Kanal/eine Sammlung, im Namen steht „$x“")
            xKnown != null -> Result(xKnown, y, 80, "Im Namen steht „$x“, im Tag „$tag“ – welcher stimmt?")
            yKnown != null && channel -> Result(yKnown, x, 85, "Name „Titel - Interpret“: „${core(y)}“ ist ein Interpret deiner Bibliothek, Tag „$tag“ ist ein Kanal")
            yKnown != null -> Result(yKnown, x, 70, "Name wie „Titel - Interpret“? „${core(y)}“ ist ein Interpret deiner Bibliothek")
            guest -> Result(x, y, 85, "„$tag“ ist im Namen nur Gast, vorn steht „$x“")
            channel -> Result(x, y, 80, "Tag „$tag“ sieht nach Kanal/Sammlung aus, im Namen steht „$x“")
            else -> Result(x, y, 60, "Im Namen steht „$x“, im Tag „$tag“ – bitte prüfen")
        }
    }
}
