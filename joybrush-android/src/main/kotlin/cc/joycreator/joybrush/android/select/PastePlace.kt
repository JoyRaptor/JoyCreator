package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.view.ViewTransform

/** Where pasted work goes (12-23): where it was copied, unless nobody could see it there, plus a nudge for each copy already standing. */
object PastePlace {
    fun overlap(a: RectPx, b: RectPx): Boolean = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

    /** Whether this place of the drawing is on its [page]. */
    fun onPage(x: Float, y: Float, page: RectPx): Boolean = x >= page.x && y >= page.y && x < page.x + page.w && y < page.y + page.h

    /** On a tiled board: the whole repeats of [tile] that bring a box whose middle is ([x], [y]) into it, where the pattern shows it anyway. */
    fun intoTile(x: Float, y: Float, tile: RectPx): Pair<Float, Float> =
        -kotlin.math.floor((x - tile.x) / tile.w) * tile.w to -kotlin.math.floor((y - tile.y) / tile.h) * tile.h

    /**
     * The move for paint whose box is [b]: [nudge] when any of it then shows on a [width] x [height] px screen, and on
     * [page] unless that is null; else to the middle of what shows of the page, or of the screen, and [nudge] from there.
     */
    fun move(b: RectPx, nudge: Homography, view: ViewTransform, width: Int, height: Int, page: RectPx? = null): Homography {
        if (width <= 0 || height <= 0) return nudge
        val x0 = b.x + nudge.m[2]; val y0 = b.y + nudge.m[5]
        val c = listOf(x0 to y0, x0 + b.w to y0, x0 + b.w to y0 + b.h, x0 to y0 + b.h).map { (x, y) -> view.docToScreen(x.toFloat(), y.toFloat()) }
        val seen = c.maxOf { it.first } > 0f && c.minOf { it.first } < width && c.maxOf { it.second } > 0f && c.minOf { it.second } < height
        if (seen && (page == null || overlap(RectPx(x0.toInt(), y0.toInt(), b.w, b.h), page))) return nudge
        val middle = view.screenToDoc(width / 2f, height / 2f)
        var mx = middle.first; var my = middle.second
        if (page != null) {
            val corners = listOf(0f to 0f, width.toFloat() to 0f, width.toFloat() to height.toFloat(), 0f to height.toFloat()).map { (x, y) -> view.screenToDoc(x, y) }
            fun shown(from: Float, to: Float, start: Int, size: Int): Float? {
                val lo = maxOf(from, start.toFloat()); val hi = minOf(to, (start + size).toFloat())
                return if (hi > lo) (lo + hi) / 2 else null
            }
            val px = shown(corners.minOf { it.first }, corners.maxOf { it.first }, page.x, page.w)
            val py = shown(corners.minOf { it.second }, corners.maxOf { it.second }, page.y, page.h)
            if (px != null && py != null) { mx = px; my = py }
        }
        return Homography.translate(mx - b.x - b.w / 2.0 + nudge.m[2], my - b.y - b.h / 2.0 + nudge.m[5]).wholePixels()
    }
}
