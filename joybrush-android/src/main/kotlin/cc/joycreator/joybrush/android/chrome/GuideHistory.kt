package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.guide.GuideSettings

/**
 * Guide edits in Undo (JBX-04). The drawing's own history (tiles, lines, layers) does not hold the guides, so a drag of the
 * symmetry line used to be unreachable by Undo. This is the ordered list of "what was done", with the drawing's steps as
 * plain markers, so the Undo and Redo buttons walk both in the order the person did them: a drag of the line is ONE step
 * (one finger-down to finger-up), however many frames it took.
 *
 * It holds no canvas and no view. The activity asks [undo] / [redo] what to do: a [Move.Guide] to apply to the guides, or
 * [Move.Canvas] meaning "let the canvas undo/redo as it always did". Work the log never saw (an opened file) is the
 * canvas's, so an empty log always answers [Move.Canvas].
 */
class GuideHistory(private val limit: Int = 100) {

    sealed class Move {
        /** Put the guides back to [settings]. */
        data class Guide(val settings: GuideSettings) : Move()
        /** The drawing's own history takes this one. */
        object Canvas : Move()
    }

    private class Entry(val before: GuideSettings?, val after: GuideSettings?) // both null = a canvas step

    private val entries = ArrayList<Entry>()

    /** How many entries are done; the rest (after the cursor) are redo. */
    private var cursor = 0

    fun noteCanvasStep() = push(Entry(null, null))

    /** A guide edit finished. An edit that changed nothing is not a step. */
    fun noteGuide(before: GuideSettings, after: GuideSettings) {
        if (before == after) return
        push(Entry(before, after))
    }

    private fun push(e: Entry) {
        while (entries.size > cursor) entries.removeAt(entries.size - 1)
        entries.add(e)
        cursor = entries.size
        if (entries.size > limit) {
            val drop = entries.size - limit
            repeat(drop) { entries.removeAt(0) }
            cursor -= drop
        }
    }

    fun canUndo(canvasCanUndo: Boolean) = canvasCanUndo || (cursor > 0 && entries.take(cursor).any { it.after != null })
    fun canRedo(canvasCanRedo: Boolean) = canvasCanRedo || cursor < entries.size

    /** Whether the next Undo (or Redo) is a guide edit; nothing moves. */
    fun nextIsGuide(redo: Boolean): Boolean = entries.getOrNull(if (redo) cursor else cursor - 1)?.after != null

    fun undo(canvasCanUndo: Boolean): Move {
        if (cursor == 0) return Move.Canvas
        val e = entries[--cursor]
        return if (e.before != null) Move.Guide(e.before) else Move.Canvas
    }

    fun redo(canvasCanRedo: Boolean): Move {
        if (cursor >= entries.size) return Move.Canvas
        val e = entries[cursor++]
        return if (e.after != null) Move.Guide(e.after) else Move.Canvas
    }

    fun clear() { entries.clear(); cursor = 0 }
}
