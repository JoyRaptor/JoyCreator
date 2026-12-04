package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.androidkit.tools.FillPenRaster
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * JBX-22: the fill pen under symmetry fills the shape AND every copy of it, as ONE shape (one plan, one
 * `replaceTiles`, one undo step). It used to be refused: "Symmetry is not available for this brush."
 */
class SymmetryFillTest {
    private fun square(x: Float, y: Float, size: Float = 8f) = listOf(
        PenSample(x, y, 0.0), PenSample(x + size, y, 10.0),
        PenSample(x + size, y + size, 20.0), PenSample(x, y + size, 30.0),
    )

    /** Every pixel of [m], as a map, for an exact comparison. */
    private fun pixels(m: SelectionMask): Map<Long, List<Byte>> = m.tileKeys.associateWith { m.tile(it)!!.toList() }

    @Test fun withoutAGuideItIsExactlyTheFillPensShape() {
        val shape = square(10f, 10f)
        assertEquals(pixels(FillPenRaster.prepare(shape, 0f, 1f)), pixels(SymmetryFill.prepare(shape, 0f, 1f, null)))
    }

    @Test fun aMirrorFillsTheShapeAndItsMirrorImage() {
        // A square from x 10..18 and a vertical mirror line at x = 50: its copy is x 82..90.
        val guide = Guide.Symmetry(Pt(50.0, 0.0), Pt(50.0, 100.0), count = 2)
        val m = SymmetryFill.prepare(square(10f, 10f), 0f, 1f, guide)
        assertEquals(255, m.coverage(13, 13), "the shape drawn")
        assertEquals(255, m.coverage(86, 13), "its mirror image")
        assertEquals(0, m.coverage(50, 13), "nothing between them")
        assertEquals(0, m.coverage(13, 40), "nothing below")
    }

    @Test fun copiesThatOverlapAreOneShapeNotTwoCoats() {
        // A square across the line: the copy lands on most of it, and the overlap is filled once (coverage, not a sum).
        val guide = Guide.Symmetry(Pt(50.0, 0.0), Pt(50.0, 100.0), count = 2)
        // The square is x 44..52; its copy is x 48..56.
        val m = SymmetryFill.prepare(square(44f, 10f, 8f), 0f, 1f, guide)
        assertEquals(255, m.coverage(49, 13), "in both: filled once, at full strength")
        assertEquals(255, m.coverage(45, 13), "in the original only")
        assertEquals(255, m.coverage(54, 13), "in the copy only")
        assertEquals(0, m.coverage(57, 13))
        val alone = FillPenRaster.prepare(square(44f, 10f, 8f), 0f, 1f)
        assertEquals(0, alone.coverage(54, 13))
    }

    @Test fun aFourWayTurnFillsAllFourPlaces() {
        // Four copies about the line's midpoint (50, 50): a square at the top turns to the right, bottom and left.
        val guide = Guide.Symmetry(Pt(50.0, 0.0), Pt(50.0, 100.0), count = 4)
        val m = SymmetryFill.prepare(square(46f, 10f), 0f, 1f, guide)
        for ((x, y) in listOf(50 to 14, 86 to 50, 50 to 86, 14 to 50)) assertEquals(255, m.coverage(x, y), "($x, $y)")
        assertEquals(0, m.coverage(50, 50), "the centre is empty")
    }
}
