package cc.joycreator.joybrush.core.media

import kotlin.math.max
import kotlin.math.min

/**
 * "Keeps its water" (P035, WATER-CARRY): with it on, a watercolour stroke starts with the water the last one left, so a
 * brush runs dry over several strokes and ends in scratchy dry-brush marks. Off (the default, the owner's refill-on-lift
 * way): every stroke starts at its Water step, as before.
 *
 * The carry belongs to one brush at one Water step ([key]): another brush, another step, or [refill] (the jar) starts
 * full again. A cancelled stroke changes nothing (its water never left the brush).
 */
class WaterCarry {
    private var key: String? = null
    private var left: Double? = null

    /** The water a stroke of the brush [key] starts with, its Water step's load being [set]. */
    fun startLoad(key: String, set: Double, on: Boolean): Double {
        if (!on || key != this.key) { this.key = key; left = null }
        return left?.let { min(it, set) } ?: set
    }

    /** The stroke of [key] ended with [water] in the brush (with the carry on only; off, nothing is kept). */
    fun ended(key: String, water: Double, on: Boolean) {
        if (!on || key != this.key || !water.isFinite()) { left = null; return }
        left = max(FLOOR, water)
    }

    /** The water the brush holds between strokes, or null when the next stroke starts full. */
    fun resting(key: String, on: Boolean): Double? = left?.takeIf { on && key == this.key }

    /** Dip in the jar: the next stroke starts at the Water step again. */
    fun refill() { left = null }

    companion object {
        /** The least a carried brush holds: still enough for a scratchy dry-brush mark rather than nothing at all. */
        const val FLOOR = 0.05

        /** One brush at one Water step. */
        fun keyOf(presetId: String, wetness: Int): String = "$presetId#$wetness"
    }
}
