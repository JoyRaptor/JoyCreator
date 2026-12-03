package cc.joycreator.joybrush.core.view

import kotlin.math.abs
import kotlin.math.roundToInt

/** JBX-07: what the zoom readout says and when "back to 100%" is needed. Pure, so the phone and the PC lab agree. */
object ZoomReadout {
    /** Within this of 1.0 the page counts as at 100%. */
    const val HUNDRED_TOLERANCE = 0.01f

    /** "250%". A non-finite zoom reads as 100%, the neutral answer. */
    fun text(zoom: Float): String {
        val z = if (zoom.isFinite()) zoom else 1f
        return "${(z * 100f).roundToInt()}%"
    }

    fun isHundred(zoom: Float): Boolean = !zoom.isFinite() || abs(zoom - 1f) <= HUNDRED_TOLERANCE
}
