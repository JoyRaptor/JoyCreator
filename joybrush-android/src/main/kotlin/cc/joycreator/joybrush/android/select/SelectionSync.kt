package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.select.SelectionState

/**
 * Keeps the Select tool honest when the drawing moves under it. The tool reads its lines from the host on its own
 * schedule (a touch, a pick, right after each edit) and shows what it last read, so two things have to be said to it
 * from outside: that an edit it was told had worked did not, and that lines it holds are gone.
 */
object SelectionSync {

    /**
     * An edit the host accepted was refused by the engine. The tool already moved its box (and carried a kept loop with it)
     * as if it had worked. Select the same lines again from what the host now holds: the box is refitted round them where
     * they really are, and a stale loop is dropped. A line that is gone drops out of the selection.
     */
    fun afterRefusedEdit(tool: SelectTool) {
        // G9: a paint lift or move the canvas refused: the box would show paint that is not floating. Let it go.
        if (tool.selection is SelectionState.Pixels) { tool.end(); return }
        val selected = tool.selection as? SelectionState.Lines ?: run { tool.restoreDeletedSelectionIfPresent(); return }
        val ids = selected.ids.toList()
        tool.end()
        tool.selectAddresses(ids)
    }

    /**
     * The drawing's lines changed from outside this tool (a stroke, an undo, a layer hidden, a drawing opened). Keep the
     * selected addresses that still resolve, refit the box, and end only when none remain. After Delete, an undo can bring
     * the held addresses back and restore the selection.
     */
    fun afterLinesChanged(tool: SelectTool, host: SelectionHost) {
        when (tool.selection) {
            is SelectionState.Lines -> tool.reconcileLineSelection()
            null -> tool.restoreDeletedSelectionIfPresent()
            is SelectionState.Pixels -> Unit
        }
    }

    /**
     * The second half of Cut, once the copy is safely held: delete the copied lines as ONE undo step, but only if they are
     * still exactly the selection (the person may have picked something else while the copy ran). False = nothing deleted.
     */
    fun cutAfterCopy(tool: SelectTool?, copied: Set<cc.joycreator.joybrush.core.stroke.LineAddress>): Boolean {
        val still = tool?.selection as? SelectionState.Lines ?: return false
        if (still.ids != copied) return false
        return tool.deleteSelection()
    }

}
