package cc.joycreator.joybrush.android.hand

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.LayerColumnView
import cc.joycreator.joybrush.android.chrome.ToolStripView
import cc.joycreator.joybrush.android.chrome.WaterGaugeView
import cc.joycreator.joybrush.core.chrome.ToolSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A palm that lay on a control beside the page and slid there before the pen came: its touch is called off
 * (ACTION_CANCEL), and the control is as it was. The size of a left-hander's pen is not for their palm to change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PalmOnControlsTest {
    private val kit = ChromeKit(RuntimeEnvironment.getApplication())
    private var size = 12f
    private var opacity = .8f

    private inner class Tools : ToolStripView.Host {
        override fun toolTapped(slot: ToolSlot, anchor: View) {}
        override fun toolHeld(slot: ToolSlot, anchor: View) {}
        override fun sizeNow() = size
        override fun opacityNow() = opacity
        override fun zoom() = 1f
        override fun sizeDragged(px: Float, done: Boolean) { size = px; settled = done }
        override fun opacityDragged(value: Float, done: Boolean) { opacity = value; settled = done }
        override fun sizeTapped(anchor: View) {}
        override fun opacityTapped(anchor: View) {}
        override fun stripDropped(cx: Float, cy: Float) {}
    }
    private var settled = true

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    /** A slide of [dx], [dy] from ([x], [y]), then called off. */
    private fun palm(v: View, dx: Float, dy: Float, x: Float = 5f, y: Float = 5f, during: () -> Unit = {}) {
        fun say(action: Int, k: Int) = MotionEvent.obtain(0L, 10L * k, action, x + dx * k / 4, y + dy * k / 4, 0).let { v.dispatchTouchEvent(it); it.recycle() }
        say(MotionEvent.ACTION_DOWN, 0)
        for (k in 1..4) say(MotionEvent.ACTION_MOVE, k)
        during()
        say(MotionEvent.ACTION_CANCEL, 4)
    }

    @Test fun thePensSizeAndOpacityStay() {
        val strip = ToolStripView(kit, Tools())
        strip.showTools(setOf(ToolSlot.BRUSH, ToolSlot.ERASER), ToolSlot.BRUSH)
        val sizes = all(strip).first { it.contentDescription?.startsWith("Size") == true || it.contentDescription?.startsWith("Brush size") == true }
        val opacities = all(strip).first { it.contentDescription?.contains("pacity") == true && it !== sizes }
        for (v in listOf(sizes, opacities)) {
            palm(v, 0f, 80f) { assertTrue("the drag did begin", size != 12f || opacity != .8f) }
            assertEquals(12f, size, 1e-3f)
            assertEquals(.8f, opacity, 1e-3f)
            assertTrue("the drag has ended", settled)
        }
    }

    @Test fun theBrushKeepsItsWater() {
        val gauge = WaterGaugeView(kit)
        gauge.setBrush(2)
        val steps = ArrayList<Int>()
        gauge.onStep = { steps += it }
        palm(gauge, 0f, 200f)
        assertEquals(emptyList<Int>(), steps)
    }

    @Config(sdk = [28], qualifiers = "w800dp-h1200dp")   // its grip is a tablet's
    @Test fun theLayerColumnStaysWhereItWas() {
        val column = LayerColumnView(kit, object : LayerColumnView.Host {
            override fun addLayer() {}
            override fun selectLayer(id: String) {}
            override fun openLayer(id: String, anchor: View) {}
            override fun moveLayer(id: String, toIndex: Int) {}
            override fun maskTapped(id: String) {}
        })
        val room = FrameLayout(kit.context).apply { addView(column, FrameLayout.LayoutParams(column.widthPx, 400)) }
        room.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        room.layout(0, 0, 1000, 2000)
        val wide = column.widthPx
        palm(column, 0f, 200f, x = 2f) { assertTrue("the drag did begin", column.translationY > 0f) }
        assertEquals(0f, column.translationY, 0f)
        palm(column, -160f, 0f, x = 2f) { assertTrue("the drag did begin", column.widthPx > wide) }
        assertEquals(wide, column.widthPx)
    }
}
