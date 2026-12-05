package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.view.ViewTransform
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Which part of a drawing its Library picture shows (L4 / JBX-15, brief JOY_FOLDER_FOR_JOYBRUSH §0 3b): the last view the
 * person was looking at, clipped to the board, because that is what they recognise; a whole huge page is a smudge.
 * The whole board instead when no view is known, when the view is off the board, when it already shows nearly all of it,
 * or when what it shows is mostly empty paper. Pure: no Android, no pixels of its own (the caller measures the paint).
 */
object ThumbFrame {
    /** A view showing at least this share of the board's area is simply the whole board. */
    const val WHOLE_SHARE = 0.9f

    /** Below this share of painted pixels the view counts as empty paper. */
    const val MIN_INK = 0.02f

    /** A view smaller than this (zoomed right in on a few pixels) grows to a square this big, inside the board. */
    const val MIN_SIDE = 64

    /**
     * The rectangle, in drawing pixels, for [board]'s picture. [view] is the last view (null: unknown); [ink] answers the
     * share (0..1) of painted pixels in a rectangle, asked at most once.
     */
    fun pick(board: RectPx, view: RectPx?, ink: (RectPx) -> Float): RectPx {
        if (view == null || board.w <= 0 || board.h <= 0) return board
        val x0 = max(board.x, view.x)
        val y0 = max(board.y, view.y)
        val x1 = min(board.x.toLong() + board.w, view.x.toLong() + view.w).toInt()
        val y1 = min(board.y.toLong() + board.h, view.y.toLong() + view.h).toInt()
        if (x1 <= x0 || y1 <= y0) return board
        if ((x1 - x0).toLong() * (y1 - y0) >= WHOLE_SHARE * board.w.toLong() * board.h) return board
        val r = grown(RectPx(x0, y0, x1 - x0, y1 - y0), board)
        return if (ink(r) < MIN_INK) board else r
    }

    /** [r] widened to at least [MIN_SIDE] on each side (never past the board), kept inside [board]. */
    private fun grown(r: RectPx, board: RectPx): RectPx {
        val w = min(board.w, max(r.w, MIN_SIDE))
        val h = min(board.h, max(r.h, MIN_SIDE))
        val x = (r.x - (w - r.w) / 2).coerceIn(board.x, board.x + board.w - w)
        val y = (r.y - (h - r.h) / 2).coerceIn(board.y, board.y + board.h - h)
        return RectPx(x, y, w, h)
    }

    /**
     * What a [w] x [h] canvas shows through [view], in drawing pixels: the box around its four corners (a turned view
     * shows a turned square; the box holds it). Null while the canvas has no size.
     */
    fun shownRect(view: ViewTransform, w: Int, h: Int): RectPx? {
        if (w <= 0 || h <= 0) return null
        val corners = listOf(view.screenToDoc(0f, 0f), view.screenToDoc(w.toFloat(), 0f),
            view.screenToDoc(0f, h.toFloat()), view.screenToDoc(w.toFloat(), h.toFloat()))
        val left = floor(corners.minOf { it.first }).toInt()
        val top = floor(corners.minOf { it.second }).toInt()
        val right = ceil(corners.maxOf { it.first }).toInt()
        val bottom = ceil(corners.maxOf { it.second }).toInt()
        if (right <= left || bottom <= top) return null
        return RectPx(left, top, right - left, bottom - top)
    }
}
