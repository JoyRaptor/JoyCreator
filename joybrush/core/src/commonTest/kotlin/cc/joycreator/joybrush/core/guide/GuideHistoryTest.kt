package cc.joycreator.joybrush.core.guide

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JBX-04: a move of the symmetry line is one Undo step, in order with the strokes around it. */
class GuideHistoryTest {
    private val s1 = Any()
    private val s2 = Any()

    @Test fun oneMoveIsOneUndoStepAndOneRedoStep() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        assertTrue(h.canUndo(s1))
        assertEquals("a", h.undo(s1))
        assertFalse(h.canUndo(s1))
        assertTrue(h.canRedo(s1))
        assertEquals("b", h.redo(s1))
        assertFalse(h.canRedo(s1))
    }

    @Test fun aStrokeAfterTheMoveIsUndoneFirst() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        // A stroke was drawn after the move: the engine's newest step is now s2, so the canvas undoes it first.
        assertFalse(h.canUndo(s2))
        assertNull(h.undo(s2))
        // With the stroke undone, the newest step is s1 again, and the move is next.
        assertEquals("a", h.undo(s1))
    }

    @Test fun redoReplaysInTheSameOrder() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        assertEquals("a", h.undo(s1))
        // Undo the stroke s1 too (newest step is now null); redoing goes stroke first, then the move.
        assertFalse(h.canRedo(null))
        assertNull(h.redo(null))
        assertEquals("b", h.redo(s1))
    }

    @Test fun aNewMoveClearsWhatWasUndone() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        h.undo(s1)
        h.record("a", "c", anchor = s1)
        assertFalse(h.canRedo(s1))
        assertEquals("a", h.undo(s1))
    }

    @Test fun twoMovesUndoNewestFirst() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        h.record("b", "c", anchor = s1)
        assertEquals("b", h.undo(s1))
        assertEquals("a", h.undo(s1))
        assertNull(h.undo(s1))
    }

    @Test fun aMoveThatChangedNothingIsNotAStep() {
        val h = GuideHistory<String>()
        h.record("a", "a", anchor = s1)
        assertFalse(h.canUndo(s1))
    }

    @Test fun clearForgetsEverything() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        h.clear()
        assertFalse(h.canUndo(s1))
    }

    @Test fun keepsOnlyTheLatestFifty() {
        val h = GuideHistory<Int>()
        for (i in 0 until 60) h.record(i, i + 1, anchor = s1)
        var n = 0
        while (h.undo(s1) != null) n++
        assertEquals(50, n)
    }

    @Test fun aStrokeDrawnAfterTheUndoNeverLetsTheMoveJumpTheQueue() {
        val h = GuideHistory<String>()
        h.record("a", "b", anchor = s1)
        assertEquals("a", h.undo(s1, newestRedo = null))
        // A stroke s2 is drawn, then undone: the engine now has s2 to redo and the newest step is s1 again.
        assertFalse(h.canRedo(s1, newestRedo = s2))
        assertNull(h.redo(s1, newestRedo = s2))
    }
}
