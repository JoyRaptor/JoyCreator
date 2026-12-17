package cc.joycreator.joybrush.android.bench

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * The three shapes the BRD onion bench paints, one per frame (circle, square, triangle), as document-pixel points about every
 * [STEP] px along them so the pen replay looks like a drawn stroke. Pure arithmetic, so a plain JVM test checks that they stay
 * inside the board and differ from each other (onion ghosts of different frames have to be told apart on the phone).
 */
object BrdOnionShapes {
    const val STEP = 5f
    val names = listOf("circle", "square", "triangle")

    /** Shape [index] (0 circle, 1 square, 2 triangle) centred at ([cx], [cy]) with half-size [r]. */
    fun shape(index: Int, cx: Float, cy: Float, r: Float): List<Pair<Float, Float>> = when (index) {
        0 -> densify((0..48).map { i -> val a = (2 * PI * i / 48).toFloat(); (cx + r * cos(a)) to (cy + r * sin(a)) })
        1 -> densify(listOf(cx - r to cy - r, cx + r to cy - r, cx + r to cy + r, cx - r to cy + r, cx - r to cy - r))
        2 -> densify(listOf(cx to cy - r, cx + r to cy + r, cx - r to cy + r, cx to cy - r))
        else -> throw IllegalArgumentException("shape index $index")
    }

    /** A straight horizontal bar from [x0] to [x1] at height [y], for the layer-preview step. */
    fun bar(x0: Float, x1: Float, y: Float): List<Pair<Float, Float>> = densify(listOf(x0 to y, x1 to y))

    /** Points along the polyline no more than [STEP] px apart. */
    fun densify(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        for (i in 0 until p.size - 1) {
            val (x0, y0) = p[i]; val (x1, y1) = p[i + 1]
            val n = max(1, ceil(hypot(x1 - x0, y1 - y0) / STEP).toInt())
            for (k in 0 until n) out.add((x0 + (x1 - x0) * k / n) to (y0 + (y1 - y0) * k / n))
        }
        out.add(p.last())
        return out
    }
}
