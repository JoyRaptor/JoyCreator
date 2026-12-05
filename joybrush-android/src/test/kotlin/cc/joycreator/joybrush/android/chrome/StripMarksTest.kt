package cc.joycreator.joybrush.android.chrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-JBRAND §K "Size button": a number by default, the wedge filling with size as a Look setting. */
class StripMarksTest {

    @Test fun sizeIsShownAsAWholeNumber() {
        assertEquals("1", StripMarks.sizeWords(0.4f))
        assertEquals("12", StripMarks.sizeWords(12.3f))
        assertEquals("256", StripMarks.sizeWords(256f))
        assertEquals("1.2k", StripMarks.sizeWords(1234f))
        assertEquals("2k", StripMarks.sizeWords(2000f))
    }

    @Test fun theWedgeFillsAsTheSizeGrows() {
        val small = StripMarks.wedgeFill(2f)
        val mid = StripMarks.wedgeFill(30f)
        val big = StripMarks.wedgeFill(256f)
        assertTrue(small < mid && mid < big)
        assertEquals(1f, big, 1e-6f)
        assertEquals(1f, StripMarks.wedgeFill(5000f), 1e-6f)
        assertTrue("never quite empty, so it still reads", StripMarks.wedgeFill(1f) > 0f)
    }
}
