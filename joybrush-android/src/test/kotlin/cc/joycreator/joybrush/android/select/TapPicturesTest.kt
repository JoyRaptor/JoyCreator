package cc.joycreator.joybrush.android.select

import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.select.LiftedLines
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.PaintHit
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.select.SelectionState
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

/** DAY-1: with Select in the hand, a tap on a picture picks it up. Before 12-25 it did nothing: only a loop round it did. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TapPicturesTest {
    private class Pixels : LiftedPixels {
        override fun setTransform(h: Homography) {}
        override fun commit() = true
        override fun clear() = false
        override fun fill(argb: Int) = false
        override fun release() {}
    }

    /** Two photos on a photo's own page. */
    private class Host : SelectionHost {
        val pictures = listOf(PaintHit("left", RectPx(100, 100, 200, 200)), PaintHit("right", RectPx(500, 100, 200, 200)), PaintHit("page", RectPx(0, 0, 1000, 1000)))
        var active = "page"
        override var paintClip: SelectionMask? = null
        override fun paintAt(docX: Float, docY: Float, done: (PaintHit?) -> Unit) =
            done(pictures.firstOrNull { docX >= it.box.x && docY >= it.box.y && docX < it.box.x + it.box.w && docY < it.box.y + it.box.h })
        override fun takePaint(hit: PaintHit): Boolean { active = hit.layerId; return true }
        override fun isBackdrop(hit: PaintHit) = hit.layerId == active || hit.layerId == "page"
        override fun activeLines() = emptyList<SelectionHost.Line>()
        override fun visibleLines() = activeLines()
        override fun liftLines(ids: Set<LineAddress>): LiftedLines? = null
        override fun replaceLines(after: List<AddressedStroke>) = false
        override fun addLines(records: List<AddressedStroke>) = false
        override fun deleteLines(ids: Set<LineAddress>) = false
        override fun bakeLines(ids: Set<LineAddress>) = false
        override fun liftPixels(mask: SelectionMask, keepSource: Boolean): LiftedPixels = Pixels()
        override fun dimRest(alpha: Float) {}
        override fun adjustColour(hueDeg: Float, saturation: Float, brightness: Float, done: Boolean) {}
        override fun penButtonTap(screenX: Float, screenY: Float) {}
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) {}
        override fun invalidate() {}
    }

    private val host = Host()
    private val tool = SelectTool(host, 1f) { true }
    private val view = cc.joycreator.joybrush.core.view.ViewTransform()
    private var clock = 1_000L

    private fun tap(x: Float, y: Float) {
        clock += 1_000
        for (up in listOf(false, true)) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .5f; size = .02f })
            val e = MotionEvent.obtain(clock, clock + if (up) 60 else 0, if (up) MotionEvent.ACTION_UP else MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f,
                0, 0, InputDevice.SOURCE_STYLUS, 0)
            try { if (up) tool.event(e, view) else tool.down(e, 0, view) } finally { e.recycle() }
        }
    }
    private fun left() = (tool.selection as? SelectionState.Pixels)?.loop?.minOf { it.x }

    @Test fun aTapPicksThePictureUnderItWhole() {
        tap(150f, 150f)
        assertEquals("left", host.active)
        assertEquals(100.0, left()!!, 0.0)
        assertTrue("so its row leads with what pictures need", tool.wholePicture)
    }

    @Test fun fromOnePictureToTheNextIsOneTapAndBesideThemLetsGo() {
        tap(150f, 150f); tap(600f, 150f)
        assertEquals("right", host.active)
        assertEquals(500.0, left()!!, 0.0)
        tap(400f, 800f)
        assertNull("the page itself is not picked by letting go", tool.selection)
        tap(400f, 800f)
        assertEquals("tapped on purpose, it is", 0.0, left()!!, 0.0)
    }

    @Test fun switchedOffOrWithABrushInTheHandItDoesNothing() {
        tool.tapPicksPictures = false
        tap(150f, 150f)
        assertNull(tool.selection)
        assertFalse(tool.wholePicture)
    }
}
