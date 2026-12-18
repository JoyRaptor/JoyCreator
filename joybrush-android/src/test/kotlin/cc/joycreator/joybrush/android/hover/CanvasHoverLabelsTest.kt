package cc.joycreator.joybrush.android.hover

import android.app.Activity
import android.graphics.RectF
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.GuideOverlayView
import cc.joycreator.joybrush.android.heal.CloneMarksView
import cc.joycreator.joybrush.android.select.SelectBoxHost
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.view.ViewTransform
import com.fadcam.ui.faditor.transform.HandleModel
import com.fadcam.ui.faditor.transform.TransformOverlayView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * HOV-b (12-18): a pen or mouse hovering over a part a view paints itself (the Select box's handles, a guide's ends, the
 * clone source) is told what it does, as any button is; off the part the view's own label comes back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CanvasHoverLabelsTest {
    private fun hover(view: View, x: Float, y: Float, action: Int = MotionEvent.ACTION_HOVER_MOVE) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y })
        val e = MotionEvent.obtain(0L, 0L, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        try { view.onHoverEvent(e) } finally { e.recycle() }
    }

    private class Pixels : LiftedPixels {
        override fun setTransform(h: Homography) {}
        override fun commit() = true
        override fun clear() = false
        override fun fill(argb: Int) = false
        override fun release() {}
    }

    private class Host : SelectionHost {
        override var paintClip: SelectionMask? = null
        override fun activeLines() = emptyList<SelectionHost.Line>()
        override fun visibleLines() = emptyList<SelectionHost.Line>()
        override fun liftLines(ids: Set<LineAddress>) = null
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

    /** A Select box round (100,100)-(300,300) on a 500 px screen, as Joy Brush shows one. */
    private fun box(): TransformOverlayView {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        val overlay = TransformOverlayView(activity)
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.setContentView(root)
        root.measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 500, 500)
        val tool = SelectTool(Host(), 1f) { true }
        tool.state.loop(listOf(Pt(100.0, 100.0), Pt(300.0, 100.0), Pt(300.0, 300.0), Pt(100.0, 300.0)),
            emptyList(), emptyList(), SelectionState.Reading(), adding = false)
        tool.reread(SelectionState.Reading(take = SelectionState.Take.PIXELS))
        val view = ViewTransform()
        overlay.setHost(SelectBoxHost(tool, { view }, { RectF(0f, 0f, 500f, 500f) }), HandleModel())
        overlay.refresh()
        return overlay
    }

    @Test fun aPenOverABoxCornerIsToldItResizes() {
        val b = box()
        hover(b, 100f, 100f)
        val tip = b.tooltipText?.toString()
        assertTrue("got $tip", tip != null && tip.startsWith("Corner: drag to resize"))
    }

    @Test fun joyBrushCornersSayTapToPinAndDistortSaysPerspective() {
        val b = box()
        b.setCleanStyle(true)
        hover(b, 300f, 300f)
        assertTrue(b.tooltipText.toString(), b.tooltipText.toString().contains("tap to pin"))
        b.setDistort(true)
        hover(b, 300f, 300f)
        assertTrue(b.tooltipText.toString(), b.tooltipText.toString().contains("perspective"))
    }

    @Test fun insideTheBoxOnlyWordsGetALabelAndLeavingGivesTheOldOneBack() {
        val b = box()
        b.tooltipText = "Selection"
        hover(b, 200f, 200f)
        assertEquals("Selection", b.tooltipText?.toString())
        b.setBodyHoverLabel("Words")
        hover(b, 200f, 200f)
        assertEquals("Words", b.tooltipText?.toString())
        hover(b, 450f, 450f)
        assertEquals("Selection", b.tooltipText?.toString())
        hover(b, 100f, 100f)
        hover(b, 100f, 100f, MotionEvent.ACTION_HOVER_EXIT)
        assertEquals("Selection", b.tooltipText?.toString())
    }

    @Test fun aPenOverASymmetryEndIsToldButTheLineItselfStaysQuiet() {
        val view = GuideOverlayView(ChromeKit(RuntimeEnvironment.getApplication()), ViewTransform())
        view.layout(0, 0, 1000, 1000)
        view.settings = GuideSettings(symmetry = Guide.Symmetry(Pt(500.0, 100.0), Pt(500.0, 900.0)))
        hover(view, 502f, 102f)
        assertEquals(GuideOverlayView.HOVER_SYMMETRY_END, view.tooltipText?.toString())
        hover(view, 503f, 500f)
        assertNull(view.tooltipText)
    }

    @Test fun aPenOverTheCloneSourceIsToldWhatItIs() {
        val view = CloneMarksView(ChromeKit(RuntimeEnvironment.getApplication())) { ViewTransform() }
        view.layout(0, 0, 1000, 1000)
        hover(view, 205f, 200f)
        assertNull(view.tooltipText)
        view.showSource(200f, 200f)
        hover(view, 205f, 200f)
        assertEquals(CloneMarksView.SOURCE_LABEL, view.tooltipText?.toString())
        hover(view, 400f, 400f)
        assertNull(view.tooltipText)
    }
}
