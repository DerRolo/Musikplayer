package de.musikplayer.desktop

import kotlin.random.Random

/**
 * Bookkeeping for songs queued by hand on the PC (pure functions, tested without the app).
 * Queued songs sit at queue[qStart + 1 until qEnd]. They only count as "the queue" while the current
 * song is at or after qStart: the same rule as on the phone (flagged songs directly behind the current one).
 */
object QueueBlock {
    data class Res(val queue: List<Long>, val order: List<Long>, val index: Int, val qStart: Int, val qEnd: Int, val autoFrom: Int)

    /** Queued songs not yet played, directly behind the current one. */
    fun kept(queue: List<Long>, index: Int, qStart: Int, qEnd: Int): List<Long> {
        if (index < 0 || index < qStart) return emptyList()
        val to = minOf(qEnd, queue.size)
        return if (to > index + 1) queue.subList(index + 1, to).toList() else emptyList()
    }

    /** A new list was started: put [kept] directly behind the start song again. */
    fun withKept(queue: List<Long>, order: List<Long>, index: Int, autoFrom: Int, kept: List<Long>): Res {
        if (kept.isEmpty()) return Res(queue, order, index, 0, 0, autoFrom)
        val q = queue.take(index + 1) + kept + queue.drop(index + 1)
        val auto = if (autoFrom >= 0) autoFrom + kept.size else autoFrom
        return Res(q, order + kept, index, index, index + 1 + kept.size, auto)
    }

    /** "Play next" goes before the queued songs, "Add to queue" behind them (before the suggestions). */
    fun enqueue(queue: List<Long>, order: List<Long>, index: Int, qStart: Int, qEnd: Int, autoFrom: Int, ids: List<Long>, next: Boolean): Res {
        val k = kept(queue, index, qStart, qEnd).size
        val at = if (next || k == 0) index + 1 else index + 1 + k
        val q = queue.take(at) + ids + queue.drop(at)
        val auto = if (autoFrom >= 0 && at <= autoFrom) autoFrom + ids.size else autoFrom
        return if (k > 0) Res(q, order + ids, index, qStart, index + 1 + k + ids.size, auto)
        else Res(q, order + ids, index, index, index + 1 + ids.size, auto)
    }

    /** Shuffle on/off: the current song and the queued ones stay where they are, the rest is mixed or restored. */
    fun toggleShuffle(queue: List<Long>, order: List<Long>, index: Int, qStart: Int, qEnd: Int, autoFrom: Int, shuffleOn: Boolean, rnd: Random = Random): Res {
        val now = queue.getOrNull(index)
        val kept = kept(queue, index, qStart, qEnd)
        if (shuffleOn) {
            val pool = queue.filterIndexed { i, _ -> i != index && (i < index || i > index + kept.size) }
            val q = listOfNotNull(now) + kept + pool.shuffled(rnd)
            return Res(q, order, 0, 0, if (kept.isEmpty()) 0 else 1 + kept.size, autoFrom)
        }
        val pool = order.toMutableList().also { l -> kept.forEach { l.remove(it) } }
        val pos = now?.let { pool.indexOf(it) } ?: -1
        val (q, idx) = if (pos < 0) (listOfNotNull(now) + kept + pool) to 0 else (pool.take(pos + 1) + kept + pool.drop(pos + 1)) to pos
        return Res(q, order, idx, if (kept.isEmpty()) 0 else idx, if (kept.isEmpty()) 0 else idx + 1 + kept.size, autoFrom)
    }
}
