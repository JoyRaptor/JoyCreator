package cc.joycreator.joybrush.core.guide

/**
 * JBX-04: the Undo steps of the guides (a move of the symmetry line), kept beside the drawing's own history.
 *
 * The guides are never part of the drawing, so the engine's undo log knows nothing of them. Each move is instead pinned to
 * the engine's newest undo step at the moment it was made (the [anchor]). A move is the next thing to undo only while that
 * same step is still the newest (no stroke drawn since, or every later stroke already undone); it is the next thing to redo
 * only when the newest step is again its anchor. That interleaves moves and strokes in the order they were made, one step
 * per move, without touching the engine. The anchor is compared by identity, so any step made since simply makes it wait.
 */
class GuideHistory<T>(private val limit: Int = 50) {
    private class Entry<T>(val before: T, val after: T, val anchor: Any?) { var redoTop: Any? = null }

    private val done = ArrayList<Entry<T>>()
    private val undone = ArrayList<Entry<T>>()

    /** A finished move from [before] to [after]. Nothing is recorded if the two are equal. A new move ends the redo line. */
    fun record(before: T, after: T, anchor: Any?) {
        if (before == after) return
        undone.clear()
        done.add(Entry(before, after, anchor))
        if (done.size > limit) done.removeAt(0)
    }

    fun canUndo(newestStep: Any?): Boolean = done.lastOrNull()?.anchor === newestStep && done.isNotEmpty()
    /**
     * [newestRedo] is the engine's next redo step. An undone move waits for the same pair it was undone against: a stroke
     * drawn after the undo changes that pair, so the move can never jump ahead of a stroke that was made later.
     */
    fun canRedo(newestStep: Any?, newestRedo: Any? = null): Boolean =
        undone.lastOrNull()?.let { it.anchor === newestStep && it.redoTop === newestRedo } == true

    /** The state to go back to, or null when the drawing's own newest step must be undone first. */
    fun undo(newestStep: Any?, newestRedo: Any? = null): T? {
        if (!canUndo(newestStep)) return null
        val e = done.removeAt(done.lastIndex)
        e.redoTop = newestRedo
        undone.add(e)
        return e.before
    }

    /** The state to go forward to, or null when the drawing's own redo comes first. */
    fun redo(newestStep: Any?, newestRedo: Any? = null): T? {
        if (!canRedo(newestStep, newestRedo)) return null
        val e = undone.removeAt(undone.lastIndex)
        done.add(e)
        return e.after
    }

    fun clear() { done.clear(); undone.clear() }
}
