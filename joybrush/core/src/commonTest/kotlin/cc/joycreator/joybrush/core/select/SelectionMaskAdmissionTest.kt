package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.shape.Pt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SelectionMaskAdmissionTest {
    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double) = listOf(
        Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1),
    )

    private fun accepted(points: List<Pt>): SelectionMaskAdmission.Plan =
        assertIs<SelectionMaskAdmission.Result.Accepted>(SelectionMaskAdmission.preflightPolygon(points)).plan

    private fun refused(points: List<Pt>): String =
        assertIs<SelectionMaskAdmission.Result.Refused>(SelectionMaskAdmission.preflightPolygon(points)).reason

    @Test fun alignedSquareIsAdmittedAtTheLimit() {
        // 18 x 18 tiles, what one lift of paint may hold
        val plan = accepted(rect(0.0, 0.0, 4608.0, 4608.0))
        assertEquals(4608, plan.width)
        assertEquals(4608, plan.height)
        assertEquals(PaintFloat.MAX_SOURCE_TILES, plan.coverageTileCount)
    }

    @Test fun unaligningOneAxisByOnePixelAddsAColumnAndRefuses() {
        val reason = refused(rect(1.0, 0.0, 4609.0, 4608.0))
        assertTrue(reason.contains("too large"))
    }

    @Test fun aMaximumSpanSquareIsRefusedByTileCountBeforeRasterisation() {
        val reason = refused(rect(0.0, 0.0, 16384.0, 16384.0))
        assertTrue(reason.contains("too large"))
    }

    @Test fun negativeAndUnalignedCoordinatesUseFloorTileDivision() {
        val plan = accepted(rect(-2048.0, -2048.0, 0.0, 0.0))
        assertEquals(64, plan.coverageTileCount)

        val unaligned = SelectionMaskAdmission.preflightPolygon(rect(-4609.0, 0.0, -1.0, 4608.0))
        assertIs<SelectionMaskAdmission.Result.Refused>(unaligned)
    }

    @Test fun oneTileRowUsesTheSameBoundedTileAccounting() {
        val plan = accepted(rect(0.0, 0.0, 16384.0, 1.0))
        assertEquals(64, plan.coverageTileCount)
        assertEquals(1, plan.height)
        assertEquals(65, accepted(rect(1.0, 0.0, 16385.0, 1.0)).coverageTileCount)
    }

    /** 12-23: every pixel of a page of 3,600 x 3,200 can be picked at once, and the quick way to fill it is exact. */
    @Test fun aLargePageIsPickedWholeAndExactly() {
        assertEquals(195, accepted(rect(0.0, 0.0, 3600.0, 3200.0)).coverageTileCount)
        val quick = SelectionMask.polygon(rect(-300.0, 7.0, 301.0, 270.0))
        // the same rectangle with one more corner on its edge goes the long way round
        val r = rect(-300.0, 7.0, 301.0, 270.0)
        val slow = SelectionMask.polygon(listOf(r[0], Pt((r[0].x + r[1].x) / 2, (r[0].y + r[1].y) / 2)) + r.drop(1))
        assertEquals(slow.tileKeys.toSet(), quick.tileKeys.toSet())
        for (y in 0 until 280) for (x in -310 until 310) assertEquals(slow.coverage(x, y), quick.coverage(x, y), "at $x, $y")
        assertEquals(255, quick.coverage(-300, 7)); assertEquals(0, quick.coverage(301, 7)); assertEquals(0, quick.coverage(300, 270))
    }

    @Test fun rejectsDegenerateNonFiniteAndUnaddressablePolygons() {
        assertTrue(refused(emptyList()).contains("three points"))
        assertTrue(refused(rect(0.0, 1.0, 20.0, 1.0)).contains("no area"))
        assertTrue(refused(rect(0.0, 0.0, Double.POSITIVE_INFINITY, 2.0)).contains("finite"))
        assertTrue(refused(rect(1_073_741_825.0, 0.0, 1_073_741_826.0, 1.0)).contains("origin"))
        assertTrue(refused(rect(-1.0e300, 0.0, 1.0e300, 1.0)).contains("too large"))
    }
}
