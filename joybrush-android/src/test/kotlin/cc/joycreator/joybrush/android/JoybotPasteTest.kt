package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JoybotPasteTest {

    @Test fun smallPictureKeepsItsSizeAndIsCentred() {
        val p = JoybotPaste.place(100, 50, 1000, 800, null)
        assertEquals(JoybotPaste.Placement(450, 375, 100, 50), p)
    }

    @Test fun bigPictureShrinksToFitTheBoxWithoutStretching() {
        val p = JoybotPaste.place(2000, 1000, 4000, 4000, RectPx(100, 100, 400, 400))
        assertEquals(400, p.w); assertEquals(200, p.h)
        assertEquals(100, p.x); assertEquals(200, p.y)
    }

    @Test fun neverLargerThanPasteCanTake() {
        val p = JoybotPaste.place(8000, 8000, 10000, 10000, null)
        assertTrue(p.w <= JoybotPaste.maxSide && p.h <= JoybotPaste.maxSide)
        val tilesW = (p.w + Tiles.SIZE - 1) / Tiles.SIZE + 1
        assertTrue(tilesW * tilesW <= cc.joycreator.joybrush.core.select.PaintFloat.MAX_DESTINATION_TILES)
    }

    @Test fun tilesArePremultipliedAndSkipClearPixels() {
        // 2x1: half-transparent pure red, then fully clear
        val px = intArrayOf((128 shl 24) or 0xFF0000, 0x00FFFFFF)
        val t = JoybotPaste.tiles(px, 2, 1, 3, 4)
        assertEquals(1, t.size)
        val tile = t.getValue(Tiles.key(0, 0))
        val i = (4 * Tiles.SIZE + 3) * 4
        assertEquals(128, tile[i].toInt() and 0xFF)
        assertEquals(0, tile[i + 1].toInt() and 0xFF)
        assertEquals(128, tile[i + 3].toInt() and 0xFF)
        assertEquals(0, tile[i + 7].toInt() and 0xFF) // the clear pixel stays empty
    }

    @Test fun pixelsCrossingATileEdgeLandInBothTiles() {
        val px = IntArray(4) { 0xFF00FF00.toInt() }
        val t = JoybotPaste.tiles(px, 4, 1, Tiles.SIZE - 2, 0)
        assertEquals(setOf(Tiles.key(0, 0), Tiles.key(1, 0)), t.keys)
    }

    @Test fun allClearPictureGivesNoClip() {
        assertNull(JoybotPaste.clip(IntArray(4), 2, 2, JoybotPaste.Placement(0, 0, 2, 2)))
    }

    @Test fun clipIsCoveredByItsRectangle() {
        val px = IntArray(6) { 0xFF123456.toInt() }
        val c = JoybotPaste.clip(px, 3, 2, JoybotPaste.Placement(10, 20, 3, 2))!!
        assertEquals(RectPx(10, 20, 3, 2), c.cover.bounds())
    }
}
