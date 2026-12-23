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

    /** 12-23: a large copy was silently not offered, so another app pasted the picture copied before it. */
    @Test fun aSelectionTooLargeToHandOverIsMadeSmallerNotLeftOut() {
        // 100 x 50 px of red in a 600 x 600 loop, and only 1,300 pixels allowed: its own box at a half
        val t = tile(); for (y in 100 until 150) for (x in 100 until 200) put(t, x, y, 255, 0, 0, 255)
        val clip = PaintClip(mapOf(Tiles.key(0, 0) to t), SelectionMask.rect(RectPx(0, 0, 600, 600)))
        assertEquals(RectPx(100, 100, 100, 50), clip.ink)
        val img = ImageIO.read(ByteArrayInputStream(PaintClipPicture.png(clip, most = 1300)!!))
        assertEquals(50, img.width); assertEquals(25, img.height)
        assertEquals(0xFFFF0000.toInt(), img.getRGB(0, 0)); assertEquals(0xFFFF0000.toInt(), img.getRGB(49, 24))
    }

    /** A paste looks first: is the same paint standing there, and would a mask or a clip hide it. */
    @Test fun aPasteLooksWhereItWouldLand() {
        val grey = tile(); for (y in 20 until 30) for (x in 246 until 256) put(grey, x, y, 9, 9, 9, 255)
        val clip = PaintClip(mapOf(Tiles.key(0, 0) to grey), SelectionMask.rect(RectPx(240, 10, 16, 40)))
        val moves = (0..2).map { cc.joycreator.joybrush.core.select.Homography.translate(16.0 * it, 16.0 * it) }
        assertEquals(1, PasteLook.step(clip, moves, 0) { k -> grey.takeIf { k == Tiles.key(0, 0) } }, "the original stands there")
        assertEquals(0, PasteLook.step(clip, moves, 1) { null }, "nothing stands anywhere")
        // the newest copy, one nudge on, is over the edge on the next tile
        val beyond = tile(); for (y in 36 until 46) for (x in 6 until 16) put(beyond, x, y, 9, 9, 9, 255)
        assertEquals(2, PasteLook.step(clip, moves, 1) { k -> if (k == Tiles.key(1, 0)) beyond else grey.takeIf { k == Tiles.key(0, 0) } }, "the newest counts")
        val veil = PasteLook.Veil("hidden") { k -> { p -> k == Tiles.key(1, 0) && p % Tiles.SIZE < 15 } }
        assertEquals("hidden", PasteLook.hidden(clip, moves[0], listOf(veil)))
        assertNull(PasteLook.hidden(clip, moves[1], listOf(veil)), "most of it shows there")
    }

    @Test fun nothingSelectedOffersNothing() {
        assertNull(PaintClipPicture.png(PaintClip(emptyMap(), SelectionMask.rect(RectPx(0, 0, 0, 0)))))
    }
}
