package de.musikplayer.desktop

import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** Jahreszeit für Vorschläge: Weihnachtslieder nur von Ende November bis 6. Januar. Selbst Abspielen und die Suche bleiben frei. */
object Season {
    // „noel“ und „santa“ allein bleiben draußen (Noel Gallagher, Santa Monica)
    private val XMAS = Regex("\\bchristmas\\b|\\bx-?mas\\b|weihnacht|\\bsanta claus\\b|\\bjingle bells?\\b")

    fun isChristmas(title: String, album: String, genres: Collection<String>, terms: Collection<String>): Boolean =
        XMAS.containsMatchIn((listOf(title, album) + genres + terms).joinToString(" ").lowercase())

    fun christmasTime(c: Calendar = Calendar.getInstance()): Boolean {
        val m = c.get(Calendar.MONTH); val d = c.get(Calendar.DAY_OF_MONTH)
        return (m == Calendar.NOVEMBER && d >= 24) || m == Calendar.DECEMBER || (m == Calendar.JANUARY && d <= 6)
    }

    /** true = jetzt nicht vorschlagen. */
    fun blocked(title: String, album: String, genres: Collection<String>, terms: Collection<String>): Boolean =
        !christmasTime() && isChristmas(title, album, genres, terms)
}

/**
 * „Rolo AI“-Playlists: aus dem, was die App über deine Musik weiß (Genres, Schlagwörter, Klangprofil, Hörverlauf, Neuzugänge),
 * werden Playlists gemischt – wöchentlich neu (gleicher Wochen-Seed) und bei der Suche passend zum Suchwort.
 * Keine echte KI, sondern Regeln aus deinen Daten. Handy und PC nutzen denselben Code; bei gleicher Bibliothek entstehen dieselben Listen.
 * Gespeichert wird nichts, bis du eine Liste mit „+“ zur Bibliothek hinzufügst (dann eine normale Playlist).
 */
object RoloMix {
    /** Ein Lied, wie der Generator es sieht. [key] = Pfad im gemeinsamen Ordner (auf beiden Geräten gleich). */
    class Item(val key: String, val title: String, val artist: String, val album: String, val genres: List<String>,
               val added: Long, val plays: Int, val feel: SoundFeel.Feel?, val terms: Set<String>) {
        /** Titel, Album, Genres und Schlagwörter gefaltet – einmal berechnet statt bei jeder Suche für jedes Lied (das kostete 11–26 s je Tastendruck). */
        val hay: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { listOf(Names.fold(title), Names.fold(album)) + genres.map { Names.fold(it) } + terms }
    }
    class Mix(val id: String, val name: String, val about: String, val keys: List<String>)

    /** Kalenderwoche als Seed – die Mixe wechseln jeden Montag. */
    fun weekSeed(now: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance(Locale.GERMANY).apply { timeInMillis = now; firstDayOfWeek = Calendar.MONDAY; minimalDaysInFirstWeek = 4 }
        return c.get(Calendar.YEAR) * 100L + c.get(Calendar.WEEK_OF_YEAR)
    }

    private fun f(s: String) = Names.fold(s)
    private fun pick(names: List<String>, seed: Long, salt: String) = names[Math.floorMod((seed * 31 + salt.hashCode()), names.size.toLong()).toInt()]

    /** Reihenfolge mit Fluss: immer das klanglich nächste Lied (Energie, Helligkeit, Tempo), Lieder ohne Profil dazwischen. */
    private fun flow(list: List<Item>, rnd: java.util.Random): List<Item> {
        val withF = list.filter { it.feel != null }.toMutableList()
        val without = list.filter { it.feel == null }.shuffled(rnd)
        if (withF.isEmpty()) return without
        val out = ArrayList<Item>(list.size)
        var cur = withF.removeAt(rnd.nextInt(withF.size)); out += cur
        while (withF.isNotEmpty()) {
            val c = cur.feel!!
            val next = withF.minByOrNull { val o = it.feel!!; abs(o.energy - c.energy) + abs(o.bright - c.bright) + abs(o.bpm - c.bpm) / 200f + rnd.nextFloat() * 0.08f }!!
            withF.remove(next); out += next; cur = next
        }
        // ohne Profil gleichmäßig einstreuen
        if (without.isNotEmpty()) { val step = (out.size / (without.size + 1)).coerceAtLeast(1); without.forEachIndexed { i, x -> out.add(((i + 1) * step + i).coerceAtMost(out.size), x) } }
        return out
    }

    /** Auswahl: bevorzugt Gehörtes, aber mit Zufall (Seed), höchstens 3 Lieder je Interpret. */
    private fun choose(pool: List<Item>, n: Int, rnd: java.util.Random): List<Item> {
        val scored = pool.map { it to (rnd.nextDouble() + kotlin.math.ln(1.0 + it.plays) * 0.25) }.sortedByDescending { it.second }.map { it.first }
        val perArtist = HashMap<String, Int>()
        val out = ArrayList<Item>()
        for (x in scored) { if (out.size >= n) break; val a = f(x.artist); val k = perArtist[a] ?: 0; if (k >= 3) continue; perArtist[a] = k + 1; out += x }
        return out
    }

    private val GENRE_NAMES = listOf("Dein {g}-Mix", "Tief in {g}", "{g} – frisch gemischt", "{g} ohne Pause", "Alles {g}", "{g} für zwischendurch", "Mehr {g}")
    private val CALM = listOf("Ruhig am Abend", "Leise Stunden", "Durchatmen", "Sanft & weit", "Zum Runterkommen")
    private val ENERGY = listOf("Volle Energie", "Laut & lebendig", "Antrieb", "Hoch hinaus", "Ohne Bremse")
    private val GROOVE = listOf("Im Groove", "Kopfnicken erlaubt", "In Bewegung", "Schritt für Schritt")
    private val BRIGHT = listOf("Helle Momente", "Sonnenseite", "Leicht & klar")
    private val DARK = listOf("Dunkle Töne", "Nachtschicht", "Tief & schwer")
    private val NEW = listOf("Frisch eingetroffen", "Neu bei dir", "Gerade dazugekommen")
    private val ARTIST = listOf("Rund um {a}", "{a} & Verwandtes", "Im Stil von {a}")

    /** Wöchentliche Mixe. */
    fun weekly(all: List<Item>, seed: Long = weekSeed()): List<Mix> {
        val items = all.filterNot { Season.blocked(it.title, it.album, it.genres, it.terms) }
        if (items.size < 30) return emptyList()
        val out = ArrayList<Mix>()
        fun add(kind: String, name: String, about: String, pool: List<Item>, n: Int = 30) {
            if (pool.size < 15) return
            val rnd = java.util.Random(seed * 1_000_003 + kind.hashCode())
            out += Mix("rolo:$seed:$kind", name, about, flow(choose(pool, n, rnd), rnd).map { it.key })
        }
        // Genres: die häufigsten (je Lied nur das erste Genre zählt für die Rangfolge)
        val byGenre = HashMap<String, MutableList<Item>>()
        for (x in items) for (g in x.genres.take(3)) byGenre.getOrPut(g) { ArrayList() } += x
        val topGenres = byGenre.entries.filter { it.value.size >= 20 }.sortedByDescending { it.value.size }.take(8)
        val rndG = java.util.Random(seed)
        for (e in topGenres.shuffled(rndG).take(4)) add("g:${f(e.key)}", pick(GENRE_NAMES, seed, e.key).replace("{g}", e.key), "${e.key} aus deiner Bibliothek", e.value)
        // Klang: ruhig, energisch, Groove, hell, dunkel (nach Anteilen der eigenen Bibliothek)
        val felt = items.filter { it.feel != null }
        if (felt.size >= 40) {
            val en = felt.map { it.feel!!.energy }.sorted(); val br = felt.map { it.feel!!.bright }.sorted()
            fun q(l: List<Float>, p: Double) = l[((l.size - 1) * p).toInt()]
            add("calm", pick(CALM, seed, "calm"), "ruhig, nach Klang ausgewählt", felt.filter { it.feel!!.energy <= q(en, 0.25) })
            add("energy", pick(ENERGY, seed, "energy"), "kraftvoll, nach Klang ausgewählt", felt.filter { it.feel!!.energy >= q(en, 0.75) })
            add("groove", pick(GROOVE, seed, "groove"), "gleichmäßiger Puls, 95–130 BPM", felt.filter { it.feel!!.bpm in 95f..130f && it.feel!!.pulse >= 0.5f })
            if (seed % 2 == 0L) add("bright", pick(BRIGHT, seed, "bright"), "hell im Klang", felt.filter { it.feel!!.bright >= q(br, 0.75) })
            else add("dark", pick(DARK, seed, "dark"), "dunkel im Klang", felt.filter { it.feel!!.bright <= q(br, 0.25) })
        }
        // Höchstens ein Mix zur Jahreszeit – alle anderen richten sich weiter nur nach deinem Geschmack
        if (Season.christmasTime()) add("season", "Weihnachtszeit", "Weihnachtslieder aus deiner Bibliothek", items.filter { Season.isChristmas(it.title, it.album, it.genres, it.terms) })
        else if (felt.size >= 40) {
            val en = felt.map { it.feel!!.energy }.sorted()[felt.size / 2]; val br = felt.map { it.feel!!.bright }.sorted()[felt.size / 2]
            when (Calendar.getInstance().get(Calendar.MONTH)) {
                in Calendar.MARCH..Calendar.MAY -> add("season", "Frühlingsluft", "hell im Klang", felt.filter { it.feel!!.bright >= br })
                in Calendar.JUNE..Calendar.AUGUST -> add("season", "Sommertage", "hell und lebhaft", felt.filter { it.feel!!.bright >= br && it.feel!!.energy >= en })
                in Calendar.SEPTEMBER..Calendar.NOVEMBER -> add("season", "Herbstfarben", "warm und ruhig", felt.filter { it.feel!!.bright <= br && it.feel!!.energy <= en })
                else -> add("season", "Winterabend", "ruhig im Klang", felt.filter { it.feel!!.energy <= en })
            }
        }
        // Neu: die letzten 60 Tage
        val since = System.currentTimeMillis() - 60L * 24 * 3600 * 1000
        add("new", pick(NEW, seed, "new"), "neu in den letzten 60 Tagen", items.filter { it.added >= since }, 40)
        // Rund um die meistgehörten Interpreten: deren Lieder + Lieder ihres Hauptgenres
        val byArtist = items.groupBy { f(it.artist) }.filterKeys { it.isNotBlank() }
        val topArtists = byArtist.entries.sortedByDescending { e -> e.value.sumOf { it.plays } }.take(6).shuffled(java.util.Random(seed + 7)).take(2)
        for (e in topArtists) {
            val name = e.value.first().artist
            val g = e.value.flatMap { it.genres.take(1) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val near = if (g == null) emptyList() else items.filter { g in it.genres && f(it.artist) != e.key }
            val rnd = java.util.Random(seed + e.key.hashCode())
            val pool = choose(e.value, 12, rnd) + choose(near, 18, rnd)
            if (pool.size >= 15) out += Mix("rolo:$seed:a:${e.key}", pick(ARTIST, seed, e.key).replace("{a}", name), "$name und Ähnliches", flow(pool, rnd).map { it.key })
        }
        return out
    }

    /** Verwandte Suchwörter (beide Richtungen), damit „Christmas“ auch „Weihnachten“ findet. */
    private val SYN = listOf(
        setOf("christmas", "xmas", "weihnacht", "weihnachten", "advent", "noel"),
        setOf("sad", "traurig", "melancholisch", "melancholic", "melancholy"),
        setOf("happy", "frohlich", "gute laune", "feel good", "feelgood"),
        setOf("chill", "entspannt", "relax", "relaxing", "chillout"),
        setOf("party", "feiern", "dance", "tanzen"),
        setOf("love", "liebe", "romantic", "romantisch"),
        setOf("summer", "sommer"), setOf("winter"), setOf("workout", "sport", "training", "gym"),
        setOf("film", "soundtrack", "filmmusik", "score", "movie"),
        setOf("sleep", "schlafen", "einschlafen"), setOf("study", "lernen", "fokus", "focus")
    )
    private val QUERY_NAMES = listOf("{Q} – gemischt von {C}", "Alles mit {Q}", "{Q}-Stimmung", "Ganz {Q}", "Dein {Q}-Mix")

    /** Playlists zum Suchwort (mindestens 8 Treffer in Titel, Album, Genres oder Schlagwörtern). */
    fun forQuery(items: List<Item>, query: String, creator: String, seed: Long = weekSeed()): List<Mix> {
        val q = f(query).trim()
        if (q.length < 3) return emptyList()
        val words = (SYN.firstOrNull { s -> s.any { it == q || (q.length >= 4 && it.startsWith(q)) } } ?: setOf(q))
        fun hit(x: Item): Boolean = words.any { w -> x.hay.any { it.contains(w) } }
        val pool = items.filter { hit(it) && ("christmas" in words || !Season.blocked(it.title, it.album, it.genres, it.terms)) }
        if (pool.size < 8) return emptyList()
        val label = query.trim().replaceFirstChar { it.titlecase(Locale.GERMANY) }
        val rnd = java.util.Random(seed * 13 + q.hashCode())
        val out = ArrayList<Mix>()
        out += Mix("rolo:$seed:q:$q", pick(QUERY_NAMES, seed, q).replace("{Q}", label).replace("{C}", creator), "${pool.size} passende Lieder", flow(choose(pool, 50, rnd), rnd).map { it.key })
        val felt = pool.filter { it.feel != null }
        if (felt.size >= 30) {
            val med = felt.map { it.feel!!.energy }.sorted()[felt.size / 2]
            val calm = felt.filter { it.feel!!.energy < med }; val lively = felt.filter { it.feel!!.energy >= med }
            out += Mix("rolo:$seed:q:$q:calm", "$label · ruhig", "die ruhigeren", flow(choose(calm, 30, rnd), rnd).map { it.key })
            out += Mix("rolo:$seed:q:$q:lively", "$label · lebhaft", "die lebhafteren", flow(choose(lively, 30, rnd), rnd).map { it.key })
        }
        return out
    }
}
