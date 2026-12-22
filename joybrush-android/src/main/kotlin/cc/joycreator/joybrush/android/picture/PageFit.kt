package cc.joycreator.joybrush.android.picture

/**
 * Whether a drawing opens fitted to the screen instead of at full size from its top-left corner (EVD-a, W1-P027).
 * A page bigger than the screen does (only its corner showed); so does one well short of the screen in either direction
 * (it sat in the corner, half under the top bar). A page about the screen's own size, every ordinary drawing, stays put.
 */
object PageFit {
    /** Under this share of the screen, a page is a small picture and not a screen-sized page less a system bar. */
    private const val SMALL = 0.8f

    fun wanted(pageW: Int, pageH: Int, viewW: Int, viewH: Int): Boolean {
        if (pageW <= 0 || pageH <= 0 || viewW <= 0 || viewH <= 0) return false
        return pageW > viewW || pageH > viewH || pageW < viewW * SMALL || pageH < viewH * SMALL
    }
}
