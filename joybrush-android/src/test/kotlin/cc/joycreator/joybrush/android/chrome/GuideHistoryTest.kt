package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.shape.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JBX-04: moving the symmetry line is ONE Undo step, in order with the strokes around it. */
class GuideHistoryTest {
    private fun at(x: Double) = GuideSettings(symmetry = Guide.Symmetry(Pt(x, 0.0), Pt(x, 100.0)))
    private val none = GuideSettings.NONE

    @Test fun oneDragIsOneUndoStepAndRedoGivesItBack() {
        val h = GuideHistory()
        h.noteGuide(at(10.0), at(50.0)) // one finger drag, however many frames it took
        assertTrue(h.canUndo(false))
        assertEquals(GuideHistory.Move.Guide(at(10.0)), h.undo(canvasCanUndo = false))
        assertFalse(h.canUndo(false))
        assertTrue(h.canRedo(false))
        assertEquals(GuideHistory.Move.Guide(at(50.0)), h.redo(canvasCanRedo = false))
    }

    @Test fun undoWalksBackInTheOrderThingsWereDone() {
        val h = GuideHistory()
        h.noteCanvasStep()                       // stroke 1
        h.noteGuide(at(10.0), at(50.0))          // line moved
        h.noteCanvasStep()                       // stroke 2
        assertEquals(GuideHistory.Move.Canvas, h.undo(true))      // stroke 2
        assertEquals(GuideHistory.Move.Guide(at(10.0)), h.undo(true)) // the line, not stroke 1
        assertEquals(GuideHistory.Move.Canvas, h.undo(true))      // stroke 1
        assertEquals(GuideHistory.Move.Canvas, h.undo(true))      // older work the log never saw
    }

    @Test fun aNewStepAfterAnUndoClearsRedo() {
        val h = GuideHistory()
        h.noteGuide(at(10.0), at(50.0))
        h.undo(false)
        h.noteCanvasStep()
        assertFalse(h.canRedo(false))
    }

    @Test fun anUnchangedGuideIsNotAStep() {
        val h = GuideHistory()
        h.noteGuide(at(10.0), at(10.0))
        assertFalse(h.canUndo(false))
    }

    @Test fun turningTheLineOnAndOffAreStepsToo() {
        val h = GuideHistory()
        h.noteGuide(none, at(30.0))
        assertEquals(GuideHistory.Move.Guide(none), h.undo(false))
    }

    @Test fun canvasUndoIsStillAvailableWithAnEmptyLog() {
        val h = GuideHistory()
        assertTrue(h.canUndo(true))
        assertEquals(GuideHistory.Move.Canvas, h.undo(true))
    }

    @Test fun theLogIsBounded() {
        val h = GuideHistory(limit = 5)
        repeat(50) { h.noteGuide(at(it.toDouble()), at(it + 1.0)) }
        var n = 0
        while (h.canUndo(false)) { h.undo(false); n++ }
        assertEquals(5, n)
    }

    @Test fun itSaysWhatIsNextWithoutMoving() {
        val h = GuideHistory()
        assertFalse(h.nextIsGuide(false)); assertFalse(h.nextIsGuide(true))
        h.noteGuide(at(1.0), at(2.0)); h.noteCanvasStep()
        assertFalse(h.nextIsGuide(false))
        h.undo(true)
        assertTrue(h.nextIsGuide(false)); assertFalse(h.nextIsGuide(true))
        h.undo(true)
        assertTrue(h.nextIsGuide(true)); assertTrue(h.nextIsGuide(true)); assertFalse(h.nextIsGuide(false))
    }

    @Test fun clearForgetsEverything() {
        val h = GuideHistory()
        h.noteGuide(at(1.0), at(2.0)); h.clear()
        assertFalse(h.canUndo(false)); assertFalse(h.canRedo(false))
    }
}
