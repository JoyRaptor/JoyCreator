package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DRG-c: a fill line is picked by its shape. A tap inside it selects it; a line drawn over it still wins on its own ink. */
class FillInkLineTest {
    private fun square(x: Float, y: Float, size: Float) = listOf(
        PenSample(x, y, 0.0), PenSample(x + size, y, 10.0),
        PenSample(x + size, y + size, 20.0), PenSample(x, y + size, 30.0),
    )

    private fun fill(id: String, x: Float, y: Float, size: Float) =
        assertNotNull(FillInkLine.of(StrokeRecord(id, "fill", 1L, 0f, 1f, square(x, y, size))))

    private fun hline(id: String, y: Double, half: Double = 2.0) =
        InkLine(id, DoubleArray(11) { it * 10.0 }, DoubleArray(11) { y }, DoubleArray(11) { half })

    @Test fun itIsTheClosedOutlineMarkedFilled() {
        val f = fill("f", 0f, 0f, 100f)
        assertTrue(f.filled)
        assertEquals(f.xs.first(), f.xs.last())
        assertEquals(f.ys.first(), f.ys.last())
        assertTrue(f.halfWidths.all { it == 0.0 })
        assertNull(FillInkLine.of(StrokeRecord("tiny", "fill", 1L, 0f, 1f, square(0f, 0f, 10f).take(2))))
    }

    @Test fun aTapDeepInsideAFillPicksIt() {
        val f = fill("f", 0f, 0f, 100f)
        assertEquals(listOf("f"), StrokePicker().rank(listOf(f), 50.0, 50.0, 1.0))
        assertEquals("f", StrokePicker().pick(listOf(f), 50.0, 50.0, 0.0, 1.0))
        // Outside, beyond the slop, it is not picked; the same outline without the mark is not picked deep inside either.
        assertTrue(StrokePicker().rank(listOf(f), 200.0, 50.0, 1.0).isEmpty())
        assertTrue(StrokePicker().rank(listOf(f.copy(filled = false)), 50.0, 50.0, 1.0).isEmpty())
    }

    @Test fun aLineOverAFillStillWinsOnItsOwnInk() {
        val f = fill("f", 0f, 0f, 100f)
        val over = hline("over", 50.0)
        assertEquals(listOf("over", "f"), StrokePicker().rank(listOf(f, over), 50.0, 50.0, 1.0))
        // Off the line, inside the fill: the fill.
        assertEquals("f", StrokePicker().rank(listOf(f, over), 50.0, 20.0, 1.0).first())
    }
}
