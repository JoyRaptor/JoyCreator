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

    /** A board of exactly [w] x [h] px, centred on what the screen shows (a tile of a chosen size, a sprite's cells). */
    fun centred(left: Float, top: Float, right: Float, bottom: Float, w: Int, h: Int,
                clearLeft: Float = left, clearRight: Float = right): RectPx =
        RectPx((across((left + right) / 2f, w, clearLeft, clearRight) - w / 2f).roundToInt(),
            ((top + bottom) / 2f - h / 2f).roundToInt(), w, h)

    /** [middle], moved as little as keeps a board [w] wide between [from] and [to]; unmoved where it cannot fit there. */
    private fun across(middle: Float, w: Int, from: Float, to: Float): Float =
        if (to - from >= w) middle.coerceIn(from + w / 2f, maxOf(from + w / 2f, to - w / 2f)) else middle

    /**
     * [left], [top], [right], [bottom]: the document area the screen shows. [aspectW]:[aspectH] is the board's shape, or
     * each cell's for a sprite of [columns] x [rows]. [clearLeft] and [clearRight]: the part of it the tool strip and
     * the layer column leave free (with room for the board's own icons), where the board is kept: its name and side
     * buttons lay under the strip on a narrow phone.
     */
    fun fit(left: Float, top: Float, right: Float, bottom: Float, aspectW: Int, aspectH: Int, columns: Int = 1, rows: Int = 1,
            clearLeft: Float = left, clearRight: Float = right): RectPx {
        val viewW = minOf((right - left) * SHARE, maxOf(clearRight - clearLeft, MIN_SIDE.toFloat()))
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
        val cx = across((left + right) / 2f, w, clearLeft, clearRight)
        val cy = (top + bottom) / 2f
        return RectPx((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt(), w, h)
    }
}
