package cc.joycreator.joybrush.android.handoff

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a drawing lands decides whether its paper goes with it; a choice made by hand always wins. */
class StudioLandingPaperTest {
    @Test fun onNothingButBlackTheDrawingTakesItsPaper() {
        assertTrue(StudioPaper.onPaper(null, false))
    }

    @Test fun overAFilmItStaysSeeThrough() {
        assertFalse(StudioPaper.onPaper(null, true))
    }

    @Test fun aChoiceMadeByHandWinsEitherWay() {
        assertTrue(StudioPaper.onPaper("on", true))
        assertFalse(StudioPaper.onPaper("off", false))
    }
}
