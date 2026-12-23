package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JB-TEXT (W1-P037): a TextLab picture becomes paint JoyBrush can paste, placed where the person is looking. */
class TextStampTest {

    private val S = Tiles.SIZE

    private fun fd(a: Int, b: Int): Int { val q = a / b; return if ((a % b != 0) && ((a < 0) != (b < 0))) q - 1 else q }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun rgbaAt(tiles: Map<Long, ByteArray>, x: Int, y: Int): List<Int> {
        val tx = fd(x, S); val ty = fd(y, S)
        val t = tiles[Tiles.key(tx, ty)] ?: return listOf(0, 0, 0, 0)
        val i = ((y - ty * S) * S + (x - tx * S)) * 4
        return (0 until 4).map { t[i + it].toInt() and 0xFF }
    }

    @Test fun opaquePixelsKeepTheirColourAndFullCover() {
        val px = intArrayOf(argb(255, 200, 10, 30), argb(255, 0, 0, 0), 0, argb(255, 1, 2, 3))
        val s = TextStamp.of(px, 2, 2, 10, 20)!!
        assertEquals(listOf(200, 10, 30, 255), rgbaAt(s.tiles, 10, 20))
        assertEquals(listOf(0, 0, 0, 255), rgbaAt(s.tiles, 11, 20))
        assertEquals(listOf(0, 0, 0, 0), rgbaAt(s.tiles, 10, 21))
        assertEquals(255, s.cover.coverage(10, 20))
        assertEquals(0, s.cover.coverage(10, 21))
        assertEquals(RectPx(10, 20, 2, 2), s.cover.bounds())
    }

    @Test fun seeThroughPixelsArePremultiplied() {
        // half see-through white: 128 alpha, colour 255 -> premultiplied 128
        val s = TextStamp.of(intArrayOf(argb(128, 255, 255, 255)), 1, 1, 0, 0)!!
        assertEquals(listOf(128, 128, 128, 128), rgbaAt(s.tiles, 0, 0))
        assertEquals(128, s.cover.coverage(0, 0))
    }

    @Test fun aPictureAcrossATileEdgeLandsInEveryTileItTouches() {
        val w = 4; val h = 4
        val px = IntArray(w * h) { argb(255, 9, 9, 9) }
        val s = TextStamp.of(px, w, h, S - 2, -2)!!
        assertEquals(setOf(Tiles.key(0, -1), Tiles.key(1, -1), Tiles.key(0, 0), Tiles.key(1, 0)), s.tiles.keys)
        assertEquals(listOf(9, 9, 9, 255), rgbaAt(s.tiles, S + 1, 1))
        assertEquals(listOf(9, 9, 9, 255), rgbaAt(s.tiles, S - 2, -2))
    }

    @Test fun aPictureWithNothingInItIsNoStamp() {
        assertNull(TextStamp.of(IntArray(9), 3, 3, 0, 0))
        assertNull(TextStamp.of(IntArray(0), 0, 0, 0, 0))
    }

    @Test fun aShortArrayIsNoStampRatherThanACrash() {
        assertNull(TextStamp.of(IntArray(3) { -1 }, 2, 2, 0, 0))
    }

    @Test fun thePictureIsCentredOnThePointAndSnappedToWholePixels() {
        assertEquals(Pair(90, 195), TextStamp.originCentredOn(100.0, 200.0, 20, 10))
        assertEquals(Pair(-11, -6), TextStamp.originCentredOn(-0.4, -0.6, 21, 11))
    }

    @Test fun theLetterSizeFollowsWhatIsOnScreenWithinLimits() {
        assertEquals(100.0, TextStamp.letterPx(1000.0), 1e-9)
        assertEquals(TextStamp.MIN_LETTER_PX, TextStamp.letterPx(10.0), 1e-9)
        assertEquals(TextStamp.MAX_LETTER_PX, TextStamp.letterPx(100_000.0), 1e-9)
        assertEquals(TextStamp.MIN_LETTER_PX, TextStamp.letterPx(Double.NaN), 1e-9)
    }

    @Test fun theWordsAreTidiedAndBlankWordsAreRefused() {
        assertEquals("Hello", TextStamp.words("  Hello \n"))
        assertNull(TextStamp.words("   "))
        assertEquals(5000, TextStamp.words("x".repeat(5000))!!.length, "nothing is cut without a word")
        assertEquals("one\ntwo", TextStamp.words("one\r\ntwo"))
        assertTrue(TextStamp.words("two\nlines")!!.contains('\n'))
    }
}
