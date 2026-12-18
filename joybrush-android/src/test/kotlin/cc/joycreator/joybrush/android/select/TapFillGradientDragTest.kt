package cc.joycreator.joybrush.android.select

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.tools.TapFillTool
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GOTO-a: with a gradient bucket a one-finger drag lays the gradient's line; a second finger gives the page back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TapFillGradientDragTest {
    private val view = ViewTransform()
    private fun ev(action: Int, x: Float, y: Float): MotionEvent = MotionEvent.obtain(0L, 0L, action, x, y, 0)

    private val taps = ArrayList<Pair<Float, Float>>()
    private val drags = ArrayList<FloatArray>()
    private val dones = ArrayList<FloatArray>()
    private var cancels = 0
    private fun tool(gradient: Boolean) = TapFillTool(
        inHand = { true }, onTap = { x, y -> taps += x to y }, next = { null },
        drags = { gradient },
        onDrag = { a, b, c, d, done -> (if (done) dones else drags) += floatArrayOf(a, b, c, d) },
        onDragCancel = { cancels++ },
    )

    @Test fun aDragLaysTheLineFromWhereItStartedToWhereItLifted() {
        val t = tool(gradient = true)
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        assertTrue("the bucket keeps the drag", t.event(ev(MotionEvent.ACTION_MOVE, 200f, 60f), view))
        assertTrue(t.event(ev(MotionEvent.ACTION_MOVE, 300f, 80f), view))
        t.event(ev(MotionEvent.ACTION_UP, 310f, 90f), view)
        assertTrue(taps.isEmpty())
        assertEquals(2, drags.size)
        assertEquals(1, dones.size)
        val (sx, sy) = view.screenToDoc(40f, 50f)
        val (ex, ey) = view.screenToDoc(310f, 90f)
        assertEquals(sx, dones[0][0], 0.001f); assertEquals(sy, dones[0][1], 0.001f)
        assertEquals(ex, dones[0][2], 0.001f); assertEquals(ey, dones[0][3], 0.001f)
    }

    @Test fun aTapStillFillsWithTheGradientBucket() {
        val t = tool(gradient = true)
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        t.event(ev(MotionEvent.ACTION_UP, 42f, 51f), view)
        assertEquals(1, taps.size); assertTrue(dones.isEmpty())
    }

    @Test fun aSecondFingerCancelsTheLineAndNothingFills() {
        val t = tool(gradient = true)
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        t.event(ev(MotionEvent.ACTION_MOVE, 200f, 60f), view)
        assertFalse(t.event(ev(MotionEvent.ACTION_POINTER_DOWN, 200f, 60f), view))
        assertEquals(1, cancels); assertTrue(dones.isEmpty()); assertTrue(taps.isEmpty())
    }

    @Test fun theSolidBucketStillHandsADragToNavigation() {
        val t = tool(gradient = false)
        t.down(ev(MotionEvent.ACTION_DOWN, 40f, 50f), 0, view)
        assertFalse(t.event(ev(MotionEvent.ACTION_MOVE, 200f, 50f), view))
        assertTrue(drags.isEmpty() && dones.isEmpty() && taps.isEmpty())
    }
}
