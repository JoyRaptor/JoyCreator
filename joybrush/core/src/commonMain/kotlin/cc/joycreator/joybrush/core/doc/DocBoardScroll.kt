package cc.joycreator.joybrush.core.doc

/**
 * Web-page scroll chaining for a document board (owner's pick D1, 12-10): "Similar to how in web pages you can scroll the
 * whole web page, or you can scroll a little side within the web page, and it doesn't steal the vertical from the whole page."
 *
 * A finger dragging over a locked document board moves the document vertically until the document reaches its end; what is
 * left of the move goes to the page (the canvas pans). A horizontal move always pans the page. Off a document, a finger pans
 * the page in every direction (the caller does not ask here).
 *
 * Sign convention: [Result] and the inputs use screen px for the finger (down is positive). Dragging down shows what is ABOVE,
 * so the document's scroll goes DOWN by dy times [chain]'s pagePxPerScreenPx. Nothing here knows about Android.
 */
object DocBoardScroll {

    /** A page px scroll kept between the top (0) and [max]; NaN reads as the top, a negative or NaN [max] as 0. */
    fun clamp(scroll: Float, max: Float): Float {
        val m = if (max.isFinite() && max > 0f) max else 0f
        if (!scroll.isFinite()) return 0f
        return scroll.coerceIn(0f, m)
    }

    /** The furthest a page [pageHeight] tall can scroll in a window [viewHeight] tall (both page px). */
    fun max(pageHeight: Float, viewHeight: Float): Float = (pageHeight - viewHeight).coerceAtLeast(0f)

    /**
     * One finger move of ([dx], [dy]) screen px over the board. [scroll] / [max] are page px; [pagePxPerScreenPx] converts a
     * screen move to page px (the page-to-board scale over the zoom). Returns the document's new scroll and the part of the
     * move the page still takes, in screen px.
     */
    fun chain(scroll: Float, max: Float, dx: Float, dy: Float, pagePxPerScreenPx: Float): Result {
        val start = clamp(scroll, max)
        if (!(pagePxPerScreenPx > 0f) || !pagePxPerScreenPx.isFinite() || !dy.isFinite()) return Result(start, dx, dy)
        val landed = clamp(start - dy * pagePxPerScreenPx, max)
        val usedScreen = (start - landed) / pagePxPerScreenPx
        return Result(landed, dx, dy - usedScreen)
    }

    /** The document's new scroll (page px), and the finger move the page still takes (screen px). */
    data class Result(val scroll: Float, val pageDx: Float, val pageDy: Float)
}
