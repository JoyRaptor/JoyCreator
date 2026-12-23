package cc.joycreator.joybrush.android.fingers

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** JB-FINGERS: touches on the real canvas view: every finger paints in Kids, one stroke for the lot; Draw's finger does not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KidsFingersTest {
    private val surfaces = ArrayList<JbCanvasView>()
    @After fun pause() { surfaces.forEach { it.onPause() } }

    private fun canvas(s: FingerSettings) = JbCanvasView(RuntimeEnvironment.getApplication()).also {
        surfaces += it
        it.preset = BrushPreset(id = "stamp", name = "Stamp", size = Param(12f))
        it.colorArgb = Color.RED
        it.fingerSettings = s
        it.fingerKeepsPage = { _, _ -> false }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))   // no pen has just lifted
    }
    private val kids = FingerSettings(everyFingerPaints = true)

    private fun JbCanvasView.touch(action: Int, vararg at: Pair<Float, Float>, index: Int = 0, pen: Boolean = false) {
        val props = Array(at.size) { MotionEvent.PointerProperties().apply { id = it; toolType = if (pen && it == index) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(at.size) { MotionEvent.PointerCoords().apply { x = at[it].first; y = at[it].second; pressure = .5f; size = 1f } }
        val now = android.os.SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            if (pen) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { dispatchTouchEvent(e) } finally { e.recycle() }
        ShadowSystemClock.advanceBy(Duration.ofMillis(16))
    }
    private fun JbCanvasView.pens() = (JbCanvasView::class.java.getDeclaredField("fingerPens").also { it.isAccessible = true }.get(this) as Map<*, *>).size

    @Test fun threeFingersPaintInOneStrokeThatEndsWithTheLast() {
        val v = canvas(kids)
        v.touch(MotionEvent.ACTION_DOWN, 100f to 100f)
        assertTrue(v.strokeInProgress)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 200f to 100f, index = 1)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 200f to 100f, 300f to 100f, index = 2)
        assertEquals("two fingers beside the first", 2, v.pens())
        v.touch(MotionEvent.ACTION_MOVE, 100f to 200f, 200f to 260f, 300f to 180f)
        assertEquals("the page stays put", 0f, v.view.panY, 0f); assertEquals(1f, v.view.zoom, 0f)
        v.touch(MotionEvent.ACTION_POINTER_UP, 100f to 200f, 200f to 260f, 300f to 180f, index = 0)
        assertTrue("the first finger is up, the others paint on", v.strokeInProgress)
        v.touch(MotionEvent.ACTION_UP, 200f to 300f)
        assertFalse(v.strokeInProgress)
        assertEquals(0, v.pens())
    }

    @Test fun aTouchTheSystemTookKeepsNoFingerDown() {
        val v = canvas(kids)
        v.touch(MotionEvent.ACTION_DOWN, 100f to 100f)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 200f to 100f, index = 1)
        v.touch(MotionEvent.ACTION_CANCEL, 100f to 120f, 200f to 120f)
        assertFalse(v.strokeInProgress); assertEquals(0, v.pens())
        v.touch(MotionEvent.ACTION_DOWN, 50f to 50f)
        assertTrue("and the next finger paints", v.strokeInProgress)
        v.touch(MotionEvent.ACTION_UP, 50f to 50f)
    }

    @Test fun beforeAPenAFingerPaintsInDrawAndTwoFingersMoveThePage() {
        val v = canvas(FingerSettings())
        v.touch(MotionEvent.ACTION_DOWN, 100f to 100f)
        assertTrue(v.strokeInProgress)
        v.touch(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 200f to 100f, index = 1)
        assertFalse("a second finger means the page", v.strokeInProgress)
        for (i in 1..5) v.touch(MotionEvent.ACTION_MOVE, 100f to 100f + 20 * i, 200f to 100f + 20 * i)
        assertNotEquals(0f, v.view.panY)
        v.touch(MotionEvent.ACTION_CANCEL, 100f to 200f)
    }

    @Test fun afterAPenAFingerDoesItsJobAndNeverPaints() {
        val v = canvas(FingerSettings().with(FingerMove.ONE_DRAG, FingerJob.MOVE_PAGE))
        v.touch(MotionEvent.ACTION_DOWN, 10f to 10f, pen = true); v.touch(MotionEvent.ACTION_UP, 10f to 10f, pen = true)
        assertFalse(v.fingersDraw)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        for (job in listOf(FingerJob.MOVE_PAGE, FingerJob.NOTHING, FingerJob.SELECT)) {
            v.fingerSettings = v.fingerSettings.with(FingerMove.ONE_DRAG, job)
            val was = v.view.panY
            v.touch(MotionEvent.ACTION_DOWN, 100f to 100f)
            assertFalse(v.strokeInProgress)
            for (i in 1..5) v.touch(MotionEvent.ACTION_MOVE, 100f to 100f + 20 * i)
            v.touch(MotionEvent.ACTION_UP, 100f to 200f)
            assertEquals("${job.word}: the page", if (job == FingerJob.MOVE_PAGE) was + 100f else was, v.view.panY, 25f)
        }
        // "Paint" is a job too: then it paints even beside a pen.
        v.fingerSettings = v.fingerSettings.with(FingerMove.ONE_DRAG, FingerJob.PAINT)
        v.touch(MotionEvent.ACTION_DOWN, 100f to 100f); assertTrue(v.strokeInProgress)
        v.touch(MotionEvent.ACTION_UP, 100f to 100f)
    }
}
