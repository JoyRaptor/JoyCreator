package cc.joycreator.joybrush.android.board

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** A line being drawn is not thrown away because a palm came down or the phone took the touch; a two-finger pinch still is no line. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnsteadyHandTest {
    private val surfaces = ArrayList<JbCanvasView>()
    @After fun pause() { surfaces.forEach { it.onPause() } }
    private val pen = MotionEvent.TOOL_TYPE_STYLUS
    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private var kept = 0
    private var lost = 0

    private fun canvas() = JbCanvasView(RuntimeEnvironment.getApplication()).also {
        surfaces += it
        it.preset = BrushPreset(id = "stamp", name = "Stamp", size = Param(12f))
        it.colorArgb = Color.RED
        it.longPressEyedropper = false
        // Both a kept and a thrown-away stroke end here; only a kept one comes through finishStroke.
        it.onStrokeEnded = { if (Thread.currentThread().stackTrace.any { f -> f.methodName == "finishStroke" }) kept++ else lost++ }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
    }

    /** One event with every pointer that is down: (tool, x, y), ids in order unless given. */
    private fun JbCanvasView.touch(action: Int, vararg at: Triple<Int, Float, Float>, index: Int = 0, ids: IntArray = IntArray(at.size) { it }, flags: Int = 0) {
        val props = Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = at[i].first } }
        val coords = Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].second; y = at[i].third; pressure = .5f; size = 1f } }
        val now = android.os.SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            if (at.any { it.first == pen }) InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_TOUCHSCREEN, flags)
        try { dispatchTouchEvent(e) } finally { e.recycle() }
        ShadowSystemClock.advanceBy(Duration.ofMillis(16))
    }
    private fun JbCanvasView.line(tool: Int, n: Int): Triple<Int, Float, Float> {
        touch(MotionEvent.ACTION_DOWN, Triple(tool, 100f, 100f))
        for (i in 1..n) touch(MotionEvent.ACTION_MOVE, Triple(tool, 100f + 5 * i, 100f))
        assertTrue(strokeInProgress)
        return Triple(tool, 100f + 5 * n, 100f)
    }

    @Test fun aPalmBesideThePenLeavesItsLineAlone() {
        val v = canvas()
        val tip = v.line(pen, 10); val palm = Triple(finger, 300f, 400f)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, tip, palm, index = 1)
        assertTrue("a palm took the pen's line away", v.strokeInProgress)
        v.touch(MotionEvent.ACTION_MOVE, tip.copy(second = 180f), palm.copy(second = 340f))
        v.touch(MotionEvent.ACTION_POINTER_UP, tip.copy(second = 200f), palm, index = 0)
        assertEquals(1 to 0, kept to lost)
        // The palm still rests there, rolls and lifts: the page does not go with it.
        for (i in 1..8) v.touch(MotionEvent.ACTION_MOVE, palm.copy(third = 400f + 20 * i), ids = intArrayOf(1))
        v.touch(MotionEvent.ACTION_UP, palm.copy(third = 560f), ids = intArrayOf(1))
        assertEquals(0f, v.view.panY, 0f); assertEquals(0f, v.view.panX, 0f)
        assertFalse(v.strokeInProgress); assertEquals(1 to 0, kept to lost)
    }

    /** Android 13 on: a palm the phone itself recognised lifts with a "cancelled" mark on it. That is the palm's, not the pen's. */
    @Test fun aPalmThePhoneTakesBackDoesNotTakeThePensLineWithIt() {
        val v = canvas()
        val tip = v.line(pen, 10); val palm = Triple(finger, 300f, 400f)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, tip, palm, index = 1)
        v.touch(MotionEvent.ACTION_POINTER_UP, tip, palm, index = 1, flags = MotionEvent.FLAG_CANCELED)
        assertTrue(v.strokeInProgress)
        v.touch(MotionEvent.ACTION_UP, tip)
        assertEquals(1 to 0, kept to lost)
    }

    @Test fun aLineThePhoneTookTheTouchFromStays() {
        val v = canvas()
        val tip = v.line(pen, 10)
        v.touch(MotionEvent.ACTION_CANCEL, tip)
        assertFalse(v.strokeInProgress)
        assertEquals("the pen's line vanished", 1 to 0, kept to lost)
        val f = v.also { ShadowSystemClock.advanceBy(Duration.ofSeconds(3)); it.fingerSettings = it.fingerSettings.with(cc.joycreator.joybrush.core.input.FingerMove.ONE_DRAG, cc.joycreator.joybrush.core.input.FingerJob.PAINT) }.line(finger, 40)
        v.touch(MotionEvent.ACTION_CANCEL, f)
        assertEquals("a long finger line vanished", 2 to 0, kept to lost)
    }

    @Test fun aSecondFingerLongIntoALineKeepsItAndThenMovesThePage() {
        val v = canvas()
        val f = v.line(finger, 40); val other = Triple(finger, 300f, 400f)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, f, other, index = 1)
        assertFalse(v.strokeInProgress)
        assertEquals(1 to 0, kept to lost)
        for (i in 1..6) v.touch(MotionEvent.ACTION_MOVE, f.copy(third = 100f + 20 * i), other.copy(third = 400f + 20 * i))
        assertTrue("two fingers move the page", v.view.panY > 40f)
    }

    /** What must stay as it was: the start of a pinch, and a swipe from the edge of the phone, leave no mark. */
    @Test fun aPinchAndAnEdgeSwipeLeaveNoMark() {
        val v = canvas()
        val f = v.line(finger, 3)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, f, Triple(finger, 300f, 400f), index = 1)
        v.touch(MotionEvent.ACTION_CANCEL, f, Triple(finger, 300f, 400f))
        assertEquals(0 to 1, kept to lost)
        v.touch(MotionEvent.ACTION_CANCEL, v.line(finger, 8))
        assertEquals(0 to 2, kept to lost)
        // Two fingers put down one well after the other, the first held still: a pinch, not a dot.
        v.touch(MotionEvent.ACTION_DOWN, Triple(finger, 100f, 100f))
        for (i in 1..40) v.touch(MotionEvent.ACTION_MOVE, Triple(finger, 101f, 100f))
        v.touch(MotionEvent.ACTION_POINTER_DOWN, Triple(finger, 101f, 100f), Triple(finger, 300f, 400f), index = 1)
        assertEquals(0 to 3, kept to lost)
    }

    /** A finger's touch the phone calls a palm is not a line. */
    @Test fun aPalmThatPaintedBeforeThePhoneKnewLeavesNoMark() {
        val v = canvas()
        val f = v.line(finger, 3); val other = Triple(finger, 300f, 400f)
        v.touch(MotionEvent.ACTION_CANCEL, f, flags = MotionEvent.FLAG_CANCELED)
        assertEquals(0 to 1, kept to lost); assertEquals(finger, other.first)
    }
}
