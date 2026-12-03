package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.UndoLog
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.CelComposer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Cloud job 03, Make editable lines: the paint under the selection is erased and the traced lines are added as ONE undo
 * step. The engine erases through its fill pen write and adds through its line edit, each pushing its own step;
 * [PaintToLines.oneStep] makes them one. A tiny model stands in for the engine: a texture is an Int, a layer a map.
 */
class PaintToLinesTest {
    private val released = ArrayList<Int>()
    private val undo = UndoLog<Int>(1L shl 30, { 1L }, { released += it })
    private val tiles = HashMap<Long, Int?>()            // the layer: tile key -> texture
    private val lines = LinkedHashMap<String, StrokeRecord>()

    private fun line(id: String) = StrokeRecord(id = id, brushId = "pen", seed = 1L, smoothing = 0f, screenPerDoc = 1f,
        samples = List(3) { PenSample(x = it.toFloat(), y = 0f, timeMs = it.toDouble()) })

    /** The engine's undo and redo of a step: tiles put back (or forward), lines taken away (or added). */
    private fun apply(s: UndoLog.Step<Int>, forward: Boolean) {
        s.changes.forEach { tiles[it.key] = if (forward) it.after else it.before }
        s.lines.forEach { c ->
            val v = if (forward) c.after else c.before
            if (v == null) lines.remove(c.id) else lines[c.id] = v.record
        }
    }

    private val paint = 10; private val erased = 11; private val withLines = 12

    /** The fill pen's erase write: the tile becomes erased, one step. */
    private fun erase() {
        tiles[1L] = erased
        undo.push(UndoLog.Step(listOf(UndoLog.TileChange("L", 1L, paint, erased))))
    }

    /** The line add: the erased tile (the lines' base) is drawn over with the lines, one step. */
    private fun addLines() {
        tiles[1L] = withLines
        lines["t1"] = line("t1"); lines["t2"] = line("t2")
        undo.push(UndoLog.Step(listOf(UndoLog.TileChange("L", 1L, erased, withLines)), lines = listOf(
            UndoLog.LineChange("L", null, "t1", null, CelComposer.Line(1L, line("t1"))),
            UndoLog.LineChange("L", null, "t2", null, CelComposer.Line(2L, line("t2"))))))
    }

    @Test fun theEraseAndTheLinesAreOneStepThatUndoesExactlyAndRedoes() {
        tiles[1L] = paint
        undo.push(UndoLog.Step(listOf(UndoLog.TileChange("L", 9L, null, 99))))   // an earlier stroke, untouched
        PaintToLines.oneStep(undo, erase = ::erase, add = ::addLines, takeBack = { error("nothing failed") })
        assertEquals(2, undo.undoDepth, "the erase and the lines are ONE step on top of the earlier one")
        assertEquals(listOf(erased), released, "the erased in-between tile is let go once, and nothing else")

        apply(undo.undo()!!, forward = false)
        assertEquals(paint, tiles[1L], "one Undo brings the paint back exactly")
        assertTrue(lines.isEmpty(), "one Undo takes every traced line away")
        assertEquals(1, undo.undoDepth, "the earlier stroke is still there to undo")

        apply(undo.redo()!!, forward = true)
        assertEquals(withLines, tiles[1L], "Redo erases the paint again and draws the lines")
        assertEquals(listOf("t1", "t2"), lines.keys.toList())
        assertEquals(2, undo.undoDepth)
    }

    @Test fun whenTheLinesAreRefusedTheEraseIsTakenBack() {
        tiles[1L] = paint
        var takenBack: UndoLog.Step<Int>? = null
        val e = assertFailsWith<IllegalStateException> {
            PaintToLines.oneStep(undo, erase = ::erase, add = { throw IllegalStateException("too many lines") },
                takeBack = { s -> takenBack = s; apply(undo.undo()!!, forward = false) })
        }
        assertEquals("too many lines", e.message, "the person is told why, in the add's own words")
        assertEquals(1L, takenBack!!.changes.single().key, "the erase step is the one taken back")
        assertEquals(paint, tiles[1L], "the paint is back: a refused trace changes nothing")
        assertEquals(0, undo.undoDepth)
    }

    @Test fun nothingToEraseLeavesTheLinesAsTheirOwnStep() {
        PaintToLines.oneStep(undo, erase = {}, add = ::addLines, takeBack = { error("nothing failed") })
        assertEquals(1, undo.undoDepth)
        assertEquals(2, undo.peekUndo()!!.lines.size)
    }
}
