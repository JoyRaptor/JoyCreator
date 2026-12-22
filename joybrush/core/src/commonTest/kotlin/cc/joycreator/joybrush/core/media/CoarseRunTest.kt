package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** W1-MEDa: when the wet sheet's water goes coarse and when it comes back to full detail (CoarseRun). */
class CoarseRunTest {
    @Test fun runningWaterOnATiltedPageGoesCoarseOnlyWithThePenUp() {
        val g = CoarseRun()
        assertFalse(g.frame(on = true, brush = true, tilted = true, reading = true, moving = true), "the brush paints on full detail")
        assertFalse(g.frame(on = true, brush = false, tilted = true, reading = false, moving = false), "nothing measured yet")
        assertTrue(g.frame(on = true, brush = false, tilted = true, reading = true, moving = true))
        assertTrue(g.frame(on = true, brush = false, tilted = true, reading = false, moving = false), "kept between measurements")
    }

    @Test fun itComesBackWhenTheWaterCalmsTheBrushReturnsOrThePageLiesFlat() {
        val g = CoarseRun()
        g.frame(true, false, true, true, true)
        assertTrue(g.frame(true, false, true, true, false), "one calm reading is not enough")
        assertFalse(g.frame(true, false, true, true, false), "two calm readings: full detail")
        g.frame(true, false, true, true, true)
        assertFalse(g.frame(true, true, true, false, false), "the brush: back at once")
        g.frame(true, false, true, true, true)
        assertFalse(g.frame(true, false, false, false, false), "a flat page: back at once")
        g.frame(true, false, true, true, true)
        assertFalse(g.frame(false, false, true, true, true), "the trial off: back at once")
    }

    @Test fun aRunningReadingRestartsTheCalmCount() {
        val g = CoarseRun()
        g.frame(true, false, true, true, true)
        g.frame(true, false, true, true, false)
        g.frame(true, false, true, true, true)
        assertTrue(g.frame(true, false, true, true, false), "calm count restarted by the running reading between")
    }

    @Test fun offByDefaultAndTiltNeedsMoreThanAFewDegrees() {
        assertFalse(CoarseRun().coarse)
        assertFalse(CoarseRun.tilted(floatArrayOf(0.03f, 0.03f)))
        assertTrue(CoarseRun.tilted(floatArrayOf(0f, 0.2f)))
    }

    @Test fun theCullSaysWhetherWaterRuns() {
        val c = WaterCull(2, 1)
        c.reading(floatArrayOf(1f, 1f, 5f, 0f, 0f, 0f, 0f, 0f))
        assertTrue(c.moving, "5 mm/s out of a block: running")
        c.reading(floatArrayOf(1f, 1f, 0.3f, 0f, 0f, 0f, 0f, 0f))
        assertFalse(c.moving, "a settling pool (0.3 mm/s) is not running")
    }
}
