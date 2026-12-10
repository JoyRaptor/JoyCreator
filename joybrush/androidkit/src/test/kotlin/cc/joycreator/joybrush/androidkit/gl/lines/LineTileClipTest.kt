package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.core.brush.BrushInput
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.InputCurve
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.Tiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DRG-e: a line wanted on a few tiles draws only the dabs that reach them, each still facing the way the whole line went. */
class LineTileClipTest {
    private val size = 256
    private val air = BrushPreset(id = "air", name = "Soft air", size = Param(300f))

    /** A line of dabs left to right across ten tiles, at the given radius. */
    private fun row(radius: Float) = (0 until 100).map { i -> Dab(x = 10f + i * 25.6f, y = 128f, radius = radius) }

    @Test fun onlyTheDabsReachingTheWantedTilesAreDrawn() {
        val dabs = row(10f)
        val wanted = setOf(Tiles.key(4, 0))
        val kept = LineTileClip.dabsFor(dabs, wanted, size)
        assertTrue(kept.isNotEmpty())
        assertTrue(kept.size < dabs.size / 5)
        assertTrue(kept.all { d -> Tiles.touchedBy(d, size).contains(Tiles.key(4, 0)) })
        // Every dab that touches the wanted tile is kept: the tile's pixels are the same as with the whole line.
        val touching = dabs.count { d -> Tiles.touchedBy(d, size).contains(Tiles.key(4, 0)) }
        assertEquals(touching, kept.size)
    }

    @Test fun aKeptDabFacesTheWayTheWholeLineWent() {
        val dabs = row(10f)
        val kept = LineTileClip.dabsFor(dabs, setOf(Tiles.key(6, 0)), size)
        assertTrue(kept.all { it.travelKnown && it.travelX == 1f && it.travelY == 0f })
        // A dab that already knew its direction keeps it.
        val known = dabs.map { it.copy(travelX = 0f, travelY = 1f, travelKnown = true) }
        assertTrue(LineTileClip.dabsFor(known, setOf(Tiles.key(6, 0)), size).all { it.travelY == 1f })
    }

    @Test fun onlyStampLinesAreClipped() {
        assertTrue(LineTileClip.clips(air))
        assertFalse(LineTileClip.clips(air.copy(engine = "watercolour")))
    }

    @Test fun theScratchIsTheAffectedTilesAndARingAsWideAsTheBiggestDab() {
        val reach = (0 until 30).flatMap { x -> (0 until 25).map { y -> Tiles.key(x, y) } }.toSet()   // 750 tiles
        val affected = (10 until 14).flatMap { x -> (10 until 14).map { y -> Tiles.key(x, y) } }.toSet()   // 16
        // 300 px: one tile of ring for the dab plus one of margin = an 8 x 8 block.
        assertEquals(64, LineTileClip.scratchTiles(reach, affected, air, size))
        assertEquals(750, LineTileClip.scratchTiles(reach, affected, air.copy(engine = "watercolour"), size))
        // Size curves widen it: up to 4x pressure size is 1200 px, three tiles of ring and one of margin.
        val big = air.copy(size = Param(300f, listOf(InputCurve(BrushInput.pressure, listOf(listOf(0f, 1f), listOf(1f, 4f))))))
        assertEquals(1200f, LineTileClip.maxDiameter(big), 0.01f)
        assertEquals(144, LineTileClip.scratchTiles(reach, affected, big, size))
    }

    @Test fun aRingOfNothingIsTheTilesThemselves() {
        val t = setOf(Tiles.key(-2, 3))
        assertEquals(t, LineTileClip.ring(t, 0))
        assertEquals(9, LineTileClip.ring(t, 1).size)
    }
}
