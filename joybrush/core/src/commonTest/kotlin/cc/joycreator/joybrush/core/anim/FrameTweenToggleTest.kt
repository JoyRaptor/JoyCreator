package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TWEEN-LIVE piece 3: the frame menu's tween toggle is one change and never leaves a tween with no room. */
class FrameTweenToggleTest {
    private var serial = 0
    private fun ids() = "tween-toggle-${++serial}"

    /** A real two-frame region clip (A then B), A held [holdA] ticks; frames are named by position below. */
    private lateinit var a: String
    private lateinit var b: String
    private lateinit var clip: String
    private fun doc(holdA: Int, end: String = "loop"): JbDocument {
        serial = 0
        val base = JbDocument(id = "d", name = "D",
            boards = listOf(Board("root", "Root", BoardKind.CANVAS, RectPx(-100, -100, 200, 200))),
            layers = listOf(Layer("paint", "Paint", LayerKind.PAINT, cels = listOf(Cel("shared")))))
        var d = RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 8, 8), ::ids).doc
        val id = d.boards.single { it.kind == BoardKind.ANIMATION }.id
        clip = id
        d = RegionDocumentOps.addFrame(d, id, NewFrame.BLANK, ::ids).doc
        val frames = d.boards.single { it.id == id }.frames
        a = frames[0].id; b = frames[1].id
        d = RegionDocumentOps.setHold(d, id, a, holdA)
        return BoardDocumentOps.setEnd(d, id, end)
    }

    private fun frame(d: JbDocument, id: String) = d.boards.single { it.id == clip }.frames.first { it.id == id }

    @Test
    fun onAHeldFrameItOnlyTurnsTheTweenOn() {
        val r = FrameTweenToggle.toggle(doc(4), clip, a)
        assertTrue(frame(r.doc, a).tween)
        assertEquals(4, frame(r.doc, a).holdFrames)
        assertNull(FrameTweenToggle.notice(r))
    }

    @Test
    fun aOneTickFrameIsHeldForTwoInTheSameChange() {
        val r = FrameTweenToggle.toggle(doc(1), clip, a)
        assertTrue(frame(r.doc, a).tween)
        assertEquals(2, frame(r.doc, a).holdFrames)
        assertTrue(FrameTweenToggle.notice(r)!!.contains("2 ticks"))
    }

    @Test
    fun turningItOffKeepsTheHold() {
        val on = FrameTweenToggle.toggle(doc(5), clip, a).doc
        val off = FrameTweenToggle.toggle(on, clip, a)
        assertFalse(frame(off.doc, a).tween)
        assertEquals(5, frame(off.doc, a).holdFrames)
        assertFalse(off.turnedOn)
    }

    @Test
    fun theLastFrameOfAClipThatDoesNotLoopSaysWhyItWillNotSlide() {
        val r = FrameTweenToggle.toggle(doc(1, end = "hold"), clip, b)
        assertTrue(frame(r.doc, b).tween)
        assertTrue(FrameTweenToggle.notice(r)!!.contains("loops"))
        assertNull(FrameTweenToggle.notice(FrameTweenToggle.toggle(doc(1), clip, b).copy(heldLonger = false)))
    }

    @Test
    fun theTickBoxNamesTheSettingAndItsHoverLabelSaysWhatItDoes() {
        assertEquals("Tween to next frame", FrameTweenToggle.CAPTION)
        assertTrue(FrameTweenToggle.HOVER.startsWith(FrameTweenToggle.CAPTION + ":"))
    }
}
