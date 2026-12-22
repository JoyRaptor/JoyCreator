package cc.joycreator.joybrush.androidkit.tools

import android.os.SystemClock
import android.view.MotionEvent
import cc.joycreator.joybrush.core.view.ViewTransform
import kotlin.math.hypot

/**
 * GOTO-e (12-17): the clone and heal brushes in the hand. One finger or the pen:
 * - a press held still for [holdMs] sets the source point ([onSource], document coordinates), as every painting app's
 *   clone stamp does with Alt or a long-press;
 * - a drag brushes: [onPath] hears the document points so far as it moves ([done] false), and all of them when lifted
 *   ([done] true), or [onCancel] when a second finger turns the gesture into navigation;
 * - a tap is a one-dab stroke (spot heal's usual way).
 * Stands in front of [next] (the canvas's earlier tool chain): while it is not in hand every contact goes on to it. The
 * pen's side button stays Select's lasso. Main thread only.
 */
class CloneTool(
    private val inHand: () -> Boolean,
    private val onSource: (docX: Float, docY: Float) -> Unit,
    private val onPath: (points: List<Pair<Double, Double>>, done: Boolean) -> Unit,
    private val onCancel: () -> Unit,
    private val next: () -> CanvasTool?,
    /** Document distance between kept points: a fraction of the brush, so the stroke is even without thousands of dabs. */
    private val spacingDoc: () -> Double,
    private val slopPx: Float = 20f,
    private val holdMs: Long = 450,
) : CanvasTool {
    val behind: CanvasTool? get() = next()

    private var delegated: CanvasTool? = null
    private var owning = false
    private var pointerId = -1
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var moved = false
    private var sourced = false
    private val points = ArrayList<Pair<Double, Double>>()

    override fun down(ev: MotionEvent, pointerIndex: Int, view: ViewTransform): Boolean {
        val button = (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        if (!inHand() || button) {
            val n = next()
            if (n != null && n.down(ev, pointerIndex, view)) { delegated = n; return true }
            return false
        }
        owning = true; moved = false; sourced = false
        pointerId = ev.getPointerId(pointerIndex)
        downX = ev.getX(pointerIndex); downY = ev.getY(pointerIndex)
        downAt = SystemClock.uptimeMillis()
        points.clear()
        return true
    }

    override fun event(ev: MotionEvent, view: ViewTransform): Boolean {
        delegated?.let { d ->
            val keep = d.event(ev, view)
            if (!keep || ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) delegated = null
            return keep
        }
        if (!owning) return false
        val i = ev.findPointerIndex(pointerId)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (i >= 0 && !sourced) {
                val far = hypot(ev.getX(i) - downX, ev.getY(i) - downY) > slopPx
                if (!moved && !far && SystemClock.uptimeMillis() - downAt >= holdMs) {
                    sourced = true
                    val (x, y) = view.screenToDoc(downX, downY)
                    onSource(x, y)
                } else if (moved || far) {
                    if (!moved) { moved = true; add(view, downX, downY) }
                    for (h in 0 until ev.historySize) add(view, ev.getHistoricalX(i, h), ev.getHistoricalY(i, h))
                    add(view, ev.getX(i), ev.getY(i))
                    onPath(points.toList(), false)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> { owning = false; if (moved) onCancel(); return false }
            MotionEvent.ACTION_UP -> {
                owning = false
                when {
                    sourced -> {}
                    moved -> { if (i >= 0) add(view, ev.getX(i), ev.getY(i)); onPath(points.toList(), true) }
                    SystemClock.uptimeMillis() - downAt >= holdMs -> { val (x, y) = view.screenToDoc(downX, downY); onSource(x, y) }
                    else -> { add(view, downX, downY); onPath(points.toList(), true) }
                }
            }
            MotionEvent.ACTION_CANCEL -> { owning = false; if (moved) onCancel() }
        }
        return true
    }

    private fun add(view: ViewTransform, sx: Float, sy: Float) {
        val (fx, fy) = view.screenToDoc(sx, sy)
        val x = fx.toDouble(); val y = fy.toDouble()
        val last = points.lastOrNull()
        if (last == null) { points += x to y; return }
        val far = hypot(x - last.first, y - last.second)
        val step = spacingDoc()
        if (far < step) return
        // JBO-9: a quick stroke reports few points, and one dab at each left a row of separate dots: the way between them is brushed too.
        val n = kotlin.math.ceil(far / step).toInt().coerceIn(1, MOST_BETWEEN)
        for (k in 1..n) points += (last.first + (x - last.first) * k / n) to (last.second + (y - last.second) * k / n)
    }

    private companion object {
        /** The most dabs laid between two reported points: a tiny brush on a page seen from far away stays affordable. */
        const val MOST_BETWEEN = 2000
    }

    override fun cancel() {
        if (owning && moved) onCancel()
        owning = false
        delegated?.cancel(); delegated = null
    }

    override fun hover(ev: MotionEvent, view: ViewTransform) { next()?.hover(ev, view) }
}
