package de.musikplayer.app

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Erkennt beim Abgleich (Handy ↔ PC, auch beim Übernehmen im Jam), ob ein Lied auf der anderen Seite schon da ist –
 * in vier Stufen, von ganz sicher bis „lieber nachfragen“:
 *
 *  1. Ton-Schlüssel: dieselben Musikdaten (Datei nur umbenannt oder neu getaggt) → sicher gleich.
 *  2. Früherer Name: das Handy merkt sich alte Dateinamen beim Umbenennen → sicher gleich.
 *  3. Klang-Fingerabdruck: derselbe Klang, auch in anderer Qualität/Format/Lautstärke → sicher gleich;
 *     nur ähnlich → nachfragen.
 *  4. Name und Länge (wie die Duplikat-Suche): ohne Klang-ID sicher gleich; widerspricht der Klang → nachfragen;
 *     nur gleicher Titel bei gleicher Länge → nachfragen.
 *
 * Was nachgefragt wird, ist im Abgleich NICHT angehakt. Bei sicher gleichen Liedern wird nichts kopiert; hat eine Seite
 * deutlich bessere Angaben (Interpret, sauberer Titel, Album, Genre), wird vorgeschlagen, sie zu übernehmen.
 */
object SyncMatch {
    /** Ein Lied einer Seite, wie es für den Vergleich gebraucht wird. */
    data class Side(
        val id: Long, val title: String, val artist: String, val album: String, val genre: String,
        val durationMs: Long, val fileName: String, val size: Long, val oldNames: List<String>,
        val key: String?, val fp: IntArray?,
        /** Ordner relativ zum Musikordner („2Pac/Album“) – für „Ordnung“. */
        val dir: String = ""
    ) {
        val score: Int get() = SoundId.metaScore(title, artist, album, genre, UNKNOWN_ARTIST)
        /** Schlüssel für „nicht mehr vorschlagen“ (Dateiname + Größe – bleibt gleich, auch wenn sich die Id ändert). */
        fun ignoreKey(side: String): String = "$side:${fileName.lowercase()}|$size"
        fun brief(side: String): JSONObject = JSONObject().put("id", id).put("t", title).put("a", artist).put("al", album).put("f", fileName)
            .put("d", durationMs).put("ik", ignoreKey(side))

        fun orderJson(side: String): JSONObject = brief(side).put("dir", dir)

        fun probe(i: Int) = Track(
            id = i.toLong(), path = "/sync/$i/$fileName", title = title, artist = artist.ifBlank { UNKNOWN_ARTIST },
            tagArtist = artist.ifBlank { UNKNOWN_ARTIST }, album = album, albumId = 0L, durationMs = durationMs, size = size,
            modified = 0L, albumName = album
        )
    }

    enum class Kind { New, Same, Maybe }
    data class Res(val kind: Kind, val other: Int = -1, val how: String = "")

    /** Suchhilfe über eine Seite. */
    class Pool(val items: List<Side>) {
        private val byKey = HashMap<String, Int>().also { m -> items.forEachIndexed { i, s -> s.key?.let { m.putIfAbsent(it, i) } } }
        private val byCur = HashMap<String, MutableList<Int>>().also { m ->
            items.forEachIndexed { i, s -> norm(s.fileName.substringBeforeLast('.'))?.let { m.getOrPut(it) { ArrayList() } += i } }
        }
        private val byOld = HashMap<String, MutableList<Int>>().also { m ->
            items.forEachIndexed { i, s -> s.oldNames.mapNotNull { norm(it) }.distinct().forEach { m.getOrPut(it) { ArrayList() } += i } }
        }
        private val byTitle = HashMap<String, MutableList<Int>>().also { m ->
            items.forEachIndexed { i, s -> Dupes.coreTitle(s.title).takeIf { it.length >= 3 }?.let { m.getOrPut(it) { ArrayList() } += i } }
        }
        private val fpItems = items.indices.filter { (items[it].fp?.size ?: 0) > 0 }
        private val index = if (fpItems.isEmpty()) null else SoundId.Index(fpItems.map { items[it].fp!! })
        private val matcher = Dupes.Matcher(items.mapIndexed { i, s -> s.probe(i) })
        val withPrint: Int get() = fpItems.size

        fun find(a: Side): Res {
            // 1. Ton-Schlüssel
            a.key?.let { byKey[it] }?.let { return Res(Kind.Same, it, "gleiche Datei") }
            // 2. früherer Name (in beide Richtungen: mein jetziger = dein früherer, mein früherer = dein jetziger) und gleiche Länge
            fun near(i: Int) = abs(items[i].durationMs - a.durationMs) <= 3000
            norm(a.fileName.substringBeforeLast('.'))?.let { n -> byOld[n]?.firstOrNull { near(it) }?.let { return Res(Kind.Same, it, "früherer Name") } }
            for (n in a.oldNames.mapNotNull { norm(it) }) byCur[n]?.firstOrNull { near(it) }?.let { return Res(Kind.Same, it, "früherer Name") }
            // 3. Klang
            val aFp = a.fp?.takeIf { it.isNotEmpty() }
            if (aFp != null && index != null) {
                index.best(aFp)?.let { m ->
                    val o = fpItems[m.item]
                    if (m.sure) return Res(Kind.Same, o, "gleicher Klang")
                    if (m.likely) return Res(Kind.Maybe, o, "ähnlicher Klang")
                }
            }
            // 4. Name und Länge
            matcher.find(a.probe(-1))?.let { p ->
                val o = p.id.toInt()
                val oFp = items[o].fp?.takeIf { it.isNotEmpty() }
                return if (aFp != null && oFp != null) Res(Kind.Maybe, o, "gleicher Name, anderer Klang") else Res(Kind.Same, o, "Name und Länge")
            }
            byTitle[Dupes.coreTitle(a.title)]?.firstOrNull { abs(items[it].durationMs - a.durationMs) <= 3000 }?.let { return Res(Kind.Maybe, it, "gleicher Titel") }
            return Res(Kind.New)
        }

        private fun norm(n: String): String? = Names.fold(n).filter { it.isLetterOrDigit() }.takeIf { it.length >= 3 }
    }

    // ---------- Ergebnis des Abgleichs ----------

    data class Maybe(val toPhone: Boolean, val src: Side, val other: Side, val why: String) {
        /** Hat die Seite, von der kopiert würde, die besseren Angaben? */
        val srcBetter: Boolean get() = src.score > other.score
        val ignoreKey: String get() = "m:" + src.ignoreKey(if (toPhone) "pc" else "ph")
    }

    /** Sicher dasselbe Lied, aber eine Seite hat deutlich bessere Angaben. [onPhone] = PC-Angaben aufs Handy übernehmen. */
    data class Better(val phone: Side, val pc: Side, val onPhone: Boolean) {
        val ignoreKey: String get() = "b:" + phone.ignoreKey("ph")
    }

    data class Result(
        val toPhone: List<Side>, val toPc: List<Side>, val same: Map<String, Int>,
        val maybe: List<Maybe>, val better: List<Better>, val note: String?, val ignored: Int = 0,
        /** Sicher gleiche Lieder (Handy, PC), die anders abgelegt/benannt sind – für den Reiter „Ordnung“. */
        val order: List<Pair<Side, Side>> = emptyList()
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("toPhone", JSONArray(toPhone.map { it.brief("pc") }))
            .put("toPc", JSONArray(toPc.map { it.brief("ph") }))
            .put("same", JSONObject(same.mapValues { it.value }))
            .put("maybe", JSONArray(maybe.map {
                JSONObject().put("toPhone", it.toPhone).put("src", it.src.brief(if (it.toPhone) "pc" else "ph")).put("other", it.other.brief(if (it.toPhone) "ph" else "pc"))
                    .put("why", it.why).put("srcBetter", it.srcBetter).put("ik", it.ignoreKey)
            }))
            .put("better", JSONArray(better.map { JSONObject().put("onPhone", it.onPhone).put("phone", it.phone.brief("ph")).put("pc", it.pc.brief("pc")).put("ik", it.ignoreKey) }))
            .put("note", note ?: "")
            .put("ignored", ignored)
            .put("order", JSONArray(order.groupBy { it.first.artist.ifBlank { it.second.artist } }.map { (a, l) ->
                JSONObject().put("a", a).put("items", JSONArray(l.map { (ph, pc) ->
                    JSONObject().put("ph", ph.orderJson("ph")).put("pc", pc.orderJson("pc")).put("rec", recommend(ph, pc))
                }))
            }))

        /** Ohne die Einträge, die „nicht mehr vorschlagen“ sind. */
        fun without(ig: Set<String>): Result {
            if (ig.isEmpty()) return this
            val a = toPhone.filter { it.ignoreKey("pc") !in ig }
            val b = toPc.filter { it.ignoreKey("ph") !in ig }
            val m = maybe.filter { it.ignoreKey !in ig }
            val be = better.filter { it.ignoreKey !in ig }
            val n = (toPhone.size - a.size) + (toPc.size - b.size) + (maybe.size - m.size) + (better.size - be.size)
            return copy(toPhone = a, toPc = b, maybe = m, better = be, ignored = n)
        }
    }

    /** Beide Seiten vergleichen. */
    fun compare(phone: List<Side>, pc: List<Side>, note: String?): Result {
        val phonePool = Pool(phone)
        val pcPool = Pool(pc)
        val toPhone = ArrayList<Side>(); val toPc = ArrayList<Side>()
        val maybe = ArrayList<Maybe>(); val better = ArrayList<Better>()
        val same = LinkedHashMap<String, Int>()
        val pairs = HashSet<Long>()
        val order = ArrayList<Pair<Side, Side>>()
        val orderSeen = HashSet<Long>()
        fun pairKey(ph: Int, p: Int) = (ph.toLong() shl 32) or p.toLong()
        fun addOrder(phI: Int, pI: Int) {
            if (!orderSeen.add(pairKey(phI, pI))) return
            if (orderDiffers(phone[phI], pc[pI])) order += phone[phI] to pc[pI]
        }
        fun better(ph: Side, p: Side, phI: Int, pI: Int) {
            if (!pairs.add(pairKey(phI, pI))) return
            val d = p.score - ph.score
            if (d >= 3) better += Better(ph, p, true) else if (d <= -3) better += Better(ph, p, false)
        }
        // PC → Handy
        val seenPhone = HashSet<Int>()
        pc.forEachIndexed { pI, p ->
            val r = phonePool.find(p)
            if (r.other >= 0) seenPhone += r.other
            when (r.kind) {
                Kind.New -> toPhone += p
                Kind.Same -> { same[r.how] = (same[r.how] ?: 0) + 1; better(phone[r.other], p, r.other, pI); addOrder(r.other, pI) }
                Kind.Maybe -> if (pairs.add(pairKey(r.other, pI))) maybe += Maybe(true, p, phone[r.other], r.how)
            }
        }
        // Handy → PC
        phone.forEachIndexed { phI, ph ->
            // schon von der PC-Seite her als gleich oder fraglich erkannt: nicht nochmal kopieren
            if (phI in seenPhone) return@forEachIndexed
            val r = pcPool.find(ph)
            when (r.kind) {
                Kind.New -> toPc += ph
                Kind.Same -> { better(ph, pc[r.other], phI, r.other); addOrder(phI, r.other) }
                Kind.Maybe -> if (pairs.add(pairKey(phI, r.other))) maybe += Maybe(false, ph, pc[r.other], r.how)
            }
        }
        return Result(toPhone, toPc, same, maybe, better, note, order = order)
    }

    /**
     * Welche Ordnung ist besser? 1 = Handy, 2 = PC, 0 = gleich gut. Zählt: saubere Angaben (Titel, Interpret, Album, Genre),
     * ein Album überhaupt, und ob das Lied in einem Unterordner des Interpreten liegt (Interpret/Album/Lied).
     */
    fun recommend(ph: Side, pc: Side): Int {
        fun v(x: Side) = x.score * 2 + (if (x.album.isNotBlank()) 3 else 0) + (if (x.dir.count { it == '/' } >= 1) 2 else 0) +
            (if (x.fileName.firstOrNull()?.isDigit() == true) -1 else 0)
        val a = v(ph); val b = v(pc)
        return if (a > b) 1 else if (b > a) 2 else 0
    }

    /** Anders abgelegt oder benannt? Ordner, Dateiname, Interpret, Album, Titel (ohne Groß/klein, Akzente). */
    fun orderDiffers(a: Side, b: Side): Boolean {
        fun n(s: String) = Names.fold(s)
        return n(a.dir) != n(b.dir) || n(a.fileName.substringBeforeLast('.')) != n(b.fileName.substringBeforeLast('.')) ||
            n(a.artist) != n(b.artist) || n(a.album) != n(b.album) || n(a.title) != n(b.title)
    }
}
