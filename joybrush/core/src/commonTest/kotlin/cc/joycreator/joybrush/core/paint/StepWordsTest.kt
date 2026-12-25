package cc.joycreator.joybrush.core.paint

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.CelComposer.Line
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Joybot calls the step an Undo in JoyBrush would take back. */
class StepWordsTest {
    private val sky = LayerState("s", "Sky")
    private val hair = LayerState("h", "Hair")
    private val one = LayerStack(listOf(sky), "s")
    private val both = LayerStack(listOf(sky, hair), "h")
    private val names = mapOf("s" to "Sky", "h" to "Hair")

    private fun words(vararg steps: UndoLog.Step<Int>) = StepWords.of(steps.toList()) { names[it] }
    private fun paint(vararg ids: String) = UndoLog.Step(ids.mapIndexed { i, id -> UndoLog.TileChange(id, i.toLong(), 10 + i, 50 + i) })
    private fun stack(a: LayerStack, b: LayerStack) = UndoLog.Step<Int>(emptyList(), a, b)
    private fun hairIs(next: LayerState) = words(stack(both, both.copy(layers = listOf(sky, next))))
    private fun board(id: String, name: String, frames: List<Frame> = emptyList(), at: String? = null) =
        Board(id, name, BoardKind.ANIMATION, RectPx(0, 0, 100, 100), frames = frames, currentFrameId = at)
    private fun doc(vararg boards: Board) = JbDocument(id = "d", name = "TEST", boards = boards.toList(), layers = emptyList())
    private fun boards(a: JbDocument, b: JbDocument) = UndoLog.Step<Int>(emptyList(), documentBefore = a, documentAfter = b)

    @Test fun paintIsNamedByTheLayerItIsOn() {
        assertEquals("painting on Sky", words(paint("s", "s")))
        assertEquals("painting on Sky", words(paint("s", "s#p0")))
        assertEquals("painting on 2 layers", words(paint("s", "h")))
        assertEquals("painting on the mask of Hair", words(paint("h#mask")))
        assertEquals("painting", words(paint("gone")))
        assertEquals("watercolour", words(UndoLog.Step(emptyList(), sheet = 2L)))
    }

    @Test fun linesAreCountedOverAWholePress() {
        fun line(id: String, seq: Long) = Line(seq, StrokeRecord(id, "pen", 1L, 0f, 1f, listOf(PenSample(0f, 0f, 0.0))))
        fun step(vararg c: UndoLog.LineChange) = UndoLog.Step<Int>(emptyList(), lines = c.toList())
        fun change(id: String, a: Line?, b: Line?) = UndoLog.LineChange("s", null, id, a, b)
        val a = line("a", 1); val b = line("b", 2)
        assertEquals("line on Sky", words(step(change("a", null, a))))
        assertEquals("2 lines on Sky", words(step(change("a", null, a)), step(change("b", null, b))))
        assertEquals("deleted line on Sky", words(step(change("a", a, null))))
        assertEquals("a change to a line on Sky", words(step(change("a", a, b))))
        assertEquals("line on Sky", words(step(change("a", null, a)), step(change("a", a, b))))
        assertEquals("a change to the lines on Sky", words(step(change("a", a, null), change("b", null, b))))
    }

    @Test fun layersAreNamed() {
        assertEquals("new layer Hair", words(stack(one, both)))
        assertEquals("deleted or merged layer Hair", words(stack(both, one)))
        assertEquals("new layer order", words(stack(both, both.copy(layers = listOf(hair, sky)))))
        assertEquals("new name for layer Fringe", hairIs(hair.copy(name = "Fringe")))
        assertEquals("opacity of Hair", hairIs(hair.copy(opacity = 0.5f)))
        assertEquals("hiding Hair", hairIs(hair.copy(visible = false)))
        assertEquals("new mask on Hair", hairIs(hair.copy(hasMask = true)))
        assertEquals("a change to layer Hair", hairIs(hair.copy(opacity = 0.5f, clip = true)))
    }

    @Test fun onePressOfSeveralStepsIsNamedByItsWhole() {
        assertEquals("new layer Hair", words(stack(one, both), paint("h")))
        val faded = both.copy(layers = listOf(sky, hair.copy(opacity = 0.5f)))
        val clipped = both.copy(layers = listOf(sky, hair.copy(opacity = 0.5f, clip = true)))
        assertEquals("a change to layer Hair", words(stack(both, faded), stack(faded, clipped)))
    }

    @Test fun boardsAreNamed() {
        val a = board("a", "Walk")
        assertEquals("new board Walk", words(boards(doc(), doc(a))))
        assertEquals("deleted board Walk", words(boards(doc(a), doc())))
        assertEquals("new name for board Run", words(boards(doc(a), doc(a.copy(name = "Run")))))
        assertEquals("moved board Walk", words(boards(doc(a), doc(a.copy(rect = RectPx(5, 0, 100, 100))))))
        assertEquals("new size for board Walk", words(boards(doc(a), doc(a.copy(rect = RectPx(0, 0, 50, 100))))))
        assertEquals("2 new frames in Walk", words(boards(doc(a), doc(a.copy(frames = listOf(Frame("1"), Frame("2")))))))
    }

    @Test fun lookingAtAnotherFrameIsNotWhatWasDone() {
        val f = listOf(Frame("1"), Frame("2"))
        val step = UndoLog.Step(listOf(UndoLog.TileChange("s", 1L, 10, 50)),
            documentBefore = doc(board("a", "Walk", f, "1")), documentAfter = doc(board("a", "Walk", f, "2")))
        assertEquals("painting on Sky", words(step))
    }

    @Test fun paperIsNamedAndTheUnknownIsNot() {
        assertEquals("new paper", words(UndoLog.Step(emptyList(), paperBefore = Paper(), paperAfter = Paper(color = "#000000"))))
        assertNull(words(UndoLog.Step(emptyList())))
        assertNull(words())
    }
}
