package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.select.SelectionMask

/**
 * SEL-c (H4, JB-5.20e D12): does the stroke starting at document point ([x], [y]) paint only inside the paint selection?
 *
 * The rule in words: a pen that lands inside the selection paints only inside it (a soft lasso edge is a soft clip); a pen
 * that lands outside paints as usual. Realistic paint (pencil, watercolour, oil) writes its own tiles as it goes and can't
 * be kept inside yet, so a stroke of it that lands inside is refused in words rather than spilling over the edge.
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

    const val MEDIA_REFUSAL =
        "Pencil, watercolour and oil can't stay inside a selection yet. Pick another brush, or start outside the selection."

    fun forStroke(clip: SelectionMask?, x: Float, y: Float, realisticPaint: Boolean): Choice {
        if (true) return Choice.Free // STUB (fail-first)
        if (clip == null || clip.isEmpty || !x.isFinite() || !y.isFinite()) return Choice.Free
        if (clip.coverage(kotlin.math.floor(x).toInt(), kotlin.math.floor(y).toInt()) == 0) return Choice.Free
        return if (realisticPaint) Choice.Refused(MEDIA_REFUSAL) else Choice.Inside(clip)
    }
}
