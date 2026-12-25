package cc.joycreator.joybrush.core.shape

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.shape.Geometry.dist
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A rough stroke on its way into its clean shape (JB-2.11b). [at] is the whole stroke at one moment: 0 = as the hand drew it,
 * 1 = clean, so drawing it again and again with a rising number looks like the ink settling. Pressure, tilt and time go with
 * the place along the stroke they were drawn at, so a press that swelled a third of the way round still swells there.
 *
 * The pen still on the glass turns and sizes it: [grip] is how far the pen has gone since the shape was found. A line and a
 * curve hold their start and their end follows the pen; a closed shape holds its middle.
 */
class ShapeSettle(rough: List<PenSample>, shape: Shape, private val zoom: Float, private val density: Float) {

    private class Point(val s: PenSample, val rough: Pt, val clean: Pt)

    private val points: List<Point>
    private val pivot: Pt
    private val end: Pt
    private val closed = shape is Shape.Polygon || shape is Shape.Ellipse

    init {
        val r = rough.filter { it.isPlaceable }
        require(r.size >= 2) { "a stroke has two readings or more" }
        val rp = r.map { Pt(it.x.toDouble(), it.y.toDouble()) }
        val cum = Geometry.cumulative(rp)
        val length = cum.last().coerceAtLeast(1e-9)
        val near = 1.0 / zoom   // one screen px in document px

        // The clean path from the place the hand began, and the clean fractions of its corners.
        val path: (Double) -> Pt
        val corners: List<Pair<Double, Pt>>
        var reach = 0.2     // how far from its own place along the stroke a corner is looked for
        when (shape) {
            is Shape.Line -> { path = { t -> lerp(shape.a, shape.b, t) }; corners = emptyList() }
            is Shape.Arc -> {
                path = { t -> val a = shape.startAngle + shape.sweep * t; Pt(shape.center.x + shape.radius * cos(a), shape.center.y + shape.radius * sin(a)) }
                corners = emptyList()
            }
            is Shape.Curve -> { path = open(List(CURVE_POINTS) { shape.at(it / (CURVE_POINTS - 1.0)) }); corners = emptyList() }
            is Shape.Ellipse -> {
                val c = cos(shape.rotation); val s = sin(shape.rotation)
                val dx = rp[0].x - shape.center.x; val dy = rp[0].y - shape.center.y
                val t0 = atan2((-s * dx + c * dy) / shape.ry, (c * dx + s * dy) / shape.rx)
                val way = if (Geometry.shoelace(rp) < 0) -1.0 else 1.0
                path = open(List(CURVE_POINTS) {
                    val t = t0 + way * 2 * PI * it / (CURVE_POINTS - 1)
                    val u = shape.rx * cos(t); val v = shape.ry * sin(t)
                    Pt(shape.center.x + c * u - s * v, shape.center.y + s * u + c * v)
                })
                corners = emptyList()
            }
            is Shape.Polygon -> {
                val ring = fromStart(shape.corners, rp[0], Geometry.shoelace(rp))
                path = open(ring)
                val at = Geometry.cumulative(ring)
                corners = (1 until ring.size - 1).map { at[it] / at.last() to ring[it] }
            }
            is Shape.Arrow -> {
                path = open(shape.way)
                val at = Geometry.cumulative(shape.way)
                corners = (1..3).map { at[it] / at.last() to shape.way[it] }
                // The pen is at the tip twice: each visit is looked for nearer to itself than to the other.
                reach = min(reach, (at[3] - at[1]) / 2 / at.last())
            }
        }

        // Each clean corner belongs to the place where the hand turned it, so sides settle onto their own sides.
        val pairs = ArrayList<Pair<Double, Double>>()
        pairs += 0.0 to 0.0
        for ((t, corner) in corners) {
            var best = -1; var bestD = Double.MAX_VALUE
            for (i in rp.indices) {
                val f = cum[i] / length
                if (f <= pairs.last().first + 0.02 || f >= 0.98 || abs(f - t) > reach) continue
                val d = dist(rp[i], corner)
                if (d < bestD) { bestD = d; best = i }
            }
            if (best >= 0) pairs += cum[best] / length to t
        }
        pairs += 1.0 to 1.0

        val n = (length * zoom / (STEP_DP * density)).toInt().coerceIn(MIN_POINTS, MAX_POINTS)
        val fractions = ArrayList<Double>()
        for (i in 0..n) fractions += i.toDouble() / n
        // A corner is a reading of its own, with one close on each side, or the brush would round it off.
        for ((f, _) in pairs.subList(1, pairs.size - 1)) { val e = near / length; fractions += f - e; fractions += f; fractions += f + e }
        points = fractions.filter { it in 0.0..1.0 }.sorted().distinct().map { f ->
            var k = 1
            while (k < pairs.lastIndex && pairs[k].first < f) k++
            val (f0, t0) = pairs[k - 1]; val (f1, t1) = pairs[k]
            val t = if (f1 > f0) t0 + (t1 - t0) * (f - f0) / (f1 - f0) else t1
            val s = reading(r, cum, f * length)
            Point(s, Pt(s.x.toDouble(), s.y.toDouble()), path(t))
        }
        end = points.last().clean
        val start = points.first().clean
        val xs = points.map { it.clean.x }; val ys = points.map { it.clean.y }
        val middle = Pt((xs.min() + xs.max()) / 2, (ys.min() + ys.max()) / 2)
        val across = hypot(xs.max() - xs.min(), ys.max() - ys.min())
        // An arc that nearly closes has its two ends together: held by its start, a hair of a drag would throw it about.
        pivot = if (closed || dist(start, end) < across / 3) middle else start
    }

    /** The stroke [progress] of the way to its shape, with the pen ([gripX], [gripY]) screen px from where the shape was found. */
    fun at(progress: Double, gripX: Float = 0f, gripY: Float = 0f): List<PenSample> {
        val p = progress.coerceIn(0.0, 1.0)
        var c = 1.0; var s = 0.0
        val far = hypot(gripX, gripY)
        val slack = SLACK_DP * density
        if (far > slack) {
            // The slack is taken off rather than jumped over, so the shape starts to follow from where it is.
            val k = (far - slack) / far / zoom
            val ex = end.x - pivot.x; val ey = end.y - pivot.y
            val gx = ex + gripX * k; val gy = ey + gripY * k
            val scale = max(hypot(gx, gy) / hypot(ex, ey).coerceAtLeast(1e-9), MIN_SCALE)
            var turn = Geometry.wrap(atan2(gy, gx) - atan2(ey, ex))
            // Sizing a box should not tip it: a closed shape turns only when it is turned on purpose.
            if (closed) turn = if (abs(turn) <= TURN_SLACK) 0.0 else turn - TURN_SLACK * if (turn < 0) -1 else 1
            c = scale * cos(turn); s = scale * sin(turn)
        }
        return points.map { q ->
            val dx = q.clean.x - pivot.x; val dy = q.clean.y - pivot.y
            val x = pivot.x + dx * c - dy * s; val y = pivot.y + dx * s + dy * c
            q.s.copy(x = (q.rough.x + (x - q.rough.x) * p).toFloat(), y = (q.rough.y + (y - q.rough.y) * p).toFloat())
        }
    }

    companion object {
        private const val CURVE_POINTS = 361
        private const val STEP_DP = 3f
        private const val MIN_POINTS = 32
        private const val MAX_POINTS = 480
        private const val SLACK_DP = 8f
        private const val TURN_SLACK = 6.0 * PI / 180
        private const val MIN_SCALE = 0.05

        /** How long the ink takes to settle, and how: quick at first, then easing in. */
        const val SETTLE_MS = 280L
        fun ease(t: Double): Double { val u = 1.0 - t.coerceIn(0.0, 1.0); return 1.0 - u * u * u }

        private fun lerp(a: Pt, b: Pt, t: Double) = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

        /** By length along [p], from its first point to its last. */
        private fun open(p: List<Pt>): (Double) -> Pt {
            val cum = Geometry.cumulative(p)
            return { t ->
                val d = t.coerceIn(0.0, 1.0) * cum.last()
                var lo = 0; var hi = p.lastIndex
                while (hi - lo > 1) { val m = (lo + hi) / 2; if (cum[m] <= d) lo = m else hi = m }
                val span = cum[hi] - cum[lo]
                if (span > 0) lerp(p[lo], p[hi], (d - cum[lo]) / span) else p[lo]
            }
        }

        /** The closed ring of [corners] the way the hand went ([area]'s sign), beginning and ending at its place nearest [start]. */
        private fun fromStart(corners: List<Pt>, start: Pt, area: Double): List<Pt> {
            val ring = if (Geometry.shoelace(corners) * area < 0) corners.reversed() else corners
            val n = ring.size
            var side = 0; var on = ring[0]; var best = Double.MAX_VALUE
            for (i in 0 until n) {
                val a = ring[i]; val b = ring[(i + 1) % n]
                val l = dist(a, b)
                if (l <= 0) continue
                var t = (((start.x - a.x) * (b.x - a.x) + (start.y - a.y) * (b.y - a.y)) / (l * l)).coerceIn(0.0, 1.0)
                // Begun as good as in a corner: in the corner.
                if (t < 0.15) t = 0.0 else if (t > 0.85) t = 1.0
                val q = lerp(a, b, t)
                val d = dist(q, start)
                if (d < best) { best = d; side = if (t == 1.0) (i + 1) % n else i; on = q }
            }
            val out = arrayListOf(on)
            for (k in 1..n) { val c = ring[(side + k) % n]; if (dist(c, on) > 1e-9) out += c }
            out += on
            return out
        }

        /** The hand's reading [d] along the stroke, made between the two beside it. */
        private fun reading(r: List<PenSample>, cum: DoubleArray, d: Double): PenSample {
            var lo = 0; var hi = r.lastIndex
            while (hi - lo > 1) { val m = (lo + hi) / 2; if (cum[m] <= d) lo = m else hi = m }
            val a = r[lo]; val b = r[hi]
            val span = cum[hi] - cum[lo]
            val t = if (span > 0) ((d - cum[lo]) / span).coerceIn(0.0, 1.0).toFloat() else 0f
            fun mix(p: Float, q: Float) = if (p.isFinite() && q.isFinite()) p + (q - p) * t else if (t < .5f) p else q
            fun turn(p: Float, q: Float) = if (p.isFinite() && q.isFinite()) (p + Geometry.wrap((q - p).toDouble()) * t).toFloat() else if (t < .5f) p else q
            return a.copy(x = mix(a.x, b.x), y = mix(a.y, b.y), timeMs = a.timeMs + (b.timeMs - a.timeMs) * t,
                pressure = mix(a.pressure, b.pressure), tilt = mix(a.tilt, b.tilt), azimuth = turn(a.azimuth, b.azimuth), barrel = turn(a.barrel, b.barrel))
        }
    }
}
