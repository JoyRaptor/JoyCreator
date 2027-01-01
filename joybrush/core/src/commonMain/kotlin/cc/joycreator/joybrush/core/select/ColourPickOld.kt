package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.fill.FillOptions
import cc.joycreator.joybrush.core.fill.FloodFill
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.floor

/**
 * DAY-9: select by colour. A tap takes the paint round it whose colour is close to the colour tapped, as far as it joins
 * up, and gives its outline: a selection like any other, so the box, + and - work on it.
 */
object ColourPickOld {
    /** How far a colour may be from the one tapped, of [FillOptions.tolerance]'s 0..1. */
    const val REACH = 0.1f
    val REACHES = 0.01f..0.5f

    /** The most pixels looked at; a larger layer is looked at every second, third... pixel. */
    const val MOST_PIXELS = 4_194_304L
    /** An outline longer than this is drawn more simply: the ants walk it on every frame. */
    const val MOST_POINTS = 4_000

    fun stepFor(area: RectPx, most: Long = MOST_PIXELS): Int {
        var step = 1
        while (((area.w + step - 1) / step).toLong() * ((area.h + step - 1) / step) > most) step++
        return step
    }

    /**
     * The outline (document px), or null where nothing is painted. [area] holds the layer's paint; [read] gives a tile's
     * premultiplied RGBA8, or null.
     */
    fun loop(area: RectPx, docX: Float, docY: Float, reach: Float, most: Long = MOST_PIXELS, read: (Long) -> ByteArray?): List<Pt>? {
        val px = floor(docX).toInt() - area.x; val py = floor(docY).toInt() - area.y
        if (px < 0 || py < 0 || px >= area.w || py >= area.h) return null
        val step = stepFor(area, most)
        val w = (area.w + step - 1) / step; val h = (area.h + step - 1) / step
        val seedX = px / step; val seedY = py / step
        val rgba = sampled(area, step, w, h, read)
        if ((rgba[(seedY * w + seedX) * 4 + 3].toInt() and 255) <= PaintExtent.SEEN) return null
        val mask = SelectionMask.fromMask(w, h, FloodFill.fill(w, h, rgba, seedX, seedY, FillOptions(reach.coerceIn(REACHES), 0, 1)), 0, 0)
        var near = LoopShapes.NEAR
        var out = LoopShapes.trace(mask, near, SPECK)
        while (out.size > MOST_POINTS && near < 6.0) { near *= 2; out = LoopShapes.trace(mask, near, SPECK * near * near) }
        return if (out.size < 3) null else out.map { Pt(area.x + it.x * step, area.y + it.y * step) }
    }

    private fun sampled(area: RectPx, step: Int, w: Int, h: Int, read: (Long) -> ByteArray?): ByteArray {
        val s = Tiles.SIZE
        val out = ByteArray(w * h * 4)
        val tx0 = area.x.floorDiv(s); val tx1 = (area.x + area.w - 1).floorDiv(s)
        val ty0 = area.y.floorDiv(s); val ty1 = (area.y + area.h - 1).floorDiv(s)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val t = read(Tiles.key(tx, ty)) ?: continue
            // the first sample at or past the tile's edge
            val x0 = maxOf(0, (tx * s - area.x + step - 1).floorDiv(step)); val y0 = maxOf(0, (ty * s - area.y + step - 1).floorDiv(step))
            var y = y0
            while (y < h) {
                val iy = area.y + y * step - ty * s
                if (iy >= s) break
                var x = x0
                while (x < w) {
                    val ix = area.x + x * step - tx * s
                    if (ix >= s) break
                    t.copyInto(out, (y * w + x) * 4, (iy * s + ix) * 4, (iy * s + ix) * 4 + 4)
                    x++
                }
                y++
            }
        }
        return out
    }

    /** Grain and dust in a photo leave crumbs this small (px). */
    private const val SPECK = 24.0
}
