package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.hypot

/**
 * Several lines made into one: the way back from a cut, and two lines that should have been one. Pure.
 *
 * The lines are put end to end, always the two nearest free ends first, turning a line round where that is nearer; a gap is
 * crossed straight. A reading two pieces share (a cut leaves it in both) is kept once, so a line cut and joined again has the
 * pen's own readings back, in their own time.
 *
 * The joined line keeps the look of the longest one (brush, colour, width, seed), and the place and name of the lowest, which
 * is the name a cut line's first piece kept.
 */
object LineJoin {
    /** Why these cannot be joined, in words, or null. */
    fun refusal(lines: List<StrokeRecord>): String? = when {
        lines.size < 2 -> "Select two lines or more to join them."
        lines.size > MOST -> "Join up to $MOST lines at a time."
        lines.any { it.locked } -> "Unlock the lines first."
        lines.any { it.samples.isEmpty() } -> "One of these has nothing to join."
        lines.any { it.capturedPhysicalSource != null } -> "One of these is a copied piece of a picture, so it cannot be joined."
        else -> null
    }

    /** One line out of [lines] (two or more, no [refusal]). */
    fun join(lines: List<StrokeRecord>): StrokeRecord {
        require(refusal(lines) == null) { refusal(lines) ?: "" }
        val lowest = lines.minBy { it.seq }
        val look = lines.maxBy { length(it.samples) }
        val free = lines.sortedBy { it.seq }.mapTo(ArrayList()) { it.samples }
        // The nearest two ends of all are joined first, then the nearest again, until one is left.
        while (free.size > 1) {
            var best = Double.POSITIVE_INFINITY; var ai = 0; var bi = 1; var how = 0
            for (i in free.indices) for (j in i + 1 until free.size) for (k in 0..3) {
                val p = if (k and 1 == 0) free[i].last() else free[i].first()
                val q = if (k and 2 == 0) free[j].first() else free[j].last()
                val d = hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble())
                if (d < best) { best = d; ai = i; bi = j; how = k }
            }
            val a = free[ai]; val b = free[bi]
            val one = when (how) {
                0 -> link(a, b)
                1 -> link(turned(b), a)
                2 -> link(a, turned(b))
                else -> link(b, a)
            }
            free.removeAt(bi); free[ai] = one
        }
        return look.copy(id = lowest.id, seq = lowest.seq, groupId = lowest.groupId, samples = free[0],
            washFrame = frame(lines, look))
    }

    /**
     * Where the joined line's paper texture lies. Every line that was ever moved carries such a frame, an ink line too (which
     * never looks at it), so differing frames are the usual case and no reason to refuse. The longest line keeps its texture;
     * one bent in perspective cannot be carried past its own line, so there the texture lies as on a new line.
     */
    private fun frame(lines: List<StrokeRecord>, look: StrokeRecord) = look.washFrame?.takeIf { f ->
        lines.all { it.washFrame == f } || f.m20 == 0.0 && f.m21 == 0.0
    }

    /** [b] after [a]. Their own times are kept while they run on; otherwise [b] starts when a steady hand would reach it. */
    private fun link(a: List<PenSample>, b: List<PenSample>): List<PenSample> {
        val end = a.last(); val start = b.first()
        val gap = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble())
        if (gap == 0.0 && start.timeMs == end.timeMs) return a + b.drop(1)
        val steady = pace(a, b)
        val runsOn = start.timeMs > end.timeMs && start.timeMs - end.timeMs < LONGEST_REST_MS
        val shift = if (runsOn) 0.0 else end.timeMs + maxOf(1.0, gap / steady) - start.timeMs
        val rest = if (gap == 0.0) b.drop(1) else b
        return a + rest.map { if (shift == 0.0) it else it.copy(timeMs = it.timeMs + shift) }
    }

    /** The same readings from the other end, the clock still going forward. */
    private fun turned(s: List<PenSample>): List<PenSample> {
        val first = s.first().timeMs; val last = s.last().timeMs
        return s.asReversed().map { it.copy(timeMs = first + (last - it.timeMs)) }
    }

    /** Document pixels in a millisecond over both lines, never standing still. */
    private fun pace(a: List<PenSample>, b: List<PenSample>): Double {
        val ms = a.last().timeMs - a.first().timeMs + b.last().timeMs - b.first().timeMs
        val v = if (ms > 0.0) (length(a) + length(b)) / ms else 0.0
        return if (v.isFinite() && v > 0.05) v else 0.05
    }

    private fun length(s: List<PenSample>): Double {
        var d = 0.0
        for (i in 1 until s.size) d += hypot((s[i].x - s[i - 1].x).toDouble(), (s[i].y - s[i - 1].y).toDouble())
        return d
    }

    private const val LONGEST_REST_MS = 2000.0
    private const val MOST = 200
}
