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

    /** The place ([place]: one layer of one opened drawing) the paint was copied from; "" = unknown. Main thread, as below. */
    var source: String = ""
        private set
    private val landed = HashMap<String, Int>()

    fun put(c: PaintClip, from: String = "") { clip = c; source = from; landed.clear() }

    /** The step (0 = where it was copied) the newest copy went down at in [place]; null = none yet. */
    fun landedAt(place: String): Int? = landed[place]
    fun landed(place: String, step: Int) { landed[place] = step }

    fun place(drawing: Int, layerId: String) = "$drawing/$layerId"

    /** The copied selection's outline where it was copied: its coverage's bounds, as a loop (TL, TR, BR, BL). */
    fun loop(): List<Pt>? {
        val b = clip?.cover?.bounds() ?: return null
        val x0 = b.x.toDouble(); val y0 = b.y.toDouble(); val x1 = (b.x + b.w).toDouble(); val y1 = (b.y + b.h).toDouble()
        return listOf(Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1))
    }

    internal fun clearForTest() { clip = null; source = ""; landed.clear() }
}
