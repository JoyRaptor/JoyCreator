package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.view.ViewTransform

/** Where pasted paint goes (edge hunt 12-23): beside where it was copied, unless nobody could see it there. */
object PastePlace {
    /** The move for paint whose box is [b]: [beside] when any of it then shows on a [width] x [height] px screen, else to its middle. */
    fun move(b: RectPx, beside: Homography, view: ViewTransform, width: Int, height: Int): Homography {
        if (width <= 0 || height <= 0) return beside
        val x0 = b.x + beside.m[2]; val y0 = b.y + beside.m[5]
        val c = listOf(x0 to y0, x0 + b.w to y0, x0 + b.w to y0 + b.h, x0 to y0 + b.h).map { (x, y) -> view.docToScreen(x.toFloat(), y.toFloat()) }
        val seen = c.maxOf { it.first } > 0f && c.minOf { it.first } < width && c.maxOf { it.second } > 0f && c.minOf { it.second } < height
        if (seen) return beside
        val (mx, my) = view.screenToDoc(width / 2f, height / 2f)
        return Homography.translate(mx - b.x - b.w / 2.0, my - b.y - b.h / 2.0).wholePixels()
    }
}
