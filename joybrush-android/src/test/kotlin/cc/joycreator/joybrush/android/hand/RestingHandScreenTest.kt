package cc.joycreator.joybrush.android.hand

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import cc.joycreator.joybrush.android.JoyBrushActivity
import cc.joycreator.joybrush.android.chrome.GuideOverlayView
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** A hand resting on the whole JoyBrush screen: on its buttons, and on what floats over the page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h1200dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestingHandScreenTest {
    private val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
    private val canvas = field("canvas") as JbCanvasView
    private val window: View = activity.window.decorView
    private val on = java.util.TreeMap<Int, Triple<Boolean, Float, Float>>()

    private fun field(name: String): Any? = JoyBrushActivity::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(activity)

    private fun open() {
        for (f in listOf("loadingDrawing", "replacingDrawing", "recoveringDrawing", "drawingUnopened"))
            JoyBrushActivity::class.java.getDeclaredField(f).also { it.isAccessible = true }.setBoolean(activity, false)
        canvas.preset = BrushPreset(id = "stamp", name = "Stamp", size = Param(12f))
        idle(5000)
    }
    private fun idle(ms: Long) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    private fun say(action: Int, id: Int) {
        val ids = on.keys.toList()
        val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply {
            this.id = ids[i]; toolType = if (on.getValue(ids[i]).first) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER } }
        val at = Array(ids.size) { i -> MotionEvent.PointerCoords().apply {
            x = on.getValue(ids[i]).second; y = on.getValue(ids[i]).third; pressure = .5f; size = .1f } }
        val now = SystemClock.uptimeMillis()
        val which = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT else 0
        val e = MotionEvent.obtain(now, now, action or which, ids.size, props, at, 0, 0, 1f, 1f, 0, 0,
            if (on.values.any { it.first }) InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { window.dispatchTouchEvent(e) } finally { e.recycle() }
        idle(8)
    }
    private fun down(id: Int, pen: Boolean, x: Float, y: Float) {
        on[id] = Triple(pen, x, y)
        say(if (on.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, id)
    }
    private fun move(id: Int, x: Float, y: Float) { on[id] = Triple(on.getValue(id).first, x, y); say(MotionEvent.ACTION_MOVE, id) }
    private fun up(id: Int) { say(if (on.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, id); on.remove(id) }

    @Test fun aPalmOnAButtonPressesNothingWhenThePenDraws() {
        open()
        val button = field("undoBtn") as View
        var pressed = 0
        button.isEnabled = true; button.setOnClickListener { pressed++ }
        val at = IntArray(2); button.getLocationInWindow(at)
        val bx = at[0] + button.width / 2f; val by = at[1] + button.height / 2f
        down(5, false, bx, by); down(0, true, 400f, 600f)
        assertTrue("the pen draws", canvas.strokeInProgress)
        move(0, 430f, 620f); up(5); up(0); idle(500)
        assertEquals("the hand was there first", 0, pressed)
        down(0, true, 400f, 600f); down(5, false, bx, by); move(0, 430f, 620f); up(0); up(5); idle(500)
        assertEquals("the hand came down while the pen drew", 0, pressed)
        assertFalse(canvas.strokeInProgress)
        // The other hand may press right after a line.
        down(0, true, 400f, 600f); move(0, 430f, 620f); up(0)
        down(5, false, bx, by); idle(40); up(5); idle(500)
        assertEquals("a finger's own tap", 1, pressed)
    }

    /** The empty page's words open the photos on a tap: a palm on them does not, and the pen's line beside it is drawn. */
    @Test fun aPalmOnTheEmptyPagesWordsOpensNoPhotos() {
        open()
        val line = field("startLine") as cc.joycreator.joybrush.android.picture.StartLine
        fun shown() { line.allow(true); line.pageIs(true, line.question()); idle(1500); assertTrue("the words are there", line.showing) }
        fun photos(): Boolean {
            var asked = false
            val ways = cc.joycreator.joybrush.android.picture.PictureSources.photos(9).map { it.action }
            while (true) asked = (shadowOf(activity).nextStartedActivity ?: return asked).action in ways || asked
        }
        shown(); photos()
        val at = IntArray(2); line.getLocationInWindow(at)
        val x = at[0] + line.width / 2f; val y = at[1] + line.height / 2f
        // The hand first, the pen soon after and late; then the pen first, on the page and on the words themselves.
        for (wait in listOf(40L, 700L)) {
            down(5, false, x, y); idle(wait); down(0, true, 200f, 300f)
            assertTrue("the pen draws ($wait ms)", canvas.strokeInProgress)
            move(0, 240f, 330f); up(5); up(0); idle(800)
            assertFalse("no photos ($wait ms)", photos()); shown()
        }
        for ((px, py) in listOf(200f to 300f, x to y)) {
            down(0, true, px, py); down(5, false, x + 20f, y); move(0, px + 40f, py + 30f)
            assertTrue("the pen draws from $px, $py", canvas.strokeInProgress)
            up(5); up(0); idle(800)
            assertFalse("no photos", photos()); shown()
        }
        idle(3000)
        down(5, false, x, y); idle(60); up(5); idle(500)
        assertTrue("a finger's own tap opens them", photos())
    }

    /** A palm that lies still on a tool button opens its panel; the pen's first line must not be spent on closing it. */
    @Test fun aPanelAPalmOpenedGivesWayToThePen() {
        open()
        val popovers = field("popovers") as cc.joycreator.joybrush.android.chrome.Popovers
        fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
        val at = IntArray(2)
        val px = 700f; val py = 250f   // on the page, clear of the panels
        fun hold(label: String) {
            val b = all(field("strip") as View).first { it.contentDescription?.startsWith(label) == true }
            b.getLocationInWindow(at)
            down(5, false, at[0] + b.width / 2f, at[1] + b.height / 2f); idle(900)
            assertTrue("a hold opens the panel of $label", popovers.isOpen)
        }
        fun hand() = listOf((field("tools") as cc.joycreator.joybrush.core.chrome.ToolMemory).active, field("fillInHand"), field("cloneInHand"), field("selectInHand"))
        val mine = hand()
        // The brush's sheet leaves the page live; the bucket's panel takes the first touch outside it.
        for (label in listOf("Paint bucket —", "Eraser —", "Smudge —", "Clone and heal —", "Brush —")) {
            hold(label)
            down(0, true, px, py)
            assertTrue("the pen draws, $label", canvas.strokeInProgress)
            assertFalse("the panel goes, $label", popovers.isOpen)
            assertEquals("the pen is the tool it was, $label", mine, hand())
            move(0, px + 30f, py + 20f); up(0); up(5); idle(3000)
        }
        // The other hand holds the button and the pen goes to what it opened: it stays.
        hold("Paint bucket —")
        val card = cardOf(popovers); card.getLocationInWindow(at)
        down(0, true, at[0] + card.width / 2f, at[1] + 4f); up(0); up(5); idle(100)
        assertTrue("the pen may use the panel", popovers.isOpen)
        // The hold is over: a touch outside closes it and leaves no mark, as always.
        down(0, true, px, py)
        assertFalse("closed", popovers.isOpen); assertFalse("no mark", canvas.strokeInProgress)
        up(0)
    }
    private fun cardOf(p: Any): View = p.javaClass.getDeclaredField("card").also { it.isAccessible = true }.get(p) as View

    @Test fun aPalmTakesHoldOfNothingThatFloatsOverThePage() {
        open()
        val guides = field("guideOverlay") as GuideOverlayView
        var got = 0
        val probe = object : View(activity) {
            override fun onTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) got++; return true }
        }
        (guides.parent as ViewGroup).let { it.addView(probe, it.indexOfChild(guides) + 1, ViewGroup.LayoutParams(-1, -1)) }
        idle(100)
        down(5, false, 420f, 640f); up(5)
        assertEquals("a finger takes hold of it", 1, got)
        idle(3000)
        down(0, true, 400f, 600f); move(0, 430f, 620f); up(0)
        assertEquals("and so does the pen", 2, got)
        idle(60); down(5, false, 420f, 640f); up(5)
        assertEquals("the palm coming down after the pen does not", 2, got)
        idle(3000)
        down(5, false, 420f, 640f); up(5)
        assertEquals(3, got)
    }
}
