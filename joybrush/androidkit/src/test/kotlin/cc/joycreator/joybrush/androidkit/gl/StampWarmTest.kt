package cc.joycreator.joybrush.androidkit.gl

import cc.joycreator.joybrush.core.brush.UnibrushModes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L6-c: which brushes are made ready before their first stroke, and how often. */
class StampWarmTest {
    private val chalk = UnibrushModes.presets().first { it.id.endsWith(".chalk") }

    @Test fun aBrushIsMadeReadyOnceUntilTheGraphicsRestart() {
        val w = StampWarm()
        assertNotNull(w.next(chalk, 1))
        assertNull("the same brush again", w.next(chalk, 1))
        assertNull("only its size moved", w.next(chalk.copy(size = chalk.size.copy(base = 77f)), 1))
        assertNotNull("the graphics restarted", w.next(chalk, 2))
    }

    @Test fun everyPlainStampModeGetsItsOwnTipAndGrain() {
        val w = StampWarm()
        val plain = UnibrushModes.presets().filter { it.tip.source == "procedural" && it.tip.sampled == null && it.tip.dual == null && it.color.dynamics?.isActive != true }
        assertTrue("${plain.size} plain modes", plain.size > 10)
        for (p in plain) {
            val job = requireNotNull(w.next(p, 1)) { p.id }
            assertTrue(p.id, job.dabs.isNotEmpty() && job.dabs.all { it.color == null })
            assertEquals(p.id, p.tip.corner, job.tip.corner, 0f)
        }
    }

    @Test fun aBrushThatNeedsMoreThanItsFileIsLeftToItsStroke() {
        val w = StampWarm()
        val others = UnibrushModes.presets().filter { it.tip.sampled != null || it.tip.dual != null || it.color.dynamics?.isActive == true }
        assertTrue(others.isNotEmpty())
        for (p in others) assertNull(p.id, w.next(p, 1))
        assertNull(w.next(null, 1))
        assertNull(w.next(chalk.copy(engine = "fill"), 1))
    }
}
