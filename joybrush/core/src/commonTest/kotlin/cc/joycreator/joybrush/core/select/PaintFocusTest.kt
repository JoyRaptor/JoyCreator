package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaintFocusTest {
    private val s = Tiles.SIZE
    /** Tiles 0..1 both ways, [colour] = premultiplied ARGB. */
    private fun paint(colour: (Int, Int) -> Int): Map<Long, ByteArray> {
        val out = HashMap<Long, ByteArray>()
        for (ty in 0..1) for (tx in 0..1) out[Tiles.key(tx, ty)] = ByteArray(s * s * 4).also { t ->
            for (y in 0 until s) for (x in 0 until s) {
                val c = colour(tx * s + x, ty * s + y); val i = (y * s + x) * 4
                t[i] = (c shr 16).toByte(); t[i + 1] = (c shr 8).toByte(); t[i + 2] = c.toByte(); t[i + 3] = (c ushr 24).toByte()
            }
        }
        return out
    }
    private fun Map<Long, ByteArray>.at(x: Int, y: Int, c: Int): Int =
        this[Tiles.key(x.floorDiv(s), y.floorDiv(s))]!![(y.mod(s) * s + x.mod(s)) * 4 + c].toInt() and 255
    private val dark = 0xFF202020.toInt(); private val light = 0xFFE0E0E0.toInt()

    @Test fun blurMixesTheColoursAndLeavesTheEdgeWhereItWas() {
        val photo = paint { x, y -> if (x in 50 until 450 && y in 50 until 450) (if (x < 250) dark else light) else 0 }
        val b = ColourAdjust(blur = 10).tiles(photo)
        assertTrue(abs(b.at(250, 200, 0) - 128) < 8, "half way at the seam of the two: ${b.at(250, 200, 0)}")
        assertEquals(0x20, b.at(100, 200, 0)); assertEquals(0xE0, b.at(400, 200, 0))
        assertEquals(0x20, b.at(50, 50, 0), "no pale or dark rim at the picture's own edge")
        assertEquals(255, b.at(50, 50, 3)); assertEquals(0, b.at(49, 50, 3))
        for (x in 200 until 300) assertTrue(b.at(x + 1, 200, 0) >= b.at(x, 200, 0), "smooth across the tiles at $x")
    }

    @Test fun theBlurIsTheSameWhereverTheTilesFall() {
        val a = ColourAdjust(blur = 12).tiles(paint { x, _ -> if (x < 256) dark else light })
        val b = ColourAdjust(blur = 12).tiles(paint { x, _ -> if (x < 200) dark else light })
        for (d in -40..40) assertEquals(a.at(256 + d, 250, 0), b.at(200 + d, 250, 0), "at $d")
    }

    @Test fun sharpenPushesAnEdgeApartAndLeavesFlatColourAlone() {
        val photo = paint { x, _ -> if (x < 250) 0xFF606060.toInt() else 0xFFA0A0A0.toInt() }
        val b = ColourAdjust(sharpen = 1f).tiles(photo)
        assertTrue(b.at(249, 100, 0) < 0x60 && b.at(250, 100, 0) > 0xA0)
        assertEquals(0x60, b.at(100, 100, 0)); assertEquals(0xA0, b.at(400, 100, 0))
    }

    @Test fun aSoftEdgeFadesInwardAndKeepsTheMiddle() {
        val photo = paint { x, y -> if (x in 50 until 450 && y in 50 until 450) light else 0 }
        val b = ColourAdjust(softEdge = 8).tiles(photo)
        assertEquals(255, b.at(250, 250, 3))
        assertTrue(b.at(50, 250, 3) < 30 && b.at(58, 250, 3) in 100..254 && b.at(49, 250, 3) == 0)
        assertTrue(b.at(58, 250, 0) <= b.at(58, 250, 3))
        val wash = ColourAdjust(softEdge = 8).tiles(paint { _, _ -> 0x40202020 })
        assertEquals(0x40, wash.at(250, 250, 3), "thin paint is not taken for an edge")
    }

    @Test fun withTheOldSlidersNothingChanges() {
        assertTrue(ColourAdjust().isNeutral)
        assertTrue(!ColourAdjust(blur = 1).isNeutral && !ColourAdjust(blur = 1).hsbOnly)
        assertEquals(9, ColourAdjust(blur = 1).vector().size)
    }
}
