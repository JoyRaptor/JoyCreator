package cc.joycreator.joybrush.android.chrome

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import cc.joycreator.joybrush.core.chrome.ToolSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The current-brush button's drag (owner, 2026-12-04): up/down = size, sideways = colour pick, back = size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ToolStripBrushDragTest {
    private class Host(var allowed: Boolean = true) : ToolStripView.Host {
        val log = mutableListOf<String>()
        val sizes = mutableListOf<Pair<Float, Boolean>>()
        override fun toolTapped(slot: ToolSlot, anchor: View) { log += "tap $slot" }
        override fun toolHeld(slot: ToolSlot, anchor: View) { log += "hold $slot" }
        override fun sizeNow() = 12f
        override fun opacityNow() = 1f
        override fun zoom() = 1f
        override fun sizeDragged(px: Float, done: Boolean) { log += "size-button" }
        override fun opacityDragged(value: Float, done: Boolean) {}
        override fun sizeTapped(anchor: View) {}
        override fun opacityTapped(anchor: View) {}
        override fun stripDropped(cx: Float, cy: Float) {}
        override fun brushDragAllowed() = allowed
        override fun brushSizeDragged(px: Float, done: Boolean) { sizes += px to done; if (done) log += "size $px" }
        override fun brushPickMoved(rawX: Float, rawY: Float, finger: Boolean) { if (log.lastOrNull() != "pick") log += "pick" }
        override fun brushPickEnded(take: Boolean) { log += if (take) "take" else "drop" }
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun setUp(host: Host): View {
        val strip = ToolStripView(ChromeKit(RuntimeEnvironment.getApplication()), host)
        strip.showTools(setOf(ToolSlot.BRUSH, ToolSlot.SMUDGE, ToolSlot.ERASER), ToolSlot.BRUSH)
        return descendants(strip).first { it.contentDescription?.toString()?.startsWith("Brush") == true }
    }

    private val t0 = SystemClock.uptimeMillis()
    private fun send(v: View, action: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, x, y, 0)
        v.dispatchTouchEvent(e)
        e.recycle()
    }
    /** A drag through [points] (offsets from (100, 400), density 1 under Robolectric), then a lift at the last one. */
    private fun drag(v: View, vararg points: Pair<Float, Float>) {
        send(v, MotionEvent.ACTION_DOWN, 100f, 400f)
        for ((x, y) in points) send(v, MotionEvent.ACTION_MOVE, 100f + x, 400f + y)
        val (x, y) = points.last()
        send(v, MotionEvent.ACTION_UP, 100f + x, 400f + y)
    }

    @Test fun draggingUpScrubsTheBrushSizeLiveAndKeepsIt() {
        val host = Host()
        val brush = setUp(host)
        drag(brush, 0f to -10f, 0f to -22f, 0f to -100f, 0f to -182f)
        assertTrue("the size follows the finger while it drags", host.sizes.any { !it.second && it.first > 12f && it.first < 24f })
        assertEquals(24f, host.sizes.last().first, 1e-3f)          // 160 px up from the lock: double
        assertTrue(host.sizes.last().second)
        assertEquals(listOf("size 24.0"), host.log)                // no tap, no hold, no colour
    }

    @Test fun sidewaysCancelsTheSizeAndTakesTheColourOnLift() {
        val host = Host()
        val brush = setUp(host)
        drag(brush, 0f to -10f, 0f to -22f, 0f to -182f, 60f to -182f, 120f to -182f)
        assertEquals(listOf("size 12.0", "pick", "take"), host.log)  // snapped back to 12, then the eyedropper
    }

    @Test fun comingBackDropsTheColourAndScrubsSizeAgain() {
        val host = Host()
        val brush = setUp(host)
        drag(brush, 60f to 0f, 80f to 0f, 10f to 0f, 10f to -12f, 10f to -172f)
        assertEquals(listOf("pick", "drop", "size 24.0"), host.log)
    }

    @Test fun aTapStillOpensTheBrushesAndAHoldStillOpensItsSettings() {
        val host = Host()
        val brush = setUp(host)
        drag(brush, 2f to 2f)
        assertEquals(listOf("tap BRUSH"), host.log)
        host.log.clear()
        send(brush, MotionEvent.ACTION_DOWN, 100f, 400f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 50L))
        send(brush, MotionEvent.ACTION_UP, 100f, 400f)
        assertEquals(listOf("hold BRUSH"), host.log)
    }

    @Test fun whileLinesAreSelectedTheDragDoesNothingButATapStillWorks() {
        val host = Host(allowed = false)
        val brush = setUp(host)
        drag(brush, 0f to -40f, 0f to -200f)
        assertTrue(host.log.isEmpty())
        assertTrue(host.sizes.isEmpty())
        drag(brush, 1f to 1f)
        assertEquals(listOf("tap BRUSH"), host.log)
    }

    @Test fun theHoverLabelTellsBothDrags() {
        val label = setUp(Host()).contentDescription.toString()
        assertTrue(label, label.contains("drag up or down for its size"))
        assertTrue(label, label.contains("drag sideways onto the drawing to pick a colour"))
        assertFalse(label.contains("selected lines"))
    }
}
