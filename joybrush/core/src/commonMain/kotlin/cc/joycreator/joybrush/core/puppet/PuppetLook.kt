package cc.joycreator.joybrush.core.puppet

import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.math.max
import kotlin.math.min

/**
 * What a character's pictures hold (W1-P026). The Avatar room swaps the WHOLE picture for a mouth shape or a face button, so a
 * board with only a mouth on it must bring the body along, or the body would vanish while the mouth shows. Rows are straight
 * (not premultiplied) ARGB; a picture is worked on row by row so a big page never needs a second copy of itself.
 */
object PuppetLook {
    /** The parts of [boards] lying on the body's [region], in the body picture's pixels. A board round the whole body is left. */
    fun holes(region: RectPx, boards: List<RectPx>): List<RectPx> = boards.mapNotNull { b ->
        val x0 = max(region.x, b.x)
        val y0 = max(region.y, b.y)
        val x1 = min(region.x + region.w, b.x + b.w)
        val y1 = min(region.y + region.h, b.y + b.h)
        if (x1 <= x0 || y1 <= y0) null
        else RectPx(x0 - region.x, y0 - region.y, x1 - x0, y1 - y0).takeIf { it.w < region.w || it.h < region.h }
    }

    /** Clears [holes] from row [y]. */
    fun cutRow(row: IntArray, y: Int, holes: List<RectPx>) {
        for (h in holes) if (y >= h.y && y < h.y + h.h) row.fill(0, h.x.coerceIn(0, row.size), (h.x + h.w).coerceIn(0, row.size))
    }

    /** Keeps only the board's own [w] x [h] pixels (from the picture's top-left) of row [y]. */
    fun keepRow(row: IntArray, y: Int, w: Int, h: Int) {
        row.fill(0, if (y >= h) 0 else w.coerceIn(0, row.size), row.size)
    }

    /** Puts [top] over [under], into [top]. */
    fun overRow(under: IntArray, top: IntArray) {
        for (i in top.indices) {
            val t = top[i]
            val u = under[i]
            val ta = t ushr 24
            val ua = u ushr 24
            if (ta == 255 || ua == 0) continue
            if (ta == 0) { top[i] = u; continue }
            val rest = ua * (255 - ta)              // the under picture's share, times 255
            val all = ta * 255 + rest               // the new alpha, times 255
            fun mix(shift: Int) = (((t ushr shift) and 255) * ta * 255 + ((u ushr shift) and 255) * rest + all / 2) / all
            top[i] = (((all + 127) / 255) shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
    }

    /** The box round what is drawn, row by row. */
    class Ink {
        private var x0 = Int.MAX_VALUE
        private var x1 = -1
        private var y0 = Int.MAX_VALUE
        private var y1 = -1

        fun row(row: IntArray, y: Int) {
            val first = row.indexOfFirst { it ushr 24 != 0 }
            if (first < 0) return
            x0 = min(x0, first)
            x1 = max(x1, row.indexOfLast { it ushr 24 != 0 })
            y0 = min(y0, y)
            y1 = max(y1, y)
        }

        val box: RectPx? get() = if (x1 < 0) null else RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** True when a board holds a whole character of its own (about the body's size), which then stands instead of the body. */
    fun standsAlone(body: RectPx?, look: RectPx?): Boolean =
        look != null && (body == null || (look.w * 4L >= body.w * 3L && look.h * 4L >= body.h * 3L))
}
