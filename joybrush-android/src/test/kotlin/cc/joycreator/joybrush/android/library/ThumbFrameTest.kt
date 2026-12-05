package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * L4 / JBX-15, brief JOY_FOLDER_FOR_JOYBRUSH §0 3b: the Library picture is the last view the person was looking at,
 * clipped to the board; the whole board when that view is mostly empty paper, off the board, or already nearly all of it.
 */
class ThumbFrameTest {
    private val board = RectPx(0, 0, 2048, 2048)
    private val inked = { _: RectPx -> 0.5f }
    private val blank = { _: RectPx -> 0f }

    @Test fun noViewKnownIsTheWholeBoard() {
        assertEquals(board, ThumbFrame.pick(board, null, inked))
    }

    @Test fun aZoomedInViewWithPaintIsWhatThePictureShows() {
        assertEquals(RectPx(100, 200, 500, 400), ThumbFrame.pick(board, RectPx(100, 200, 500, 400), inked))
    }

    @Test fun theViewIsClippedToTheBoard() {
        assertEquals(RectPx(0, 0, 300, 300), ThumbFrame.pick(board, RectPx(-200, -100, 500, 400), inked))
    }

    @Test fun aViewOfEmptyPaperFallsBackToTheWholeBoard() {
        assertEquals(board, ThumbFrame.pick(board, RectPx(100, 200, 500, 400), blank))
    }

    @Test fun aViewOffTheBoardFallsBackToTheWholeBoard() {
        assertEquals(board, ThumbFrame.pick(board, RectPx(5000, 5000, 300, 300), inked))
    }

    @Test fun aViewShowingNearlyAllTheBoardIsTheWholeBoard() {
        // Zoomed out with the board in the middle: the view is bigger than the board, so the picture is the board.
        assertEquals(board, ThumbFrame.pick(board, RectPx(-400, -900, 2848, 3848), inked))
    }

    @Test fun aTinyViewGrowsToAReadableSquareInsideTheBoard() {
        val r = ThumbFrame.pick(board, RectPx(2040, 10, 4, 4), inked)
        assertEquals(ThumbFrame.MIN_SIDE, r.w)
        assertEquals(ThumbFrame.MIN_SIDE, r.h)
        assertEquals(2048 - ThumbFrame.MIN_SIDE, r.x)
        assertEquals(0, r.y)
    }

    @Test fun theScreenCornersBecomeTheShownRectInDrawingPixels() {
        val v = ViewTransform().apply { zoom = 2f; panX = -200f; panY = -400f }
        // Screen 0..1080 x 0..2220 at zoom 2 shows drawing x 100..640, y 200..1310.
        assertEquals(RectPx(100, 200, 540, 1110), ThumbFrame.shownRect(v, 1080, 2220))
        assertNull("a canvas with no size yet shows nothing", ThumbFrame.shownRect(v, 0, 2220))
    }
}
