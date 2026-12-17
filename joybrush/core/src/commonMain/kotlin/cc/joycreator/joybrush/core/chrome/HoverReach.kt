package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.DabInputs
import cc.joycreator.joybrush.core.brush.Dynamics
import kotlin.math.max
import kotlin.math.min

/**
 * How wide the hover outline under the pen is (BRUSH-UI item 2, owner 11-14: "a setting chooses whether the outline is
 * the largest or the smallest mark the brush can make; it must be one of those").
 *
 * The brush's size is its base times its curves; at the pen's present tilt the mark still changes with how hard the
 * pen presses, how fast it moves and the brush's own random. So the largest and the smallest are found by trying the
 * whole range of each (inputs the pen cannot know before it moves, like direction, are left out, as the dabber does
 * when a device cannot report one), then widened or narrowed by the brush's size jitter. The tip's floor is kept.
 */
object HoverReach {
    private val PRESSURES = floatArrayOf(0.02f, 0.1f, 0.25f, 0.5f, 0.75f, 1f)
    private val SPEEDS = floatArrayOf(0f, 300f, 1000f, 3000f)
    private val RANDOMS = floatArrayOf(0f, 0.5f, 1f)

    /** The diameter in brush px of the [largest] (or else the smallest) mark this brush can make at [tilt] rad. */
    fun diameter(preset: BrushPreset, tilt: Float, largest: Boolean): Float {
        var hi = Float.NEGATIVE_INFINITY
        var lo = Float.POSITIVE_INFINITY
        for (p in PRESSURES) for (s in SPEEDS) for (r in RANDOMS) {
            val d = Dynamics.eval(preset.size, DabInputs(
                pressure = p, tilt = tilt, speedPxPerS = s, direction = Float.NaN, lean = Float.NaN,
                distancePx = Float.NaN, random = r, strokeRandom = r, barrel = Float.NaN))
            if (d.isNaN()) continue
            hi = max(hi, d); lo = min(lo, d)
        }
        if (hi == Float.NEGATIVE_INFINITY) { hi = preset.size.base; lo = preset.size.base }
        val jitter = preset.sizeJitter.coerceIn(0f, 1f)
        val picked = if (largest) hi * (1f + jitter) else lo * (1f - jitter)
        return max(picked, preset.tip.minPx)
    }
}
