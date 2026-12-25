package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaintExtentTest {
    private fun tile(vararg at: Pair<Int, Int>) = ByteArray(Tiles.SIZE * Tiles.SIZE * 4).also { t -> for ((x, y) in at) t[(y * Tiles.SIZE + x) * 4 + 3] = -1 }

    @Test fun theBoxIsThePaintsOwnEdgesNotItsTiles() {
        val tiles = mapOf(Tiles.key(0, 0) to tile(100 to 90), Tiles.key(1, 0) to tile(3 to 120), Tiles.key(1, 1) to tile(2 to 7))
        assertEquals(RectPx(100, 90, 256 + 3 - 100 + 1, 256 + 7 - 90 + 1), PaintExtent.of(tiles.keys, tiles::get))
    }

    @Test fun emptyTilesRoundItDoNotCount() {
        val tiles = mapOf(Tiles.key(-1, 0) to tile(), Tiles.key(0, 0) to tile(10 to 20, 30 to 40), Tiles.key(0, 1) to tile())
        assertEquals(RectPx(10, 20, 21, 21), PaintExtent.of(tiles.keys + Tiles.key(5, 5), tiles::get))
        assertNull(PaintExtent.of(listOf(Tiles.key(0, 1)), tiles::get))
    }

    @Test fun aBigPictureIsReadAtItsRimOnly() {
        val full = ByteArray(Tiles.SIZE * Tiles.SIZE * 4) { -1 }
        val keys = (0 until 12).flatMap { x -> (0 until 10).map { y -> Tiles.key(x, y) } }
        var reads = 0
        assertEquals(RectPx(0, 0, 12 * 256, 10 * 256), PaintExtent.of(keys) { reads++; full })
        assertEquals(12 * 2 + 8 * 2, reads)
    }

    @Test fun aTapLandsOnWhatIsSeenFromTheTopDown() {
        val stack = LayerStack(listOf(LayerState(id = "back", name = "back"), LayerState(id = "locked", name = "locked", locked = true), LayerState(id = "off", name = "off", visible = false),
            LayerState(id = "clear", name = "clear", opacity = 0f), LayerState(id = "top", name = "top")), "back")
        assertEquals(listOf("top", "back"), PaintExtent.tappable(stack))
    }

    @Test fun aPhotosOwnPageIsKnown() {
        assertTrue(PaintExtent.coversPage(RectPx(0, 0, 1000, 760), 1000, 800))
        assertFalse(PaintExtent.coversPage(RectPx(0, 0, 1000, 500), 1000, 800))
    }
}
