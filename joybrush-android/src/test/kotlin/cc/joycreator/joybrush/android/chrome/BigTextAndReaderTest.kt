package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.paper.LookEntry
import cc.joycreator.joybrush.core.paper.PaperCatalogue
import cc.joycreator.joybrush.core.paper.SurfaceEntry
import com.fadcam.ui.faditor.tools.ColorRecents
import com.fadcam.ui.faditor.tools.RecentColorsBar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** JoyBrush at the phone's biggest text size, and what a screen reader finds on the drawn colours bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BigTextAndReaderTest {
    private val rice = SurfaceEntry("rice_1", "Rice paper, white", "rice.png", 64, 1f, 1f, 16f, true)
    private val catalogue = PaperCatalogue(surfaces = listOf(rice), looks = listOf(
        LookEntry("rice_1", "Rice paper, white", "#E0E0E0", defaultSurface = rice.id)))

    private class Host : PaperSheetView.Host {
        override fun apply(paper: Paper) {}
        override fun pickColour(tint: Boolean, current: Int, onPicked: (Int?) -> Unit) {}
        override fun close() {}
    }

    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    private fun words(root: View, said: String) = all(root).filterIsInstance<TextView>().first { it.text.toString() == said }

    private fun kit(scale: Float): ChromeKit {
        RuntimeEnvironment.setFontScale(scale)
        return ChromeKit(RuntimeEnvironment.getApplication())
    }

    private fun sheet(kit: ChromeKit) =
        PaperSheetView(kit, Paper(lookId = "rice_1", textureId = "rice_1"), catalogue, Host(), null)

    @Test fun thePaperSheetsRoomForWordsGrowsWithThem() {
        val usual = kit(1f).let { it to sheet(it) }
        assertEquals("the usual size is as drawn", usual.first.dpi(44f), words(usual.second, "Bite").layoutParams.width)
        assertEquals(usual.first.dpi(28f), words(usual.second, "Rice paper, white").layoutParams.height)
        assertEquals(2, words(usual.second, "Rice paper, white").maxLines)
        val kit = kit(2f); val big = sheet(kit)
        assertTrue("'Bite' broke in the middle", words(big, "Bite").layoutParams.width >= kit.dpi(80f))
        assertTrue("'100%' broke in the middle", words(big, "100%").layoutParams.width >= kit.dpi(80f))
        assertTrue("a paper's second line was cut", words(big, "Rice paper, white").layoutParams.height >= kit.dpi(56f))
        assertTrue("'Construction' did not fit", (words(big, "Rice paper, white").parent as View).layoutParams.width >= kit.dpi(116f))
        assertEquals("'White paper, natural' lost its third line", 3, words(big, "Rice paper, white").maxLines)
    }

    @Test fun aScreenReaderIsToldWhichPaperIsChosen() {
        val s = sheet(kit(1f))
        val chosen = all(s).filter { it.isSelected && it.contentDescription?.startsWith("Rice paper, white") == true }
        assertEquals("its background and its surface", 2, chosen.size)
    }

    @Test fun joybotsMenuTilesStopGrowingBeforeAWordBreaks() {
        fun size(scale: Float): Float {
            val kit = kit(scale)
            val tiles = MenuTilesView(kit, JbMenuGroups.Group.BRUSH) {}
            return words(tiles, JbMenuGroups.Group.PEN.title).textSize / kit.dp(1f)
        }
        assertEquals("the usual size is as drawn", 10.5f, size(1f), .1f)
        assertTrue("larger for someone who asked for larger", size(2f) > 14f)
        assertTrue("'physics' has to fit in a quarter of the panel", size(2f) < 17f)
    }

    @Test fun aScreenReaderFindsNamesAndPicksEveryRecentColour() {
        val app = RuntimeEnvironment.getApplication()
        ColorRecents.push(app, 0xFF1976D2.toInt())
        ColorRecents.push(app, 0xFFE53935.toInt())
        val bar = RecentColorsBar(app)
        var got = 0
        bar.setOnPick { got = it }
        bar.measure(0, 0); bar.layout(0, 0, bar.measuredWidth, bar.measuredHeight)
        val nodes = bar.accessibilityNodeProvider
        assertNotNull("the bar has no parts for a screen reader", nodes)
        assertTrue(nodes.createAccessibilityNodeInfo(0)!!.contentDescription.startsWith("Red"))
        assertTrue(nodes.createAccessibilityNodeInfo(1)!!.contentDescription.startsWith("Blue"))
        assertTrue(nodes.performAction(1, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals(0xFF1976D2.toInt(), got)
    }
}
