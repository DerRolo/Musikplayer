package de.musikplayer.app

import java.text.Normalizer

/**
 * Bereinigt Liednamen nur für Anzeige und Sortierung – Dateien werden nie umbenannt.
 *
 * Führende Tracknummern werden entfernt, wenn sie eindeutig als solche erkennbar sind:
 *  - mit Trennzeichen:   "01 - Song", "1. Song", "01_Song", "01) Song", "(01) Song"
 *  - mit führender Null: "01 Song", "007 Song"
 *  - ohne Null und ohne Trennzeichen ("1 Song") nur, wenn die Mehrheit der Dateien im selben Ordner so beginnt
 * Namen wie "2Pac", "50 Cent", "10cc", "3 Doors Down", "1979", "96R-0709" bleiben unangetastet.
 * Nummern hinter dem Interpreten ("2Pac - 01 - Titel") fallen auch weg; " - " in Klammern trennt nie.
 * Ganz klein geschriebene Titel bekommen große Wortanfänge.
 */
object Names {

    /** Eigene Wörter/Zeichenfolgen, die aus Namen entfernt werden (z. B. „(Official Video)“). Pflegst du in den Einstellungen. */
    @Volatile
    var extraStrip: List<String> = emptyList()

    private val BRACKET = Regex("^\\s*[\\[(]\\d{1,3}[\\])]\\s*[.\\-_–—]*\\s*")
    private val WITH_SEP = Regex("^\\s*\\d{1,3}\\s*[.\\-_–—)]+\\s*")
    private val ZERO_PADDED = Regex("^\\s*0\\d{1,2}\\s+")
    private val PLAIN = Regex("^\\s*\\d{1,3}\\s+(?=\\S)")
    private val SPACES = Regex("\\s+")
    private val MARKS = Regex("\\p{Mn}+")

    /**
     * Hausstempel der App: Gibt es im selben Ordner schon ein Lied mit demselben Namen (anderer Interpret),
     * heißt die Datei „Titel ~2.mp3“. Der Stempel wird überall (Anzeige, Suche, Vorschläge, Abgleich) ausgeblendet.
     */
    private val STAMP = Regex("""\s~\d{1,3}(?=(\.[A-Za-z0-9]{1,5})?$)""")

    /** Entfernt den Hausstempel („Titel ~2“ → „Titel“, auch mit Endung). */
    fun unstamp(s: String): String = s.replace(STAMP, "")

    /** Dateiname (mit Endung) mit Hausstempel [n] (n ≥ 2), z. B. „Titel ~2.mp3“. */
    fun stamped(base: String, ext: String, n: Int): String =
        unstamp(base) + (if (n >= 2) " ~$n" else "") + if (ext.isEmpty()) "" else ".$ext"

    /** Beginnt der Dateiname mit „<Zahl> <Text>“? Dient der Ordner-Mehrheitsprüfung. */
    fun looksNumbered(fileNameNoExt: String): Boolean = PLAIN.containsMatchIn(fileNameNoExt)

    /** Sind in diesem Ordner die meisten Dateien „<Zahl> <Text>“? (mind. 3 Dateien, mind. 60 %) */
    fun folderIsNumbered(fileNames: List<String>): Boolean {
        if (fileNames.size < 3) return false
        val n = fileNames.count { looksNumbered(it) }
        return n * 10 >= fileNames.size * 6
    }

    fun clean(raw: String, artist: String? = null, folderNumbered: Boolean = false): String {
        var s = tidy(raw).trim()
        s = stripExt(s)
        val artistStartsWithDigit = !artist.isNullOrBlank() && artist.first().isDigit()
        val protectedByArtist = artistStartsWithDigit && s.startsWith(artist!!, ignoreCase = true)
        if (!protectedByArtist) s = stripNumber(s, folderNumbered)
        s = s.replace('_', ' ').replace(SPACES, " ").trim().trim(*SEPS)
        if (extraStrip.isNotEmpty()) {
            for (x in extraStrip) if (x.isNotBlank()) s = s.replace(x, " ", ignoreCase = true)
            s = stripExt(s.replace(SPACES, " ").trim()).trim().trimEnd('.').trim(*SEPS)
        }
        val noArtist = stripArtistPrefix(s, artist)
        // Nummer hinter dem Interpreten: „2Pac - 01 - Titel“, „16 - ludacris - 03 - Titel“
        if (noArtist != s) s = stripNumber(noArtist, false).trim(*SEPS)
        s = titleCase(collapseRepeat(s))
        return if (s.isEmpty()) raw.trim() else s
    }

    /** Trennzeichen, die nie am Anfang oder Ende eines Namens stehen bleiben. */
    private val SEPS = charArrayOf('-', '–', '—', ' ', '_')

    /**
     * Nur Kleinbuchstaben („rob the robbers“) → Wortanfänge groß („Rob The Robbers“).
     * Sobald irgendwo ein Großbuchstabe steht („M.O.B“, „iPhone“, „deine Mutter“ mit Absicht klein?) bleibt alles wie es ist.
     */
    fun titleCase(s: String): String {
        if (s.none { it.isLetter() } || s.any { it.isUpperCase() }) return s
        val b = StringBuilder(s.length)
        var start = true
        for (c in s) {
            b.append(if (start && c.isLetter()) c.titlecaseChar() else c)
            start = c.isWhitespace() || c in "([{\"/-–—&+"
        }
        return b.toString()
    }

    /** Teilt an „ - “, aber nur außerhalb von Klammern: „Titel (feat. I - 20)“ bleibt ein Teil. */
    fun splitTop(s: String, sep: String = " - "): List<String> {
        val out = ArrayList<String>()
        var depth = 0
        var last = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '(' || c == '[' || c == '{') depth++
            else if ((c == ')' || c == ']' || c == '}') && depth > 0) depth--
            else if (depth == 0 && s.startsWith(sep, i)) { out += s.substring(last, i); i += sep.length; last = i; continue }
            i++
        }
        out += s.substring(last)
        return out
    }

    /** Bindestriche in Klammern unsichtbar machen (für Muster, die an „ - “ trennen) – [unmask] macht es rückgängig. */
    fun maskBrackets(s: String): String {
        val b = StringBuilder(s)
        var depth = 0
        for (i in s.indices) {
            val c = s[i]
            if (c == '(' || c == '[' || c == '{') depth++
            else if ((c == ')' || c == ']' || c == '}') && depth > 0) depth--
            else if (depth > 0 && (c == '-' || c == '–' || c == '—')) b.setCharAt(i, MASKS[c]!!)
        }
        return b.toString()
    }
    private val MASKS = mapOf('-' to '\u0001', '–' to '\u0002', '—' to '\u0003')
    fun unmask(s: String): String = s.replace('\u0001', '-').replace('\u0002', '–').replace('\u0003', '—')

    /**
     * Ist der Vorschlag [proposed] für [current] eher unsicher? Dann wird er bei „Alle übernehmen“ nicht mitgenommen,
     * sondern einzeln zum Prüfen gezeigt: offene/zu viele Klammern, viel weniger Text als vorher, nur Zeichen.
     */
    fun unsure(current: String, proposed: String): Boolean {
        val p = proposed.trim()
        if (p.isEmpty() || p.first() in "-–—_,;:)]}") return true
        var depth = 0
        for (c in p) { if (c in "([{") depth++ else if (c in ")]}") { depth--; if (depth < 0) return true } }
        if (depth != 0) return true
        val kp = key(p).length
        val kc = key(current).length
        if (kp < 2) return true
        // Mehr als die Hälfte der Buchstaben weg (Interpret und Nummer zusammen sind selten so lang wie der Titel)
        return kc > 0 && kp * 2 < kc && kc - kp > 20
    }

    /** Leichte Bereinigung für selbst benannte Dateien: nur doppelte Endungen („x.mp3.mp3“) und Namen-Filter, Unterstriche bleiben. */
    fun light(raw: String): String {
        var s = tidy(raw).trim()
        s = stripExt(s)
        for (x in extraStrip) if (x.isNotBlank()) s = s.replace(x, " ", ignoreCase = true)
        return stripExt(s.replace(SPACES, " ").trim()).trim().trimEnd('.').trim(*SEPS).ifEmpty { raw.trim() }
    }

    /** Dateiendungen gehören nie in den Namen („Song.mp3“ → „Song“). */
    private val EXT = Regex("\\.(mp3|wav|flac|m4a|aac|ogg|oga|opus|wma|mp4|webm|mka|aiff?|amr|3gp)(?=$|[\\s\\-_)\\]])", RegexOption.IGNORE_CASE)

    private val ARTIST_SEP = Regex("^\\s*[-–—:]\\s*")

    /** „Ice Cube - Titel“ bei Interpret „Ice Cube“ → „Titel“ (nur mit Trennstrich, und es muss etwas übrig bleiben). */
    private fun stripArtistPrefix(s: String, artist: String?): String {
        if (artist.isNullOrBlank() || artist == UNKNOWN_ARTIST) return s
        val ak = key(artist)
        if (ak.isEmpty()) return s
        // Schreibvarianten (AC/DC, AC-DC, AC DC, ACDC): nur Buchstaben/Ziffern vergleichen
        var end = -1
        for (i in 1..s.length) {
            val k = key(s.substring(0, i))
            if (k.length >= ak.length) { if (k == ak) end = i; break }
        }
        if (end < 0) return s
        // Satzzeichen am Ende des Interpreten mitnehmen („Wham! - Last Christmas“, „P.O.D. - Alive“)
        while (end < s.length && s[end] in "!?.'’") end++
        val rest = s.substring(end)
        val m = ARTIST_SEP.find(rest) ?: return s
        val r2 = rest.substring(m.value.length).trim()
        return if (r2.isBlank()) s else r2
    }

    /** Entfernt Dateiendungen überall im Namen („x.mp3.mp3“, „x.mp3 - y“, „x .mp3“). */
    fun stripExt(x: String): String {
        var s = x
        while (EXT.containsMatchIn(s)) s = s.replace(EXT, "").replace(SPACES, " ").trim()
        return s
    }

    private fun key(x: String) = fold(x).filter { it.isLetterOrDigit() }

    /** „Titel - Titel“ (die letzten beiden Teile sind bis auf Leerzeichen/Satzzeichen gleich) → „Titel“. */
    private fun collapseRepeat(s: String): String {
        val parts = splitTop(s).map { it.trim() }
        if (parts.size < 2) return s
        val a = parts[parts.size - 2]
        val b = parts.last()
        return if (key(a).isNotEmpty() && key(a) == key(b)) (parts.dropLast(2) + b).joinToString(" - ") else s
    }

    private fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Interpreten aus [pool], die [name] ähnlich sind (andere Schreibweise, Tippfehler, „X feat. Y“). */
    fun similarArtists(name: String, pool: Collection<String>): List<String> {
        val k = key(name)
        if (k.length < 3) return emptyList()
        return pool.filter { o ->
            if (o == name || o == UNKNOWN_ARTIST) return@filter false
            val ok = key(o)
            if (ok.isEmpty()) return@filter false
            ok == k ||
                (minOf(k.length, ok.length) >= 4 && (ok.contains(k) || k.contains(ok))) ||
                editDistance(k, ok) <= (if (maxOf(k.length, ok.length) >= 8) 2 else 1)
        }.distinct().take(3)
    }

    private fun stripNumber(s: String, folderNumbered: Boolean): String {
        if (s.all { it.isDigit() || it.isWhitespace() }) return s // "1979", "22": das ist der Titel
        val rx = when {
            BRACKET.containsMatchIn(s) -> BRACKET
            WITH_SEP.containsMatchIn(s) -> WITH_SEP
            ZERO_PADDED.containsMatchIn(s) -> ZERO_PADDED
            folderNumbered && PLAIN.containsMatchIn(s) -> PLAIN
            else -> return s
        }
        val rest = s.replaceFirst(rx, "")
        return if (rest.isBlank()) s else rest
    }

    fun cleanArtist(raw: String): String = tidy(raw).replace('_', ' ').replace(SPACES, " ").trim()

    private val INVISIBLE = Regex("[\\u200B-\\u200D\\u2060\\uFEFF]")
    private val UNI_SPACE = Regex("[\\p{Zs}\\u0085]")
    private val BAD_FILE_CHARS = Regex("[\\\\/:*?\"<>|]")

    /** Unsichtbare Zeichen entfernen, geschützte/Sonderleerzeichen zu normalen Leerzeichen machen (sonst greifen die Regeln nicht). */
    fun tidy(s: String): String = s.replace(INVISIBLE, "").replace(UNI_SPACE, " ").replace(STAMP, "")

    /** Anfangsbuchstabe für die Buchstabenleiste: A–Z, alles andere (Zahlen, Zeichen) unter „#“. */
    fun letterOf(name: String): String {
        val c = fold(name).firstOrNull { it.isLetterOrDigit() } ?: return "#"
        return if (c in 'a'..'z') c.uppercaseChar().toString() else "#"
    }

    /** Dateiname (ohne Endung) aus einem Titel: Zeichen, die Android in Dateinamen nicht erlaubt, werden zu „-“. */
    fun fileBaseName(title: String): String =
        stripExt(tidy(title)).replace(BAD_FILE_CHARS, "-").replace(SPACES, " ").trim().trim(*SEPS).ifEmpty { "_" }

    // ---------- Mehrfachinterpreten ----------
    private val ART_SPLIT = Regex("""\s*(?:,|;|/|&|\+|\bund\b|\band\b|\bx\b|\bfeat\.?|\bft\.?|\bfeaturing\b|\bvs\.?|\bwith\b)\s*""", RegexOption.IGNORE_CASE)
    private val ART_FEAT = Regex("""\b(?:feat\.?|ft\.?|featuring)\b""", RegexOption.IGNORE_CASE)
    private val ART_BAND = Regex("""^(the|his|her|die|seine|ihre|friends)\b""", RegexOption.IGNORE_CASE)
    /** Sieht wie ein eigener Name aus: mindestens zwei Wörter und keine Begleitband („The Wailers“, „His Orchestra“). */
    private fun ownName(s: String) = s.trim().contains(' ') && !ART_BAND.containsMatchIn(s.trim())
    @Volatile private var standalone: Map<String, String> = emptyMap()

    /**
     * Einzelne Interpreten eines Eintrags wie „A, B & C“. Aufgeteilt wird nur, wenn jeder Teil in der Bibliothek auch allein vorkommt
     * oder „feat.“ dabeisteht – so bleiben „Simon & Garfunkel“, „AC/DC“ oder „Tyler, The Creator“ ganz.
     */
    fun artistParts(artist: String): List<String> {
        if (artist == UNKNOWN_ARTIST) return listOf(artist)
        // „;“ trennt immer (so schreiben Tag-Programme mehrere Interpreten), jeder Teil wird danach wie gewohnt geprüft
        if (artist.contains(';')) {
            val known = standalone
            val l = artist.split(';').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { splitOne(it) }.map { known[fold(it)] ?: it }.distinctBy { fold(it) }
            return l.ifEmpty { listOf(artist) }
        }
        return splitOne(artist)
    }

    private fun splitOne(artist: String): List<String> {
        if (!ART_SPLIT.containsMatchIn(artist)) return listOf(artist)
        val tokens = artist.split(ART_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.size < 2) return listOf(artist)
        val known = standalone
        // ein Teil ist als Einzelinterpret bekannt und die übrigen sind eigene Namen: „Frank Sinatra & Count Basie“
        if (!ART_FEAT.containsMatchIn(artist) && !(tokens.any { fold(it) in known } && tokens.all { fold(it) in known || ownName(it) })) return listOf(artist)
        return tokens.map { known[fold(it)] ?: it }.distinct()
    }

    /** Lieder je Einzelinterpret: ein Lied mit mehreren Interpreten steht bei jedem von ihnen, die Kombination ist kein eigener Eintrag. */
    private class GroupMemo(val src: List<Track>, val size: Int, val out: java.util.SortedMap<String, List<Track>>, val alone: Map<String, String>)
    private val groupMemo = arrayOfNulls<GroupMemo>(2)

    /** Gleiche Liste noch einmal: gemerktes Ergebnis (die Interpretenliste wurde sonst bei jedem Öffnen im Haupt-Thread neu gebaut, bis zu 3 s). */
    fun groupByArtist(tracks: List<Track>): java.util.SortedMap<String, List<Track>> {
        synchronized(groupMemo) {
            groupMemo.firstOrNull { it != null && it.src === tracks && it.size == tracks.size }?.let { standalone = it.alone; return it.out }
        }
        val out = groupByArtistNow(tracks)
        synchronized(groupMemo) { groupMemo[1] = groupMemo[0]; groupMemo[0] = GroupMemo(tracks, tracks.size, out, standalone) }
        return out
    }

    private fun groupByArtistNow(tracks: List<Track>): java.util.SortedMap<String, List<Track>> {
        standalone = tracks.map { it.artist }.filter { it != UNKNOWN_ARTIST && !ART_SPLIT.containsMatchIn(it) }.associateBy { fold(it) }
        val out = java.util.TreeMap<String, List<Track>>(String.CASE_INSENSITIVE_ORDER)
        for (t in tracks) for (p in artistParts(t.artist)) { @Suppress("UNCHECKED_CAST") (out.getOrPut(p) { ArrayList<Track>() } as MutableList<Track>).add(t) }
        return out
    }

    /** Kleinschreibung ohne Akzente – für Sortierung und Suche. */
    fun fold(s: String): String =
        Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(MARKS, "")
}
