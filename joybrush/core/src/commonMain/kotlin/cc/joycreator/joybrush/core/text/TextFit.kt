package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.shape.Pt

/**
 * JB-wordsrefit: new words in place of a text layer's old ones, kept on the page. They stand where the old ones stand, as
 * big, turned and stretched as they are, while every letter is on the page. Only where letters would run off it are they
 * made smaller (when they are too long or too tall for it) and moved just far enough. Where the old letters reached past
 * the edge the person put them there, and the new ones may reach as far.
 *
 * A picture of words has room round its letters for shadow and sparkles; a room is left, top, right, bottom in letter
 * sizes (em). Only the letters are counted: the glow may reach past the page's edge.
 */
object TextFit {
    /** How much smaller the letters are shown (1 = as big as asked), and how far the words move on the page. */
    data class Fit(val size: Double, val dx: Double, val dy: Double)

    /** How wide the letters of [r]'s picture run, px, without the [room] beside them. */
    fun lettersWide(r: TextRecipe, room: DoubleArray): Double = (r.w - (room[0] + room[2]) * r.letterPx).coerceAtLeast(1.0)

    /** [next] in place of [old], which stands at [map]; its letters are asked for at [shownPx] on [page]. */
    fun again(old: TextRecipe, map: Homography, oldRoom: DoubleArray, next: TextRecipe, room: DoubleArray, shownPx: Double, page: RectPx): Fit {
        fun at(size: Double) = letters(next, room, old.placeFor(map, next.w, next.h, next.letterPx, shownPx * size))
        val was = letters(old, oldRoom, map)
        val x = Side(page.x, page.w, was?.x0, was?.x1)
        val y = Side(page.y, page.h, was?.y0, was?.y1)
        val full = at(1.0)
        val narrow = full == null || x.off(full.x0, full.x1) && full.x1 - full.x0 > x.wide
        val low = full == null || y.off(full.y0, full.y1) && full.y1 - full.y0 > y.wide
        var size = 1.0
        if (narrow || low) {
            // tried out, not worked out: words pulled out of shape do not grow evenly
            var fits = 0.0
            repeat(30) {
                val s = (fits + size) / 2
                val b = at(s)
                if (b != null && (!narrow || b.x1 - b.x0 <= x.wide) && (!low || b.y1 - b.y0 <= y.wide)) fits = s else size = s
            }
            if (fits <= 0.0) return Fit(1.0, 0.0, 0.0)
            size = fits
        }
        val b = at(size) ?: return Fit(1.0, 0.0, 0.0)
        return Fit(size, x.slide(b.x0, b.x1), y.slide(b.y0, b.y1))
    }

    /** One way across the page, and how far the old letters reached that way. */
    private class Side(from: Int, long: Int, was0: Double?, was1: Double?) {
        private val edge0 = minOf(from.toDouble(), was0 ?: Double.MAX_VALUE)
        private val edge1 = maxOf((from + long).toDouble(), was1 ?: -Double.MAX_VALUE)
        /** Words that have to be fitted keep a little off the edge, as new ones do. */
        private val in0 = minOf(from + long * EDGE, was0 ?: Double.MAX_VALUE)
        private val in1 = maxOf(from + long * (1 - EDGE), was1 ?: -Double.MAX_VALUE)
        val wide: Double get() = in1 - in0

        fun off(a: Double, b: Double): Boolean = a < edge0 - 1 || b > edge1 + 1

        fun slide(a: Double, b: Double): Double = when {
            !off(a, b) -> 0.0
            a < in0 -> in0 - a
            b > in1 -> in1 - b
            else -> 0.0
        }
    }

    private class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double)

    /** Where the letters of [r]'s picture reach on the page, put down through [m]; null when that is nowhere to be drawn. */
    private fun letters(r: TextRecipe, room: DoubleArray, m: Homography): Box? {
        val a = (room[0] * r.letterPx).coerceIn(0.0, r.w / 2.0)
        val b = (room[1] * r.letterPx).coerceIn(0.0, r.h / 2.0)
        val c = (r.w - room[2] * r.letterPx).coerceIn(r.w / 2.0, r.w.toDouble())
        val d = (r.h - room[3] * r.letterPx).coerceIn(r.h / 2.0, r.h.toDouble())
        val corners = listOf(Pt(a, b), Pt(c, b), Pt(c, d), Pt(a, d))
        // corners on two sides of the vanishing line: what lies between them has no place
        val depth = corners.map { m.m[6] * it.x + m.m[7] * it.y + m.m[8] }
        if (depth.any { it <= 0.0 } && depth.any { it >= 0.0 }) return null
        val on = corners.map(m::apply)
        if (on.any { !it.x.isFinite() || !it.y.isFinite() }) return null
        return Box(on.minOf { it.x }, on.minOf { it.y }, on.maxOf { it.x }, on.maxOf { it.y })
    }

    private const val EDGE = 0.05
}
