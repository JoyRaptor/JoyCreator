package cc.joycreator.joybrush.android.select

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.tools.CanvasTool
import cc.joycreator.joybrush.androidkit.tools.TapFillTool
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The paint bucket's gesture: a tap fills once; a drag or a second finger moves the page and never fills. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TapFillToolTest {
    private val view = ViewTransform()
    private fun ev(action: Int, x: Float, y: Float): MotionEvent = MotionEvent.obtain(0L, 0L, action, x, y, 0)

    private class Next : CanvasTool {
        var downs = 0
        override fun down(ev: MotionEvent, pointerIndex: Int, view: ViewTransform): Boolean { downs++; return true }
        override fun event(ev: MotionEvent, view: ViewTransform) = true
    }

    private val taps = ArrayList<Pair<Float, Float>>()
    private fun tool(inHand: Boolean = true, next: CanvasTool? = null) =
        TapFillTool(inHand = { inHand }, onTap = { x, y -> taps += x to y }, next = { next })

    @Test fun aTapFillsOnceAtTheDocumentPointOfTheTouch() {
        val t = tool()
        assertTrue(t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view))
        assertTrue(t.event(ev(MotionEvent.ACTION_MOVE, 44f, 52f), view))
        assertTrue(t.event(ev(MotionEvent.ACTION_UP, 44f, 52f), view))
        assertEquals(1, taps.size)
        val (x, y) = view.screenToDoc(40f, 50f)
        assertEquals(x, taps[0].first, 0.001f); assertEquals(y, taps[0].second, 0.001f)
    }

    @Test fun aDragIsHandedBackToNavigationAndNeverFills() {
        val t = tool()
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        assertFalse("moved past the slop: the page pans", t.event(ev(MotionEvent.ACTION_MOVE, 200f, 50f), view))
        t.event(ev(MotionEvent.ACTION_UP, 200f, 50f), view)
        assertTrue(taps.isEmpty())
    }

    @Test fun aCancelledTouchNeverFills() {
        val t = tool()
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        t.event(ev(MotionEvent.ACTION_CANCEL, 40f, 50f), view)
        assertTrue(taps.isEmpty())
    }

    @Test fun withTheBucketPutDownEverythingGoesToTheToolBehind() {
        val next = Next()
        val t = tool(inHand = false, next = next)
        assertTrue(t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view))
        assertEquals(1, next.downs)
        t.event(ev(MotionEvent.ACTION_UP, 40f, 50f), view)
        assertTrue(taps.isEmpty())
        assertFalse("nobody behind and not in hand: not taken", tool(inHand = false).down(ev(MotionEvent.ACTION_DOWN, 1f, 1f), 0, view))
    }

    @Test fun theBenchesCanStillWalkTheChainDownToSelect() {
        val sel = Next()
        assertSame(sel, TapFillTool.selectBehind(tool(next = sel)))
        assertSame(sel, TapFillTool.selectBehind(sel))
    }
}
