package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.shape.Pt

/**
 * G9: Joy Brush's own clipboard for copied paint, beside [LineSelectionClipboard] for lines. Held for the app session
 * (a drawing switch keeps it, so paint can be carried to another drawing), in memory only: at most the fill pen's limit
 * of tiles, so a few MB.
 */
object PaintClipboard {
    @Volatile var clip: PaintClip? = null
        private set

    val hasPaint: Boolean get() = clip != null

    /** The copied paint was on its drawing's page, so in another drawing it goes on the page too, not beside a smaller one. */
    @Volatile var fromPage = true

    fun put(c: PaintClip) { clip = c }

    /** The copied selection's outline where it was copied: its coverage's bounds, as a loop (TL, TR, BR, BL). */
    fun loop(): List<Pt>? {
        val b = clip?.cover?.bounds() ?: return null
        val x0 = b.x.toDouble(); val y0 = b.y.toDouble(); val x1 = (b.x + b.w).toDouble(); val y1 = (b.y + b.h).toDouble()
        return listOf(Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1))
    }

    internal fun clearForTest() { clip = null }
}
