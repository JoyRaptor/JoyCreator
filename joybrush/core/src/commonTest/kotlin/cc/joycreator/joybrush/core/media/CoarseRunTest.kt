package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** W1-MEDa: when the wet sheet's water goes coarse and when it comes back to full detail (CoarseRun). */
class CoarseRunTest {
    @Test fun runningWaterOnATiltedPageGoesCoarseOnlyWithThePenUp() {
        val g = CoarseRun()
        assertFalse(g.frame(on = true, brush = true, tilted = true, reading = true, flow = 5f), "the brush paints on full detail")
        assertFalse(g.frame(on = true, brush = false, tilted = true, reading = false, flow = 0.3f), "nothing measured yet")
        assertTrue(g.frame(on = true, brush = false, tilted = true, reading = true, flow = 5f))
        assertTrue(g.frame(on = true, brush = false, tilted = true, reading = false, flow = 0.3f), "kept between measurements")
    }

    @Test fun itComesBackWhenTheWaterCalmsTheBrushReturnsOrThePageLiesFlat() {
        val g = CoarseRun()
        g.frame(true, false, true, true, 5f)
        assertTrue(g.frame(true, false, true, true, 0.3f), "one calm reading is not enough")
        assertFalse(g.frame(true, false, true, true, 0.3f), "two calm readings: full detail")
        g.frame(true, false, true, true, 5f)
        assertFalse(g.frame(true, true, true, false, 0.3f), "the brush: back at once")
        g.frame(true, false, true, true, 5f)
        assertFalse(g.frame(true, false, false, false, 0.3f), "a flat page: back at once")
        g.frame(true, false, true, true, 5f)
        assertFalse(g.frame(false, false, true, true, 5f), "the trial off: back at once")
    }

    @Test fun aRunningReadingRestartsTheCalmCount() {
        val g = CoarseRun()
        g.frame(true, false, true, true, 5f)
        g.frame(true, false, true, true, 0.3f)
        g.frame(true, false, true, true, 5f)
        assertTrue(g.frame(true, false, true, true, 0.3f), "calm count restarted by the running reading between")
    }

    @Test fun offByDefaultAndTiltNeedsMoreThanAFewDegrees() {
        assertFalse(CoarseRun().coarse)
        assertFalse(CoarseRun.tilted(floatArrayOf(0.03f, 0.03f)))
        assertTrue(CoarseRun.tilted(floatArrayOf(0f, 0.2f)))
    }

    @Test fun aSlowingDripDoesNotBounceBetweenTheGrids() {
        val g = CoarseRun()
        g.frame(true, false, true, true, 1.2f)
        repeat(20) { assertTrue(g.frame(true, false, true, true, 0.7f), "still running: slower than it started, faster than a settling pool") }
        g.frame(true, false, true, true, 0.3f)
        assertFalse(g.frame(true, false, true, true, 0.3f), "settling: full detail")
        assertFalse(g.frame(true, false, true, true, 0.7f), "and it takes a real run to go coarse again")
    }

    /** Note 9, 12-22: settled water read 1.9 mm/s for a moment on the full grid and went straight back, three trips in 3 s. */
    @Test fun settledWaterGoesCoarseAgainOnlyWhenItReallyRuns() {
        val g = CoarseRun()
        g.frame(true, false, true, true, 5f)
        repeat(2) { g.frame(true, false, true, true, 0.4f) }
        assertFalse(g.frame(true, false, true, true, 1.9f), "one reading as its levelling starts again")
        assertFalse(g.frame(true, false, true, true, 0.4f))
        repeat(CoarseRun.AGAIN_READINGS - 1) { assertFalse(g.frame(true, false, true, true, 1.9f)) }
        assertTrue(g.frame(true, false, true, true, 1.9f), "it does run")
        g.frame(true, true, true, false, 0f)
        assertTrue(g.frame(true, false, true, true, 5f), "a new stroke starts afresh: one reading is enough")
    }

    @Test fun theFlowComesFromTheMeasurementAndCountsAlikeOnBothGrids() {
        val a = floatArrayOf(1f, 1f, 0.3f, 0f, 1f, 9f, 5f, 7f)
        assertEquals(5f, CoarseRun.flow(a, 1), "the fastest block's outflow, not its depth, dampness or padding")
        assertEquals(10f, CoarseRun.flow(a, 2), "a coarse cell counts half the flow")
        assertEquals(0f, CoarseRun.flow(FloatArray(8), 2))
    }
}
