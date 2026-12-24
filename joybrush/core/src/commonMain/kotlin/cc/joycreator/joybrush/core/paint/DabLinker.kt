package cc.joycreator.joybrush.core.paint

import cc.joycreator.joybrush.core.brush.ConnectSpec
import cc.joycreator.joybrush.core.brush.SplitMix
import kotlin.math.hypot
import kotlin.math.max

/**
 * Connected lines for one stroke ([ConnectSpec], brush version 19): after a main dab, faint thin links
 * from it to nearby earlier points of the same stroke. [DabPlacer] calls [after] once per main dab,
 * in stroke order, only when the brush asked for this; a brush without it never builds one.
 *
 * Deterministic from (spec, seed, main dabs) alone. The main dabs are already independent of how the
 * pen samples were batched (the placer's rule), and a point becomes a link source by distance
 * travelled, never by call boundaries, so a live stroke, its editable-line replay and its symmetry
 * lanes draw the same links. The links draw from their OWN [SplitMix] stream, salted off the stroke
 * seed, so the brush's own stream (whose draw count per dab is part of every brush's identity) is
 * untouched.
 *
 * Bounded: the last [HISTORY] source points are remembered, at most [ConnectSpec.maxLinks] links
 * leave one point, and all of them together spend at most [DABS_PER_SOURCE] dabs, whatever the brush's
 * size or reach: a thread's dabs touch rather than overlap (a step of [STEP_OF_DIAMETER] link widths)
 * and a long thread spreads its dabs out instead. The Note 9 (queue 116) took frames of 250 ms to 3.3 s
 * on a dense scribble when every link could spend 64 dabs at the brush's own 6 % spacing.
 * Not thread-safe, like the placer.
 */
class DabLinker(spec: ConnectSpec, seed: Long) {
    private val rng = SplitMix(seed xor SALT)
    private val reach = clamp(spec.reach, 0f, ConnectSpec.MAX_REACH, 0f)
    private val width = clamp(spec.width, 0f, 1f, 0f)
    private val flow = clamp(spec.flow, 0f, 1f, 0f)
    private val density = clamp(spec.density, 0f, 1f, 0f)
    private val inset = clamp(spec.inset, 0f, ConnectSpec.MAX_INSET, 0f)
    private val maxLinks = spec.maxLinks.coerceIn(0, ConnectSpec.MAX_LINKS)
    private val everyPx = clamp(spec.everyPx, ConnectSpec.MIN_EVERY_PX, ConnectSpec.MAX_EVERY_PX, ConnectSpec.MIN_EVERY_PX)

    private val xs = FloatArray(HISTORY)
    private val ys = FloatArray(HISTORY)
    private val along = FloatArray(HISTORY)
    private var count = 0
    private var head = 0
    private var hasSource = false
    private var lastSource = 0f

    /**
     * After [main], placed at [distancePx] along the stroke: when it is far enough from the last source
     * point, emit its links (right after it) and remember it. [minSpacingPx] is the placer's floor;
     * [spacing] (the brush's own) is not used: a thread steps [STEP_OF_DIAMETER] link widths, cheap at any spacing.
     */
    fun after(main: Dab, distancePx: Float, spacing: Float, minSpacingPx: Float, emit: (Dab) -> Unit) {
        if (hasSource && distancePx - lastSource < everyPx) return
        hasSource = true
        lastSource = distancePx
        link(main, distancePx, spacing, minSpacingPx, emit)
        xs[head] = main.x; ys[head] = main.y; along[head] = distancePx
        head = (head + 1) % HISTORY
        if (count < HISTORY) count++
    }

    private fun link(main: Dab, distancePx: Float, spacing: Float, minSpacingPx: Float, emit: (Dab) -> Unit) {
        val reachPx = reach * 2f * main.radius
        if (!(reachPx > 0f) || !reachPx.isFinite() || maxLinks == 0 || density <= 0f || count == 0) return
        val radius = max(MIN_LINK_RADIUS_PX, main.radius * width)
        val wanted = 2f * radius * STEP_OF_DIAMETER
        val floor = max(minSpacingPx, MIN_STEP_PX)
        val step = if (wanted.isFinite()) max(wanted, floor) else floor
        var budget = DABS_PER_SOURCE
        var links = 0
        // Oldest first: a stroke that comes back over itself links to the pass it crossed.
        for (i in 0 until count) {
            val slot = (head - count + i + HISTORY) % HISTORY
            val dx = xs[slot] - main.x
            val dy = ys[slot] - main.y
            val d = hypot(dx, dy)
            if (!(d >= MIN_LINK_PX) || d >= reachPx) continue
            // A link along a nearly straight run only retraces the line just drawn: skip it, so links
            // appear where the stroke curves or crosses back (and a straight stroke stays cheap).
            if (d > STRAIGHT * (distancePx - along[slot])) continue
            if (rng.nextFloat() >= density) continue
            val linkFlow = main.flow * flow * (1f - d / reachPx)
            val ux = dx / d
            val uy = dy / d
            val end = d * (1f - inset)
            var t = d * inset
            // A link is drawn whole or not at all: a long one spreads its dabs out to fit
            // what is left of the budget, and one that no longer fits is left out, so the
            // budget can never cut a thread off half way.
            val linkStep = max(step, (end - t) / (DABS_PER_SOURCE - 1))
            val dabs = ((end - t) / linkStep).toInt() + 1
            if (dabs > budget) continue
            while (t <= end && budget > 0) {
                emit(main.copy(x = main.x + ux * t, y = main.y + uy * t, radius = radius, flow = linkFlow,
                    travelX = ux, travelY = uy, travelKnown = true, dualAt = main.dualAt?.moved(ux * t, uy * t)))
                budget--
                t += linkStep
            }
            if (++links >= maxLinks || budget <= 0) return
        }
    }

    private fun clamp(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isFinite()) v.coerceIn(lo, hi) else fallback

    companion object {
        /** Source points remembered per stroke. */
        const val HISTORY = 512
        /** Link dabs one source point may spend on all its links together, whatever the brush's size. */
        const val DABS_PER_SOURCE = 32
        /** Step between a thread's dabs, in link widths: they touch, so the thread reads as a line. */
        const val STEP_OF_DIAMETER = 0.6f
        /** Thinnest link dab, px radius. */
        const val MIN_LINK_RADIUS_PX = 0.75f
        /** Closest earlier point that gets a link, px: anything nearer is under the main dab. */
        const val MIN_LINK_PX = 1f
        /** Chord over path length above which a link is a retrace of a straight run. */
        const val STRAIGHT = 0.97f
        /** Smallest step between link dabs, px, whatever the placer's floor says. */
        const val MIN_STEP_PX = 0.1f
        /** Salts the stroke seed into the links' own stream ("connect"). */
        const val SALT = 0x636F6E6E656374L
    }
}
