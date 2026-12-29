package cc.joycreator.joybrush.core.shape

import cc.joycreator.joybrush.core.input.PenSample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hold-to-shape (JB-2.11b): is the pen being held still at the end of a stroke that is meant as a shape? One per stroke.
 *
 * Pure arithmetic on times and points: no clock, no view. The canvas hands it the stroke's readings in document px and asks
 * [tick] when the hold may be over ([msLeft]); a pen that is quite still sends no events, so somebody has to ask.
 *
 * What never becomes a shape, however long it is held:
 *  - anything the size of handwriting: neither side of it reaches [MIN_SIZE_DP] on the screen;
 *  - a slow, careful line: it was drawn slower than [CAREFUL_DP_S], so its wobbles are meant;
 *  - a scribble: [ShapeRecognizer] says it is no shape. It is asked once, and a stroke it refuses stays as drawn.
 */
class HoldToShape(
    /** Screen px per document px when the stroke began. */
    screenPerDoc: Float,
    /** Display density: every distance here is a length on the glass. */
    density: Float,
    /** How long the pen is held still; 0 or less: never. */
    private val holdMs: Long,
    private val recognize: (List<PenSample>, Float) -> Shape? = ShapeRecognizer::recognize,
) {
    private val zoom = if (screenPerDoc.isFinite() && screenPerDoc > 0f) screenPerDoc else 1f
    private val dp = if (density.isFinite() && density > 0f) density else 1f

    private val samples = ArrayList<PenSample>()
    /** The first reading of the pen's stillness: everything since fits in [STILL_DP]. Judged by the space it all takes and not
     *  by the way from one reading, or a hand's tremble near the edge would start the wait again. */
    private var anchor = 0
    private var x0 = 0f; private var y0 = 0f; private var x1 = 0f; private var y1 = 0f

    /** The hold has been judged: a shape was found or was not, and there is no second look. */
    var decided = false
        private set

    fun add(s: PenSample) {
        if (decided || holdMs <= 0 || !s.isPlaceable || s.predicted) return
        samples += s
        if (samples.size > 1 && fits(s)) return
        // It moved: as many of the last readings as still fit are the new stillness.
        x0 = s.x; x1 = s.x; y0 = s.y; y1 = s.y
        anchor = samples.lastIndex
        while (anchor > 0 && fits(samples[anchor - 1])) anchor--
    }

    /** Takes [s] into the space of the stillness if it fits there. */
    private fun fits(s: PenSample): Boolean {
        val a = minOf(x0, s.x); val b = minOf(y0, s.y); val c = maxOf(x1, s.x); val d = maxOf(y1, s.y)
        if (hypot(c - a, d - b) * zoom > STILL_DP * dp) return false
        x0 = a; y0 = b; x1 = c; y1 = d
        return true
    }

    /** Milliseconds until the hold is over if the pen stays where it is, or null when nothing is waited for. */
    fun msLeft(nowMs: Double): Long? {
        if (decided || holdMs <= 0 || samples.isEmpty()) return null
        return max(0L, holdMs - (nowMs - samples[anchor].timeMs).toLong())
    }

    /** The stroke's shape, once, when the pen has been still long enough; null before that and when it is no shape. */
    fun tick(nowMs: Double): Shape? {
        if (msLeft(nowMs) != 0L) return null
        decided = true
        val drawn = drawn()
        if (!isMeant(drawn)) return null
        return recognize(drawn, zoom)?.takeIf { goesStraightOn(drawn, it) }?.let(::straightened)
    }

    /** The stroke without the pen's trembling on the spot at the end of it. */
    fun drawn(): List<PenSample> = samples.subList(0, minOf(anchor + 1, samples.size)).toList()

    private fun isMeant(p: List<PenSample>): Boolean {
        if (p.size < 2) return false
        val w = (p.maxOf { it.x } - p.minOf { it.x }) * zoom
        val h = (p.maxOf { it.y } - p.minOf { it.y }) * zoom
        if (max(w, h) < MIN_SIZE_DP * dp) return false
        var length = 0.0
        for (i in 1 until p.size) length += hypot(p[i].x - p[i - 1].x, p[i].y - p[i - 1].y)
        val seconds = (p.last().timeMs - p.first().timeMs) / 1000.0
        return seconds <= 0.0 || length * zoom / seconds >= CAREFUL_DP_S * dp
    }

    /** The hand went about as far as the shape is long. A written word along a line, or a zigzag, went much further. */
    private fun goesStraightOn(p: List<PenSample>, s: Shape): Boolean {
        val at = p.map { Pt(it.x.toDouble(), it.y.toDouble()) }
        val hand = Geometry.pathLength(Geometry.rdp(at, (WOBBLE_DP * dp / zoom).toDouble()).map { at[it] })
        val clean = when (s) {
            is Shape.Line -> Geometry.dist(s.a, s.b)
            is Shape.Arc -> s.radius * abs(s.sweep)
            is Shape.Curve -> Geometry.pathLength(List(41) { s.at(it / 40.0) })
            is Shape.Ellipse -> PI * (3 * (s.rx + s.ry) - sqrt((3 * s.rx + s.ry) * (s.rx + 3 * s.ry)))
            is Shape.Polygon -> Geometry.pathLength(s.corners + s.corners.first())
            is Shape.Arrow -> Geometry.pathLength(s.way)
        }
        return hand <= clean * MAX_DETOUR
    }

    companion object {
        /** A wobble smaller than this is the hand, not the drawing. */
        const val WOBBLE_DP = 4f
        const val MAX_DETOUR = 1.25
        /** 1 mm across: a resting pen trembles in less. */
        const val STILL_DP = 6f
        /** 11 mm: larger than handwriting, smaller than anything drawn as a shape with a pen on a phone. */
        const val MIN_SIZE_DP = 72f
        /** 9.5 mm a second. A sketched line goes ten times that; a traced one stays below it. */
        const val CAREFUL_DP_S = 60f

        /** A box or an oval drawn within a hand's error of upright is upright. A line keeps the slant it was given. */
        private const val UPRIGHT = 3.0 * PI / 180

        internal fun straightened(s: Shape): Shape = when (s) {
            is Shape.Polygon -> {
                val c = s.corners
                val lean = offUpright(atan2(c[1].y - c[0].y, c[1].x - c[0].x))
                if (c.size == 4 && isBox(c) && abs(lean) < UPRIGHT) {
                    val mx = c.sumOf { it.x } / 4; val my = c.sumOf { it.y } / 4
                    val k = cos(-lean); val n = sin(-lean)
                    Shape.Polygon(c.map { Pt(mx + (it.x - mx) * k - (it.y - my) * n, my + (it.x - mx) * n + (it.y - my) * k) })
                } else s
            }
            is Shape.Ellipse -> offUpright(s.rotation).let { if (s.rx != s.ry && abs(it) < UPRIGHT) s.copy(rotation = s.rotation - it) else s }
            else -> s
        }

        /** How far [angle] is from the nearest quarter turn. */
        private fun offUpright(angle: Double): Double = angle - round(angle / (PI / 2)) * (PI / 2)

        private fun isBox(c: List<Pt>): Boolean = c.indices.all { i ->
            val a = c[(i + 3) % 4]; val b = c[i]; val d = c[(i + 1) % 4]
            val ux = a.x - b.x; val uy = a.y - b.y; val vx = d.x - b.x; val vy = d.y - b.y
            abs(ux * vx + uy * vy) < 1e-3 * hypot(ux, uy) * hypot(vx, vy)
        }
    }
}
