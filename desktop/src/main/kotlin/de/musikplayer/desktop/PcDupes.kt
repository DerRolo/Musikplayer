package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Duplikate am PC – gleiche Logik wie am Handy: Klang-ID (gleicher Ton, egal wie die Datei heißt), dazu Name/Größe/Länge
 * und Titel+Interpret. Stufen „eindeutig gleich“ / „sehr wahrscheinlich“ / „ähnlich“, Empfehlung nach Qualität und Angaben.
 */
object PcDupes {
    class Group(
        val tracks: List<PcTrack>, val level: Int, val confidence: Int, val label: String, val recommend: String, val notes: Map<String, String>
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    var groups by mutableStateOf<List<Group>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    private val SUFFIX = Regex("(\\s*\\(\\d+\\)|\\s*\\[\\d+\\]|[-_ ]\\d{1,2}|[-_ ]?(kopie|copy)(\\s*\\(\\d+\\))?)$", RegexOption.IGNORE_CASE)
    private val TRACK_NO = Regex("^\\d{1,3}\\s*[-_. ]+\\s*")
    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    private fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    private fun core(title: String) = fold(title.replace(BRACKETS, " ")).filter { it.isLetterOrDigit() }

    private fun normName(fileName: String): String {
        var base = fileName.substringBeforeLast('.', fileName)
        while (true) { val n = base.replace(SUFFIX, "").trimEnd(); if (n == base || n.isEmpty()) break; base = n }
        return fold(base.replace(TRACK_NO, "")).filter { it.isLetterOrDigit() }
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
                val f = fold(sg)
                if (VTAG.containsMatchIn(f)) out += f.filter { it.isLetterOrDigit() }.replace("original", "").replace("radio", "")
            }
        }
        return out
    }

    private fun lev(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    private fun nameSim(a: String, b: String): Double {
        if (a == b) return 1.0
        val m = max(a.length, b.length); if (m == 0) return 1.0
        if (abs(a.length - b.length).toDouble() / m > 0.2) return 0.0
        return 1.0 - lev(a, b).toDouble() / m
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
    private fun sizeClose(a: Long, b: Long): Boolean { if (a == b) return true; val m = max(a, b).toDouble(); return m > 0 && abs(a - b) / m <= 0.10 }
    private fun kbps(t: PcTrack) = if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0
    private fun meta(t: PcTrack) = SoundId.metaScore(t.title, t.artist, t.album, "", "")

    /** Syncthing-Konfliktkopie („….sync-conflict-…“): entsteht, wenn beide Geräte dieselbe Datei geändert haben – nie empfehlen. */
    private fun conflictCopy(t: PcTrack) = t.fileName.contains(".sync-conflict-", ignoreCase = true)

    private fun order(g: List<PcTrack>) = g.sortedWith(
        compareBy<PcTrack> { if (conflictCopy(it)) 1 else 0 }
            .thenByDescending { kbps(it) / 24 }.thenByDescending { meta(it) }.thenByDescending { it.size }
            .thenBy { if (SUFFIX.containsMatchIn(it.fileName.substringBeforeLast('.'))) 1 else 0 }.thenBy { it.modified }
    )

    fun scan() {
        if (busy) return
        busy = true
        scope.launch {
            try { groups = find(PcLibrary.tracks) } catch (e: Exception) { groups = emptyList() }
            busy = false
            val n = exactCount()
            if (n > 0) AppLog.i("Duplikate", "$n eindeutig doppelt")
        }
    }

    /** Gruppen eindeutig gleicher Lieder (gleicher Klang), nicht als „Passt so“ markiert – für die Glocke. */
    fun exactCount(): Int { @Suppress("UNUSED_VARIABLE") val t = ignoreTick; return groups?.count { it.level == 2 && !ignored(it) } ?: 0 }

    /** Aus der Glocke geöffnet: diese Stufe gleich als Filter. */
    var levelRequest by mutableStateOf<Int?>(null)

    /** Kennung einer Gruppe (für „Getrennt lassen“, bleibt über Neustarts erhalten). */
    fun keyOf(g: Group): String = "dup.ign." + g.tracks.map { it.rel.lowercase() }.sorted().joinToString("|").hashCode()
    fun ignored(g: Group): Boolean = Prefs.ui(keyOf(g), 0) == 1
    /** Zählt hoch, wenn sich „Passt so“ geändert hat (die Liste dann neu aufbauen). */
    var ignoreTick by mutableStateOf(0)
        private set
    fun setIgnored(g: Group, on: Boolean) { Prefs.setUi(keyOf(g), if (on) 1 else 0); ignoreTick++ }

    /** Aus der Liste entfernen (nach dem Löschen). */
    fun drop(rels: Set<String>) {
        groups = groups?.map { g -> g.tracks.filter { it.rel !in rels } to g }?.filter { it.first.size >= 2 }?.map { (l, g) -> Group(l, g.level, g.confidence, g.label, g.recommend, g.notes) }
    }

    private fun find(all: List<PcTrack>): List<Group> {
        val list = all.sortedBy { it.durationMs }
        val names = list.map { normName(it.fileName) }
        val parent = IntArray(list.size) { it }
        val fps = list.map { PcSoundPrints.of(it)?.fp?.takeIf { f -> f.isNotEmpty() } }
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
        fun root(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; var c = x; while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }; return r }
        for (i in list.indices) {
            if (names[i].length < 3) continue
            var j = i + 1
            while (j < list.size && list[j].durationMs - list[i].durationMs <= 2000) {
                if (sizeClose(list[i].size, list[j].size) && nameSim(names[i], names[j]) >= 0.85 && !differs(i, j)) parent[root(j)] = root(i)
                j++
            }
        }
        val byKey = HashMap<String, MutableList<Int>>()
        for (i in list.indices) {
            val t = list[i]; if (t.artist.isBlank()) continue
            val c = core(t.title); if (c.length < 3) continue
            byKey.getOrPut(fold(t.artist) + "|" + c) { ArrayList() }.add(i)
        }
        for (idx in byKey.values) for (a in 0 until idx.size - 1) {
            val x = list[idx[a]]; val y = list[idx[a + 1]]
            if (abs(x.durationMs - y.durationMs) <= max(6000L, (max(x.durationMs, y.durationMs) * 0.03).toLong()) && !differs(idx[a], idx[a + 1])) parent[root(idx[a + 1])] = root(idx[a])
        }
        // Klang-ID
        val withFp = list.indices.filter { fps[it] != null }
        if (withFp.size >= 2) {
            val index = SoundId.Index(withFp.map { fps[it]!! })
            for ((k, i) in withFp.withIndex()) {
                val m = index.best(fps[i]!!) { it == k } ?: continue
                if (m.sure) parent[root(withFp[m.item])] = root(i)
            }
        }
        val by = HashMap<Int, MutableList<PcTrack>>()
        for (i in list.indices) by.getOrPut(root(i)) { ArrayList() }.add(list[i])
        return by.values.filter { it.size >= 2 }.map { grade(it) }
            .sortedWith(compareByDescending<Group> { it.level }.thenByDescending { it.confidence }.thenByDescending { it.tracks[0].size * it.tracks.size })
    }

    private fun grade(g: List<PcTrack>): Group {
        val o = order(g); val best = o[0]; val second = o[1]
        val albums = o.map { it.album }
        val variant = albums.all { it.isNotBlank() } && albums.map { fold(it) }.toSet().size == o.size
        val ident = o.all { sizeClose(it.size, best.size) && abs(it.durationMs - best.durationMs) <= 2000 }
        val sameSize = o.all { it.size == best.size }
        val fpBest = PcSoundPrints.of(best)?.fp?.takeIf { it.isNotEmpty() }
        val bers = HashMap<String, Float?>()
        if (fpBest != null) {
            val idx = SoundId.Index(listOf(fpBest))
            for (t in o.drop(1)) {
                val fp = PcSoundPrints.of(t)?.fp?.takeIf { it.isNotEmpty() }
                bers[t.rel] = if (fp != null) idx.best(fp)?.takeIf { it.overlap >= SoundId.MIN_OVERLAP / 2 }?.ber else null
            }
        }
        val soundKnown = fpBest != null && o.drop(1).all { PcSoundPrints.of(it)?.fp?.isNotEmpty() == true }
        val allSure = soundKnown && o.drop(1).all { (bers[it.rel] ?: 1f) <= SoundId.SURE_BER }
        val allLikely = soundKnown && o.drop(1).all { (bers[it.rel] ?: 1f) <= SoundId.LIKELY_BER }
        val level: Int; val conf: Int; val label: String
        when {
            variant -> { level = 0; conf = if (allSure) 70 else 45; label = "Gleiches Lied auf verschiedenen Alben" }
            allSure -> {
                val avg = o.drop(1).map { (bers[it.rel] ?: 0.3f).toDouble() }.average()
                level = 2; conf = (90 + (SoundId.SURE_BER - avg) / SoundId.SURE_BER * 10).toInt().coerceIn(90, 100); label = "Eindeutig gleich (gleicher Klang)"
            }
            allLikely -> { level = 1; conf = 80; label = "Sehr wahrscheinlich gleich (Klang ähnlich)" }
            soundKnown -> { level = 0; conf = 40; label = "Gleicher Titel, aber der Klang weicht ab – andere Version?" }
            ident && sameSize -> { level = 2; conf = 95; label = "Eindeutig gleich (Name, Größe und Länge)" }
            ident -> { level = 1; conf = 82; label = "Name, Größe und Länge passen" }
            else -> { level = 0; conf = 60; label = "Gleicher Titel und Interpret, Länge ähnlich" }
        }
        val rec = when {
            conflictCopy(second) && !conflictCopy(best) -> "Original statt Syncthing-Konfliktkopie"
            kbps(best) / 24 != kbps(second) / 24 && kbps(best) > 0 -> "höhere Qualität (~${kbps(best)} statt ~${kbps(second)} kbit/s)"
            meta(best) > meta(second) -> "sauberere Angaben (Titel, Interpret, Album)"
            SUFFIX.containsMatchIn(second.fileName.substringBeforeLast('.')) -> "Original statt Kopie"
            else -> "ältere Datei"
        }
        val notes = LinkedHashMap<String, String>()
        for ((i, t) in o.withIndex()) {
            val parts = ArrayList<String>()
            if (i == 0) parts += "★ Empfehlung: behalten – $rec"
            if (kbps(t) > 0) parts += "~${kbps(t)} kbit/s"
            bers[t.rel]?.let { b -> parts += "Klang " + (100 - (b * 100).toInt().coerceIn(0, 100)) + " % gleich wie die Empfehlung" }
            notes[t.rel] = parts.joinToString(" · ")
        }
        return Group(o, level, conf, "$label · $conf %", rec, notes)
    }
}
