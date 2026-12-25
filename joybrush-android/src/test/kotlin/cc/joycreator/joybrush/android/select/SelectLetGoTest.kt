package cc.joycreator.joybrush.android.select

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.JbIcon
import cc.joycreator.joybrush.android.chrome.Popovers
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.select.SelectionState
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** JB-sel2: the tick and a tap beside the selection say the person let go; an end from elsewhere does not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectLetGoTest {
    private val surfaces = ArrayList<JbCanvasView>()

    @After fun pauseSurfaces() { surfaces.forEach { it.onPause() } }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    @Test fun theTickSaysLetGoAndAnEndFromElsewhereDoesNot() {
        var letGo = 0
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val canvas = JbCanvasView(context).also {
            surfaces += it
            root.addView(it, FrameLayout.LayoutParams(400, 800))
        }
        val kit = ChromeKit(context)
        val popovers = Popovers(kit, root)
        val rig = Rig(mapOf(planeP to listOf(lineRecord("a", 1), lineRecord("b", 2, y = 30f))))
        val controller = SelectController(kit, root, canvas, rig.host, popovers, object : SelectController.App {
            override fun paperArgb() = Color.WHITE
            override fun openColour(anchor: View, current: Int, onPicked: (Int) -> Unit) {}
            override fun openLineBrushes(anchor: View, onPicked: (String) -> Unit) {}
            override fun brushIcon(brushId: String) = JbIcon.BRUSH
            override fun newLineId() = "new"
            override fun copySelection(selection: SelectionState.Selection) {}
            override fun restyleRing(on: Boolean, pulse: Boolean) {}
            override fun paintMakesLines() = false
            override fun setPaintMakesLines(on: Boolean) {}
            override fun hasRestingThumbForCount() = false
            override fun letGo() { letGo++ }
        })
        rig.canvas.supportsLineLift = true
        controller.attach()
        val addresses = listOf(planeP.address("a"), planeP.address("b"))
        assertTrue(controller.tool.selectAddresses(addresses))
        controller.selectToolInHand = true
        layout(root)

        val selectionBefore = controller.tool.selection
        assertNotNull(selectionBefore)
        assertEquals(addresses.toSet(), (selectionBefore as SelectionState.Lines).ids)
        controller.tool.end()
        assertEquals("a layer change or an undo is not letting go", 0, letGo)
        assertTrue(controller.tool.selectAddresses(addresses))
        layout(root)
        val bar = descendants(root).filterIsInstance<SelectBarView>().single()
        val tick = descendants(bar).single { it.contentDescription?.startsWith("Done: let go") == true }
        assertTrue(tick.performClick())
        assertNull(controller.tool.selection)
        assertEquals(1, letGo)
    }

    private fun layout(root: View) {
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 400, 800)
    }
}
