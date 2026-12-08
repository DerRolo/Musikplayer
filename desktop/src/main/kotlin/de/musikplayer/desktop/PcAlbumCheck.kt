package de.musikplayer.desktop

/**
 * „Alben prüfen“ am PC – gleiche Logik wie am Smartphone (AlbumCheck): Alben je (Name, Interpret), gleiche Namen mit gemeinsamem
 * Einzelinterpreten als eines; ähnlich geschriebene Alben und Alben mit nur einem Titel als Vorschläge. Entscheidungen: AlbumOk (geteilt).
 */
object PcAlbumCheck {
    data class Alb(val artist: String, val name: String, val tracks: List<RTrack>) {
        val parts: List<String> get() = Names.artistParts(artist)
    }

    private fun key(name: String) = Names.fold(name).filter { it.isLetterOrDigit() }

    /** Alben je (Name, Interpret); gleiche Namen mit gemeinsamem Einzelinterpret werden zu einem Album. */
    /**
     * Album mit einem Titel, das verdächtig aussieht (sonst sind das ganz normale Alben, von denen du nur ein Lied hast):
     * Platzhalter statt Albumname („mp3“, „Unknown“, „YouTube“), Spuren von Download-Seiten oder Kanälen
     * („yt1s.com“, „VEVO“, „Lyric Video“). Rückgabe: Grund, null = unauffällig. („A / B“ ist meist eine echte Single mit B-Seite – zählt nicht.)
     */
    fun oddSingle(album: String): String? {
        val a = album.trim()
        if (a.isEmpty()) return null
        if (Regex("(?i)^(mp3|m4a|wav|flac|ogg|aac|opus|audio|music|musik|youtube|yt|downloads?|unknown( album)?|unbekannt(es album)?|untitled|no album|kein album|album|single|tracks?|new|neu|various( artists)?|<unknown>)$").matches(a)) return "Platzhalter statt Albumname"
        if (Regex("(?i)youtube|vevo|yt1s|ytmp3|y2mate|savefrom|\\.(com|net|org|cc|to)\\b|\\.(mp3|m4a|wav)\\b|- topic\\b|lyric video|official (music )?video|official audio").containsMatchIn(a)) return "Spur eines Downloads/Kanals im Albumnamen"
        return null
    }

    fun mergedAlbums(tracks: List<RTrack>): List<Alb> {
        Names.groupByArtistOf(tracks) { it.artist }   // Einzelinterpreten bekannt machen
        val raw = tracks.filter { it.album.isNotBlank() }.groupBy { it.artist to it.album }
        val byName = raw.entries.groupBy { key(it.key.second) }
        val out = ArrayList<Alb>()
        for ((_, group) in byName) {
            // Gruppen mit gemeinsamem Einzelinterpreten zusammenfassen (Union-Find über die Interpretenteile)
            val clusters = ArrayList<MutableList<Map.Entry<Pair<String, String>, List<RTrack>>>>()
            for (e in group) {
                val p = Names.artistParts(e.key.first).map { Names.fold(it) }.toSet()
                val hit = clusters.filter { c -> c.any { o -> Names.artistParts(o.key.first).map { Names.fold(it) }.any { it in p } } }
                if (hit.isEmpty()) clusters += mutableListOf(e)
                else { val first = hit.first(); first += e; for (o in hit.drop(1)) { first += o; clusters.remove(o) } }
            }
            for (c in clusters) {
                val tr = c.flatMap { it.value }.distinctBy { it.id }
                // Anzeigename: der häufigste Interpret-Eintrag, der Albumname des größten Teils
                val artist = c.maxByOrNull { it.value.size }!!.key.first
                val name = c.maxByOrNull { it.value.size }!!.key.second
                out += Alb(artist, name, tr)
            }
        }
        return out
    }

    private fun lev(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10, "xi" to 11, "xii" to 12)
    private val SERIES_WORDS = setOf("vol", "volume", "teil", "part", "pt", "cd", "disc", "disk", "episode", "folge", "band", "chapter", "kapitel", "no", "nr")

    /**
     * Zählmarken im Albumnamen: Zahlen („2“), römische Zahlen („II“) und Wörter wie Volume/Teil/Part/CD/Folge.
     * Unterscheiden sich zwei Namen darin, sind es verschiedene Alben (Vol. 1 ≠ Vol. 2) – nie zum Zusammenführen vorschlagen.
     * Jahreszahlen (1900–2099) zählen nicht (z. B. „Remastered 2011“).
     */
    fun seriesMarks(name: String): List<String> {
        val words = Names.fold(name).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        for ((i, w) in words.withIndex()) {
            val n = w.toIntOrNull()
            when {
                n != null && n in 1900..2099 -> {}
                n != null -> out += "#$n"
                w in ROMAN && (words.size > 1) && (i > 0) -> out += "#${ROMAN[w]}"
                else -> {
                    // „vol2“, „part3“, „cd2“
                    val m = Regex("^([a-z]+)(\\d+)$").find(w)
                    if (m != null && m.groupValues[1] in SERIES_WORDS) out += "#${m.groupValues[2].toInt()}"
                }
            }
        }
        return out
    }

    /** Wie gut passen zwei Alben zusammen (0–100): Namensähnlichkeit und gemeinsame Titel. */
    class Match(val percent: Int, val name: Int, val titles: Int)

    fun match(a: Alb, b: Alb): Match {
        val ka = key(a.name); val kb = key(b.name)
        val maxLen = maxOf(ka.length, kb.length).coerceAtLeast(1)
        val nameSim = (100 * (1.0 - lev(ka, kb).toDouble() / maxLen)).toInt().coerceIn(0, 100)
        val ta = a.tracks.map { Names.fold(it.title) }.toSet(); val tb = b.tracks.map { Names.fold(it.title) }.toSet()
        val overlap = if (ta.isEmpty() || tb.isEmpty()) 0 else (100 * ta.intersect(tb).size / minOf(ta.size, tb.size))
        return Match(((nameSim * 6 + overlap * 4) / 10), nameSim, overlap)
    }

    /** Übereinstimmung einer Gruppe: schlechtester Wert gegenüber dem größten Album. */
    fun groupMatch(g: List<Alb>): Match {
        val best = g.maxByOrNull { it.tracks.size }!!
        val ms = g.filter { it !== best }.map { match(best, it) }
        return ms.minByOrNull { it.percent } ?: Match(100, 100, 100)
    }

    /** Gruppen ähnlich geschriebener Albumnamen desselben Einzelinterpreten (nicht identisch – die sind schon zusammengeführt). */
    fun similarGroups(albums: List<Alb>): List<List<Alb>> {
        val byArtist = HashMap<String, MutableList<Alb>>()
        for (a in albums) for (p in a.parts) byArtist.getOrPut(Names.fold(p)) { ArrayList() }.add(a)
        val seen = HashSet<Set<String>>()
        val out = ArrayList<List<Alb>>()
        for ((_, list) in byArtist) {
            val used = BooleanArray(list.size)
            for (i in list.indices) {
                if (used[i]) continue
                val g = mutableListOf(list[i]); val ki = key(list[i].name)
                for (j in i + 1 until list.size) {
                    if (used[j]) continue
                    val kj = key(list[j].name)
                    if (ki.length < 4 || kj.length < 4) continue
                    // Volume/Teil/römische Zahlen unterscheiden sich = verschiedene Alben
                    if (seriesMarks(list[i].name) != seriesMarks(list[j].name)) continue
                    val close = kj.startsWith(ki) || ki.startsWith(kj) || lev(ki, kj) <= (if (maxOf(ki.length, kj.length) > 10) 2 else 1)
                    // oder stark übereinstimmende Titellisten
                    val ta = list[i].tracks.map { Names.fold(it.title) }.toSet(); val tb = list[j].tracks.map { Names.fold(it.title) }.toSet()
                    val overlap = ta.intersect(tb).size
                    if (close || (overlap >= 2 && overlap * 2 >= minOf(ta.size, tb.size))) { g += list[j]; used[j] = true }
                }
                if (g.size > 1) { val sig = g.map { it.artist + "\u0000" + it.name }.toSet(); if (seen.add(sig)) out += g }
            }
        }
        return out.sortedByDescending { groupMatch(it).percent }
    }
}
