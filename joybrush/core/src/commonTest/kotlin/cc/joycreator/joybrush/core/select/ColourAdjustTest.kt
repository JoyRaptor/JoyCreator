package cc.joycreator.joybrush.core.select

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GOTO-b: contrast, levels and temperature beside the old hue / saturation / brightness. */
class ColourAdjustTest {
    private fun r(c: Int) = (c ushr 16) and 255
    private fun g(c: Int) = (c ushr 8) and 255
    private fun b(c: Int) = c and 255

    @Test fun hueSaturationBrightnessAloneIsTheOldShiftByteForByte() {
        val tile = ByteArray(256 * 4) { (it * 37 % 251).toByte() }.also { t -> for (i in 3 until t.size step 4) t[i] = (200 + i % 55).toByte() }
        for (i in 0 until tile.size step 4) for (c in 0..2) tile[i + c] = minOf(tile[i + c].toInt() and 255, tile[i + 3].toInt() and 255).toByte()
        val old = SelectionColour.shiftTiles(mapOf(1L to tile), 40f, 1.3f, 0.8f).getValue(1L)
        val now = ColourAdjust(40f, 1.3f, 0.8f).tiles(mapOf(1L to tile)).getValue(1L)
        assertContentEquals(old, now)
    }

    @Test fun neutralChangesNothing() {
        assertTrue(ColourAdjust().isNeutral)
        assertEquals(0x123456, ColourAdjust().rgb(0x123456))
        val t = ByteArray(16) { 9 }
        val out = ColourAdjust().tiles(mapOf(5L to t)).getValue(5L)
        assertContentEquals(t, out); assertTrue(out !== t)
    }

    @Test fun contrastPushesLightsUpAndDarksDown() {
        val more = ColourAdjust(contrast = 1.5f)
        assertTrue(r(more.rgb(0xC0C0C0)) > 0xC0)
        assertTrue(r(more.rgb(0x404040)) < 0x40)
        assertEquals(128, r(more.rgb(0x808080)), "middle grey stays, near enough")
        val flat = ColourAdjust(contrast = 0f)
        assertEquals(128, r(flat.rgb(0x000000)))
    }

    @Test fun levelsMakeTheirPointsBlackAndWhite() {
        val lv = ColourAdjust(black = 0.2f, white = 0.8f)
        assertEquals(0, r(lv.rgb(0x333333)))     // 0.2 and below: black
        assertEquals(255, r(lv.rgb(0xCCCCCC)))   // 0.8 and above: white
        val lighter = ColourAdjust(gamma = 2f)
        assertTrue(r(lighter.rgb(0x404040)) > 0x60, "midtones lift with gamma above 1")
        assertEquals(0, r(lighter.rgb(0)))
        assertEquals(255, r(lighter.rgb(0xFFFFFF)))
    }

    @Test fun warmthRaisesRedAndLowersBlueTintMovesGreen() {
        val warm = ColourAdjust(temperature = 1f).rgb(0x808080)
        assertTrue(r(warm) > 140 && b(warm) < 116 && g(warm) == 128, warm.toString(16))
        val cool = ColourAdjust(temperature = -1f).rgb(0x808080)
        assertTrue(r(cool) < 116 && b(cool) > 140)
        val magenta = ColourAdjust(tint = -1f).rgb(0x808080)
        assertTrue(g(magenta) < 116 && r(magenta) == 128)
    }

    @Test fun alphaIsKeptAndClearPixelsStayClear() {
        val a = ColourAdjust(contrast = 2f, temperature = 0.5f)
        assertEquals(0x7F, a.argb(0x7F336699) ushr 24)
        val tile = byteArrayOf(0, 0, 0, 0, 50, 40, 30, 100)
        val out = a.tiles(mapOf(0L to tile)).getValue(0L)
        assertContentEquals(byteArrayOf(0, 0, 0, 0), out.copyOfRange(0, 4))
        assertEquals(100, out[7].toInt() and 255)
        for (c in 4..6) assertTrue((out[c].toInt() and 255) <= 100, "premultiplied stays under its alpha")
    }

    @Test fun theVectorRoundTrips() {
        val a = ColourAdjust(10f, 0.5f, 1.2f, 1.4f, -0.3f, 0.2f, 0.05f, 0.9f, 1.3f)
        assertEquals(a, ColourAdjust.of(a.vector()))
        assertEquals(ColourAdjust(10f, 0.5f, 1.2f), ColourAdjust.of(floatArrayOf(10f, 0.5f, 1.2f)))
    }
}
