package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** SEL-f: copied paint becomes a picture other apps can paste, the size of the selection, with true colours and clear edges. */
class PaintClipPictureTest {
    private fun tile() = ByteArray(Tiles.SIZE * Tiles.SIZE * 4)
    private fun put(t: ByteArray, x: Int, y: Int, r: Int, g: Int, b: Int, a: Int) {
        val i = (y * Tiles.SIZE + x) * 4
        t[i] = r.toByte(); t[i + 1] = g.toByte(); t[i + 2] = b.toByte(); t[i + 3] = a.toByte()
    }

    @Test fun theSelectionBoxBecomesAPictureWithStraightColoursAndClearAroundTheShape() {
        // Tile (1, 0): pixel (260, 5) is half-covered red, stored premultiplied (128, 0, 0, 128).
        val t = tile(); put(t, 4, 5, 128, 0, 0, 128); put(t, 5, 5, 0, 0, 255, 255)
        val clip = PaintClip(mapOf(Tiles.key(1, 0) to t), SelectionMask.rect(RectPx(258, 4, 6, 3)))
        val png = PaintClipPicture.png(clip)!!
        val img = ImageIO.read(ByteArrayInputStream(png))
        assertEquals(6, img.width); assertEquals(3, img.height)
        assertEquals(0x80FF0000.toInt(), img.getRGB(2, 1), "premultiplied half red comes out as straight red at half")
        assertEquals(0xFF0000FF.toInt(), img.getRGB(3, 1))
        assertEquals(0, img.getRGB(0, 0), "no paint there: clear")
    }

    @Test fun paintAcrossTwoTilesLandsInOnePicture() {
        val a = tile(); put(a, 255, 0, 0, 255, 0, 255)
        val b = tile(); put(b, 0, 0, 255, 255, 0, 255)
        val out = PaintClipPicture.straight(mapOf(Tiles.key(0, 0) to a, Tiles.key(1, 0) to b), 255, 0, 2, 1)
        assertEquals(listOf(0, 255, 0, 255, 255, 255, 0, 255), out.map { it.toInt() and 0xFF })
    }

    @Test fun nothingSelectedOffersNothing() {
        assertNull(PaintClipPicture.png(PaintClip(emptyMap(), SelectionMask.rect(RectPx(0, 0, 0, 0)))))
    }
}
