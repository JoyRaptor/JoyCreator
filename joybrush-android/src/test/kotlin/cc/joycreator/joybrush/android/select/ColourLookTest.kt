package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.LiftedLines
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.select.Homography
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

/** DAY-13: a tap by colour that is answered later. Only the newest tap's answer counts, and only while it is still wanted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ColourLookTest {
    private class Host : SelectionHost {
        val said = ArrayList<String>()
        /** The taps not answered yet: where, and how to answer. */
        val asked = ArrayList<Pair<Float, (List<Pt>?, String?) -> Unit>>()
        override var paintClip: SelectionMask? = null
        override fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<Pt>?, String?) -> Unit) { asked += docX to done }
        fun answer(i: Int) {
            val (x, done) = asked[i]
            done(listOf(Pt(x - 9.0, 1.0), Pt(x + 9.0, 1.0), Pt(x + 9.0, 50.0), Pt(x - 9.0, 50.0)), null)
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
    private val seen = ArrayList<Boolean>()
    private val tool = SelectTool(host, 1f) { true }.apply {
        tapPicksColour = true
        listener = object : SelectTool.Listener {
            override fun selectionChanged() {}
            override fun overlayChanged() {}
            override fun lookingChanged() { seen += lookingAtColour }
        }
    }
    private fun left() = (tool.selection as SelectionState.Pixels).loop.minOf { it.x }

    @Test fun itSaysThatItLooksUntilTheAnswerComes() {
        tool.tapFromBox(100f, 30f)
        assertTrue(tool.lookingAtColour)
        host.answer(0)
        assertFalse(tool.lookingAtColour)
        assertEquals(listOf(true, false), seen)
        assertEquals(91.0, left(), 1e-6)
    }

    @Test fun aSecondTapBeforeTheAnswerIsTheOneThatCounts() {
        tool.tapFromBox(100f, 30f)
        tool.tapFromBox(300f, 30f)
        host.answer(0)
        assertNull("the first tap was given up", tool.selection)
        assertTrue("the second is still looked for", tool.lookingAtColour)
        host.answer(1)
        assertEquals(291.0, left(), 1e-6)
        assertEquals("one sign for both", listOf(true, false), seen)
    }

    @Test fun anAnswerThatCameToNothingChangesNothingAndSaysNothing() {
        tool.tapFromBox(100f, 30f)
        host.answer(0)
        val had = tool.selection
        tool.tapFromBox(300f, 30f)
        host.asked[1].second(null, SelectionHost.DROPPED)
        assertFalse(tool.lookingAtColour)
        assertTrue("what was selected stays", had === tool.selection)
        assertEquals(emptyList<String>(), host.said)
    }

    @Test fun anotherToolInTheHandMeansNobodyWaits() {
        tool.tapFromBox(100f, 30f)
        tool.selectToolInHand = false
        host.answer(0)
        assertNull(tool.selection)
        assertFalse(tool.lookingAtColour)
    }
}
