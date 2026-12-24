package cc.joycreator.joybrush.androidkit.input

import android.os.SystemClock
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.shape.HoldToShape
import cc.joycreator.joybrush.core.shape.ShapeSettle
import kotlin.math.hypot

/**
 * JB-2.11b on the canvas: the pen held still at the end of a stroke, the ink settling into the clean shape, and the pen, still
 * down, sizing and turning it. One per canvas, idle but for a stroke that may become a shape. Main thread.
 *
 * The clean stroke is a real stroke of the brush in the hand, drawn again for each step of the way; the next step waits for
 * the last one to have been drawn, so a heavy brush settles in fewer steps and never falls behind.
 */
class ShapeHold(private val page: Page, private val clock: () -> Long = SystemClock::uptimeMillis) {
    interface Page {
        fun later(ms: Long, run: Runnable)
        fun callOff(run: Runnable)
        /** The rough stroke is finished as it is, one step in the history, and taken off the page for its shape. */
        fun keepRough()
        /** The stroke on the page is now [samples] (document px); [drawn] runs once that has been on the screen. */
        fun draw(samples: List<PenSample>, drawn: () -> Unit)
        /** The shape stays as last drawn. */
        fun keepShape()
        /** What [work] asks for is seen all at once: never the empty place between two strokes. */
        fun asOne(work: () -> Unit) = work()
        /** A small tick in the hand: the shape was found. */
        fun tick()
    }

    private var hold: HoldToShape? = null
    private var settle: ShapeSettle? = null
    private var zoom = 1f
    private var density = 1f
    private var x = 0f; private var y = 0f          // the pen, screen px
    private var fromX = 0f; private var fromY = 0f  // where it was when the shape was found
    private var began = 0L
    private var busy = false
    private var shown: Triple<Double, Float, Float>? = null
    private var serial = 0
    private var steps = 0
    private val check = Runnable { look() }
    private val onward = Runnable { step() }

    /** A shape was found: the strokes drawn from now on are its own, not the pen's. */
    val shaping: Boolean get() = settle != null
    /** The pen has lifted and the ink is still on its way. */
    var lifted = false
        private set

    /** A stroke begins that may become a shape ([holdMs] over 0). */
    fun begin(screenPerDoc: Float, density: Float, holdMs: Long) {
        forget()
        if (holdMs <= 0) return
        zoom = screenPerDoc; this.density = density
        hold = HoldToShape(screenPerDoc, density, holdMs)
    }

    /** The pen went on: its readings in document px, and where it is on the screen. */
    fun goes(samples: List<PenSample>, screenX: Float, screenY: Float) {
        x = screenX; y = screenY
        if (settle != null) { if (!lifted) step(); return }
        val h = hold ?: return
        val waiting = h.msLeft(clock().toDouble()) != null
        samples.forEach(h::add)
        if (!waiting) arm()
    }

    private fun arm() { hold?.msLeft(clock().toDouble())?.let { page.later(maxOf(it, 1L), check) } }

    private fun look() {
        val h = hold ?: return
        val shape = h.tick(clock().toDouble())
        if (shape == null) { if (h.decided) hold = null else arm(); return }
        val rough = h.drawn()
        hold = null
        settle = ShapeSettle(rough, shape, zoom, density)
        fromX = x; fromY = y; began = clock(); lifted = false; busy = false; shown = null; steps = 0
        android.util.Log.i("JoyBrushShape", "found: ${shape::class.simpleName}")
        page.asOne { page.keepRough(); step() }
        page.tick()
    }

    private fun wanted(): Triple<Double, Float, Float> =
        Triple(ShapeSettle.ease((clock() - began).toDouble() / ShapeSettle.SETTLE_MS), x - fromX, y - fromY)

    private fun step() {
        val s = settle ?: return
        if (busy) return
        val w = wanted()
        val last = shown
        if (last != null && last.first == w.first && hypot(last.second - w.second, last.third - w.third) < 0.5f) {
            // Not there yet, only no time has passed: it goes on.
            if (w.first < 1.0) page.later(8L, onward) else if (lifted) finish()
            return
        }
        busy = true; shown = w; steps++
        val mine = serial
        page.draw(s.at(w.first, w.second, w.third)) { if (mine == serial) { busy = false; step() } }
    }

    /** The pen lifts. True: the shape has it from here, and the ink goes the rest of its way first. */
    fun lift(): Boolean {
        if (settle == null) { forget(); return false }
        lifted = true
        step()
        return true
    }

    /** At once, as it is meant to end: something else needs the page now. */
    fun finish() {
        val s = settle ?: return forget()
        val end = Triple(1.0, x - fromX, y - fromY)
        android.util.Log.i("JoyBrushShape", "settled: $steps drawings in ${clock() - began} ms")
        val there = shown == end
        forget()
        page.asOne { if (!there) page.draw(s.at(1.0, end.second, end.third)) {}; page.keepShape() }
    }

    /** The stroke is gone or done without a shape. */
    fun forget() {
        page.callOff(check); page.callOff(onward)
        serial++
        hold = null; settle = null; busy = false; lifted = false; shown = null
    }
}
