package de.musikplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Duplikaterkennung (Vorlage: Dateimanager): ähnlicher Name + ähnliche Dateigröße + gleiche Länge.
 * Rein über Metadaten, es wird nichts gelesen oder gelöscht.
 */
object Dupes {

    private const val NAME_SIMILARITY = 0.85
    private const val SIZE_TOLERANCE = 0.10
    private const val DURATION_TOLERANCE_MS = 2000L

    private val SUFFIX = Regex("(\\s*\\(\\d+\\)|\\s*\\[\\d+\\]|[-_ ]\\d{1,2}|[-_ ]?(kopie|copy)(\\s*\\(\\d+\\))?)$", RegexOption.IGNORE_CASE)
    private val TRACK_NO = Regex("^\\d{1,3}\\s*[-_. ]+\\s*")
    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    /** Titel ohne Klammerzusätze, nur Buchstaben/Ziffern, ohne Akzente. */
    internal fun coreTitle(title: String): String = Names.fold(title.replace(BRACKETS, " ")).filter { it.isLetterOrDigit() }

    /** Dateiname ohne Endung, ohne „(1)“, „- Kopie“, „_2“ und führende Titelnummer; nur Buchstaben/Ziffern. */
    fun normName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        var base = if (dot > 0) fileName.substring(0, dot) else fileName
        while (true) {
            val next = base.replace(SUFFIX, "").trimEnd()
            if (next == base || next.isEmpty()) break
            base = next
        }
        base = base.replace(TRACK_NO, "")
        return base.lowercase().filter { it.isLetterOrDigit() }
    }

    /** Zahlen im Namen („szene 5“ → [5]) – unterschiedliche Nummern sind verschiedene Stücke. */
    private fun digitsOf(s: String): List<String> = Regex("\\d+").findAll(s).map { it.value.trimStart('0') }.toList()
    /** Beide enden auf eine Nummer und die ist verschieden („Szene 1“ / „Szene 5“). Nur eine Nummer („Lied 2“ neben „Lied“) = eher Kopie. */
    private fun endNumbersDiffer(a: String, b: String): Boolean {
        val r = Regex("(\\d{1,3})\\D*$")
        val x = r.find(a.substringBeforeLast('.'))?.groupValues?.get(1)?.trimStart('0') ?: return false
        val y = r.find(b.substringBeforeLast('.'))?.groupValues?.get(1)?.trimStart('0') ?: return false
        return x != y
    }
    /** Beide Interpreten bekannt und keiner steckt im anderen („Louis Armstrong“ / „Van Morrison“). */
    private fun otherArtists(a: String, b: String): Boolean {
        fun c(x: String) = x.lowercase().filter { it.isLetterOrDigit() }
        val x = c(a); val y = c(b)
        if (x.length < 2 || y.length < 2 || x == "unbekannt" || y == "unbekannt" || x == "unknown" || y == "unknown") return false
        return !x.contains(y) && !y.contains(x)
    }
    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val m = max(a.length, b.length)
        if (m == 0) return 1.0
        if (abs(a.length - b.length).toDouble() / m > 0.2) return 0.0
        return 1.0 - levenshtein(a, b).toDouble() / m
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }


    /** Bearbeitungs-/Versionsvermerke aus Titel und Dateiname (Remix, Live, Acoustic …, samt Namen in der Klammer). Unterschiedlich = andere Version. */
    private val VTAG = Regex("remix|rmx|live|acoustic|instrumental|karaoke|slowed|sped|nightcore|reverb|extended|bootleg|mashup|vip|cover|demo|flip|rework|dub|version|edit")
    private fun variantSig(title: String, fileName: String): Set<String> {
        val out = HashSet<String>()
        for (src in listOf(title, fileName.substringBeforeLast('.', fileName))) {
            val segs = ArrayList<String>()
            Regex("[(\\[]([^)\\]]*)[)\\]]").findAll(src).forEach { segs += it.groupValues[1] }
            src.substringAfterLast(" - ", "").takeIf { it.isNotBlank() && src.contains(" - ") }?.let { segs += it }
            for (sg in segs) {
                val f = Names.fold(sg)
                if (VTAG.containsMatchIn(f)) out += f.filter { it.isLetterOrDigit() }.replace("original", "").replace("radio", "")
            }
        }
        return out
    }

    private fun sizeClose(a: Long, b: Long): Boolean {
        if (a == b) return true
        val m = max(a, b).toDouble()
        return m > 0 && abs(a - b) / m <= SIZE_TOLERANCE
    }

    fun find(tracks: List<Track>): List<DupGroup> {
        val list = tracks.sortedBy { it.durationMs }
        val names = list.map { normName(it.fileName) }
        val parent = IntArray(list.size) { it }
        val fps = list.map { SoundPrints.of(it)?.fp?.takeIf { f -> f.isNotEmpty() } }
        val sig = list.map { variantSig(it.title, it.fileName) }
        val diffCache = HashMap<Long, Boolean>()
        /** Sicher verschieden? Andere Remix-/Live-Vermerke, oder beide haben eine Klang-ID und die weicht deutlich ab. Klang-ID zählt am meisten. */
        fun differs(i: Int, j: Int): Boolean {
            val a = fps[i]; val b = fps[j]
            if (a != null && b != null) return diffCache.getOrPut((i.toLong() shl 32) or j.toLong()) {
                try { val m = SoundId.Index(listOf(a)).best(b); m == null || (m.overlap >= SoundId.MIN_OVERLAP / 2 && m.ber > SoundId.LIKELY_BER) } catch (e: Exception) { false }
            }
            // ohne Klang-ID: andere Nummer im Namen („Szene 1“ / „Szene 5“) oder ganz andere Interpreten (Cover) = verschieden
            return sig[i] != sig[j] || digitsOf(names[i]) != digitsOf(names[j]) || endNumbersDiffer(list[i].fileName, list[j].fileName) || otherArtists(list[i].artist, list[j].artist)
        }
        fun root(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        for (i in list.indices) {
            if (names[i].length < 3) continue
            var j = i + 1
            while (j < list.size && list[j].durationMs - list[i].durationMs <= DURATION_TOLERANCE_MS) {
                if (list[i].path != list[j].path &&
                    sizeClose(list[i].size, list[j].size) &&
                    similarity(names[i], names[j]) >= NAME_SIMILARITY &&
                    !differs(i, j)
                ) {
                    parent[root(j)] = root(i)
                }
                j++
            }
        }
        // Zweites Kriterium: gleicher Interpret + gleicher Titel (ohne Klammern wie „feat. …“), Länge ähnlich.
        // Fängt auch Lieder, die erst durch die Namens-Bereinigung gleich heißen oder leicht unterschiedlich lang sind.
        val byKey = HashMap<String, MutableList<Int>>()
        for (i in list.indices) {
            val t = list[i]
            if (t.artist == UNKNOWN_ARTIST) continue
            val core = coreTitle(t.title)
            if (core.length < 3) continue
            byKey.getOrPut(t.artistKey + "|" + core) { ArrayList() }.add(i)
        }
        for (idx in byKey.values) {
            for (a in 0 until idx.size - 1) {
                val x = list[idx[a]]
                val y = list[idx[a + 1]]
                val tol = max(6000L, (max(x.durationMs, y.durationMs) * 0.03).toLong())
                if (abs(x.durationMs - y.durationMs) <= tol && !differs(idx[a], idx[a + 1])) parent[root(idx[a + 1])] = root(idx[a])
            }
        }
        // Drittes Kriterium: Klang-ID (Fingerabdruck) – gleicher Ton, egal wie die Datei heißt oder welches Format sie hat
        val withFp = list.indices.filter { fps[it] != null }
        if (withFp.size >= 2) {
            try {
                val index = SoundId.Index(withFp.map { fps[it]!! })
                for ((k, i) in withFp.withIndex()) {
                    val m = index.best(fps[i]!!) { it == k } ?: continue
                    if (m.sure) parent[root(withFp[m.item])] = root(i)
                }
            } catch (e: Exception) { } catch (e: OutOfMemoryError) { AppLog.w("Duplikate", "Klang-ID-Vergleich übersprungen: zu wenig Speicher") }
        }
        val groups = HashMap<Int, MutableList<Track>>()
        for (i in list.indices) groups.getOrPut(root(i)) { ArrayList() }.add(list[i])
        return groups.values.filter { it.size >= 2 }.map { grade(it) }
            .sortedWith(compareBy<DupGroup> { it.albumVariant }.thenByDescending { it.level }.thenByDescending { it.confidence }.thenByDescending { it.tracks[0].size * it.tracks.size })
    }

    private fun kbps(t: Track): Int = if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0

    private fun metaQuality(t: Track): Int = SoundId.metaScore(t.title, t.artist, t.albumName, "", UNKNOWN_ARTIST)

    /** Gruppe bewerten: Stufe, Sicherheit, Empfehlung (was behalten) und Hinweise je Version. */
    private fun grade(g: List<Track>): DupGroup {
        val o = order(g)
        val best = o[0]
        val albums = o.map { it.albumName }
        val variant = albums.all { it.isNotBlank() } && albums.map { Names.fold(it) }.toSet().size == o.size
        val ident = o.all { sizeClose(it.size, best.size) && abs(it.durationMs - best.durationMs) <= DURATION_TOLERANCE_MS }
        val sameSize = o.all { it.size == best.size }
        // Klang-Vergleich jeder Version mit der empfohlenen
        val fpBest = SoundPrints.of(best)?.fp?.takeIf { it.isNotEmpty() }
        val bers = HashMap<String, Float?>()
        if (fpBest != null) {
            val idx = try { SoundId.Index(listOf(fpBest)) } catch (e: Exception) { null }
            for (t in o.drop(1)) {
                val fp = SoundPrints.of(t)?.fp?.takeIf { it.isNotEmpty() }
                bers[t.path] = if (fp != null && idx != null) idx.best(fp)?.takeIf { it.overlap >= SoundId.MIN_OVERLAP / 2 }?.ber else null
            }
        }
        val soundKnown = fpBest != null && o.drop(1).all { SoundPrints.of(it)?.fp?.isNotEmpty() == true }
        val allSure = soundKnown && o.drop(1).all { (bers[it.path] ?: 1f) <= SoundId.SURE_BER }
        val allLikely = soundKnown && o.drop(1).all { (bers[it.path] ?: 1f) <= SoundId.LIKELY_BER }
        val level: Int; val conf: Int; val label: String
        when {
            variant -> { level = 0; conf = if (allSure) 70 else 45; label = "Gleiches Lied auf verschiedenen Alben" }
            allSure -> {
                val avg = o.drop(1).map { (bers[it.path] ?: 0.3f).toDouble() }.average()
                level = 2; conf = (90 + (SoundId.SURE_BER - avg) / SoundId.SURE_BER * 10).toInt().coerceIn(90, 100); label = "Eindeutig gleich (gleicher Klang)"
            }
            allLikely -> { level = 1; conf = 80; label = "Sehr wahrscheinlich gleich (Klang ähnlich)" }
            soundKnown && !allLikely -> { level = 0; conf = 40; label = "Gleicher Titel, aber der Klang weicht ab – andere Version?" }
            ident && sameSize -> { level = 2; conf = 95; label = "Eindeutig gleich (Name, Größe und Länge)" }
            ident -> { level = 1; conf = 82; label = "Name, Größe und Länge passen" }
            else -> { level = 0; conf = 60; label = "Gleicher Titel und Interpret, Länge ähnlich" }
        }
        // Empfehlung: warum die erste Version
        val second = o[1]
        val rec = when {
            conflictCopy(second) && !conflictCopy(best) -> "Original statt Syncthing-Konfliktkopie"
            kbps(best) / 24 != kbps(second) / 24 && kbps(best) > 0 -> "höhere Qualität (~${kbps(best)} statt ~${kbps(second)} kbit/s)"
            metaQuality(best) > metaQuality(second) -> "sauberere Angaben (Titel, Interpret, Album)"
            SUFFIX.containsMatchIn(second.fileName.substringBeforeLast('.')) -> "Original statt Kopie"
            else -> "ältere Datei"
        }
        val notes = LinkedHashMap<String, String>()
        for ((i, t) in o.withIndex()) {
            val parts = ArrayList<String>()
            if (i == 0) parts += "★ Empfehlung: behalten – $rec"
            if (kbps(t) > 0) parts += "~${kbps(t)} kbit/s"
            bers[t.path]?.let { b -> parts += "Klang " + (100 - (b * 100).toInt().coerceIn(0, 100)) + " % gleich wie die Empfehlung" }
            notes[t.path] = parts.joinToString(" · ")
        }
        return DupGroup(o, sameSize, "$label · $conf %", variant, level, conf, rec, notes)
    }

    /** Dieselben Kriterien wie [find], für ein einzelnes Paar (z. B. ein Lied aus einem Jam gegen die eigene Bibliothek). */
    fun same(a: Track, b: Track): Boolean {
        val d = abs(a.durationMs - b.durationMs)
        if (d <= DURATION_TOLERANCE_MS && sizeClose(a.size, b.size)) {
            val na = normName(a.fileName)
            if (na.length >= 3 && similarity(na, normName(b.fileName)) >= NAME_SIMILARITY) return true
        }
        if (a.artist != UNKNOWN_ARTIST && a.artistKey == b.artistKey) {
            val ca = coreTitle(a.title)
            if (ca.length >= 3 && ca == coreTitle(b.title)) {
                val tol = max(6000L, (max(a.durationMs, b.durationMs) * 0.03).toLong())
                if (d <= tol) return true
            }
        }
        return false
    }

    /** Schneller Abgleich vieler Lieder gegen eine Bibliothek: Vorfilter über die Länge, dann [same]. */
    class Matcher(pool: List<Track>) {
        private val sorted = pool.sortedBy { it.durationMs }
        private val durs = LongArray(sorted.size) { sorted[it].durationMs }

        fun find(t: Track): Track? {
            val tol = max(6000L, (t.durationMs * 0.03).toLong())
            var i = java.util.Arrays.binarySearch(durs, t.durationMs - tol).let { if (it < 0) -it - 1 else it }
            while (i > 0 && durs[i - 1] >= t.durationMs - tol) i--
            while (i < sorted.size && durs[i] <= t.durationMs + tol) {
                if (same(t, sorted[i])) return sorted[i]
                i++
            }
            return null
        }
    }

    /** Erster Eintrag = Vorschlag zum Behalten: beste Qualität (Bitrate), saubere Angaben, Original statt „(1)“-Kopie, ältere zuerst. */
    /** Syncthing-Konfliktkopie („….sync-conflict-…“): entsteht, wenn beide Geräte dieselbe Datei geändert haben – nie empfehlen. */
    private fun conflictCopy(t: Track) = t.fileName.contains(".sync-conflict-", ignoreCase = true)

    private fun order(g: List<Track>): List<Track> = g.sortedWith(
        compareBy<Track> { if (conflictCopy(it)) 1 else 0 }
            .thenByDescending { kbps(it) / 24 }
            .thenByDescending { metaQuality(it) }
            .thenByDescending { it.size }
            .thenBy { if (SUFFIX.containsMatchIn(it.fileName.substringBeforeLast('.'))) 1 else 0 }
            .thenBy { it.modified }
    )
}


/** „Passt so“: Duplikat-Gruppen, die man bewusst behalten will, werden nicht mehr gezeigt (gemerkt über Neustarts). */
object DupeIgnore {
    private var keys: Set<String> = emptySet()
    private var loaded = false
    /** Ändert sich bei jeder Änderung (damit die Listen neu aufgebaut werden). */
    var tick by androidx.compose.runtime.mutableStateOf(0)
        private set

    private fun file(ctx: android.content.Context) = java.io.File(ctx.filesDir, "dupe_ignore.json")
    fun key(g: DupGroup): String = g.tracks.map { it.path.lowercase() }.sorted().joinToString("|").hashCode().toString()

    fun load(ctx: android.content.Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(ctx)
            if (f.isFile) { val a = org.json.JSONArray(f.readText()); keys = List(a.length()) { a.optString(it) }.toSet() }
        } catch (e: Exception) { }
    }

    fun ignored(g: DupGroup): Boolean { tick; return key(g) in keys }

    fun set(ctx: android.content.Context, g: DupGroup, on: Boolean) {
        load(ctx)
        keys = if (on) keys + key(g) else keys - key(g)
        try { file(ctx).writeText(org.json.JSONArray(keys.toList()).toString()) } catch (e: Exception) { }
        tick++
    }
}
