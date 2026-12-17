package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** DRG-d: Smudge drops the touched section of a line; Slice cuts a line where it crosses, losing nothing. */
class LineSectionsTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", engine = "stamp", size = Param(6f),
        tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.04f, accumulate = "wash")
    private val brushes: (StrokeRecord) -> BrushPreset? = { if (it.brushId == ink.id) ink else null }

    /** 101 samples 2 doc px apart along y = 0, x = 0..200. */
    private fun line(id: String = "h", y: Double = 0.0) = StrokeRecord(id, ink.id, 7L, 0f, 1f,
        (0..100).map { PenSample((it * 2).toFloat(), y.toFloat(), it * 8.0, 1f) }, colorArgb = 0xFF3366CC.toInt(), seq = 4L)

    private fun dot(x: Double, y: Double, r: Double) = EraserPath(doubleArrayOf(x), doubleArrayOf(y), r)

    @Test fun aSmudgeInTheMiddleLeavesTwoLinesAndOneTouchedSection() {
        val h = line()
        val sections = LineSections.underPath(listOf(h), dot(100.0, 0.0, 3.5), brushOf = brushes).getValue("h")
        assertEquals(listOf(false, true, false), sections.map { it.touched })
        assertEquals(listOf("h", "h~2", "h~3"), sections.map { it.record.id }, "the first keeps the line's name")
        // Reached: x = 93.5..106.5 (smudge radius 3.5 + the line's half-width 3). The lines stop at the first sample inside it.
        assertEquals(94f, sections[0].record.samples.last().x)
        assertEquals(94f, sections[1].record.samples.first().x, "neighbours share their boundary sample")
        assertEquals(106f, sections[1].record.samples.last().x)
        assertEquals(106f, sections[2].record.samples.first().x)
        assertEquals(200f, sections[2].record.samples.last().x)
        assertEquals(h.samples.size + 2, sections.sumOf { it.record.samples.size }, "every sample kept, two shared")
        for (s in sections) {
            assertEquals(h.seed, s.record.seed); assertEquals(h.colorArgb, s.record.colorArgb); assertEquals(h.seq, s.record.seq)
        }
    }

    @Test fun aSmudgeOverAWholeLineTouchesItAll() {
        val short = StrokeRecord("s", ink.id, 3L, 0f, 1f, listOf(PenSample(98f, 0f, 0.0), PenSample(102f, 0f, 8.0)))
        val sections = LineSections.underPath(listOf(short), dot(100.0, 0.0, 10.0), brushOf = brushes).getValue("s")
        assertEquals(1, sections.size)
        assertTrue(sections[0].touched)
        assertSame(short, sections[0].record, "a line touched end to end is baked as it is")
    }

    @Test fun aSmudgeAtTheStartLeavesTheRestALine() {
        val sections = LineSections.underPath(listOf(line()), dot(0.0, 0.0, 3.0), brushOf = brushes).getValue("h")
        assertEquals(listOf(true, false), sections.map { it.touched })
        assertEquals(0f, sections[0].record.samples.first().x)
        assertEquals(sections[0].record.samples.last(), sections[1].record.samples.first())
        assertEquals(200f, sections[1].record.samples.last().x)
    }

    @Test fun aSmudgeAcrossTwiceLeavesThreeLines() {
        val path = EraserPath(doubleArrayOf(40.0, 40.0, 160.0, 160.0), doubleArrayOf(-30.0, 30.0, 30.0, -30.0), 3.0)
        val sections = LineSections.underPath(listOf(line()), path, brushOf = brushes).getValue("h")
        assertEquals(listOf(false, true, false, true, false), sections.map { it.touched })
    }

    @Test fun aLineTheSmudgeMissesIsNotMentioned() {
        val far = line("far", y = 100.0)
        val result = LineSections.underPath(listOf(line(), far), dot(100.0, 0.0, 3.0), brushOf = brushes)
        assertEquals(setOf("h"), result.keys)
    }

    @Test fun aLineWithNoBrushIsLeftAlone() {
        val orphan = line().copy(brushId = "missing")
        assertTrue(LineSections.underPath(listOf(orphan), dot(100.0, 0.0, 3.0), brushOf = brushes).isEmpty())
    }

    @Test fun aSliceCutsALineInTwoAndLosesNothing() {
        val h = line()
        val pieces = LineSections.atCrossings(listOf(h), doubleArrayOf(100.0, 100.0), doubleArrayOf(-10.0, 10.0),
            brushOf = brushes).getValue("h")
        assertEquals(listOf("h", "h~2"), pieces.map { it.id })
        assertEquals(100f, pieces[0].samples.last().x)
        assertSame(pieces[0].samples.last(), pieces[1].samples.first(), "the cut sample is shared, nothing goes")
        assertEquals(h.samples.size + 1, pieces.sumOf { it.samples.size })
        assertEquals(h.samples.first(), pieces[0].samples.first())
        assertEquals(h.samples.last(), pieces[1].samples.last())
    }

    @Test fun aSliceThatCrossesTwiceMakesThreePieces() {
        val pieces = LineSections.atCrossings(listOf(line()), doubleArrayOf(50.0, 50.0, 150.0, 150.0),
            doubleArrayOf(-10.0, 10.0, 10.0, -10.0), brushOf = brushes).getValue("h")
        assertEquals(3, pieces.size)
        assertEquals(50f, pieces[0].samples.last().x)
        assertEquals(150f, pieces[2].samples.first().x)
    }

    @Test fun aSliceAtAnEndOrBesideALineCutsNothing() {
        assertTrue(LineSections.atCrossings(listOf(line()), doubleArrayOf(0.5, 0.5), doubleArrayOf(-10.0, 10.0),
            brushOf = brushes).isEmpty(), "a piece of one sample is no line")
        assertTrue(LineSections.atCrossings(listOf(line()), doubleArrayOf(0.0, 200.0), doubleArrayOf(20.0, 20.0),
            brushOf = brushes).isEmpty(), "running beside a line is no crossing")
        assertTrue(LineSections.atCrossings(listOf(line()), doubleArrayOf(100.0), doubleArrayOf(0.0),
            brushOf = brushes).isEmpty(), "a dot is no slice")
        assertFalse(LineSections.atCrossings(listOf(line()), doubleArrayOf(100.0, 100.0), doubleArrayOf(-10.0, 10.0),
            brushOf = brushes).isEmpty())
    }

    @Test fun theSliceEraserGivesTheCutAsTheOtherLineErasersDo() {
        val h = line(); val far = line("far", y = 100.0)
        val path = EraserPath(doubleArrayOf(100.0, 100.0), doubleArrayOf(-10.0, 10.0), 4.0)
        val erased = InkErase.run("cel", listOf(h, far), path, InkEraseMode.SLICE, brushes) as InkEraseOutcome.Erased
        assertEquals(listOf("h", "h~2", "far"), erased.records.map { it.id })
        assertEquals(setOf("h"), erased.before.keys, "only the cut line is in the undo step")
        assertSame(far, erased.records[2])
        assertTrue(InkErase.run("cel", listOf(far), path, InkEraseMode.SLICE, brushes) is InkEraseOutcome.Untouched)
    }
}
