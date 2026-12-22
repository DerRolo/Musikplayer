import de.musikplayer.desktop.QueueBlock
import kotlin.random.Random

var fails = 0; var checks = 0
fun check(name: String, ok: Boolean, info: String = "") { checks++; if (!ok) { fails++; println("FAIL  $name  $info") } }

/** Mini player that mirrors the queue handling of Local.kt (same rules, same helper calls). */
class Sim(ids: List<Long>, start: Int = 0, var shuffle: Boolean = false, var repeat: Int = 0, val rnd: Random = Random(1)) {
    var order = ids; var queue = ids; var index = start; var qStart = 0; var qEnd = 0; var autoFrom = -1
    var ended = false
    private fun set(r: QueueBlock.Res) { queue = r.queue; order = r.order; index = r.index; qStart = r.qStart; qEnd = r.qEnd; autoFrom = r.autoFrom }
    val kept get() = QueueBlock.kept(queue, index, qStart, qEnd)
    fun enqueue(ids: List<Long>, next: Boolean) = set(QueueBlock.enqueue(queue, order, index, qStart, qEnd, autoFrom, ids, next))
    fun startList(ids: List<Long>, want: Int, sh: Boolean = false) {
        val k = kept
        order = ids; queue = ids; shuffle = sh; autoFrom = -1; index = want
        if (sh) { val now = ids[want]; queue = listOf(now) + ids.filter { it != now }.shuffled(rnd); index = 0 }
        set(QueueBlock.withKept(queue, order, index, autoFrom, k))
    }
    fun radio(ids: List<Long>) { val k = kept; order = ids; queue = ids; index = 0; shuffle = false; repeat = 0; autoFrom = ids.size; set(QueueBlock.withKept(queue, order, index, autoFrom, k)) }
    fun toggleShuffle() { shuffle = !shuffle; set(QueueBlock.toggleShuffle(queue, order, index, qStart, qEnd, autoFrom, shuffle, rnd)) }
    fun jump(i: Int) { index = i.coerceIn(0, queue.size - 1) }
    fun prev() { if (index > 0) index-- }
    /** Natural end / skip, same branches as Local.kt "next". */
    fun next() {
        when {
            repeat == 1 -> {}
            index + 1 < queue.size -> index++
            repeat == 2 && queue.isNotEmpty() -> { if (shuffle) queue = queue.shuffled(rnd); index = 0; qStart = 0; qEnd = 0 }
            else -> ended = true
        }
    }
    val cur get() = queue[index]
    fun upcoming() = queue.drop(index + 1)
}

fun main() {
    val lib = (1L..10L).toList()
    val q1 = listOf(101L, 102L)

    // 1. Start another list: queue stays right behind the new song (Zufall aus / an)
    for (sh in listOf(false, true)) {
        val s = Sim(lib, 0); s.enqueue(q1, false)
        s.startList(listOf(20L, 21L, 22L, 23L), 1, sh)
        check("start new list sh=$sh: playing song first", s.cur == 21L, "${s.queue}")
        check("start new list sh=$sh: queue next", s.upcoming().take(2) == q1, "${s.queue}")
        check("start new list sh=$sh: no song lost", s.queue.sorted() == (listOf(20L, 21L, 22L, 23L) + q1).sorted(), "${s.queue}")
    }
    // 2. Play next / add to queue order and again after a second start
    run {
        val s = Sim(lib, 2); s.enqueue(listOf(101L), false); s.enqueue(listOf(102L), false); s.enqueue(listOf(100L), true)
        check("order next/queue", s.upcoming().take(3) == listOf(100L, 101L, 102L), "${s.queue}")
        s.next(); check("after next the queue shrinks", s.kept == listOf(101L, 102L), "${s.kept}")
        s.startList(listOf(30L, 31L), 0)
        check("kept after next + start", s.upcoming().take(2) == listOf(101L, 102L), "${s.queue}")
    }
    // 3. Radio keeps the queue and the suggestions stay behind it
    run {
        val s = Sim(lib, 0); s.enqueue(q1, false)
        s.radio(listOf(50L, 51L, 52L))
        check("radio keeps queue", s.upcoming().take(2) == q1 && s.cur == 50L, "${s.queue}")
        check("radio: suggestions after list+queue", s.autoFrom == 3 + 2, "${s.autoFrom}")
    }
    // 4. Jump back before the queue: it must NOT count any more (the old bug), and counts again when reached
    run {
        val s = Sim(lib, 5); s.enqueue(q1, false)          // queue at 6,7
        s.jump(2)
        check("back before queue: nothing kept", s.kept.isEmpty(), "${s.kept}")
        s.startList(listOf(40L, 41L), 0)
        check("back-jump then new list: normal songs are not copied", s.queue == listOf(40L, 41L), "${s.queue}")
    }
    run {
        val s = Sim(lib, 5); s.enqueue(q1, false)
        s.next(); s.prev()                                  // into queue and back out
        check("prev into the playing song keeps queue", s.kept == q1, "${s.kept}")
        s.next(); s.next(); check("walk through queue", s.cur == 102L && s.kept.isEmpty(), "${s.cur} ${s.kept}")
        s.prev(); check("prev inside queue: previous queued song is next again", s.kept == listOf(102L), "${s.kept}")
    }
    // 5. Repeat list: wrap-around must reset the queue marks (the old bug)
    for (sh in listOf(false, true)) {
        val s = Sim(listOf(1L, 2L, 3L), 2, sh, repeat = 2); s.enqueue(listOf(101L), false)
        s.next(); s.next()                                   // 101 played, wrap
        check("repeat all sh=$sh wraps", s.index == 0, "${s.index}")
        check("repeat all sh=$sh: no phantom queue", s.kept.isEmpty(), "${s.kept}")
        s.startList(listOf(60L, 61L), 0)
        check("repeat all sh=$sh: new list clean", s.queue == listOf(60L, 61L), "${s.queue}")
    }
    // 6. Repeat song / once / off at the last song with a queue
    run {
        val s = Sim(listOf(1L, 2L), 1, repeat = 1); s.enqueue(q1, false)
        s.next(); check("repeat song stays", s.cur == 2L && s.kept == q1)
        val t = Sim(listOf(1L, 2L), 1, repeat = 0); t.enqueue(q1, false)
        t.next(); t.next()
        check("repeat off: plays queue then ends", t.cur == 102L && !t.ended)
        t.next(); check("repeat off: end after queue", t.ended)
        val u = Sim(listOf(1L, 2L), 1, repeat = 0); u.next(); check("last song without queue ends", u.ended)
    }
    // 7. Shuffle toggle mid-song keeps queue; off restores order; twice stays stable
    for (round in 0 until 20) {
        val s = Sim(lib, 3, rnd = Random(round)); s.enqueue(q1, false); s.enqueue(listOf(100L), true)
        val expectNext = listOf(100L, 101L, 102L)
        s.toggleShuffle()
        check("shuffle on keeps queue r=$round", s.cur == 4L && s.upcoming().take(3) == expectNext, "${s.queue}")
        check("shuffle on: all songs present r=$round", s.queue.sorted() == (lib + q1 + 100L).sorted(), "${s.queue}")
        s.next(); s.toggleShuffle()
        check("shuffle off mid-song keeps queue r=$round", s.upcoming().take(2) == listOf(101L, 102L), "${s.queue}")
        check("shuffle off: current song continues in list order", s.cur == 100L && s.index == s.queue.indexOf(100L))
    }
    // 8. Shuffle toggle without queue behaves like before
    run { val s = Sim(lib, 3); s.toggleShuffle(); check("shuffle w/o queue: current first", s.index == 0 && s.cur == 4L && s.queue.size == 10); s.toggleShuffle(); check("shuffle off restores", s.queue == lib && s.cur == 4L) }
    // 9. Enqueue on empty / at the last song / with suggestions behind the list
    run {
        val s = Sim(listOf(1L, 2L), 1); s.autoFrom = 2; s.queue = s.queue + 900L
        s.enqueue(listOf(101L), false)
        check("queue goes before suggestions", s.queue == listOf(1L, 2L, 101L, 900L) && s.autoFrom == 3, "${s.queue} ${s.autoFrom}")
    }
    // 10. Hand-over round trip phone <-> PC: qn count rebuilds the same queue
    run {
        val s = Sim(lib, 4); s.enqueue(q1, false)
        val qn = s.kept.size
        val t = Sim(s.queue.drop(s.index), 0); t.qStart = 0; t.qEnd = minOf(1 + qn, t.queue.size)
        check("adopt: queue restored from count", t.kept == q1, "${t.kept}")
        t.startList(listOf(70L, 71L), 0)
        check("adopt then new list", t.upcoming().first() == 101L)
    }
    // 11. Fuzz: random operations never lose or invent songs
    for (seed in 0 until 300) {
        val r = Random(seed); val s = Sim(lib.toList(), r.nextInt(10), r.nextBoolean(), r.nextInt(4), Random(seed))
        var expected = s.queue.size
        repeat(40) {
            when (r.nextInt(8)) {
                0 -> { s.enqueue(listOf(1000L + r.nextInt(50)), r.nextBoolean()); expected++ }
                1 -> { s.toggleShuffle() }
                2 -> s.next()
                3 -> s.prev()
                4 -> s.jump(r.nextInt(s.queue.size))
                5 -> { val k = s.kept.size; val l = (200L..204L).toList(); s.startList(l, r.nextInt(5), r.nextBoolean()); expected = 5 + k }
                6 -> { val k = s.kept.size; s.radio((300L..303L).toList()); expected = 4 + k }
                else -> {}
            }
            check("fuzz $seed size", s.queue.size == expected || s.queue.size == s.order.size, "size=${s.queue.size} exp=$expected")
            check("fuzz $seed index in range", s.index in 0 until s.queue.size, "index=${s.index}")
            check("fuzz $seed kept inside queue", s.kept.size <= s.queue.size - s.index - 1, "")
        }
    }
    println("$checks Prüfungen, $fails Fehler")
    if (fails > 0) kotlin.system.exitProcess(1)
}
