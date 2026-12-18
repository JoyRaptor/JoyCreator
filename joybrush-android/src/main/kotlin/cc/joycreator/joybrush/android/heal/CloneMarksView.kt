package cc.joycreator.joybrush.android.heal

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.core.view.ViewTransform

/**
 * GOTO-e: what the clone / heal brush shows over the canvas: the source point (a ringed cross), and while a stroke is
 * being brushed, its path as see-through discs of the brush's size with the source moving along beside it. The paint
 * changes when the stroke is lifted (one Undo step). Touches pass through; document points through [view].
 */
@SuppressLint("ViewConstructor")
class CloneMarksView(private val kit: ChromeKit, private val view: () -> ViewTransform) : View(kit.context) {
    private var source: Pair<Float, Float>? = null
    private var path: List<Pair<Double, Double>> = emptyList()
    private var offset: Pair<Double, Double>? = null
    private var radius = 0.0
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun showSource(x: Float, y: Float) { source = x to y; invalidate() }
    fun hideSource() { source = null; invalidate() }

    /** The stroke so far; [offset] is the source's distance (null for spot heal); [radius] in document px. */
    fun showPath(points: List<Pair<Double, Double>>, offset: Pair<Double, Double>?, radius: Double) {
        path = points; this.offset = offset; this.radius = radius; invalidate()
    }

    fun hidePath() { path = emptyList(); invalidate() }

    // HOV-b (12-18): a pen or mouse over the source mark is told what it is.
    private val hoverSpots = com.fadcam.ui.faditor.HoverSpots(this) { x, y -> sourceLabelAt(x, y) }

    override fun onHoverEvent(event: android.view.MotionEvent): Boolean {
        hoverSpots.onHover(event)
        return super.onHoverEvent(event)
    }

    internal fun sourceLabelAt(x: Float, y: Float): CharSequence? {
        val (dx, dy) = source ?: return null
        if (path.isNotEmpty()) return null
        val (sx, sy) = view().docToScreen(dx, dy)
        return if (kotlin.math.hypot(sx - x, sy - y) <= kit.dp(18f)) SOURCE_LABEL else null
    }

    companion object {
        const val SOURCE_LABEL = "Clone source: the brush copies from here; long-press somewhere else to move it"
    }

    override fun onDraw(c: Canvas) {
        val v = view()
        val r = (radius * v.zoom).toFloat()
        if (path.isNotEmpty()) {
            disc.color = 0x3300BCD4
            for ((x, y) in path) { val (sx, sy) = v.docToScreen(x.toFloat(), y.toFloat()); c.drawCircle(sx, sy, r, disc) }
            val o = offset
            val last = path.last()
            if (o != null) cross(c, v, (last.first + o.first).toFloat(), (last.second + o.second).toFloat())
            ring.color = 0xFF00BCD4.toInt(); ring.strokeWidth = kit.dp(1.5f)
            val (lx, ly) = v.docToScreen(last.first.toFloat(), last.second.toFloat())
            c.drawCircle(lx, ly, r, ring)
        } else source?.let { (x, y) -> cross(c, v, x, y) }
    }

    private fun cross(c: Canvas, v: ViewTransform, x: Float, y: Float) {
        val (sx, sy) = v.docToScreen(x, y)
        val a = kit.dp(10f)
        for ((col, w) in listOf(0xCC000000.toInt() to kit.dp(4f), 0xFFFFFFFF.toInt() to kit.dp(2f))) {
            ring.color = col; ring.strokeWidth = w
            c.drawCircle(sx, sy, a, ring)
            c.drawLine(sx - a * 1.6f, sy, sx - a * 0.5f, sy, ring); c.drawLine(sx + a * 0.5f, sy, sx + a * 1.6f, sy, ring)
            c.drawLine(sx, sy - a * 1.6f, sx, sy - a * 0.5f, ring); c.drawLine(sx, sy + a * 0.5f, sx, sy + a * 1.6f, ring)
        }
    }
}
