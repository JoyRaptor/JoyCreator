package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * LEDGER C2 (wet sheet follow-ups): after very many big wet strokes the sheet's undo copies pass their cap and the oldest are
 * let go; the history ends at such a step. The Undo button read the log alone ([cc.joycreator.joybrush.core.paint.UndoLog.canUndo]),
 * so it still looked live and a press did nothing. The buttons now read [GlPaintEngine.canUndoNow] / [GlPaintEngine.canRedoNow],
 * which ask the sheet without making copies or engines ([GlPaintEngine.sheetStepLost]).
 */
class SheetHistoryButtonsTest {
    private fun engine() = GlPaintEngine().also { it.initWith { }; it.addLayer("wc") }

    @Test fun aSheetStepWhoseCopyWasLetGoReadsAsNoUndo() {
        val paint = engine()
        paint.pushSheetStep(7L)
        var lost = false
        val asked = ArrayList<Pair<Long, Boolean>>()
        paint.sheetStepLost = { mark, forward -> asked += mark to forward; !forward && lost }
        assertTrue(paint.canUndoNow, "a kept wet stroke can go back")
        lost = true
        assertTrue(paint.undo.canUndo, "the log still holds the step")
        assertFalse(paint.canUndoNow, "but its copy is gone: the Undo button reads off")
        assertTrue(asked.all { it == (7L to false) }, "the sheet is asked about that step, going back: $asked")
    }

    @Test fun ordinaryStepsAndAnEmptyLogAreUnchanged() {
        val paint = engine()
        paint.sheetStepLost = { _, _ -> true }   // even a sheet that has lost everything does not block a step that is not its own
        assertFalse(paint.canUndoNow, "nothing to undo")
        assertFalse(paint.canRedoNow, "nothing to redo")
    }

    @Test fun noSheetAnswerMeansNoBlock() {
        val paint = engine()
        paint.pushSheetStep(9L)
        paint.sheetStepLost = null
        assertTrue(paint.canUndoNow, "without a sheet to ask, the log decides (undoStep then asks the sheet itself)")
    }
}
