package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.LiftedLines
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.chrome.ToolMemory
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** DAY-12: on a page cropped at its left and top edges, Joybot's percentages are of the page that is left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class JoybotCroppedPageTest {
    private val page = RectPx(300, 200, 1000, 800)

    private class Host : SelectionHost {
        override var paintClip: SelectionMask? = null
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
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) {}
        override fun invalidate() {}
    }

    private inner class Screen : JoybotEnv {
        override val canvas = JbCanvasView(RuntimeEnvironment.getApplication())
        var region: RectPx? = null
        var traced: List<Pt> = emptyList()
        var put = GuideSettings.NONE
        val tool = SelectTool(Host(), 1f) { true }
        override fun ready() = true
        override fun brushes() = emptyList<BrushPreset>()
        override fun tools(): ToolMemory = throw UnsupportedOperationException()
        override fun setTools(next: ToolMemory) {}
        override fun colourChanged() {}
        override fun selectedBoardId(): String? = null
        override fun drawingName() = "Cropped"
        override fun guides() = put
        override fun setGuides(next: GuideSettings) { put = next }
        override fun selectTool() = tool
        override fun traceToLines(loop: List<Pt>, keepPaint: Boolean, report: (String, Boolean) -> Unit): Boolean {
            traced = loop; report("Made 1 line", true); return true
        }
        override fun regionPicture(region: RectPx?, paper: Boolean, done: (ByteArray?, String?) -> Unit) {
            this.region = region; done(ByteArray(1), null)
        }
    }

    private lateinit var screen: Screen

    @Before fun cropped() {
        screen = Screen()
        var n = 0
        val doc = DocOps.newDocument("d", "Page", 1300, 1000) { "id${++n}" }
        JbCanvasView::class.java.getDeclaredMethod("boardsChanged", JbDocument::class.java).also { it.isAccessible = true }
            .invoke(screen.canvas, doc.copy(boards = listOf(doc.boards[0].copy(rect = page))))
        assertEquals(page, screen.canvas.pageRect)
        JoybotHands.attach(screen)
    }

    @After fun gone() = JoybotHands.detach(screen)

    @Test fun aPictureOfAPartIsOfThatPart() {
        JoybotHands.picture("10,10 50,50", false)
        assertEquals(RectPx(400, 280, 500, 400), screen.region)
        JoybotHands.picture("50,50 90,90", false)
        assertEquals("no further than the page", RectPx(800, 600, 500, 400), screen.region)
    }

    @Test fun whatIsSelectedIsSaidWhereItIs() {
        screen.tool.selectAllPaint(400.0, 280.0, 900.0, 680.0)
        assertEquals("10.000,10.000 50.000,50.000", JoybotHands.selectionBox())
    }

    @Test fun tracingTakesTheWholePageOrItsPart() {
        JoybotHands.trace("all", true)
        assertEquals(listOf(Pt(300.0, 200.0), Pt(1300.0, 200.0), Pt(1300.0, 1000.0), Pt(300.0, 1000.0)), screen.traced)
        JoybotHands.trace("10,10 50,50", true)
        assertEquals(listOf(Pt(400.0, 280.0), Pt(900.0, 280.0), Pt(900.0, 680.0), Pt(400.0, 680.0)), screen.traced)
    }

    @Test fun guidesStandInTheMiddleOfThePage() {
        JoybotHands.guides(listOf("symmetry"))
        assertEquals(800.0, screen.put.symmetry!!.a.x, 1e-9)
        JoybotHands.guides(listOf("symmetry across"))
        assertEquals(600.0, screen.put.symmetry!!.a.y, 1e-9)
        JoybotHands.guides(listOf("radial 6"))
        screen.put.symmetry!!.let { assertEquals(Pt(800.0, 600.0), Pt((it.a.x + it.b.x) / 2, (it.a.y + it.b.y) / 2)) }
        JoybotHands.guides(listOf("ruler"))
        (screen.put.tracers.single() as Guide.Ruler).let { assertEquals(600.0, it.a.y, 1e-9); assertEquals(500.0, it.a.x, 1e-9) }
    }
}
