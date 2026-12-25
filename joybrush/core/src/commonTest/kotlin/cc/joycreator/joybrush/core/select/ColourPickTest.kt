package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColourPickTest {
    private fun layer(colour: (Int, Int) -> Int): (Long) -> ByteArray? = { key ->
        val s = Tiles.SIZE
        ByteArray(s * s * 4).also { t ->
            for (y in 0 until s) for (x in 0 until s) {
                val c = colour(Tiles.tx(key) * s + x, Tiles.ty(key) * s + y); val i = (y * s + x) * 4
                t[i] = (c shr 16).toByte(); t[i + 1] = (c shr 8).toByte(); t[i + 2] = c.toByte(); t[i + 3] = (c ushr 24).toByte()
            }
        }
    }
    private val area = RectPx(-100, -100, 800, 800)
    private val sky = 0xFF60A0F0.toInt(); private val skyLow = 0xFF80B8F0.toInt(); private val wall = 0xFFB04020.toInt()
    /** Sky, paler lower down, with a red house and its window of sky; bare round it. */
    private val photo = layer { x, y ->
        when {
            x < 0 || y < 0 || x >= 600 || y >= 600 -> 0
            x in 200 until 400 && y in 200 until 500 && !(x in 280 until 320 && y in 280 until 320) -> wall
            y >= 550 -> skyLow
            else -> sky
        }
    }
    private fun mask(x: Float, y: Float, reach: Float = ColourPick.REACH, most: Long = ColourPick.MOST_PIXELS) =
        SelectionMask.polygon(assertNotNull(ColourPick.loop(area, x, y, reach, most, photo)))

    @Test fun aTapTakesTheColourRoundItAndNothingElse() {
        val m = mask(50f, 50f)
        assertTrue(m.coverage(10, 10) > 127 && m.coverage(590, 300) > 127)
        assertTrue(m.coverage(210, 300) < 128, "not the house")
        assertTrue(m.coverage(300, 300) < 128, "nor the sky in its window, which does not join up")
        val house = mask(250f, 250f)
        assertTrue(house.coverage(250, 450) > 127 && house.coverage(300, 300) < 128 && house.coverage(100, 100) == 0)
    }

    @Test fun aLongerReachTakesMoreOfTheSky() {
        assertTrue(mask(50f, 50f, 0.02f).coverage(100, 580) < 128)
        assertTrue(mask(50f, 50f, 0.2f).coverage(100, 580) > 127)
    }

    @Test fun nothingPaintedOrOffTheLayerPicksNothing() {
        assertNull(ColourPick.loop(area, -50f, -50f, .1f, read = photo))
        assertNull(ColourPick.loop(area, 5000f, 0f, .1f, read = photo))
    }

    @Test fun aLargeLayerIsLookedAtMoreCoarselyInTheSamePlace() {
        assertEquals(4, ColourPick.stepFor(area, 40_000L))
        val m = mask(250f, 250f, most = 40_000L)
        assertTrue(m.coverage(210, 210) > 127 && m.coverage(390, 490) > 127 && m.coverage(180, 300) == 0 && m.coverage(300, 300) < 128)
    }

    @Test fun aGrainyPhotoStaysAnOutlineThePhoneCanDraw() {
        // one sky pixel in five is a dark speck
        val grain = layer { x, y -> if ((x * 7 + y * 3) % 5 == 0 && (x / 9 + y / 7) % 3 != 0) wall else sky }
        val loop = assertNotNull(ColourPick.loop(RectPx(0, 0, 512, 512), 2f, 2f, .1f, read = grain))
        assertTrue(loop.size <= ColourPick.MOST_POINTS, "${loop.size}")
    }
}
