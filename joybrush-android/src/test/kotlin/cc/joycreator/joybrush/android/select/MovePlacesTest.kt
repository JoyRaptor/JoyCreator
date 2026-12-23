package cc.joycreator.joybrush.android.select

import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.JbIcon
import cc.joycreator.joybrush.android.chrome.Popovers
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.shape.Pt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Moving work between places (12-23), through the Select menu's own Cut, Copy and Paste: nothing shifts, vanishes or lands
 * on top of its own copy without a word. The screen is mdpi, so a nudge is 16 px.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MovePlacesTest {
    private val red = 0xFFFF0000.toInt()
    private val views = ArrayList<JbCanvasView>()
    private lateinit var rig: Rig
    private lateinit var select: SelectController
    private val paint get() = rig.canvas.paint

    @Before fun open() {
        LineSelectionClipboard.clearForTests(); PaintClipboard.clearForTest()
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val canvas = JbCanvasView(context).also { views += it; root.addView(it, FrameLayout.LayoutParams(400, 800)) }
        val kit = ChromeKit(context)
        rig = Rig()
        var n = 0
        select = SelectController(kit, root, canvas, rig.host as SelectionHost, Popovers(kit, root), object : SelectController.App {
            override fun paperArgb() = Color.WHITE
            override fun openColour(anchor: View, current: Int, onPicked: (Int) -> Unit) {}
            override fun openLineBrushes(anchor: View, onPicked: (String) -> Unit) {}
            override fun brushIcon(brushId: String) = JbIcon.BRUSH
            override fun newLineId() = "new-${n++}"
            override fun copySelection(selection: SelectionState.Selection) {}
            override fun restyleRing(on: Boolean, pulse: Boolean) {}
            override fun paintMakesLines() = false
            override fun setPaintMakesLines(on: Boolean) {}
            override fun hasRestingThumbForCount() = false
        })
        select.attach()
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 400, 800)
        PaintClipboard.fromPage = false; LineSelectionClipboard.clearForTests()
    }

    @After fun close() {
        select.detach(); views.forEach { it.onPause() }
        LineSelectionClipboard.clearForTests(); PaintClipboard.clearForTest()
    }

    /** A loop round [x0]..[x1] square, read as paint. */
    private fun loop(x0: Double, x1: Double) {
        val lines = rig.host.activeLines().map { cc.joycreator.joybrush.core.select.SelectionLine(it.address, it.geometry) }
        select.tool.state.loop(listOf(Pt(x0, x0), Pt(x1, x0), Pt(x1, x1), Pt(x0, x1)), lines, lines, SelectionState.Reading(), adding = false)
        select.tool.reread(SelectionState.Reading(take = SelectionState.Take.PIXELS))
        assertTrue(select.tool.selection is SelectionState.Pixels)
    }

    private fun copy(cut: Boolean) = SelectController::class.java.getDeclaredMethod("copyPaint", Boolean::class.javaPrimitiveType)
        .also { it.isAccessible = true }.invoke(select, cut).let { }

    @Test fun cutAndPastedPaintIsExactlyWhereItWas() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0); copy(cut = true)
        assertEquals("cut", 0, paint.alphaAt(105, 105))
        select.pastePaint()
        assertEquals("the first pixel", 255, paint.alphaAt(100, 100)); assertEquals("the last", 255, paint.alphaAt(109, 109))
        assertEquals("nothing beside it", 0, paint.alphaAt(110, 110)); assertEquals(0, paint.alphaAt(99, 99))
    }

    @Test fun paintPastedOnAnotherLayerIsWhereItWasOnTheFirst() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0); copy(cut = false)
        rig.canvas.activePaintLayer = "over"
        select.pastePaint()
        assertEquals(255, paint.alphaAt(100, 100, "over")); assertEquals(0, paint.alphaAt(110, 110, "over"))
        assertEquals("the original stays", 255, paint.alphaAt(100, 100))
    }

    @Test fun everyCopyOnTheSameLayerCanBeSeen() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0); copy(cut = false)
        repeat(3) { select.pastePaint() }
        assertEquals("the original and three copies", listOf(255, 255, 255, 255), (0..3).map { paint.alphaAt(105 + 16 * it, 105 + 16 * it) })
    }

    /** On the real brush's soft edges, and on see-through paint, a copy over the original is no longer the same pixels. */
    @Test fun copiesThatOverlapStillGoOneFurtherEachTime() {
        paint.rect(100, 100, 40, 40, 0x80FF0000.toInt())
        loop(90.0, 160.0); copy(cut = false)
        repeat(3) { select.pastePaint() }
        assertEquals("each copy's own far corner", listOf(true, true, true, true, false), (0..4).map { paint.alphaAt(139 + 16 * it, 139 + 16 * it) > 0 })
    }

    @Test fun pasteTappedTwiceQuicklyMakesTwoCopiesThatCanBothBeSeen() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0); copy(cut = false)
        val looks = ArrayList<() -> Unit>().also { rig.canvas.looks = it }
        select.pastePaint(); select.pastePaint()
        while (looks.isNotEmpty()) looks.removeAt(0)()
        assertEquals(listOf(255, 255, 255, 0), (0..3).map { paint.alphaAt(105 + 16 * it, 105 + 16 * it) })
    }

    @Test fun aCopyThatWasTakenAwayLeavesItsPlaceFree() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0); copy(cut = false)
        select.pastePaint()
        select.tool.deleteSelection()
        assertEquals(0, paint.alphaAt(121, 121))
        select.pastePaint()
        assertEquals(255, paint.alphaAt(121, 121)); assertEquals(0, paint.alphaAt(137, 137))
    }

    @Test fun aSmallMarkInABigLoopIsPastedWhereItShows() {
        // the loop reaches into the screen, the mark in it does not
        paint.rect(-300, -300, 10, 10, red)
        loop(-320.0, 60.0); copy(cut = false)
        rig.canvas.activePaintLayer = "over"
        select.pastePaint()
        val seen = (0 until 400).any { x -> (0 until 800).any { y -> paint.alphaAt(x, y, "over") > 0 } }
        assertTrue("on the screen", seen)
    }

    @Test fun cutSaysWhenNothingWasTakenAway() {
        paint.rect(100, 100, 10, 10, red)
        loop(90.0, 130.0)
        paint.duringNextPost = { select.tool.end() }   // the person lets go while the copy is made
        copy(cut = true)
        assertEquals("still there", 255, paint.alphaAt(105, 105))
        assertTrue("said: ${rig.ui.notes} ${toast()}", toast().contains("nothing was taken away"))
    }

    @Test fun copySaysThatTheLinesInTheLoopWereNot() {
        paint.rect(20, 20, 10, 10, red)
        loop(0.0, 60.0)   // lines a and b of the rig are in it
        assertEquals(2, (select.tool.selection as SelectionState.Pixels).linesInLoop)
        copy(cut = false)
        assertTrue(toast(), toast().contains("2 lines inside the loop"))
    }

    @Test fun pastedLinesAreWhereTheyWereUnlessTheyStillStandThere() {
        assertTrue(LineSelectionClipboard.accept(canonicalCopyPayload(listOf(lineRecord("a", 1, x0 = 100.25f, y = 100.5f)))))
        LineSelectionClipboard.fromPage = false
        select.pasteCopiedLines()
        fun added(i: Int) = (rig.canvas.submitted[i].first as LineEdit.Add).records.single().record.samples.first().let { it.x to it.y }
        assertEquals("where they were copied", 100.25f to 100.5f, added(0))
        select.pasteCopiedLines()
        assertEquals("one step on, by whole pixels", 116.25f to 116.5f, added(1))
        select.pasteCopiedLines()
        assertEquals(132.25f to 132.5f, added(2))
    }

    /** The note on screen now. */
    private fun toast(): String {
        fun texts(v: View): List<String> = when (v) {
            is android.widget.TextView -> listOf(v.text.toString())
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
            else -> emptyList()
        }
        return (texts(views.first().parent as View) + rig.ui.notes).joinToString(" | ")
    }
}
