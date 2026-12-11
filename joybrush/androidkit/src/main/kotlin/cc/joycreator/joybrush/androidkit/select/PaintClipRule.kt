package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.select.SelectionMask

/**
 * SEL-c (H4, JB-5.20e D12): does the stroke starting at document point ([x], [y]) paint only inside the paint selection?
 *
 * The rule in words: a pen that lands inside the selection paints only inside it (a soft lasso edge is a soft clip); a pen
 * that lands outside paints as usual. Realistic paint (pencil, watercolour, oil) too, since SEL-i: its passes keep to the
 * selection as they write the layer's tiles, and its water stops at the edge (MediaClipProbe). Only the old window paint
 * engine cannot, and the media canvas refuses that in words (MediaCanvas.CLIP_WINDOW_REFUSAL).
 */
object PaintClipRule {
    sealed interface Choice {
        /** Paint as usual. */
        object Free : Choice
        /** Paint only where [mask] covers. */
        class Inside(val mask: SelectionMask) : Choice
        /** Don't start the stroke; say [words]. */
        class Refused(val words: String) : Choice
    }

    /** Said before SEL-i, when realistic paint could not stay inside a selection (kept for older benches' logs). */
    const val MEDIA_REFUSAL =
        "Pencil, watercolour and oil can't stay inside a selection yet. Pick another brush, or start outside the selection."

    fun forStroke(clip: SelectionMask?, x: Float, y: Float, realisticPaint: Boolean): Choice {
        if (clip == null || clip.isEmpty || !x.isFinite() || !y.isFinite()) return Choice.Free
        if (clip.coverage(kotlin.math.floor(x).toInt(), kotlin.math.floor(y).toInt()) == 0) return Choice.Free
        return Choice.Inside(clip)
    }
}
