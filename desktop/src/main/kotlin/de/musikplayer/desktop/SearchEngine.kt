package de.musikplayer.desktop

/**
 * Suche wie bei Spotify – auf Smartphone und PC derselbe Code (gleiche Treffer, gleiche Reihenfolge):
 *  - Index: alles Durchsuchbare einmal vorbereitet (klein geschrieben, ohne Akzente), nicht bei jedem Tastendruck neu.
 *  - Bewertung: ganzer Name gleich > Name beginnt so > ein Wort beginnt so > irgendwo enthalten > nur über Interpret/Album
 *    > mit Tippfehler (ein Buchstabe falsch, fehlt, doppelt oder vertauscht).
 *    Dazu etwas Gewicht für Beliebtes (oft gehört, viele Lieder).
 *  - Vorschläge beim Tippen: Suchbegriffe zum Vervollständigen („interste“ → „interstellar“, „interstellar piano“) und gemischte
 *    Top-Treffer (Titel, Interpreten, Alben, Playlists, Mixe – höchstens 3 je Art).
 */
object SearchEngine {
    const val SONG = 0; const val ARTIST = 1; const val ALBUM = 2; const val PLAYLIST = 3; const val MIX = 4; const val GENRE = 5; const val BOOK = 6

    /** Ein durchsuchbarer Eintrag. [key] = Name gefaltet, [extra] = weitere Wörter (Interpret, Album), [weight] = Beliebtheit 0–20. */
    class Item(val kind: Int, val name: String, val sub: String, val key: String, val extra: String, val weight: Int, val ref: Any?) {
        val words: List<String> = key.split(' ', '-', '(', ')', '[', ']', '/', ',', '.', '&', '!', '?', '"', '\'').filter { it.isNotEmpty() }
        /** Name in Wörter zerlegt (für die Vorschläge), einmal berechnet. */
        val keyWords: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { key.split(wordSplit).filter { x -> x.isNotEmpty() } }
        /** Zusatzwörter (Interpret, Album) einmal zerlegt – nicht bei jeder Suche neu. */
        val extraWords: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            if (extra.isEmpty()) emptyList() else extra.split(wordSplit).filter { it.isNotEmpty() }
        }
    }

    class Hit(val item: Item, val score: Int)

    private val wordSplit = Regex("[\\s\\-()\\[\\]/,.&!?\"':;]+")

    /** Bewertung 0–120 (0 = kein Treffer), mit Tippfehlern. [q] ist gefaltet und getrimmt. */
    fun score(it: Item, q: String, qWords: List<String>): Int {
        val s = exactScore(it, q, qWords)
        return if (s > 0) s else fuzzyScore(it, q, qWords)
    }

    /** Bewertung ohne Tippfehler-Toleranz (schnell). */
    private fun exactScore(it: Item, q: String, qWords: List<String>): Int {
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

    /**
     * Toleranz für Tippfehler: Ein Wort der Eingabe passt, wenn es höchstens 1 (ab 8 Buchstaben 2) Fehler hat –
     * Buchstabe vertauscht, vergessen, doppelt oder falsch. Auch als Wortanfang („beyonse“ → „beyonce“, „interstelar“ → „interstellar“).
     * Kurze Wörter (unter 4 Buchstaben) bleiben exakt, sonst käme zu viel Unsinn.
     */
    private fun fuzzyWord(qw: String, text: String, words: List<String>): Boolean {
        val tol = when { qw.length >= 8 -> 2; qw.length >= 4 -> 1; else -> return false }
        for (w in words) {
            if (kotlin.math.abs(w.length - qw.length) <= tol && editDistance(qw, w, tol) <= tol) return true
            // Wortanfang: so viele Buchstaben des Wortes vergleichen, wie getippt wurden (Tippen mitten im Wort)
            if (w.length > qw.length && editDistance(qw, w.substring(0, qw.length), tol) <= tol) return true
        }
        return false
    }

    /** Abstand zweier Wörter (Einfügen, Löschen, Ersetzen, Vertauschen zweier Nachbarn = je 1); bricht über [max] früh ab. */
    internal fun editDistance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            prev2 = prev; prev = cur
        }
        return prev[b.length]
    }


    // shortcut: feste Wortgruppen statt inhaltlicher Suche; erweitern, wenn weitere Begriffe fehlen
    private val synonyms = listOf(listOf("deutsch", "deutschland", "german"), listOf("hits", "banger", "klassiker", "best of"))

    /** Verwandte Wörter zu einem gefalteten Playlist-Namen („alte deutsche banger“ → auch „deutschland“, „hits“, „best of“). */
    fun related(key: String): String = synonyms.filter { g -> g.any { key.contains(it) } }.flatten().joinToString(" ")

    /** Einfacher Namensfilter (Playlists, Hörbücher): enthält die Eingabe – oder passt mit einem Tippfehler. Gleiche Regeln wie die Suche. */
    fun looseMatch(name: String, query: String): Boolean {
        val q = Names.fold(query.trim())
        if (q.isEmpty()) return true
        val k = Names.fold(name)
        if (k.contains(q)) return true
        if (q.length < 4) return false
        val qWords = q.split(wordSplit).filter { it.isNotEmpty() }
        val words = k.split(wordSplit).filter { it.isNotEmpty() }
        return qWords.isNotEmpty() && qWords.all { fuzzyWord(it, k, words) || k.contains(it) }
    }


    /** Wie [typoHit], aber mit schon zerlegten Wörtern (für Suchen über viele Lieder: nur einmal zerlegen). */
    fun typoHitIn(words: List<String>, w: String): Boolean = w.length >= 4 && fuzzyWord(w, "", words)

    /** Ein Suchwort (gefaltet) passt mit Tippfehler zu einem Wort im Text [hay] (gefaltet) – für Filter über mehrere Felder. */
    fun typoHit(hay: String, w: String): Boolean =
        w.length >= 4 && fuzzyWord(w, hay, hay.split(wordSplit).filter { it.isNotEmpty() })

    /** Alle Wörter der Eingabe passen ungefähr (Tippfehler erlaubt) in Name oder Zusatzwörter. */
    private fun fuzzyAll(it: Item, qWords: List<String>): Boolean {
        if (qWords.isEmpty()) return false
        return qWords.all { qw -> it.key.contains(qw) || it.extra.contains(qw) || fuzzyWord(qw, it.key, it.words) || fuzzyWord(qw, "", it.extraWords) }
    }

    /**
     * Nur bei Wörtern ohne exakten Treffer: lässt Tippfehler zu (z. B. „bohemian rapsody“) und zählt weniger als jeder echte Treffer,
     * damit richtig Geschriebenes immer vorn bleibt.
     */
    fun fuzzyScore(it: Item, q: String, qWords: List<String>): Int =
        if (q.length >= 4 && fuzzyAll(it, qWords)) 20 + it.weight / 2 else 0

    /** Alle Treffer, beste zuerst. */
    /**
     * Merkt sich beim Tippen den letzten Trefferkreis: Wer „love“ → „love s“ → „love so“ tippt, sucht nur noch unter den Treffern von eben
     * (hunderte statt 13.000 Einträge) – jeder weitere Buchstabe kostet so nur noch Bruchteile einer Millisekunde.
     * Gilt nur, wenn die neue Eingabe die alte fortsetzt (Rückschritt/anderer Text: wieder alles).
     */
    class Session {
        class Snap(val src: Any, val q: String, val cand: List<Item>)
        @Volatile var snap: Snap? = null
        /** Einträge, die zur zuletzt gesuchten Eingabe exakt passen (für die Vorschläge zum Vervollständigen). */
        fun candidates(items: List<Item>, q: String): List<Item> = snap?.takeIf { it.src === items && it.q == q }?.cand ?: items
    }

    fun hits(items: List<Item>, q: String, session: Session? = null): List<Hit> {
        val qWords = q.split(wordSplit).filter { it.isNotEmpty() }
        val prev = session?.snap
        val pool: List<Item> = if (prev != null && prev.src === items && prev.q.isNotEmpty() && q.startsWith(prev.q)) prev.cand else items
        val out = ArrayList<Hit>()
        val exact = ArrayList<Item>()
        for (i in pool.indices) { val it = pool[i]; val s = exactScore(it, q, qWords); if (s > 0) { out += Hit(it, s); exact += it } }
        if (session != null) session.snap = Session.Snap(items, q, exact)
        // Tippfehler nur, wenn es kaum echte Treffer gibt (dann über alle Einträge, auch wenn der Trefferkreis eng war)
        if (out.size < 5 && q.length >= 4) {
            val have = HashSet<Item>(exact)
            for (it in items) {
                if (it in have) continue
                val s = fuzzyScore(it, q, qWords); if (s > 0) out += Hit(it, s)
            }
        }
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
        val last = qWords[qWords.size - 1]
        for (it in items) {
            if (it.kind == GENRE) continue
            // Schnelltest: das letzte Suchwort muss irgendwo vorkommen (spart bei fast allen Einträgen die Wortzerlegung)
            if (!it.key.contains(last)) continue
            val w = it.keyWords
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
