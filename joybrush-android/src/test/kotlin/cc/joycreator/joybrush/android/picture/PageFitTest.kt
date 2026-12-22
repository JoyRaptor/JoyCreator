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

    @Test fun nothingToFitBeforeTheScreenIsMeasured() {
        assertFalse(PageFit.wanted(512, 512, 0, 0))
        assertFalse(PageFit.wanted(0, 0, 1080, 2220))
    }
}
