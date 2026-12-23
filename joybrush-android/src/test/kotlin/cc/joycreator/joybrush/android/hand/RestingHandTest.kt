package cc.joycreator.joybrush.android.hand

import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.tools.CanvasTool
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.input.FingerModes
import cc.joycreator.joybrush.core.input.FingerSettings
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.sin

/** A hand resting on the glass while the pen works: every tool gets the pen as if the hand were not there, and the page stays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h1200dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestingHandTest {
    private val surfaces = ArrayList<JbCanvasView>()
    @After fun pause() { surfaces.forEach { it.onPause() } }
    private val pen = MotionEvent.TOOL_TYPE_STYLUS
    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private var kept = 0
    private var undone = 0

    private val modes = FingerModes.SHIPPED.associate { it.name to it.settings }

    private fun canvas(s: FingerSettings = FingerSettings()) = JbCanvasView(RuntimeEnvironment.getApplication()).also {
        surfaces += it
        // On a screen, so that what it posts for later (a finger's hold) runs.
        org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(it)
        idle(50)
        it.layout(0, 0, 800, 1200)
        it.preset = BrushPreset(id = "stamp", name = "Stamp", size = Param(12f))
        it.colorArgb = Color.RED
        it.fingerSettings = s
        it.undoInterceptor = { undone++; true }
        it.onStrokeEnded = { if (Thread.currentThread().stackTrace.any { f -> f.methodName == "finishStroke" }) kept++ }
        idle(5000)
        // The pen has been used before, so fingers have the jobs their mode gives them.
        Glass(it).run { down(0, pen, 400f, 20f); up(0) }
        idle(5000); kept = 0; undone = 0
    }

    private fun idle(ms: Long) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    /** What is on the glass, told to the view as Android tells it: one stream, every contact in every event. */
    private inner class Glass(val v: JbCanvasView) {
        val on = LinkedHashMap<Int, Triple<Int, Float, Float>>()
        private var downAt = 0L

        fun say(action: Int, id: Int) {
            val ids = on.keys.sorted()
            val props = Array(ids.size) { MotionEvent.PointerProperties().apply { this.id = ids[it]; toolType = on.getValue(ids[it]).first } }
            val at = Array(ids.size) {
                MotionEvent.PointerCoords().apply { x = on.getValue(ids[it]).second; y = on.getValue(ids[it]).third; pressure = .5f; size = .1f }
            }
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) downAt = now
            val source = if (on.values.any { it.first == pen }) InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_TOUCHSCREEN
            val which = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)
                ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT else 0
            val e = MotionEvent.obtain(downAt, now, action or which, ids.size, props, at, 0, 0, 1f, 1f, 0, 0, source, 0)
            try { v.dispatchTouchEvent(e) } finally { e.recycle() }
            idle(8)
        }

        fun down(id: Int, tool: Int, x: Float, y: Float) {
            on[id] = Triple(tool, x, y)
            say(if (on.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, id)
        }
        fun move(id: Int, x: Float, y: Float) { on[id] = Triple(on.getValue(id).first, x, y); say(MotionEvent.ACTION_MOVE, id) }
        fun slide(id: Int, dx: Float, dy: Float) { val at = on.getValue(id); move(id, at.second + dx, at.third + dy) }
        fun up(id: Int) { say(if (on.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, id); on.remove(id) }
        fun taken() { say(MotionEvent.ACTION_CANCEL, 0); on.clear() }

        fun hover(x: Float, y: Float, action: Int = MotionEvent.ACTION_HOVER_MOVE) {
            val now = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(now, now, action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = pen }),
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            try { v.onHoverEvent(e) } finally { e.recycle() }
        }

        fun stroke(x: Float, y: Float, n: Int = 6, beside: (Int) -> Unit = {}) {
            down(0, pen, x, y)
            for (i in 1..n) { move(0, x + 3f * i, y + 8f * sin(i.toFloat())); beside(i) }
            up(0)
        }
    }

    private fun JbCanvasView.page() = listOf(view.panX, view.panY, view.zoom, view.rotation)

    /** Notes where the pen went and anything else it is shown, as any tool on the canvas would be (Select, erasers, bucket, clone). */
    private class Notes(val fingers: Boolean) : CanvasTool {
        val said = ArrayList<String>()
        private fun note(what: String, ev: MotionEvent) {
            val line = "$what ${ev.actionMasked} " + (0 until ev.pointerCount).joinToString { "${ev.getToolType(it)}:${ev.getX(it).toInt()},${ev.getY(it).toInt()}" }
            // The pen standing still while something else moved is no news.
            if (ev.actionMasked != MotionEvent.ACTION_MOVE || said.lastOrNull() != line) said += line
        }
        override fun down(ev: MotionEvent, pointerIndex: Int, view: ViewTransform): Boolean {
            if (ev.getToolType(pointerIndex) != MotionEvent.TOOL_TYPE_STYLUS && !fingers) return false
            note("down", ev); return true
        }
        override fun event(ev: MotionEvent, view: ViewTransform): Boolean { note("event", ev); return true }
        override fun cancel() { said += "cancel" }
    }

    @Test fun aToolGetsThePenAsIfNoHandWereThere() {
        val alone = Notes(false)
        canvas().let { v -> v.tool = alone; Glass(v).run { stroke(200f, 200f); stroke(260f, 200f) } }
        for ((name, s) in modes) {
            val t = Notes(false); val v = canvas(s); v.tool = t
            val page = v.page()
            Glass(v).run {
                down(5, finger, 320f, 420f); down(6, finger, 360f, 470f)          // the palm first
                slide(5, 4f, 9f)
                stroke(200f, 200f) { i -> if (i == 2) down(7, finger, 400f, 430f); slide(5, 1f, 3f) }
                slide(6, 0f, 12f); up(7)
                stroke(260f, 200f) { slide(6, 2f, 2f) }
                up(5); up(6)
            }
            assertEquals("$name: the tool", alone.said, t.said)
            assertEquals("$name: the page", page, v.page())
        }
    }

    /** A tool a finger may use (Select, an eraser): the palm began a loop, and the pen's own comes after it, clean. */
    @Test fun aLoopAPalmBeganIsLetGoWhenThePenLands() {
        val t = Notes(true); val v = canvas(); v.tool = t
        Glass(v).run {
            down(5, finger, 320f, 420f); for (i in 1..6) slide(5, 3f, 8f)
            val before = t.said.size
            stroke(200f, 200f)
            up(5)
            val after = t.said.drop(before)
            assertTrue("the palm's loop was not called off: $after", after[0].startsWith("event 3"))
            assertEquals("down 0 $pen:200,200", after[1])
            assertFalse("the palm was shown to the tool: $after", after.drop(1).any { "$finger:" in it })
        }
    }

    @Test fun whatAPalmMovedBeforeThePenCameIsPutBack() {
        for ((name, s) in modes) {
            val v = canvas(s); val page = v.page()
            Glass(v).run {
                down(5, finger, 320f, 420f); for (i in 1..8) slide(5, 2f, 6f)
                stroke(200f, 200f); up(5)
                assertEquals("$name, one contact", page, v.page())
                idle(4000)
                down(5, finger, 320f, 420f); down(6, finger, 420f, 520f); for (i in 1..8) { slide(5, 0f, 7f); slide(6, 5f, 1f) }
                stroke(200f, 200f); up(5); up(6)
                assertEquals("$name, two contacts", page, v.page())
                idle(4000)
                // A phone that takes the touch away itself when the pen comes near.
                down(5, finger, 320f, 420f); down(6, finger, 420f, 520f); for (i in 1..8) { slide(5, 0f, 7f); slide(6, 5f, 1f) }
                taken(); stroke(200f, 200f)
                assertEquals("$name, taken by the phone", page, v.page())
            }
            assertEquals("$name: marks", 3, kept); assertEquals(0, undone)
        }
    }

    /** Held still long enough, a palm brought up the colour picker, and the picker took the pen's next line for itself. */
    @Test fun aPalmHeldStillDoesNotTakeThePensLineForTheColourPicker() {
        val v = canvas(); v.longPressEyedropper = true
        var ring = false; v.onEyedrop = { ring = it != null }
        Glass(v).run { down(5, finger, 320f, 420f); idle(1500); stroke(200f, 200f); up(5) }
        assertFalse(ring); assertEquals(1, kept)
    }

    /** The pen held still picks a colour; a palm coming down beside it was "the other way out" and put the ring away. */
    @Test fun aPalmDoesNotEndThePensColourPicking() {
        val v = canvas(); v.longPressEyedropper = true
        var ring = false; v.onEyedrop = { ring = it != null }
        Glass(v).run {
            down(0, pen, 200f, 200f); idle(1500)
            assertTrue("the pen held still picks", ring)
            down(5, finger, 320f, 420f); slide(5, 3f, 6f); move(0, 260f, 240f)
            assertTrue("the palm put the ring away", ring)
            up(5); assertTrue(ring); up(0)
        }
        assertFalse(ring); assertEquals(0, kept)
    }

    /** A document under the palm scrolls with it before the pen comes, and is back where it was read when it does. */
    @Test fun aDocumentAPalmScrolledGoesBack() {
        val v = canvas(); var scroll = 40f; val saved = ArrayList<Float>()
        v.fingerKeepsPage = { _, _ -> true }
        v.fingerScroll = object : cc.joycreator.joybrush.androidkit.CanvasGestures.FingerScroll {
            override fun move(startX: Float, startY: Float, dx: Float, dy: Float): FloatArray { scroll -= dy; return floatArrayOf(0f, 0f) }
            override fun end() { saved += scroll }
            override fun putBack() { scroll = 40f }
        }
        val page = v.page()
        Glass(v).run { down(5, finger, 320f, 420f); for (i in 1..8) slide(5, 1f, 6f); stroke(200f, 200f); up(5) }
        assertEquals(listOf(40f), saved); assertEquals(page, v.page()); assertEquals(1, kept)
        idle(4000)
        Glass(v).run { down(5, finger, 320f, 420f); for (i in 1..8) slide(5, 0f, 6f); up(5) }
        assertEquals("a finger still scrolls it", 40f - 48f, scroll, .01f)
    }

    @Test fun afterTheLineTheHandStillDownMovesNothingAndTapsNothing() {
        for ((name, s) in modes) {
            val v = canvas(s); val page = v.page()
            Glass(v).run {
                stroke(200f, 200f) { i -> if (i == 1) down(5, finger, 320f, 420f) }
                idle(1200)
                for (i in 1..6) slide(5, 0f, 10f)
                down(6, finger, 350f, 520f); idle(60); up(6)                       // a knuckle, down and up
                down(6, finger, 350f, 520f); for (i in 1..6) slide(6, 6f, 4f)
                up(5); up(6)
            }
            assertEquals(name, page, v.page()); assertEquals("$name marks", 1, kept); assertEquals(0, undone)
        }
    }

    @Test fun aThumbHoldingTheEdgeLeavesTheOtherFingerItsJob() {
        val v = canvas(modes.getValue("Present")); v.longPressEyedropper = true
        Glass(v).run {
            down(5, finger, 12f, 700f); idle(900)
            down(6, finger, 400f, 400f); for (i in 1..10) slide(6, 0f, 10f)
            assertEquals("one finger moves the page as if the thumb were not there", 100f, v.view.panY, 1f)
            up(6)
            stroke(200f, 200f); up(5)
        }
        assertEquals(1, kept)
        val d = canvas(); d.longPressEyedropper = true
        var ring = false; d.onEyedrop = { if (it != null) ring = true }
        Glass(d).run { down(5, finger, 12f, 700f); idle(1500); up(5) }
        assertFalse("the thumb brought up the colour picker", ring)
        Glass(d).run { down(5, finger, 300f, 700f); idle(1500); up(5) }
        assertTrue("and a finger on the page still does", ring)
    }

    /** What must not be lost to it: two real fingers, and a page they moved on purpose before the pen came. */
    @Test fun realFingersStillMoveThePageAndTap() {
        val v = canvas()
        Glass(v).run {
            down(5, finger, 200f, 400f); down(6, finger, 500f, 400f)
            for (i in 1..20) { slide(5, 0f, 10f); slide(6, 0f, 10f); idle(20) }
            val moved = v.view.panY
            assertTrue("$moved", moved > 150f)
            stroke(200f, 200f)
            assertEquals("a page moved on purpose stays where it was put", moved, v.view.panY, 0f)
            up(5); up(6)
            idle(500)
            down(5, finger, 200f, 900f); down(6, finger, 500f, 900f); idle(30); up(5); up(6)
        }
        assertEquals("a two-finger tap undoes", 1, undone)
    }

    /** The pen's readings batched into one event all arrive beside a palm. */
    @Test fun thePensOwnReadingsAreAllThereBesideAPalm() {
        val seen = ArrayList<Float>()
        val v = canvas()
        v.tool = object : CanvasTool {
            override fun down(ev: MotionEvent, pointerIndex: Int, view: ViewTransform) = ev.getToolType(pointerIndex) == pen
            override fun event(ev: MotionEvent, view: ViewTransform): Boolean {
                val i = (0 until ev.pointerCount).first { ev.getToolType(it) == pen }
                for (h in 0 until ev.historySize) seen += ev.getHistoricalX(i, h)
                seen += ev.getX(i)
                return true
            }
        }
        Glass(v).run { down(0, finger, 300f, 500f); down(1, pen, 100f, 100f) }
        val now = SystemClock.uptimeMillis()
        val props = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = if (it == 0) finger else pen } }
        fun at(x: Float) = arrayOf(MotionEvent.PointerCoords().apply { this.x = 300f; y = 500f }, MotionEvent.PointerCoords().apply { this.x = x; y = 100f })
        val e = MotionEvent.obtain(now, now, MotionEvent.ACTION_MOVE, 2, props, at(110f), 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
        e.addBatch(now + 4, at(120f), 0); e.addBatch(now + 8, at(130f), 0)
        v.dispatchTouchEvent(e); e.recycle()
        assertEquals(listOf(110f, 120f, 130f), seen)
        // The palm rolls, the pen stands still: nothing new is said of the pen, which would look as if it lingered.
        val rolls = arrayOf(MotionEvent.PointerCoords().apply { this.x = 306f; y = 508f }, MotionEvent.PointerCoords().apply { this.x = 130f; y = 100f })
        val r = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, 2, props, rolls, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
        v.dispatchTouchEvent(r); r.recycle()
        assertEquals(listOf(110f, 120f, 130f), seen)
    }

    /**
     * A page of handwriting: 24 lines of 6 words of 5 letters. The palm goes down the page with the pen, lands before, during or
     * after it, rolls, puts a knuckle down and lifts for a new line; the pen lifts between letters, hovering or right away.
     */
    @Test fun aPageOfHandwritingLosesNothingAndAddsNothing() {
        val wrong = ArrayList<String>()
        for ((name, s) in modes) for (left in listOf(false, true)) for (hovers in listOf(true, false)) {
            val r = java.util.Random(11)
            val v = canvas(s); val page = v.page()
            val g = Glass(v)
            var letters = 0
            val side = if (left) -1 else 1
            for (line in 0 until 24) {
                val y = 60f + 40 * line
                val lands = r.nextInt(3)   // the palm: before the pen, during a letter, after one
                fun palm(x: Float) { g.down(5, finger, x + side * 130f, y + 150f); if (r.nextBoolean()) g.down(6, finger, x + side * 170f, y + 210f) }
                if (lands == 0) { palm(100f); repeat(r.nextInt(12)) { g.slide(5, r.nextInt(5) - 2f, r.nextInt(7).toFloat()) } }
                for (word in 0 until 6) for (letter in 0 until 5) {
                    val x = 100f + word * 105 + letter * 18
                    if (hovers) g.hover(x, y)
                    g.stroke(x, y, 3) { i ->
                        if (lands == 1 && word == 0 && letter == 0 && i == 2) palm(x)
                        if (5 in g.on) g.slide(5, 4f, r.nextInt(3) - 1f)
                        if (i == 1 && r.nextInt(12) == 0 && 7 !in g.on) g.down(7, finger, x + side * 90f, y + 190f)
                    }
                    letters++
                    if (hovers) g.hover(x, y - 10, if (r.nextInt(4) == 0) MotionEvent.ACTION_HOVER_EXIT else MotionEvent.ACTION_HOVER_MOVE)
                    if (lands == 2 && word == 0 && letter == 0) { idle(100); palm(x) }
                    idle(if (letter == 4) 200L + r.nextInt(900) else 40L + r.nextInt(120))
                    if (7 in g.on && r.nextInt(3) == 0) g.up(7)
                    else if (letter == 4 && 5 in g.on && 7 !in g.on && r.nextInt(3) == 0) {
                        g.down(7, finger, g.on.getValue(5).second - side * 30f, g.on.getValue(5).third + 20f)
                        if (r.nextBoolean()) g.up(7)
                    }
                }
                for (id in listOf(7, 6, 5)) if (id in g.on) g.up(id)
                if (hovers) g.hover(700f, y, MotionEvent.ACTION_HOVER_EXIT)
                idle(700L + r.nextInt(500))
            }
            val who = "$name, ${if (left) "left" else "right"} hand, ${if (hovers) "hovering" else "no hover"}"
            if (kept != letters) wrong += "$who: $kept marks for $letters letters"
            if (v.page() != page) wrong += "$who: the page went to ${v.page()} from $page"
            if (undone != 0) wrong += "$who: $undone undone"
        }
        assertEquals("", wrong.joinToString("\n"))
    }
}
