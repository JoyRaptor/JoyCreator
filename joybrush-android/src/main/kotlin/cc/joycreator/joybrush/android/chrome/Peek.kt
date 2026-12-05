package cc.joycreator.joybrush.android.chrome

import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup

/**
 * UI-JBRAND "Peek" (owner's pick `peek=peek`): while a finger is on a slider in brush settings, the sheet fades away
 * to that one slider's row, so the drawing shows behind it; letting go brings the sheet back.
 *
 * The row borrows the sheet's own glass for the moment (the very same drawable, so its fill and see-through match);
 * every other part of the sheet fades out, and any background between the row and the sheet goes for the moment.
 * Nothing moves: the row stays exactly where the finger is.
 */
class Peek private constructor(
    private val faded: List<Pair<View, Float>>,
    private val cleared: List<Pair<View, Drawable?>>,
    private val row: View,
    private val rowBackground: Drawable?,
) {

    /** Brings the sheet back as it was. */
    fun end() {
        row.background = rowBackground
        for ((v, bg) in cleared) v.background = bg
        for ((v, alpha) in faded) {
            v.animate().cancel()
            v.animate().alpha(alpha).setDuration(FADE_MS).withEndAction { v.setTag(cc.joycreator.joybrush.android.R.id.jb_tag_peek, null) }.start()
        }
    }

    companion object {
        const val FADE_MS = 120L

        /**
         * Fades everything in [row]'s sheet but [row]. The sheet is the outermost [GlassPanel] above the row; with
         * none (a test, or a bare host) nothing happens and null comes back.
         */
        fun begin(row: View): Peek? {
            var sheet: View? = null
            var p = row.parent
            while (p is View) { if (p.background is GlassPanel) sheet = p; p = p.parent }
            val top = sheet ?: return null
            val faded = ArrayList<Pair<View, Float>>()
            val cleared = ArrayList<Pair<View, Drawable?>>()
            var child: View = row
            while (child !== top) {
                val parent = child.parent as? ViewGroup ?: return null
                for (i in 0 until parent.childCount) {
                    val c = parent.getChildAt(i)
                    if (c === child || c.visibility != View.VISIBLE) continue
                    // The alpha from before any peek: a second peek while the first is still fading back keeps it.
                    val before = (c.getTag(cc.joycreator.joybrush.android.R.id.jb_tag_peek) as? Float) ?: c.alpha
                    c.setTag(cc.joycreator.joybrush.android.R.id.jb_tag_peek, before)
                    faded += c to before
                    c.animate().cancel()
                    c.animate().alpha(0f).setDuration(FADE_MS).start()
                }
                if (parent.background != null) cleared += parent to parent.background
                child = parent
            }
            val glass = top.background
            for ((v, _) in cleared) v.background = null
            val rowBackground = row.background
            row.background = glass
            return Peek(faded, cleared, row, rowBackground)
        }
    }
}
