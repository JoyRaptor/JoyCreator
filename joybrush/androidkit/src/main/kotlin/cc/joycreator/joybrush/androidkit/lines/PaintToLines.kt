package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.paint.UndoLog

/**
 * Make editable lines (cloud job 03): the paint under a selection is erased and the traced lines are added as ONE undo
 * step. The engine's erase (the fill pen's erase write) and its line add each push their own step; this makes them one
 * with [UndoLog.mergeNewest], which keeps the oldest before and newest after of every tile, slab and line and lets the
 * erased in-between tiles go, so [UndoLog.Step]'s ownership rules are untouched (Clear layer joins two steps the same way).
 *
 * The erase goes FIRST: a line takes a tile as it stands the first time it crosses it as its base, so erasing after would
 * keep the old paint in the lines' bases. If the add is refused, [takeBack] undoes the erase it pushed, so a refused trace
 * leaves the paint as it was, and the add's own error is rethrown.
 */
object PaintToLines {
    fun <T : Any> oneStep(undo: UndoLog<T>, erase: () -> Unit, add: () -> Unit, takeBack: (UndoLog.Step<T>) -> Unit) {
        val top = undo.peekUndo()
        erase()
        val erased = undo.peekUndo().takeIf { it != null && it !== top }
        try {
            add()
        } catch (e: Throwable) {
            if (erased != null && undo.peekUndo() === erased) {
                try { takeBack(erased) } catch (second: Throwable) { e.addSuppressed(second) }
            }
            throw e
        }
        // Both pushed: one step. (Should the budget have trimmed the erase away, the log is down to the add alone and
        // mergeNewest leaves it as it is.)
        if (erased != null && undo.peekUndo() !== erased) undo.mergeNewest(2)
    }
}
