package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.*
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.*
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEL-c (H4, JB-5.20e D12): with a paint selection on the canvas and a brush in the hand, a pen that lands inside the
 * selection paints only inside it, and the selection is still there afterwards to move or paint in again. The pixels
 * themselves are clipped on the GL thread (jb_commit's u_select) and proven by the phone bench; these are the decisions
 * around it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaintClipTest {
    private val square = SelectionMask.rect(RectPx(0, 0, 40, 40))

    @Test fun aPenLandingInsideTheSelectionPaintsOnlyInsideIt() {
        val inside = PaintClipRule.forStroke(square, 10f, 10f, realisticPaint = false)
        assertTrue("inside the selection the stroke is kept inside it", inside is PaintClipRule.Choice.Inside)
        assertSame(square, (inside as PaintClipRule.Choice.Inside).mask)
    }

    @Test fun aPenLandingOutsidePaintsAsUsual() {
        assertSame(PaintClipRule.Choice.Free, PaintClipRule.forStroke(square, 100f, 100f, realisticPaint = false))
        assertSame(PaintClipRule.Choice.Free, PaintClipRule.forStroke(null, 10f, 10f, realisticPaint = false))
        assertSame(PaintClipRule.Choice.Free, PaintClipRule.forStroke(SelectionMask.EMPTY, 10f, 10f, realisticPaint = false))
    }

    // SEL-i: realistic paint keeps to the selection too (its passes clip their own tile writes: MediaClipProbe on the phone).
    @Test fun realisticPaintInsideStaysInside() {
        val choice = PaintClipRule.forStroke(square, 10f, 10f, realisticPaint = true)
        assertTrue(choice is PaintClipRule.Choice.Inside)
        assertSame(square, (choice as PaintClipRule.Choice.Inside).mask)
        assertSame("outside, realistic paint is free as ever", PaintClipRule.Choice.Free,
            PaintClipRule.forStroke(square, 100f, 100f, realisticPaint = true))
    }

    @Test fun theHostHandsThePaintSelectionToTheCanvas() {
        val rig = Rig()
        rig.host.paintClip = square
        assertSame("the canvas reads the clip at pen-down", square, rig.canvas.clip)
        rig.host.paintClip = null
        assertNull(rig.canvas.clip)
    }

    private class Pixels : LiftedPixels {
        var releases = 0
        override fun setTransform(h: Homography) {}
        override fun commit() = true
        override fun clear() = false
        override fun fill(argb: Int) = false
        override fun release() { releases++ }
    }
    private class Host : SelectionHost {
        override var paintClip: SelectionMask? = null
        val lifts = ArrayList<Pixels>()
        override fun activeLines() = emptyList<SelectionHost.Line>()
        override fun visibleLines() = activeLines()
        override fun liftLines(ids: Set<LineAddress>): LiftedLines? = null
        override fun replaceLines(after: List<AddressedStroke>) = false
        override fun addLines(records: List<AddressedStroke>) = false
        override fun deleteLines(ids: Set<LineAddress>) = false
        override fun bakeLines(ids: Set<LineAddress>) = false
        override fun liftPixels(mask: SelectionMask, keepSource: Boolean): LiftedPixels = Pixels().also { lifts += it }
        override fun dimRest(alpha: Float) {}
        override fun adjustColour(hueDeg: Float, saturation: Float, brightness: Float, done: Boolean) {}
        override fun penButtonTap(screenX: Float, screenY: Float) {}
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) {}
        override fun invalidate() {}
    }

    @Test fun afterAStrokeTheSelectionPicksUpThePaintAgainAndStays() {
        val host = Host()
        val tool = SelectTool(host, 1f) { true }
        tool.state.loop(listOf(Pt(0.0, 0.0), Pt(40.0, 0.0), Pt(40.0, 40.0), Pt(0.0, 40.0)),
            emptyList(), emptyList(), SelectionState.Reading(), adding = false)
        tool.reread(SelectionState.Reading(take = SelectionState.Take.PIXELS))
        val selection = tool.selection
        assertTrue(selection is SelectionState.Pixels)
        assertEquals(1, host.lifts.size)
        val clip = host.paintClip
        assertNotNull(clip)

        tool.reliftPaint()   // a brush stroke ended: the old lift read the paint before it

        assertEquals("the paint is picked up again as it is now", 2, host.lifts.size)
        assertEquals("the old lift is let go", 1, host.lifts[0].releases)
        assertSame("the selection stays", selection, tool.selection)
        assertNotNull("and keeps clipping the brush", host.paintClip)
    }

    @Test fun aStrokePaintsTheLayerNotTheLiftsStandIns() {
        val host = Host()
        val tool = SelectTool(host, 1f) { true }
        tool.state.loop(listOf(Pt(0.0, 0.0), Pt(40.0, 0.0), Pt(40.0, 40.0), Pt(0.0, 40.0)),
            emptyList(), emptyList(), SelectionState.Reading(), adding = false)
        tool.reread(SelectionState.Reading(take = SelectionState.Take.PIXELS))
        val selection = tool.selection

        tool.putDownPaint()   // a brush stroke is starting (Note 9 run 114: a stroke on the stand-ins was thrown away)

        assertEquals("the lifted paint is put down before the stroke", 1, host.lifts[0].releases)
        assertSame(selection, tool.selection)
        assertNotNull("the stroke is still kept inside", host.paintClip)
        tool.reliftPaint()
        assertEquals("picked up again after it", 2, host.lifts.size)
        assertEquals("the old lift is let go once only", 1, host.lifts[0].releases)
        assertTrue(tool.canTransform)
    }

    @Test fun withNoPaintSelectionAStrokeLiftsNothing() {
        val host = Host()
        val tool = SelectTool(host, 1f) { true }
        tool.reliftPaint()
        assertEquals(0, host.lifts.size)
        assertNull(host.paintClip)
    }
}
