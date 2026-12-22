package cc.joycreator.joybrush.core.media

/**
 * W1-MEDa (trial, off by default; owner 12-16: "coarse while running" parked, not refused, he wants to see it live): when the
 * wet sheet's water runs down a tilted page, its water may move onto cells of 2 x 2 px (the engine's coarse water,
 * COARSE_WATER_20261021: paint stays full resolution) and come back to full detail once it settles. This decides which grid
 * the sheet should be on; the sheet does the moving (WetSheet).
 *
 * - Coarse only while the pen is up (the brush always paints on full detail), the page is tilted and a measurement found
 *   water running ([WaterCull.moving]).
 * - Back to full detail at once for the brush, a flat page or the trial switched off; when the water stops running, after
 *   [CALM_READINGS] measurements in a row found it calm (a pool that pauses for a moment does not bounce between grids).
 */
class CoarseRun {
    /** The sheet should be on the coarse grid now. */
    var coarse = false
        private set
    private var calm = 0

    /**
     * One frame. [on]: the trial setting. [brush]: the pen is down or put water down in the last frames. [tilted]: the page
     * leans more than [TILT_MIN]. [reading]: a new measurement came in this frame, [moving] what it found.
     */
    fun frame(on: Boolean, brush: Boolean, tilted: Boolean, reading: Boolean, moving: Boolean): Boolean {
        if (!on || brush || !tilted) { calm = 0; coarse = false; return false }
        if (reading) {
            if (moving) { calm = 0; coarse = true }
            else if (coarse && ++calm >= CALM_READINGS) { calm = 0; coarse = false }
        }
        return coarse
    }

    fun reset() { coarse = false; calm = 0 }

    companion object {
        /** Calm measurements in a row before the water comes back to full detail. */
        const val CALM_READINGS = 2
        /** The least lean (sin of the angle, ~3 degrees) that counts as tilted. */
        const val TILT_MIN = 0.05f

        fun tilted(slope: FloatArray): Boolean = slope[0] * slope[0] + slope[1] * slope[1] > TILT_MIN * TILT_MIN
    }
}
