package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.paint.Tiles

/**
 * DAY-1: the paint a tap landed on. Each brought-in picture is a layer of its own, so tapping one picks up that layer's
 * paint, as a tap picks up a line. [box] is the paint's own edges (document px).
 */
class PaintHit(val layerId: String, val box: RectPx)

object PaintExtent {
    /** Fainter than this (of 255) is not something a person tapped on. */
    const val SEEN = 8

    /** The layers a tap may land on, as the eye sees them: from the top down, without hidden, empty-looking and locked ones. */
    fun tappable(stack: LayerStack): List<String> =
        stack.layers.asReversed().filter { stack.shows(it.id) && !it.locked && it.opacity > 0f }.map { it.id }

    /**
     * The edges of the paint on [keys]; null = every tile is empty. Reads from the outside in, so a big picture costs its
     * rim and not its middle. [read] gives a tile's premultiplied RGBA8, or null.
     */
    fun of(keys: Collection<Long>, read: (Long) -> ByteArray?): RectPx? {
        val s = Tiles.SIZE
        val seen = HashMap<Long, IntArray?>()
        fun tile(k: Long): IntArray? = seen.getOrPut(k) { read(k)?.let(::inked) }
        fun edge(lines: List<List<Long>>, at: (Long, IntArray) -> Int, pick: (Int, Int) -> Int): Int? {
            for (line in lines) line.mapNotNull { k -> tile(k)?.let { at(k, it) } }.reduceOrNull(pick)?.let { return it }
            return null
        }
        val columns = keys.groupBy { Tiles.tx(it) }.toList().sortedBy { it.first }.map { it.second }
        val rows = keys.groupBy { Tiles.ty(it) }.toList().sortedBy { it.first }.map { it.second }
        val x0 = edge(columns, { k, t -> Tiles.tx(k) * s + t[0] }, ::minOf) ?: return null
        val x1 = edge(columns.asReversed(), { k, t -> Tiles.tx(k) * s + t[2] }, ::maxOf) ?: return null
        val y0 = edge(rows, { k, t -> Tiles.ty(k) * s + t[1] }, ::minOf) ?: return null
        val y1 = edge(rows.asReversed(), { k, t -> Tiles.ty(k) * s + t[3] }, ::maxOf) ?: return null
        return RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** Left, top, right, bottom of what is painted in one tile; null = nothing. */
    private fun inked(t: ByteArray): IntArray? {
        val s = Tiles.SIZE
        var x0 = s; var y0 = s; var x1 = -1; var y1 = -1
        for (y in 0 until s) for (x in 0 until s) if (t[(y * s + x) * 4 + 3].toInt() != 0) {
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            y1 = y
        }
        return if (x1 < 0) null else intArrayOf(x0, y0, x1, y1)
    }

    /** A picture that is the page itself (a photo's own page): a tap beside another picture lands on it without meaning it. */
    fun coversPage(box: RectPx, pageW: Int, pageH: Int): Boolean = coversPage(box, RectPx(0, 0, pageW, pageH))

    /** The same on a [page] that need not begin at 0,0 (cropped at its left or top): what of the picture lies on it counts. */
    fun coversPage(box: RectPx, page: RectPx): Boolean = page.w > 0 && page.h > 0 &&
        minOf(box.x + box.w, page.x + page.w) - maxOf(box.x, page.x) >= page.w * 0.9f &&
        minOf(box.y + box.h, page.y + page.h) - maxOf(box.y, page.y) >= page.h * 0.9f
}
