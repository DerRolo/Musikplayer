package de.musikplayer.desktop

/**
 * Suche wie bei Spotify – auf Smartphone und PC derselbe Code (gleiche Treffer, gleiche Reihenfolge):
 *  - Index: alles Durchsuchbare einmal vorbereitet (klein geschrieben, ohne Akzente), nicht bei jedem Tastendruck neu.
 *  - Bewertung: ganzer Name gleich > Name beginnt so > ein Wort beginnt so > irgendwo enthalten > nur über Interpret/Album.
 *    Dazu etwas Gewicht für Beliebtes (oft gehört, viele Lieder).
 *  - Vorschläge beim Tippen: Suchbegriffe zum Vervollständigen („interste“ → „interstellar“, „interstellar piano“) und gemischte
 *    Top-Treffer (Titel, Interpreten, Alben, Playlists, Mixe – höchstens 3 je Art).
 */
object SearchEngine {
    const val SONG = 0; const val ARTIST = 1; const val ALBUM = 2; const val PLAYLIST = 3; const val MIX = 4; const val GENRE = 5; const val BOOK = 6

    /** Ein durchsuchbarer Eintrag. [key] = Name gefaltet, [extra] = weitere Wörter (Interpret, Album), [weight] = Beliebtheit 0–20. */
    class Item(val kind: Int, val name: String, val sub: String, val key: String, val extra: String, val weight: Int, val ref: Any?) {
        val words: List<String> = key.split(' ', '-', '(', ')', '[', ']', '/', ',', '.', '&', '!', '?', '"', '\'').filter { it.isNotEmpty() }
    }

    class Hit(val item: Item, val score: Int)

    private val wordSplit = Regex("[\\s\\-()\\[\\]/,.&!?\"':;]+")

    /** Bewertung 0–120 (0 = kein Treffer). [q] ist gefaltet und getrimmt. */
    fun score(it: Item, q: String, qWords: List<String>): Int {
        if (q.isEmpty()) return 0
        val base = when {
            it.key == q -> 100
            it.key.startsWith(q) -> 90
            it.words.any { w -> w.startsWith(q) } -> 75
            it.key.contains(q) -> 55
            qWords.size > 1 && qWords.all { w -> it.key.contains(w) } -> 50
            qWords.all { w -> it.key.contains(w) || it.extra.contains(w) } -> 35
            else -> return 0
        }
        return base + it.weight
    }

    /** Alle Treffer, beste zuerst. */
    fun hits(items: List<Item>, q: String): List<Hit> {
        val qWords = q.split(wordSplit).filter { it.isNotEmpty() }
        val out = ArrayList<Hit>()
        for (it in items) { val s = score(it, q, qWords); if (s > 0) out += Hit(it, s) }
        out.sortWith(compareByDescending<Hit> { it.score }.thenBy { it.item.kind }.thenBy { it.item.key })
        return out
    }

    /** Gemischte Top-Treffer für die Vorschlagsliste: höchstens [perKind] je Art, insgesamt [max]. */
    fun top(hits: List<Hit>, perKind: Int = 3, max: Int = 7): List<Hit> {
        val n = HashMap<Int, Int>()
        val out = ArrayList<Hit>()
        for (h in hits) {
            val k = if (h.item.kind == MIX) PLAYLIST else h.item.kind
            val c = n[k] ?: 0
            if (c >= perKind) continue
            n[k] = c + 1; out += h
            if (out.size >= max) break
        }
        return out
    }

    /**
     * Suchbegriffe zum Vervollständigen: aus Namen, in denen ein Wort mit der Eingabe beginnt, die Wörter ab dort (höchstens 3).
     * Häufige zuerst; was mit der Eingabe anfängt, vor dem Rest. Höchstens [max], ohne die Eingabe selbst.
     */
    fun completions(items: List<Item>, q: String, max: Int = 4): List<String> {
        if (q.length < 2) return emptyList()
        val qWords = q.split(' ').filter { it.isNotEmpty() }
        if (qWords.isEmpty()) return emptyList()
        val count = HashMap<String, Int>()
        val first = HashMap<String, Boolean>()
        for (it in items) {
            if (it.kind == GENRE) continue
            val w = it.key.split(wordSplit).filter { x -> x.isNotEmpty() }
            for (i in w.indices) {
                // Eingabe (auch mehrere Wörter) passt ab Wort i: frühere Wörter gleich, letztes beginnt so
                if (i + qWords.size > w.size) break
                var ok = true
                for (j in qWords.indices) {
                    val a = w[i + j]; val b = qWords[j]
                    if (if (j == qWords.size - 1) !a.startsWith(b) else a != b) { ok = false; break }
                }
                if (!ok) continue
                val end = minOf(w.size, i + maxOf(qWords.size, 1) + 1)
                // das vervollständigte Wort, und mit einem Wort dahinter
                val one = w.subList(i, i + qWords.size).joinToString(" ")
                val two = w.subList(i, end).joinToString(" ")
                for (c in listOf(one, two).distinct()) {
                    if (c == q || c.length > 40) continue
                    count[c] = (count[c] ?: 0) + 1
                    if (i == 0) first[c] = true
                }
                break
            }
        }
        return count.entries.sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.key.split(' ').size == qWords.size }   // erst das ganze Wort („interstellar“)
                .thenByDescending { first[it.key] == true }
                .thenByDescending { it.value }
                .thenBy { it.key.length }
        ).take(max).map { it.key }
    }

    /** Treffer nach Art (für die Abschnitte), jede Art beste zuerst. */
    fun byKind(hits: List<Hit>): Map<Int, List<Hit>> = hits.groupBy { if (it.item.kind == MIX) PLAYLIST else it.item.kind }

    /** Reihenfolge der Abschnitte: die Art mit dem besten Treffer zuerst (bei Gleichstand: Titel, Interpreten, Alben, Playlists, Genres). */
    fun sectionOrder(byKind: Map<Int, List<Hit>>): List<Int> =
        byKind.keys.sortedWith(compareByDescending<Int> { byKind[it]?.firstOrNull()?.score ?: 0 }.thenBy { it })
}
