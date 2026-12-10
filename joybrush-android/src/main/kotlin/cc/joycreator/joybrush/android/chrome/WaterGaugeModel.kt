package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.media.WETNESS

/**
 * The watercolour water gauge (UI-JBRAND §K "Water gauge", owner 12-04), kept apart from drawing so it is tested without
 * a phone. The water in the drop is the brush's water now, in the engine's own units (a share of the brush's capacity;
 * a stroke starts at its Water step's load, `WETNESS`):
 *
 * - at rest it sits at the brush's **Water** step (dry, damp, wet, loaded, runny);
 * - during a stroke it follows the brush's water down ([live]), so you watch the brush dry;
 * - **pen up refills it** to the set level with a short rise ([RISE_MS]), leaving a faint **tick at the lowest point
 *   the stroke reached** for [TICK_MS];
 * - **scrub**: a finger drags down for drier, up for wetter, moving smoothly through the five steps and naming the
 *   step under the finger; letting go sets it.
 */
class WaterGaugeModel(step: Int) {

    /** The brush's Water step, 0 (dry) to 4 (runny). */
    var step: Int = step.coerceIn(0, LAST)
        private set

    private var liveWater: Double? = null
    private var lowest = Double.MAX_VALUE
    private var tickLevel: Float? = null
    private var tickUntil = Long.MIN_VALUE
    private var riseFrom = 0f
    private var riseStart = Long.MIN_VALUE

    /** Scrub position in steps (0..4, continuous) while a finger is on the drop; null otherwise. */
    var scrub: Float? = null
        private set

    /**
     * W1-P035 "Keeps its water": the water the brush holds between strokes (engine units), or null when every stroke
     * starts full at its step. At rest and after pen up the drop shows this instead of the step's load.
     */
    var resting: Double? = null

    /** The brush changed (or its Water setting changed elsewhere): show its step, end any stroke reading. */
    fun setStep(s: Int) { step = s.coerceIn(0, LAST); liveWater = null }

    /** The brush's water during a stroke, in the engine's units. */
    fun live(water: Double) {
        liveWater = water
        if (water < lowest) lowest = water
    }

    /** Pen up at [now] ms: the tick marks the lowest point, the drop rises back to the set level. */
    fun strokeEnded(now: Long) {
        val had = liveWater ?: return
        riseFrom = fraction(had)
        riseStart = now
        if (lowest != Double.MAX_VALUE) { tickLevel = fraction(lowest); tickUntil = now + TICK_MS }
        liveWater = null
        lowest = Double.MAX_VALUE
    }

    /** How full the drop is at [now], 0..1. */
    fun level(now: Long): Float {
        scrub?.let { return fractionAt(it) }
        liveWater?.let { return fraction(it) }
        val target = fraction(resting ?: WETNESS[step].load)
        if (riseStart == Long.MIN_VALUE) return target
        val t = ((now - riseStart).toFloat() / RISE_MS).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t)
        return riseFrom + (target - riseFrom) * e
    }

    /** The low-water tick (0..1) while it shows, else null. */
    fun tick(now: Long): Float? = tickLevel?.takeIf { now < tickUntil }

    /** True while something is still moving (the rise or the tick), so the view keeps drawing. */
    fun animating(now: Long): Boolean = (riseStart != Long.MIN_VALUE && now - riseStart < RISE_MS) || now < tickUntil

    fun scrubStart() { scrub = step.toFloat() }

    /** The finger moved [dyPx] since the last call (down is positive = drier); [pxPerStep] sets the feel. */
    fun scrubBy(dyPx: Float, pxPerStep: Float) {
        val s = scrub ?: return
        scrub = (s - dyPx / pxPerStep).coerceIn(0f, LAST.toFloat())
    }

    /** The step under the finger now (its name shows while dragging). */
    fun scrubStep(): Int = Math.round(scrub ?: step.toFloat()).coerceIn(0, LAST)

    fun scrubName(): String = WETNESS[scrubStep()].name

    /** The finger lets go: returns the new step if it changed, else null. */
    fun scrubEnd(): Int? {
        if (scrub == null) return null
        val s = scrubStep()
        scrub = null
        riseStart = Long.MIN_VALUE
        if (s == step) return null
        step = s
        return s
    }

    companion object {
        val LAST = WETNESS.lastIndex
        const val RISE_MS = 300L
        const val TICK_MS = 2000L
        /** The fullest a brush starts (runny's load): the top of the drop. */
        val FULL = WETNESS.maxOf { it.load }

        fun fraction(water: Double): Float = (water / FULL).toFloat().coerceIn(0f, 1f)

        /** A continuous step position as a fill level (between two steps' loads). */
        fun fractionAt(steps: Float): Float {
            val i = steps.toInt().coerceIn(0, LAST)
            val j = (i + 1).coerceAtMost(LAST)
            val f = steps - i
            return fraction(WETNESS[i].load + (WETNESS[j].load - WETNESS[i].load) * f)
        }
    }
}
