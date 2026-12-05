package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L4 / JBX-15 §3b: the drawings list shows the part of the drawing the person last looked at, clipped to the board. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ThumbnailLastViewTest {
    private fun red() = ByteArray(TILE_SIZE * TILE_SIZE * 4).also {
        for (i in 0 until TILE_SIZE * TILE_SIZE) { it[i * 4] = -1; it[i * 4 + 3] = -1 }
    }

    /** A 2048 px page, white, with one red tile in the top-left corner. */
    private fun page(): JbContents {
        var id = 0
        val doc = DocOps.newDocument("doc", "Art", 2048, 2048) { "id${id++}" }
        val layer = doc.layers.single()
        val cel = layer.cels.single()
        val withTile = doc.copy(layers = listOf(layer.copy(cels = listOf(cel.copy(tiles = listOf("0_0"))))))
        return JbContents(withTile, mapOf(Triple(layer.id, cel.id, "0_0") to red()), emptyMap())
    }

    @Test fun thePictureIsTheLastViewWhenItHoldsPaint() {
        val thumb = DrawingLibrary.thumbnailOf(page(), RectPx(0, 0, 512, 512))
        assertNotNull(thumb)
        assertEquals("the last view, at its own size", 512, thumb!!.width)
        assertEquals(0xFFFF0000.toInt(), thumb.getPixel(100, 100))
        assertEquals("past the red tile it is paper", 0xFFFFFFFF.toInt(), thumb.getPixel(400, 400))
    }

    @Test fun aViewOfEmptyPaperShowsTheWholeBoardInstead() {
        val thumb = DrawingLibrary.thumbnailOf(page(), RectPx(1500, 1500, 400, 400))
        assertNotNull(thumb)
        assertEquals("the whole 2048 px board, scaled to the picture size", 768, thumb!!.width)
    }

    @Test fun noViewIsTheWholeBoardAsBefore() {
        assertEquals(768, DrawingLibrary.thumbnailOf(page())!!.width)
    }
}
