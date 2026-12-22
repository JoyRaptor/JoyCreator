package cc.joycreator.joybrush.android.heal

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.tools.CloneTool
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GOTO-e: the clone / heal tool: a held press sets the source, a drag brushes, a tap is a one-dab stroke, two fingers navigate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CloneToolTest {
    private val view = ViewTransform()
    private fun ev(action: Int, x: Float, y: Float): MotionEvent = MotionEvent.obtain(0L, 0L, action, x, y, 0)
    private val sources = ArrayList<Pair<Float, Float>>()
    private val moving = ArrayList<List<Pair<Double, Double>>>()
    private val strokes = ArrayList<List<Pair<Double, Double>>>()
    private var cancels = 0
    private fun tool(holdMs: Long, inHand: Boolean = true) = CloneTool(
        inHand = { inHand }, onSource = { x, y -> sources += x to y },
        onPath = { p, done -> (if (done) strokes else moving) += p }, onCancel = { cancels++ },
        next = { null }, spacingDoc = { 5.0 }, holdMs = holdMs,
    )

    @Test fun aDragBrushesEveryFewPixels() {
        val t = tool(holdMs = 60_000)
        assertTrue(t.down(ev(MotionEvent.ACTION_DOWN, 100f, 100f), 0, view))
        t.event(ev(MotionEvent.ACTION_MOVE, 160f, 100f), view)
        t.event(ev(MotionEvent.ACTION_MOVE, 200f, 100f), view)
        t.event(ev(MotionEvent.ACTION_UP, 202f, 100f), view)
        assertEquals(1, strokes.size)
        assertTrue(moving.isNotEmpty())
        val s = strokes[0]
        assertEquals(100.0, s.first().first, 0.01)
        assertTrue("points from start to lift: ${s.size}", s.size >= 3 && s.last().first >= 199.0)
        assertTrue(sources.isEmpty())
    }

    /** JBO-9 (12-22, emulator walk job_photo): a quick clone stroke came out as a row of separate dots. */
    @Test fun aQuickStrokeHasNoGaps() {
        val t = tool(holdMs = 60_000)
        t.down(ev(MotionEvent.ACTION_DOWN, 100f, 100f), 0, view)
        t.event(ev(MotionEvent.ACTION_MOVE, 400f, 500f), view)
        t.event(ev(MotionEvent.ACTION_UP, 700f, 100f), view)
        val s = strokes.single()
        val widest = s.zipWithNext { a, b -> kotlin.math.hypot(b.first - a.first, b.second - a.second) }.max()
        assertTrue("widest gap $widest", widest <= 5.01)
        assertEquals(700.0, s.last().first, 0.01); assertEquals(100.0, s.last().second, 0.01)
        assertTrue("it goes by way of the point reported between", s.any { kotlin.math.abs(it.first - 400) < 0.01 && kotlin.math.abs(it.second - 500) < 0.01 })
    }

    @Test fun aTapIsOneDab() {
        val t = tool(holdMs = 60_000)
        t.down(ev(MotionEvent.ACTION_DOWN, 50f, 60f), 0, view)
        t.event(ev(MotionEvent.ACTION_UP, 51f, 60f), view)
        assertEquals(listOf(listOf(50.0 to 60.0)), strokes)
    }

    @Test fun aHeldPressSetsTheSourceAndBrushesNothing() {
        val t = tool(holdMs = 0)
        t.down(ev(MotionEvent.ACTION_DOWN, 70f, 80f), 0, view)
        t.event(ev(MotionEvent.ACTION_MOVE, 72f, 80f), view)
        t.event(ev(MotionEvent.ACTION_UP, 72f, 80f), view)
        assertEquals(listOf(70f to 80f), sources)
        assertTrue(strokes.isEmpty())
    }

    @Test fun aSecondFingerGivesThePageBack() {
        val t = tool(holdMs = 60_000)
        t.down(ev(MotionEvent.ACTION_DOWN, 100f, 100f), 0, view)
        t.event(ev(MotionEvent.ACTION_MOVE, 160f, 100f), view)
        assertFalse(t.event(ev(MotionEvent.ACTION_POINTER_DOWN, 160f, 100f), view))
        assertEquals(1, cancels); assertTrue(strokes.isEmpty())
    }

    @Test fun notInHandItLetsTheContactGo() {
        assertFalse(tool(holdMs = 0, inHand = false).down(ev(MotionEvent.ACTION_DOWN, 1f, 1f), 0, view))
    }

    @Test fun settingsRoundTrip() {
        val s = CloneSettings(CloneSettings.Mode.HEAL, 120, 0.25f)
        assertEquals(s, CloneSettings.decode(s.encode()))
        assertEquals(CloneSettings(), CloneSettings.decode("nonsense"))
        assertFalse(CloneSettings(CloneSettings.Mode.SPOT).needsSource)
    }
}
