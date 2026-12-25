package cc.joycreator.joybrush.android.picture

import cc.joycreator.joybrush.core.view.ViewTransform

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

    /**
     * Puts the page at [x], [y] in front, [w] by [h] in drawing pixels, as a drawing of that size alone would open: from
     * its corner at full size when it is about the screen's own size, fitted when it is not.
     */
    fun goTo(view: ViewTransform, x: Int, y: Int, w: Int, h: Int, viewW: Int, viewH: Int) {
        if (w <= 0 || h <= 0 || viewW <= 0 || viewH <= 0) return
        if (wanted(w, h, viewW, viewH)) { view.fit(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), viewW, viewH); return }
        view.zoom = 1f
        view.rotation = 0f
        view.panX = 0f - x
        view.panY = 0f - y
    }

    /**
     * How a drawing's page is put in front as it opens, while nobody has moved the view: true when the page needs the
     * whole-page fit. A page of the screen's own size whose corner is not at 0, 0 (cropped from the left or top) is
     * gone to instead: left alone, the screen looked at empty paper.
     */
    fun open(view: ViewTransform, x: Int, y: Int, w: Int, h: Int, viewW: Int, viewH: Int): Boolean {
        if (wanted(w, h, viewW, viewH)) return true
        if (w > 0 && h > 0 && (x != 0 || y != 0)) goTo(view, x, y, w, h, viewW, viewH)
        return false
    }

    /** The view a fit left the page in. */
    data class Held(val zoom: Float, val panX: Float, val panY: Float)

    /**
     * JBO-6: whether the page is fitted again when the screen changes size (the phone turned): only when a fit placed it and
     * nobody has moved it since. Without it a photo fitted upright lay half off the bottom of the screen sideways.
     */
    fun again(held: Held?, zoom: Float, panX: Float, panY: Float, rotation: Float): Boolean =
        held != null && rotation == 0f && held == Held(zoom, panX, panY)
}
