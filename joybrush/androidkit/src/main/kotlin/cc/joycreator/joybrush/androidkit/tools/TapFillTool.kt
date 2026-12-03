package cc.joycreator.joybrush.androidkit.tools

import android.view.MotionEvent
import cc.joycreator.joybrush.core.view.ViewTransform
import kotlin.math.hypot

/**
 * The paint bucket in the hand (JB-2.06b). A contact that lifts within [slopPx] of where it landed is a tap: [onTap] gets
 * its document point and the shape there fills. A contact that travels further is not a tap: the rest of the gesture is
 * handed back to navigation (pan, zoom), so the bucket never fills by accident while the person moves the page.
 *
 * Stands in front of [next] (the canvas's earlier tool chain): while the bucket is not in hand every contact goes on to it.
 * Main thread only.
 */
class TapFillTool(
    private val inHand: () -> Boolean,
    private val onTap: (docX: Float, docY: Float) -> Unit,
    private val next: () -> CanvasTool?,
    private val slopPx: Float = 24f,
) : CanvasTool {
    /** The tool behind this one, for the benches that read Select through the chain. */
    val behind: CanvasTool? get() = next()

    companion object {
        /** Walks the canvas's tool chain (whole-line eraser, bucket) down to Select's tool, which the benches read. */
        fun selectBehind(t: CanvasTool?): CanvasTool? = when (t) {
            is cc.joycreator.joybrush.androidkit.select.StrokeEraserTool -> selectBehind(t.behind)
            is TapFillTool -> selectBehind(t.behind)
            else -> t
        }
    }

    private var delegated: CanvasTool? = null
    private var owning = false
    private var pointerId = -1
    private var downX = 0f
    private var downY = 0f

    override fun down(ev: MotionEvent, pointerIndex: Int, view: ViewTransform): Boolean {
        // The pen's side button is Select's lasso, even with the bucket in hand.
        val button = (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        if (!inHand() || button) {
            val n = next()
            if (n != null && n.down(ev, pointerIndex, view)) { delegated = n; return true }
            return false
        }
        owning = true
        pointerId = ev.getPointerId(pointerIndex)
        downX = ev.getX(pointerIndex); downY = ev.getY(pointerIndex)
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
            MotionEvent.ACTION_MOVE -> if (i >= 0 && hypot(ev.getX(i) - downX, ev.getY(i) - downY) > slopPx) { owning = false; return false }
            MotionEvent.ACTION_POINTER_DOWN -> { owning = false; return false }   // a second finger: navigation
            MotionEvent.ACTION_UP -> {
                owning = false
                if (i >= 0 && hypot(ev.getX(i) - downX, ev.getY(i) - downY) <= slopPx) {
                    val (x, y) = view.screenToDoc(downX, downY)
                    onTap(x, y)
                }
            }
            MotionEvent.ACTION_CANCEL -> owning = false
        }
        return true
    }

    override fun cancel() { owning = false; delegated?.cancel(); delegated = null }

    override fun hover(ev: MotionEvent, view: ViewTransform) { next()?.hover(ev, view) }
}
