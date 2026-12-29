package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.LiftedLines
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.LoopShapes
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** DAY-9: a tap picks the paint of one colour; how close counts can be changed after; + and - work with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ColourTapTest {
    private class Host : SelectionHost {
        val said = ArrayList<String>()
        override var paintClip: SelectionMask? = null
        /** A patch of colour in every hundred across, wider with the reach; bare below 900. */
        override fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<Pt>?, String?) -> Unit) {
            if (docY > 900) return done(null, null)
            val x = (docX.toInt() / 100) * 100.0; val r = Math.round(reach * 100).toDouble()
            done(listOf(Pt(x + 30 - r / 2, 10.0), Pt(x + 70 + r / 2, 10.0), Pt(x + 70 + r / 2, 60.0), Pt(x + 30 - r / 2, 60.0)), null)
        }
        override fun activeLines() = emptyList<SelectionHost.Line>()
        override fun visibleLines() = activeLines()
        override fun liftLines(ids: Set<LineAddress>): LiftedLines? = null
        override fun replaceLines(after: List<AddressedStroke>) = false
        override fun addLines(records: List<AddressedStroke>) = false
        override fun deleteLines(ids: Set<LineAddress>) = false
        override fun bakeLines(ids: Set<LineAddress>) = false
        override fun liftPixels(mask: SelectionMask, keepSource: Boolean): LiftedPixels = object : LiftedPixels {
            override fun setTransform(h: Homography) {}
            override fun commit() = true
            override fun clear() = false
            override fun fill(argb: Int) = false
            override fun release() {}
        }
        override fun dimRest(alpha: Float) {}
        override fun adjustColour(hueDeg: Float, saturation: Float, brightness: Float, done: Boolean) {}
        override fun penButtonTap(screenX: Float, screenY: Float) {}
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) { said += text }
        override fun invalidate() {}
    }

    private val host = Host()
    private val tool = SelectTool(host, 1f) { true }.apply { tapPicksColour = true }
    private fun loop() = (tool.selection as SelectionState.Pixels).loop
    private fun wide() = loop().maxOf { it.x } - loop().minOf { it.x }

    @Test fun theReachChangesWhatTheTapTook() {
        tool.tapFromBox(150f, 30f)
        assertTrue(tool.colourPicked)
        val before = wide()
        tool.reachFor(.4f)
        assertEquals(30.0, wide() - before, 1e-3)
        assertTrue(tool.colourPicked)
    }

    @Test fun plusAddsAndMinusCutsAndTheReachChangesOnlyTheLastTap() {
        tool.tapFromBox(150f, 30f)
        tool.addArmed = true
        tool.tapFromBox(450f, 30f)
        assertEquals(2, LoopShapes.contours(loop()).size)
        val left = loop().minOf { it.x }
        tool.reachFor(.4f)
        assertEquals(2, LoopShapes.contours(loop()).size)
        assertEquals("the first tap's piece is as it was", left, loop().minOf { it.x }, 1.0)
        tool.cutArmed = true
        assertFalse("one or the other", tool.addArmed)
        tool.tapFromBox(450f, 30f)
        assertEquals(1, LoopShapes.contours(loop()).size)
    }

    @Test fun aTapOnBarePaperLetsGoAndSaysSoOnlyWhenNothingWasPicked() {
        tool.tapFromBox(150f, 950f)
        assertEquals(1, host.said.size)
        tool.tapFromBox(150f, 30f)
        tool.addArmed = true; tool.tapFromBox(150f, 950f)
        assertTrue("a slip while adding keeps what is picked", tool.selection != null)
        tool.addArmed = false; tool.tapFromBox(150f, 950f)
        assertNull(tool.selection)
        assertEquals(1, host.said.size)
    }

    @Test fun aLoopByHandHasNoReach() {
        tool.selectAllPaint(0.0, 0.0, 10.0, 10.0)
        assertFalse(tool.colourPicked)
    }
}
