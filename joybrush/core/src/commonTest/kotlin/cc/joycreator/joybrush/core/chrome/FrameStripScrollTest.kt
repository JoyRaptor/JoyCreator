package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A strip longer than its board must still bring the + and the current frame on screen. */
class FrameStripScrollTest {
    private val width = 370f
    private val d = 1f
    private val shown = width * FrameStripScroll.FADE

    private fun addRight(frames: Int, scroll: Float) = (8 + frames * 44 + 26) * d - scroll

    @Test fun theFurthestScrollShowsThePlusClearOfTheFade() {
        for (frames in 7..40) assertTrue(addRight(frames, FrameStripScroll.max(frames.toLong(), width, d)) <= shown, "$frames")
    }

    @Test fun aShortStripDoesNotScroll() {
        assertEquals(0f, FrameStripScroll.max(3, width, d))
        assertEquals(0f, FrameStripScroll.follow(0f, listOf(1, 1, 1), 2, width, d))
    }

    @Test fun aNewLastFrameBringsThePlusWithIt() {
        var scroll = 0f
        for (frames in 1..12) {
            scroll = FrameStripScroll.follow(scroll, List(frames) { 1 }, frames - 1, width, d)
            assertTrue(addRight(frames, scroll) <= shown + 0.01f, "$frames frames, scroll $scroll")
            assertTrue((8 + (frames - 1) * 44) * d - scroll >= 0f, "frame $frames starts on screen")
        }
    }

    @Test fun goingBackToTheFirstFrameScrollsBackAndAFrameAlreadyShownMovesNothing() {
        val holds = List(12) { 1 }
        val end = FrameStripScroll.max(12, width, d)
        assertEquals(0f, FrameStripScroll.follow(end, holds, 0, width, d))
        assertEquals(end, FrameStripScroll.follow(end, holds, 9, width, d))
    }
}
