package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFitTest {
    @Test fun aSmallPictureIsFittedWhereverItWasOpenedFrom() {
        assertTrue(PageFit.wanted(512, 512, 1080, 2220))
        assertTrue("wide and short", PageFit.wanted(1080, 600, 1080, 2220))
    }

    @Test fun aPageBiggerThanTheScreenIsFitted() {
        assertTrue(PageFit.wanted(4000, 3000, 1080, 2220))
        assertTrue(PageFit.wanted(1080, 2400, 1080, 2220))
    }

    @Test fun aPageTheScreensOwnSizeStaysPut() {
        assertFalse(PageFit.wanted(1080, 2220, 1080, 2220))
        assertFalse("a system bar's difference", PageFit.wanted(1080, 2125, 1080, 2220))
    }

    @Test fun aFittedPageIsFittedAgainWhenThePhoneTurnsUnlessThePersonMovedIt() {
        val held = PageFit.Held(0.24f, 54f, 745f)
        assertTrue(PageFit.again(held, 0.24f, 54f, 745f, 0f))
        assertFalse("zoomed in", PageFit.again(held, 0.5f, 54f, 745f, 0f))
        assertFalse("moved", PageFit.again(held, 0.24f, 60f, 745f, 0f))
        assertFalse("turned", PageFit.again(held, 0.24f, 54f, 745f, 10f))
        assertFalse("never fitted", PageFit.again(null, 1f, 0f, 0f, 0f))
    }

    @Test fun aPageBesideTheFirstIsPutInFrontAsItWouldOpenAlone() {
        val v = cc.joycreator.joybrush.core.view.ViewTransform()
        PageFit.goTo(v, 1280, 0, 1080, 2220, 1080, 2220)
        assertEquals(listOf(1f, -1280f, 0f), listOf(v.zoom, v.panX, v.panY))
        PageFit.goTo(v, 2560, 512, 2220, 1080, 1080, 2220)   // drawn with the phone on its side
        val (cx, cy) = v.docToScreen(2560f + 1110f, 512f + 540f)
        assertEquals(540f, cx, .5f); assertEquals(1110f, cy, .5f)
        assertTrue("all of it is seen", v.docToScreen(2560f, 512f).first >= 0f)
    }

    @Test fun nothingToFitBeforeTheScreenIsMeasured() {
        assertFalse(PageFit.wanted(512, 512, 0, 0))
        assertFalse(PageFit.wanted(0, 0, 1080, 2220))
    }
}
