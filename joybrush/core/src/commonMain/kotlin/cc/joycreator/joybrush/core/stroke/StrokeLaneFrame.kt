package cc.joycreator.joybrush.core.stroke

import cc.joycreator.joybrush.core.brush.AngleFrame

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

    companion object {
        /** The lane frame of a copy drawn in [frame] with [flipAcross]; null when it is the plain stroke's own. */
        fun of(frame: AngleFrame, flipAcross: Boolean): StrokeLaneFrame? =
            if (frame == AngleFrame.IDENTITY && !flipAcross) null
            else StrokeLaneFrame(frame.rotation, frame.mirrorAxis, flipAcross)
    }
}
