package cc.joycreator.joybrush.core.stroke

import cc.joycreator.joybrush.core.brush.AngleFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor

/**
 * How a symmetry COPY's live lane drew its recording (SET-b mirror, 12-11): the copy's own angle frame, and whether its
 * scatter's across offset was negated (a mirror with the guide's `symmetric` on).
 *
 * A copy's recording holds the copy's own samples, but samples alone do not say which way the tip was turned: a mirror
 * reflects the tip's base angle and its angle jitter ([AngleFrame]). Without this, a line edit (recolour, move) redrew
 * the copy in the ORIGINAL's frame, and a textured, jittered tip (the Sponge) came back with other pixels. The record
 * carries it so every replay draws the copy its lane drew. Null on a record is the plain stroke: no frame, no flip.
 *
 * @property rotation the copy's turn in radians (a turned copy); 0 for a mirror, whose turn is in its axis.
 * @property mirrorAxis the axis the copy is reflected in, in radians, or null when the copy is only turned.
 * @property flipAcross true when the lane negated its scatter's across offset.
 */
data class StrokeLaneFrame(val rotation: Double = 0.0, val mirrorAxis: Double? = null, val flipAcross: Boolean = false) {

    /** The frame the lane's dabber drew in. */
    val angleFrame: AngleFrame get() = AngleFrame(rotation, mirrorAxis)

    /** True when the numbers are usable: finite angles. */
    val isValid: Boolean get() = rotation.isFinite() && (mirrorAxis?.isFinite() ?: true)

    /**
     * The frame after the line itself is carried through a map whose turn is [turn]; [mirrored]: the map is a reflection,
     * which sends a direction a to `turn - a`. Null when the tip stands as the brush's file says again.
     */
    private fun carried(turn: Double, mirrored: Boolean): StrokeLaneFrame? {
        val axis = mirrorAxis
        val (r, a) = when {
            !mirrored && axis == null -> rotation + turn to null          // a + r, then + turn
            !mirrored -> 0.0 to axis!! + turn / 2                        // 2m - a, then + turn
            axis == null -> 0.0 to (turn - rotation) / 2                 // turn - (a + r)
            else -> turn - 2 * axis to null                              // turn - (2m - a)
        }
        // A mirror axis is a line, so half a turn is the same axis. Rounding must not leave a frame that says nothing.
        val kept = StrokeLaneFrame(near0(wrap(r, 2 * PI)), a?.let { near0(wrap(it, PI)) }, flipAcross != mirrored)
        return if (kept.rotation == 0.0 && kept.mirrorAxis == null && !kept.flipAcross) null else kept
    }

    private fun near0(x: Double) = if (abs(x) < 1e-9) 0.0 else x
    private fun wrap(x: Double, period: Double): Double = x - period * floor(x / period + 0.5)

    companion object {
        /**
         * ANIM-H (12-24): how the tip stands once a line drawn in [frame] (null: the plain stroke) is turned by [turn] or
         * [mirrored] in the Select box. A flat nib turns with its line, as the picture of the line does.
         */
        fun carry(frame: StrokeLaneFrame?, turn: Double, mirrored: Boolean): StrokeLaneFrame? =
            if (!turn.isFinite() || !mirrored && abs(turn) < 1e-9) frame
            else (frame ?: StrokeLaneFrame()).carried(turn, mirrored)

        /** Part of the way from [a] to [b] of a tween, each angle by [slide]; a flip between them waits for [b]. */
        fun between(a: StrokeLaneFrame?, b: StrokeLaneFrame?, slide: (Double, Double) -> Double): StrokeLaneFrame? {
            if (a == b) return a
            val from = a ?: StrokeLaneFrame(); val to = b ?: StrokeLaneFrame()
            val fromAxis = from.mirrorAxis; val toAxis = to.mirrorAxis
            if ((fromAxis == null) != (toAxis == null)) return a
            return if (fromAxis == null || toAxis == null) from.copy(rotation = slide(from.rotation, to.rotation))
            else from.copy(mirrorAxis = slide(2 * fromAxis, 2 * toAxis) / 2)
        }

        /** The lane frame of a copy drawn in [frame] with [flipAcross]; null when it is the plain stroke's own. */
        fun of(frame: AngleFrame, flipAcross: Boolean): StrokeLaneFrame? =
            if (frame == AngleFrame.IDENTITY && !flipAcross) null
            else StrokeLaneFrame(frame.rotation, frame.mirrorAxis, flipAcross)
    }
}
