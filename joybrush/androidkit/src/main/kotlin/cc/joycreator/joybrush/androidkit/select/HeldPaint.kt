package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.select.ColourAdjust

/** Paint in the hand of the Select box: one layer's ([PaintLift]) or several layers' together ([PaintLifts], DAY-8). */
interface HeldPaint : LiftedPixels {
    /** The layer it is on; of several, the one in the hand. */
    val layerId: String
    /** Adjust colour previewed live, no history. */
    fun previewAdjust(adj: ColourAdjust, on: Boolean)
    /** Adjusted where it is, ONE undo step. */
    fun adjust(adj: ColourAdjust): Boolean
    /** The paint as it is now, for the clipboard ([done] on the UI thread; null = nothing could be read). */
    fun copy(done: (PaintClip?) -> Unit)
    /** [clip] in its place, ONE undo step; null = it can't be. */
    fun replaceWith(clip: PaintClip): HeldPaint?
}
