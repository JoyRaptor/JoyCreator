package cc.joycreator.joybrush.androidkit.tools

import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TapFillRasterTest {
    private val size = Tiles.SIZE

    /** A one-tile layer drawn by [paint]: opaque black where it returns true. */
    private fun layer(tx: Int = 0, ty: Int = 0, opacity: Float = 1f, paint: (Int, Int) -> Boolean): TapFillRaster.Source {
        val tile = ByteArray(size * size * 4)
        for (y in 0 until size) for (x in 0 until size) {
            if (paint(tx * size + x, ty * size + y)) tile[(y * size + x) * 4 + 3] = 255.toByte()
        }
        val key = Tiles.key(tx, ty)
        return TapFillRaster.Source(opacity) { if (it == key) tile else null }
    }

    /** A square outline from (20,20) to (100,100), 3 px thick, with an optional gap in the top edge. */
    private fun ring(gap: Int = 0): (Int, Int) -> Boolean = { x, y ->
        val inside = x in 20..100 && y in 20..100
        val core = x in 23..97 && y in 23..97
        val inGap = gap > 0 && y in 20..22 && x in 50 until 50 + gap
        inside && !core && !inGap
    }

    private fun run(vararg layers: TapFillRaster.Source, x: Float = 60f, y: Float = 60f): TapFillRaster.Result {
        val w = TapFillRaster.windowFor(x, y)
        return TapFillRaster.region(w, TapFillRaster.reference(w, layers.toList()), x, y)
    }

    @Test fun aTapInsideAClosedShapeFillsTheInsideAndNotTheOutside() {
        val r = run(layer(paint = ring()))
        val mask = assertNotNull(r.mask, r.message)
        assertEquals(255, mask.coverage(60, 60))
        assertEquals(255, mask.coverage(24, 24))
        assertEquals(0, mask.coverage(10, 10), "outside the ring")
        assertEquals(0, mask.coverage(150, 60), "outside the ring")
    }

    @Test fun theFillTucksUnderTheLineSoNoPaleRimShows() {
        val mask = assertNotNull(run(layer(paint = ring())).mask)
        assertEquals(255, mask.coverage(22, 60), "grown one pixel under the line's inner edge")
        assertEquals(0, mask.coverage(18, 60))
    }

    @Test fun aSmallGapInTheLineIsClosed() {
        val r = run(layer(paint = ring(gap = 3)))
        assertNotNull(r.mask, r.message)
        assertEquals(0, r.mask!!.coverage(10, 10), "the fill did not leak through a 3 px gap")
    }

    @Test fun aWideGapSaysTheShapeIsOpenInsteadOfPaintingAPartialFill() {
        val r = run(layer(paint = ring(gap = 30)))
        assertNull(r.mask)
        assertEquals(TapFillRaster.OPEN, r.message)
    }

    @Test fun tappingOutsideTheRingIsAnOpenAreaToo() {
        val r = run(layer(paint = ring()), x = 200f, y = 200f)
        assertNull(r.mask)
        assertEquals(TapFillRaster.OPEN, r.message)
    }

    @Test fun lineArtOnALayerAboveTheFillLayerStillStopsTheFill() {
        val paintLayer = layer { _, _ -> false }
        val lines = layer(paint = ring())
        val r = run(paintLayer, lines)   // bottom to top
        assertNotNull(r.mask, r.message)
        assertEquals(0, r.mask!!.coverage(10, 10))
    }

    @Test fun aHiddenLayerIsNotPassedAndAnInvisibleOneDoesNotStopTheFill() {
        val r = run(layer(opacity = 0f, paint = ring()))
        assertNull(r.mask, "a layer at 0% opacity draws no wall")
        assertEquals(TapFillRaster.OPEN, r.message)
    }

    @Test fun theWindowIsTileAlignedAndHasRoomOnEverySideEvenAtNegativeCoordinates() {
        for ((x, y) in listOf(60f to 60f, -10f to -10f, 1000f to -700f)) {
            val w = TapFillRaster.windowFor(x, y)
            assertEquals(0, w.x % size); assertEquals(0, w.y % size)
            assertEquals(TapFillRaster.WINDOW_TILES * size, w.w)
            assertTrue(x >= w.x + size * 3 && x < w.x + w.w - size * 3 + size, "tap $x sits near the middle of x ${w.x}")
            assertTrue(y >= w.y + size * 3 && y < w.y + w.h - size * 3 + size)
            assertTrue(w.tileKeys.size <= FillPenRaster.MAX_TILES)
        }
    }

    @Test fun aShapeInTheNegativeQuadrantFills() {
        val shifted = layer(tx = -1, ty = -1) { x, y -> ring()(x + size, y + size) }   // the ring now spans -236..-156
        val r = run(shifted, x = -196f, y = -196f)
        val mask = assertNotNull(r.mask, r.message)
        assertEquals(255, mask.coverage(-196, -196))
        assertEquals(0, mask.coverage(-246, -196))
    }

    @Test fun theMaskPaintsThroughTheFillPensOwnPlanInOneTransaction() {
        val line = layer(paint = ring())
        val w = TapFillRaster.windowFor(60f, 60f)
        val mask = assertNotNull(TapFillRaster.region(w, TapFillRaster.reference(w, listOf(line)), 60f, 60f).mask)
        val changes = FillPenRaster.plan(mask, 0xFFFF0000.toInt(), 1f, MaskPaintMode.FILL) { null }
        val tile = assertNotNull(changes[Tiles.key(0, 0)])
        val i = (60 * size + 60) * 4
        assertEquals(255, tile[i].toInt() and 255, "red")
        assertEquals(255, tile[i + 3].toInt() and 255, "opaque")
        val outside = (10 * size + 10) * 4
        assertEquals(0, tile[outside + 3].toInt() and 255)
    }

    @Test fun aTapOnTheLineItselfFillsTheLineNotTheWholeCanvas() {
        // The seed is the line colour; tolerance bounds the region to the (thin) line, which does not touch the window edge.
        val r = run(layer(paint = ring()), x = 21f, y = 60f)
        assertNotNull(r.mask, r.message)
        assertEquals(0, r.mask!!.coverage(60, 60))
    }
}
