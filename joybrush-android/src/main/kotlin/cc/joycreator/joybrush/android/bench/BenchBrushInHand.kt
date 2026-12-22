package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.brush.BrushPreset

/**
 * Debug bench only: is the brush in hand the one the run asked for? On 12-22 the Note 9 drew six "different" brushes
 * pixel for pixel alike: the screen had put its own saved brush back between the bench's pick and its first touch.
 */
internal object BenchBrushInHand {
    /** Null when [inHand] is [wanted], else words for the log and the report. */
    fun mismatch(wanted: BrushPreset, inHand: BrushPreset?): String? = when {
        inHand == null -> "no brush in hand instead of ${wanted.id}"
        inHand == wanted -> null
        else -> "${inHand.id} at ${inHand.size.base} px in hand instead of ${wanted.id} at ${wanted.size.base} px"
    }
}
