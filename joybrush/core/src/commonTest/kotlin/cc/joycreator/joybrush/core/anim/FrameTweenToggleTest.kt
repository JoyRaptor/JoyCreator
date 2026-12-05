package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TWEEN-LIVE piece 3: the frame menu's tween toggle is one change and never leaves a tween with no room. */
class FrameTweenToggleTest {
    private fun doc(holdA: Int, end: String = "loop") = JbDocument(id = "d", name = "D", boards = listOf(Board(
        id = "clip", name = "Clip", kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 8, 8), end = end,
        frames = listOf(Frame("A", holdFrames = holdA), Frame("B")), currentFrameId = "A")), layers = emptyList())

    private fun frame(d: JbDocument, id: String) = d.boards.single().frames.first { it.id == id }

    @Test
    fun onAHeldFrameItOnlyTurnsTheTweenOn() {
        val r = FrameTweenToggle.toggle(doc(4), "clip", "A")
        assertTrue(frame(r.doc, "A").tween)
        assertEquals(4, frame(r.doc, "A").holdFrames)
        assertNull(FrameTweenToggle.notice(r))
    }

    @Test
    fun aOneTickFrameIsHeldForTwoInTheSameChange() {
        val r = FrameTweenToggle.toggle(doc(1), "clip", "A")
        assertTrue(frame(r.doc, "A").tween)
        assertEquals(2, frame(r.doc, "A").holdFrames)
        assertTrue(FrameTweenToggle.notice(r)!!.contains("2 ticks"))
    }

    @Test
    fun turningItOffKeepsTheHold() {
        val on = FrameTweenToggle.toggle(doc(5), "clip", "A").doc
        val off = FrameTweenToggle.toggle(on, "clip", "A")
        assertFalse(frame(off.doc, "A").tween)
        assertEquals(5, frame(off.doc, "A").holdFrames)
        assertFalse(off.turnedOn)
    }

    @Test
    fun theLastFrameOfAClipThatDoesNotLoopSaysWhyItWillNotSlide() {
        val r = FrameTweenToggle.toggle(doc(1, end = "hold"), "clip", "B")
        assertTrue(frame(r.doc, "B").tween)
        assertTrue(FrameTweenToggle.notice(r)!!.contains("loops"))
        assertNull(FrameTweenToggle.notice(FrameTweenToggle.toggle(doc(1), "clip", "B").copy(heldLonger = false)))
    }

    @Test
    fun theMenuSaysWhatATapWillDo() {
        assertEquals("Tween to next frame", FrameTweenToggle.label(false))
        assertEquals("Stop the tween", FrameTweenToggle.label(true))
    }
}
