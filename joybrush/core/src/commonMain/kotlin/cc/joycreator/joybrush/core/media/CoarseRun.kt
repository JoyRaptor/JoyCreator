package cc.joycreator.joybrush.core.media

/**
 * W1-MEDa (trial, off by default; owner 12-16: "coarse while running" parked, not refused, he wants to see it live): when the
 * wet sheet's water runs down a tilted page, its water may move onto cells of 2 x 2 px (the engine's coarse water,
 * COARSE_WATER_20261021: paint stays full resolution) and come back to full detail once it settles. This decides which grid
 * the sheet should be on; the sheet does the moving (WetSheet).
 *
 * - Coarse only while the pen is up (the brush always paints on full detail), the page is tilted and a measurement found
 *   water running faster than [START_FLOW].
 * - Flow is given in full-detail units: water leaving a cell is counted per cell, so the same drip measures half as fast on
 *   cells twice as wide. Without that, and without a lower limit for coming back ([STOP_FLOW]), a drip bounced between the
 *   grids 26 times in 20 s (Note 9, 12-22).
 * - Back to full detail at once for the brush, a flat page or the trial switched off; when the water stops running, after
 *   [CALM_READINGS] measurements in a row found it calm (a pool that pauses for a moment does not bounce between grids).
 */
class CoarseRun {
    /** The sheet should be on the coarse grid now. */
    var coarse = false
        private set
    private var calm = 0
    /** The last trip ended because the water had calmed: the next one needs [AGAIN_READINGS] running measurements, not one. */
    private var settled = false
    private var running = 0

    /**
     * One frame. [on]: the trial setting. [brush]: the pen is down or put water down in the last frames. [tilted]: the page
     * leans more than [TILT_MIN]. [reading]: a new measurement came in this frame; [flow]
     * its fastest outflow, mm/s per full-detail cell.
     */
    fun frame(on: Boolean, brush: Boolean, tilted: Boolean, reading: Boolean, flow: Float): Boolean {
        if (!on || brush || !tilted) { reset(); return false }
        if (reading) {
            if (coarse) {
                if (flow > STOP_FLOW) calm = 0
                else if (++calm >= CALM_READINGS) { calm = 0; coarse = false; settled = true; running = 0 }
            } else if (flow > START_FLOW) {
                if (++running >= (if (settled) AGAIN_READINGS else 1)) { coarse = true; calm = 0 }
            } else running = 0
        }
        return coarse
    }

    fun reset() { coarse = false; calm = 0; settled = false; running = 0 }

    companion object {
        /** Calm measurements in a row before the water comes back to full detail. */
        const val CALM_READINGS = 2
        /**
         * Running measurements in a row before settled water goes coarse again. Its levelling starts afresh on the full grid and
         * reads 1.9 mm/s for a moment, so it went straight back, three trips in 3 s (Note 9, 12-22).
         */
        const val AGAIN_READINGS = 4
        /** Water faster than this goes coarse; coarse water comes back below the lower one (a settling pool: 0.2-0.4 mm/s). */
        const val START_FLOW = WaterCull.STILL_FLOW
        const val STOP_FLOW = 0.5f
        /** The least lean (sin of the angle, ~3 degrees) that counts as tilted. */
        const val TILT_MIN = 0.05f

        /**
         * The fastest outflow of a measurement ([activity]: per block max depth, max dampness, max outflow, -), in mm/s per
         * full-detail cell: a cell [cellPx] px wide counts its flow for the whole cell. Taken from the measurement itself:
         * the coarse grid keeps no [WaterCull], and asking one for it read 0 there, so a running wash came straight back to
         * full detail (Note 9, 12-22: 27 round trips in 20 s).
         */
        fun flow(activity: FloatArray, cellPx: Int): Float {
            var fastest = 0f
            for (i in 2 until activity.size step 4) if (activity[i] > fastest) fastest = activity[i]
            return fastest * cellPx
        }

        fun tilted(slope: FloatArray): Boolean = slope[0] * slope[0] + slope[1] * slope[1] > TILT_MIN * TILT_MIN
    }
}
