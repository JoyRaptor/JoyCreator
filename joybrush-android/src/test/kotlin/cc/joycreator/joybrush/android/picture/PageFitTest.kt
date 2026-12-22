package cc.joycreator.joybrush.android.picture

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

    @Test fun nothingToFitBeforeTheScreenIsMeasured() {
        assertFalse(PageFit.wanted(512, 512, 0, 0))
        assertFalse(PageFit.wanted(0, 0, 1080, 2220))
    }
}
