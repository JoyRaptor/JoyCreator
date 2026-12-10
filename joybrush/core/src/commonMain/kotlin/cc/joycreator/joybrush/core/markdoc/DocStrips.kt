package cc.joycreator.joybrush.core.markdoc

/**
 * DOC-1 A1: the strip cache's arithmetic. A laid-out document is painted once into horizontal strips [stripPx] tall;
 * a window at any scroll is made of the few strips it overlaps, so scrolling moves the window and never lays out or
 * repaints text. Pure, so the PC tests it; the Android drawer (studiokit `com.fadcam.doc.DocDrawer`) owns the bitmaps.
 */
class DocStrips(val stripPx: Int, val docHeight: Float) {
    init { require(stripPx > 0) { "stripPx must be positive" } }

    /** How many strips cover the whole document. */
    val count: Int get() = maxOf(1, kotlin.math.ceil(docHeight / stripPx).toInt())

    fun top(i: Int): Float = i.toFloat() * stripPx

    /** The strips a window [scroll, scroll + viewport) overlaps, clamped to the document. */
    fun visible(scroll: Float, viewport: Float): IntRange {
        if (viewport <= 0f) return IntRange.EMPTY
        val first = (maxOf(0f, scroll) / stripPx).toInt().coerceIn(0, count - 1)
        val last = (kotlin.math.ceil((scroll + viewport) / stripPx).toInt() - 1).coerceIn(first, count - 1)
        return first..last
    }

    /** [visible] plus one strip either side: the ones worth keeping warm while scrolling. */
    fun keep(scroll: Float, viewport: Float): IntRange {
        val v = visible(scroll, viewport)
        if (v.isEmpty()) return v
        return maxOf(0, v.first - 1)..minOf(count - 1, v.last + 1)
    }
}
