package cc.joycreator.joybrush.android.picture

import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * EVD-a / EVD-e: where pictures brought into a drawing land. One picture fills the area it is given (fitted, never
 * stretched, never enlarged). Several share the area as a grid, one cell each, so they lie side by side instead of in
 * a pile in the middle, and a lecture can pan from one to the next. Pure: sizes only.
 */
object PicturePlacement {

    /**
     * [n] cells over [area], one per picture, in reading order, with a small gap between them. The grid is the one whose
     * cells are largest on their short side (photos are rarely long strips), so 2 pictures on a tall page sit one above
     * the other and 2 on a wide page sit side by side.
     */
    fun cells(n: Int, area: RectPx): List<RectPx> {
        require(n >= 1) { "no pictures" }
        if (n == 1) return listOf(area)
        val gap = max(2, min(area.w, area.h) / 50)
        var best: Pair<Int, Int>? = null
        var bestSide = Int.MIN_VALUE   // a page smaller than the gaps (or with no size yet) gives a negative side
        for (cols in 1..n) {
            val rows = ceil(n / cols.toDouble()).toInt()
            val cw = (area.w - gap * (cols - 1)) / cols
            val ch = (area.h - gap * (rows - 1)) / rows
            val side = min(cw, ch)
            if (side > bestSide) { bestSide = side; best = cols to rows }
        }
        val (cols, rows) = best!!
        val cw = max(1, (area.w - gap * (cols - 1)) / cols)
        val ch = max(1, (area.h - gap * (rows - 1)) / rows)
        return List(n) { i ->
            val c = i % cols; val r = i / cols
            RectPx(area.x + c * (cw + gap), area.y + r * (ch + gap), cw, ch)
        }
    }

    /**
     * The part of the page the person can see: the box around the screen's [corners] (in document px, the view may be
     * turned), cut to the page. The whole page when the view shows none of it, or too little to hold a picture.
     */
    fun visibleArea(corners: List<Pair<Float, Float>>, pageW: Int, pageH: Int): RectPx = visibleArea(corners, RectPx(0, 0, pageW, pageH))

    fun visibleArea(corners: List<Pair<Float, Float>>, page: RectPx): RectPx {
        if (corners.isEmpty()) return page
        val x0 = max(page.x, corners.minOf { it.first }.toInt()); val y0 = max(page.y, corners.minOf { it.second }.toInt())
        val x1 = min(page.x + page.w, ceil(corners.maxOf { it.first }.toDouble()).toInt())
        val y1 = min(page.y + page.h, ceil(corners.maxOf { it.second }.toDouble()).toInt())
        if (x1 - x0 < MIN_VISIBLE || y1 - y0 < MIN_VISIBLE) return page
        return RectPx(x0, y0, x1 - x0, y1 - y0)
    }

    /**
     * For pictures dropped at ([x], [y]) (document px): the largest box round that spot inside [visible], but at least half of
     * [visible] each way, pushed in from the edge when it has to be.
     */
    fun areaAt(visible: RectPx, x: Float, y: Float): RectPx {
        fun span(at: Float, start: Int, size: Int): Pair<Int, Int> {
            val room = 2 * min(at - start, start + size - at).toInt()
            val n = room.coerceIn(max(1, size / 2), size)
            return (at - n / 2f).toInt().coerceIn(start, start + size - n) to n
        }
        val (ax, w) = span(x, visible.x, visible.w); val (ay, h) = span(y, visible.y, visible.h)
        return RectPx(ax, ay, w, h)
    }

    private const val MIN_VISIBLE = 64

    /**
     * DAY-6: the longest side to read a picture at so that it can be enlarged on the page and stay sharp: up to [SHARP] times
     * what fills [cell], as far as [free] bytes of memory allow. Never less than [decodeSide].
     */
    fun sharpSide(cell: RectPx, cap: Int, free: Long, bytesPerTile: Long): Int {
        val plain = decodeSide(cell, cap)
        // half of what is free, for a square picture: a longer one needs less
        val fits = kotlin.math.sqrt((free / 2).coerceAtLeast(0L).toDouble() / bytesPerTile).toInt() * 256 - 256
        return min(min((max(cell.w, cell.h) * SHARP).toInt(), cap), min(SHARP_MOST, fits)).coerceAtLeast(plain)
    }
    private const val SHARP = 2.0
    private const val SHARP_MOST = 3072

    /** The longest side a picture needs to be decoded at to fill [cell] (never more than [cap]). */
    fun decodeSide(cell: RectPx, cap: Int): Int = min(cap, max(cell.w, cell.h))
}
