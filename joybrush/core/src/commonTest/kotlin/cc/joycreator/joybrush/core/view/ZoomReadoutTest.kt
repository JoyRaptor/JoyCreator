package cc.joycreator.joybrush.core.view

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** JBX-07: the zoom readout text, and the way back to 100% that keeps the page where the eye is. */
class ZoomReadoutTest {

    @Test
    fun percentIsWholeNumbersAndSmallOnesKeepOneDecimal() {
        assertEquals("100%", ZoomReadout.text(1f))
        assertEquals("250%", ZoomReadout.text(2.5f))
        assertEquals("33%", ZoomReadout.text(0.33f))
        assertEquals("5%", ZoomReadout.text(0.05f))
        assertEquals("6400%", ZoomReadout.text(64f))
    }

    @Test
    fun nonsenseZoomReadsAsHundred() {
        assertEquals("100%", ZoomReadout.text(Float.NaN))
        assertEquals("100%", ZoomReadout.text(Float.POSITIVE_INFINITY))
    }

    @Test
    fun nearHundredCountsAsHundredSoTheBackButtonHides() {
        assertTrue(ZoomReadout.isHundred(1f))
        assertTrue(ZoomReadout.isHundred(1.004f))
        assertFalse(ZoomReadout.isHundred(1.02f))
        assertFalse(ZoomReadout.isHundred(0.5f))
    }

    @Test
    fun backToHundredKeepsTheDocumentPointUnderTheCentre() {
        val v = ViewTransform()
        v.zoom = 3f; v.panX = -200f; v.panY = 50f; v.rotation = 0.4f
        val before = v.screenToDoc(500f, 400f)
        v.setZoomAbout(500f, 400f, 1f)
        val after = v.screenToDoc(500f, 400f)
        assertEquals(1f, v.zoom)
        assertEquals(before.first, after.first, 1e-2f)
        assertEquals(before.second, after.second, 1e-2f)
        assertEquals(0.4f, v.rotation, 1e-6f) // the turn is left alone
    }

    @Test
    fun badZoomIsIgnored() {
        val v = ViewTransform(); v.zoom = 2f
        v.setZoomAbout(0f, 0f, Float.NaN)
        v.setZoomAbout(0f, 0f, -1f)
        assertEquals(2f, v.zoom)
    }
}
