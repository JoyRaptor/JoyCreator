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

    @Test fun theScratchIsTheAffectedTilesAndARingAsFarAsAKeptDabReaches() {
        val reach = (0 until 30).flatMap { x -> (0 until 25).map { y -> Tiles.key(x, y) } }.toSet()   // 750 tiles
        val affected = (10 until 14).flatMap { x -> (10 until 14).map { y -> Tiles.key(x, y) } }.toSet()   // 16
        // 300 px: 2.5 diameters is 750 px, three tiles, plus one = four tiles round the 4 x 4 block: 12 x 12.
        assertEquals(4, LineTileClip.ringRadius(air, size))
        assertEquals(144, LineTileClip.scratchTiles(reach, affected, air, size))
        assertEquals(750, LineTileClip.scratchTiles(reach, affected, air.copy(engine = "watercolour"), size))
        // Size curves widen it: up to 4x pressure size is 1200 px.
        val big = air.copy(size = Param(300f, listOf(InputCurve(BrushInput.pressure, listOf(listOf(0f, 1f), listOf(1f, 4f))))))
        assertEquals(1200f, LineTileClip.maxDiameter(big), 0.01f)
        assertEquals(13, LineTileClip.ringRadius(big, size))
    }

    private fun block(x0: Int, x1: Int, y0: Int, y1: Int) = (x0 until x1).flatMap { x -> (y0 until y1).map { y -> Tiles.key(x, y) } }.toSet()

    @Test fun aPageOfCrossingLinesIsDrawnInBatchesThatEachFit() {
        // The DRG-b case: a page of 17 x 12 tiles, with four page-wide washes standing on it. All at once is 816 unit tiles.
        val page = block(0, 17, 0, 12)
        val lines = List(4) { LineTileClip.Standing(page, air) }
        val room = 300L
        val batches = LineTileClip.batches(page, lines, room, size)!!
        assertTrue(batches.size > 1)
        assertEquals(page, batches.flatten().toSet())
        assertEquals(page.size, batches.sumOf { it.size })   // each tile once
        for (b in batches) {
            val ringSize = LineTileClip.ring(b, LineTileClip.ringRadius(air, size)).count { it in page }
            assertTrue("batch of ${b.size} needs ${4L * b.size + ringSize}", 4L * b.size + ringSize <= room)
        }
    }

    @Test fun batchesFollowTheRowsAndRefuseOnlyWhenOneTileCannotFit() {
        val page = block(0, 4, 0, 3)
        assertEquals(listOf(page.sortedWith(compareBy({ Tiles.ty(it) }, { Tiles.tx(it) })).toSet()),
            LineTileClip.batches(page, emptyList(), 100, size))
        assertEquals(emptyList<Set<Long>>(), LineTileClip.batches(emptySet(), emptyList(), 0, size))
        // A watercolour line is drawn whole each time: its whole reach is scratch, so a room smaller than that refuses.
        val wet = listOf(LineTileClip.Standing(page, air.copy(engine = "watercolour")))
        assertEquals(null, LineTileClip.batches(page, wet, 12, size))
        assertTrue(LineTileClip.batches(page, wet, 13, size)!!.isNotEmpty())
    }

    @Test fun aRingOfNothingIsTheTilesThemselves() {
        val t = setOf(Tiles.key(-2, 3))
        assertEquals(t, LineTileClip.ring(t, 0))
        assertEquals(9, LineTileClip.ring(t, 1).size)
    }
}
