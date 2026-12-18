package cc.joycreator.joybrush.android.fill

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.core.view.ViewTransform

/**
 * GOTO-a: the line a gradient drag lays, drawn over the canvas while the finger moves: a bar running through the
 * gradient's own colours, a dot of colour 1 where the drag started and of the last colour under the finger. Touches pass
 * through. Document points, drawn through the canvas's [view] so a zoomed page lines up.
 */
@SuppressLint("ViewConstructor")
class GradientAxisView(private val kit: ChromeKit, private val view: () -> ViewTransform) : View(kit.context) {
    private var line: FloatArray? = null
    private var colours: IntArray = intArrayOf()
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(x0: Float, y0: Float, x1: Float, y1: Float, colours: List<Int>) {
        line = floatArrayOf(x0, y0, x1, y1)
        this.colours = colours.toIntArray()
        invalidate()
    }

    fun hide() { line = null; invalidate() }

    val showing: Boolean get() = line != null

    override fun onDraw(c: Canvas) {
        val l = line ?: return
        if (colours.size < 2) return
        val v = view()
        val (ax, ay) = v.docToScreen(l[0], l[1])
        val (bx, by) = v.docToScreen(l[2], l[3])
        val w = kit.dp(6f)
        edge.strokeWidth = w + kit.dp(3f)
        edge.color = 0x99000000.toInt()
        c.drawLine(ax, ay, bx, by, edge)
        bar.strokeWidth = w
        bar.shader = if (ax == bx && ay == by) null else LinearGradient(ax, ay, bx, by, opaque(colours), null, Shader.TileMode.CLAMP)
        bar.color = opaque(colours)[0]
        c.drawLine(ax, ay, bx, by, bar)
        for ((x, y, col) in listOf(Triple(ax, ay, colours.first()), Triple(bx, by, colours.last()))) {
            dot.color = 0xFF000000.toInt(); c.drawCircle(x, y, kit.dp(11f), dot)
            dot.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, kit.dp(9.5f), dot)
            dot.color = col or 0xFF000000.toInt(); c.drawCircle(x, y, kit.dp(7.5f), dot)
        }
    }

    private fun opaque(cs: IntArray) = IntArray(cs.size) { cs[it] or 0xFF000000.toInt() }
}
