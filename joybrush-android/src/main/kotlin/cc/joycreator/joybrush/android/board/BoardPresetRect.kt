package cc.joycreator.joybrush.android.board

import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Where a board made from a preset goes (BOT-7, Tools → Boards): centred on what the screen shows, as large as
 * [SHARE] of it at the asked shape. A sprite's cells are whole pixels and all the same size, so the board is an exact
 * grid. Pure, so it is tested off the phone.
 */
object BoardPresetRect {
    const val SHARE = 0.7f
    /** Never smaller than this, so a board made while zoomed far in can still be drawn on. */
    const val MIN_SIDE = 64
    /** Beside a board: its own bar on the left (44 dp and a little air), and its resize handles on the right. */
    const val LEFT_DP = 48f
    const val RIGHT_DP = 12f

    /**
     * Where across a screen [width] px wide a board may stand with its own bar beside it, clear of the tool strip and the
     * layer column ([covers], as left to right edges). The whole width when that would leave too little to draw on.
     */
    fun freeAcross(width: Int, covers: List<Pair<Int, Int>>, density: Float): Pair<Float, Float> {
        val left = covers.filter { (it.first + it.second) / 2 < width / 2 }.maxOfOrNull { it.second } ?: 0
        val right = covers.filter { (it.first + it.second) / 2 >= width / 2 }.minOfOrNull { it.first } ?: width
        val a = left + LEFT_DP * density; val b = right - RIGHT_DP * density
        return if (b - a < width * .4f) 0f to width.toFloat() else a to b
    }

    /** A board of exactly [w] x [h] px, centred on what the screen shows (a tile of a chosen size, a sprite's cells). */
    fun centred(left: Float, top: Float, right: Float, bottom: Float, w: Int, h: Int,
                freeLeft: Float = left, freeRight: Float = right): RectPx =
        RectPx((middle(left, right, w, freeLeft, freeRight) - w / 2f).roundToInt(), ((top + bottom) / 2f - h / 2f).roundToInt(), w, h)

    /**
     * [left], [top], [right], [bottom]: the document area the screen shows. [aspectW]:[aspectH] is the board's shape, or
     * each cell's for a sprite of [columns] x [rows]. [freeLeft] to [freeRight]: the part of it no tool stands on; the
     * board stays in the middle where it fits and moves over (and is made smaller) only as far as it must.
     */
    fun fit(left: Float, top: Float, right: Float, bottom: Float, aspectW: Int, aspectH: Int, columns: Int = 1, rows: Int = 1,
            freeLeft: Float = left, freeRight: Float = right): RectPx {
        val viewW = minOf((right - left) * SHARE, freeRight - freeLeft)
        val viewH = (bottom - top) * SHARE
        val shapeW = aspectW.toFloat() * columns
        val shapeH = aspectH.toFloat() * rows
        val scale = minOf(viewW / shapeW, viewH / shapeH)
        // Whole cells: every cell the same whole number of pixels.
        val cellW = max(1, (aspectW * scale).roundToInt())
        val cellH = max(1, (aspectH * scale).roundToInt())
        val grow = maxOf(1, (MIN_SIDE + minOf(cellW * columns, cellH * rows) - 1) / maxOf(1, minOf(cellW * columns, cellH * rows)))
        val w = cellW * columns * grow
        val h = cellH * rows * grow
        val cx = middle(left, right, w, freeLeft, freeRight)
        val cy = (top + bottom) / 2f
        return RectPx((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt(), w, h)
    }

    /** The middle of the screen, moved over just enough for a board [w] wide to stand in the free part, if it can. */
    private fun middle(left: Float, right: Float, w: Int, freeLeft: Float, freeRight: Float): Float {
        val centre = (left + right) / 2f
        val lo = freeLeft + w / 2f; val hi = freeRight - w / 2f
        return if (lo > hi) (freeLeft + freeRight) / 2f else centre.coerceIn(lo, hi)
    }
}
