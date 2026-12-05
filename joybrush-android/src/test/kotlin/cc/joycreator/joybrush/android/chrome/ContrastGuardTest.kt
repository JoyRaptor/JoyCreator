package cc.joycreator.joybrush.android.chrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-JBRAND "Done when": the guard proven with black, white, mid grey, yellow and two hues on the brush button. */
class ContrastGuardTest {

    private val strip = 0xFF0D0D10.toInt()       // the very dark strip
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val grey = 0xFF808080.toInt()
    private val yellow = 0xFFFFE600.toInt()
    private val blue = 0xFF1F3BFF.toInt()
    private val red = 0xFFE0242A.toInt()

    @Test fun iconInkIsWhiteOnDarkAndBlackOnLight() {
        assertEquals(ContrastGuard.WHITE, ContrastGuard.inkOn(black))
        assertEquals(ContrastGuard.BLACK, ContrastGuard.inkOn(white))
        assertEquals(ContrastGuard.BLACK, ContrastGuard.inkOn(yellow))
        assertEquals(ContrastGuard.WHITE, ContrastGuard.inkOn(blue))
    }

    @Test fun chosenInkAlwaysMeetsTheIconMinimum() {
        for (c in listOf(black, white, grey, yellow, blue, red)) {
            val ink = ContrastGuard.inkOn(c)
            assertTrue("ink on %08x".format(c), ContrastGuard.contrast(ink, c) >= ContrastGuard.ICON_MIN)
        }
    }

    @Test fun blackOnTheDarkStripGetsTheRingAndBrightColoursDoNot() {
        assertTrue(ContrastGuard.needsRing(black, strip))
        assertFalse(ContrastGuard.needsRing(white, strip))
        assertFalse(ContrastGuard.needsRing(yellow, strip))
        assertFalse(ContrastGuard.needsRing(grey, strip))
    }

    @Test fun greysFallBackToTheGradientAndHuesDoNot() {
        assertTrue(ContrastGuard.tooGreyToFill(black))
        assertTrue(ContrastGuard.tooGreyToFill(white))
        assertTrue(ContrastGuard.tooGreyToFill(grey))
        assertFalse(ContrastGuard.tooGreyToFill(yellow))
        assertFalse(ContrastGuard.tooGreyToFill(blue))
        assertFalse(ContrastGuard.tooGreyToFill(red))
    }
}
