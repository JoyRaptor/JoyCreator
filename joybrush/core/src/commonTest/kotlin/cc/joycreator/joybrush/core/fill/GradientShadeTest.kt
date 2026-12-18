package cc.joycreator.joybrush.core.fill

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** GOTO-a: the gradient fill's colour per pixel, and MaskPaint painting it. */
class GradientShadeTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val green = 0xFF00FF00.toInt()

    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test
    fun linearRunsFromTheFirstColourToTheLastAndClampsPastTheEnds() {
        val s = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 100.0, 0.0, GradientShade.even(listOf(red, blue)), dither = false)
        assertEquals(red, s.argbAt(-50, 7))
        assertEquals(blue, s.argbAt(300, 7))
        val mid = s.argbAt(49, 0)   // centre 49.5: just short of half way
        assertTrue(abs(r(mid) - 128) <= 2 && abs(b(mid) - 128) <= 2, "mid ${mid.toString(16)}")
        // perpendicular to the axis nothing changes
        assertEquals(s.argbAt(30, 0), s.argbAt(30, 999))
    }

    @Test
    fun radialIsTheSameAtTheSameDistanceFromTheCentre() {
        val s = GradientShade(GradientShade.Kind.RADIAL, 100.0, 100.0, 200.0, 100.0, GradientShade.even(listOf(red, blue)), dither = false)
        val centre = s.argbAt(99, 99)
        assertTrue(r(centre) >= 251 && b(centre) <= 4, "centre is colour 1: ${centre.toString(16)}")
        assertEquals(s.argbAt(149, 99), s.argbAt(99, 149))
        assertEquals(blue, s.argbAt(400, 400))
    }

    @Test
    fun threeStopsPassThroughTheMiddleColour() {
        val s = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 200.0, 0.0, GradientShade.even(listOf(red, green, blue)), dither = false)
        val mid = s.argbAt(99, 0)   // 99.5 / 200 just under the green stop
        assertTrue(g(mid) >= 250 && r(mid) <= 4 && b(mid) == 0, "mid ${mid.toString(16)}")
    }

    @Test
    fun ditherNeverMovesAChannelMoreThanOneLevelAndLeavesFlatRunsAlone() {
        val plain = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 1000.0, 0.0, GradientShade.even(listOf(0xFF102030.toInt(), 0xFF203040.toInt())), dither = false)
        val dith = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 1000.0, 0.0, GradientShade.even(listOf(0xFF102030.toInt(), 0xFF203040.toInt())))
        var differs = 0
        for (y in 0 until 4) for (x in 0 until 1000) {
            val a = plain.argbAt(x, y); val c = dith.argbAt(x, y)
            assertTrue(abs(r(a) - r(c)) <= 1 && abs(g(a) - g(c)) <= 1 && abs(b(a) - b(c)) <= 1)
            assertEquals(0xFF, c ushr 24)   // equal alphas: never dithered
            if (a != c) differs++
        }
        assertTrue(differs > 0, "the dither does something on a long gentle ramp")
    }

    @Test
    fun aZeroLengthAxisIsAllTheFirstColour() {
        val s = GradientShade(GradientShade.Kind.LINEAR, 5.0, 5.0, 5.0, 5.0, GradientShade.even(listOf(red, blue)))
        assertEquals(red, s.argbAt(0, 0)); assertEquals(red, s.argbAt(500, -3))
    }

    @Test
    fun oneColourIsRefusedInWords() {
        assertFailsWith<IllegalArgumentException> { GradientShade.even(listOf(red)) }
        assertFailsWith<IllegalArgumentException> { GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 1.0, 1.0, listOf(GradientShade.Stop(0f, red))) }
    }

    @Test
    fun maskPaintPaintsTheRampAcrossTilesAndAFlatShadeMatchesTheFlatColour() {
        val mask = SelectionMask.rect(RectPx(0, 0, 512, 16))   // two tiles wide
        val s = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 512.0, 0.0, GradientShade.even(listOf(red, blue)), dither = false)
        val out = MaskPaint.apply(emptyMap(), mask, red, 1f, MaskPaintMode.FILL, s)
        val left = out.getValue(Tiles.key(0, 0))!!
        val right = out.getValue(Tiles.key(1, 0))!!
        assertEquals(255, left[0].toInt() and 0xFF)          // x 0: red
        assertEquals(255, right[(255) * 4 + 2].toInt() and 0xFF)   // x 511: blue
        // the seam: x 255 and x 256 are neighbours on the ramp
        val a = left[255 * 4].toInt() and 0xFF
        val c = right[0].toInt() and 0xFF
        assertTrue(abs(a - c) <= 1, "seam $a vs $c")
        // a shade that is one colour everywhere paints byte for byte what the flat fill paints
        val flat = MaskPaint.apply(emptyMap(), mask, green, 0.7f, MaskPaintMode.FILL)
        val shaded = MaskPaint.apply(emptyMap(), mask, red, 0.7f, MaskPaintMode.FILL, PixelColour { _, _ -> green })
        assertEquals(flat.keys, shaded.keys)
        for (k in flat.keys) assertContentEquals(flat[k], shaded[k])
        val units = MaskPaint.units(mask, green, 0.7f)
        val unitsShaded = MaskPaint.units(mask, red, 0.7f, PixelColour { _, _ -> green })
        for (k in units.keys) assertContentEquals(units[k], unitsShaded[k])
    }

    @Test
    fun aStopWithNoAlphaFadesThePaintOut() {
        val mask = SelectionMask.rect(RectPx(0, 0, 256, 1))
        val s = GradientShade(GradientShade.Kind.LINEAR, 0.0, 0.0, 256.0, 0.0, GradientShade.even(listOf(red, 0x00FF0000)), dither = false)
        val tile = MaskPaint.apply(emptyMap(), mask, red, 1f, MaskPaintMode.FILL, s).getValue(Tiles.key(0, 0))!!
        assertEquals(255, tile[3].toInt() and 0xFF)
        assertTrue((tile[255 * 4 + 3].toInt() and 0xFF) <= 2)
        assertTrue((tile[128 * 4 + 3].toInt() and 0xFF) in 120..135)
    }
}
