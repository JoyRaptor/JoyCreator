package cc.joycreator.joybrush.android.hand

import cc.joycreator.joybrush.androidkit.input.ShapeHold
import cc.joycreator.joybrush.core.input.PenSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** JB-2.11b: the pen held still at a stroke's end, step by step, on a page that only writes down what it is asked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShapeHoldTest {
    private var now = 1000L
    private val told = ArrayList<String>()
    private val drawings = ArrayList<List<PenSample>>()
    private var timer: Pair<Long, Runnable>? = null
    private var drawn: (() -> Unit)? = null
    /** JB-2.11c: a brush that is slow to draw; what each drawing was. */
    private var slow = false
    private val quick = ArrayList<Boolean>()

    private val hold = ShapeHold(object : ShapeHold.Page {
        override fun later(ms: Long, run: Runnable) { timer = now + ms to run }
        override fun callOff(run: Runnable) { timer = null }
        override fun keepRough() { told += "rough" }
        override fun draw(samples: List<PenSample>, drawn: () -> Unit) { drawings += samples; quick += false; this@ShapeHoldTest.drawn = drawn }
        override val heavy get() = slow
        override fun drawDraft(samples: List<PenSample>, drawn: () -> Unit) { drawings += samples; quick += true; this@ShapeHoldTest.drawn = drawn }
        override fun keepShape() { told += "shape" }
        override fun tick() { told += "tick" }
    }) { now }

    /** A frame has been on the screen every 16 ms. */
    private fun pass(ms: Long) { val end = now + ms; while (now < end) { now += 16
        timer?.let { (at, run) -> if (now >= at) { timer = null; run.run() } }
        drawn?.let { drawn = null; it() } } }

    private fun line(holdMs: Long = 800) {
        hold.begin(1f, 1f, holdMs)
        for (i in 0..50) { now += 8; hold.goes(listOf(PenSample(10f + 6 * i, 100f + if (i % 9 < 4) 3f else 0f, now.toDouble(), pressure = .5f)), 10f + 6 * i, 100f) }
    }
    private fun crooked(s: List<PenSample>): Float { val a = s.first(); val b = s.last()
        return s.maxOf { abs(it.y - (a.y + (b.y - a.y) * (it.x - a.x) / (b.x - a.x))) } }

    @Test fun theInkSettlesStepByStepAndStaysWhenThePenLifts() {
        line(); pass(700)
        assertEquals(emptyList<String>(), told)
        pass(700)
        assertEquals(listOf("rough", "tick"), told)
        assertTrue("it settled in ${drawings.size} drawings", drawings.size > 6)
        assertTrue("begins as the hand drew it", crooked(drawings.first()) > 2f)
        assertTrue(crooked(drawings.last()) < .01f)
        for (i in 1 until drawings.size) assertTrue(crooked(drawings[i]) <= crooked(drawings[i - 1]) + .01f)
        val still = drawings.size; pass(500); assertEquals("nothing is drawn while nothing moves", still, drawings.size)
        // Still down: the pen swings it.
        hold.goes(emptyList(), 310f, 200f); pass(32)
        assertTrue(drawings.last().last().y > 170f); assertEquals(drawings[still - 1].first().x, drawings.last().first().x, .01f)
        assertTrue(hold.lift()); pass(32)
        assertEquals(listOf("rough", "tick", "shape"), told); assertFalse(hold.shaping)
    }

    @Test fun liftedAtOnceItStillSettles() {
        line(); while (told.isEmpty()) pass(16)
        assertTrue(hold.lift()); assertTrue(hold.lifted)
        assertFalse("shape" in told)
        pass(500)
        assertEquals("shape", told.last()); assertTrue(crooked(drawings.last()) < .01f); assertFalse(hold.lifted)
    }

    @Test fun aNewTouchFinishesItCleanly() {
        line(); while (told.isEmpty()) pass(16)
        hold.lift(); hold.finish()
        assertEquals("shape", told.last()); assertTrue(crooked(drawings.last()) < .01f)
        pass(500); assertEquals(1, told.count { it == "shape" })
    }

    private fun moved(x: Float, y: Float) { hold.goes(emptyList(), x, y); pass(16) }

    @Test fun heavyPaintIsAQuickLineWhileItMovesAndItselfAtRestAndAtTheLift() {
        slow = true; line(); while (told.isEmpty()) pass(16)
        pass(200); assertTrue("it settles as a quick line", quick.all { it })
        pass(400); assertFalse("at rest it is the brush", quick.last())
        val rest = drawings.size; pass(500); assertEquals("and drawn once", rest, drawings.size)
        hold.goes(emptyList(), 311f, 101f); pass(300); assertEquals("a trembling hand does not take it up", rest, drawings.size)
        for (i in 1..20) moved(310f, 100f + 5 * i)
        assertTrue("on the move it is quick again", quick.drop(rest).isNotEmpty() && quick.drop(rest).all { it })
        assertTrue(hold.lift())
        assertFalse("nothing is kept before the brush has drawn it", "shape" in told)
        pass(48)
        assertEquals("shape", told.last()); assertFalse("what stays is the brush's own", quick.last())
    }

    @Test fun whatStaysIsTheSameStrokeAsWithoutTheQuickLine() {
        fun run(heavy: Boolean): List<PenSample> {
            slow = heavy; now = 1000L; told.clear(); drawings.clear(); quick.clear()
            line(); while (told.isEmpty()) pass(16)
            pass(600); for (i in 1..20) moved(310f - 2 * i, 100f + 5 * i)
            hold.lift(); pass(100); assertEquals("shape", told.last()); assertFalse(quick.last())
            return drawings.last()
        }
        assertEquals(run(false), run(true))
    }

    @Test fun aNewTouchKeepsTheBrushsOwnNotTheQuickLine() {
        slow = true; line(); while (told.isEmpty()) pass(16)
        hold.lift(); hold.finish()
        assertEquals("shape", told.last()); assertFalse(quick.last()); assertTrue(crooked(drawings.last()) < .01f)
    }

    @Test fun liftedBeforeTheHoldItIsAStroke() {
        line(); pass(600)
        assertFalse(hold.lift()); pass(2000)
        assertEquals(emptyList<String>(), told); assertEquals(0, drawings.size)
        line(holdMs = 0); pass(3000); assertFalse(hold.lift()); assertEquals(emptyList<String>(), told)
    }
}
