package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 11-27 (emulator after-shots): the tool strip showed through a tall see-through brush sheet. The strip now moves up to
 * end above an open bottom sheet, so Popovers says where the sheet's top is and when it moves or closes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PopoversSheetTopTest {
    private val context = RuntimeEnvironment.getApplication()
    private val kit = ChromeKit(context)
    private val host = FrameLayout(context)

    private fun layout(height: Int) {
        host.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, 1080, height)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aSheetSaysWhereItsTopIsAndTellsWhenItOpensMovesAndCloses() {
        layout(2000)
        val popovers = Popovers(kit, host)
        var told = 0
        popovers.onSheetMoved = { told++ }
        assertNull(popovers.sheetTopPx())
        shadowOf(Looper.getMainLooper()).idle()
        val content = View(context).apply { layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 900) }
        popovers.showSheet(content, maxWidthDp = 600f, alignEnd = false, modal = false)
        layout(2000)
        val top = popovers.sheetTopPx()!!
        assertTrue("the sheet stands on the bottom edge, about its height up: $top", top in 1000..1100)
        assertTrue("opening it told the strip", told >= 1)
        val afterOpen = told
        content.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 1200)
        content.requestLayout()
        layout(2000)
        assertTrue("a taller sheet moved its top up", popovers.sheetTopPx()!! < top)
        assertTrue("and told the strip", told > afterOpen)
        val beforeClose = told
        popovers.close()
        assertNull(popovers.sheetTopPx())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("closing it told the strip once", beforeClose + 1, told)
    }

    /** JBO-7 (12-22, emulator walk crawl_side): sideways, the brush's settings and the paper sheet lay over the tool strip. */
    @Test fun aSheetStandsBesideTheStripWhenThereIsWidthForBoth() {
        for (alignEnd in listOf(false, true)) {
            host.removeAllViews(); layout(1000)
            val popovers = Popovers(kit, host).apply { sheetStripPx = { 80 } }
            val content = View(context).apply { layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 700) }
            popovers.showSheet(content, maxWidthDp = 600f / kit.dp(1f), alignEnd = alignEnd, modal = false)
            layout(1000)
            val sheet = content.parent as View
            if (alignEnd) assertTrue("right edge ${sheet.right}", sheet.right <= 1000) else assertTrue("left edge ${sheet.left}", sheet.left >= 80)
            assertNull("the strip has no reason to move", popovers.sheetTopPx())
            popovers.close()
            // Upright, a full-width sheet still asks the strip to move up above it.
            popovers.showSheet(View(context), maxWidthDp = 2000f, alignEnd = alignEnd, modal = false)
            layout(1000)
            assertTrue(popovers.sheetTopPx() != null)
            popovers.close()
        }
    }

    /** JBO-14 (12-22, emulator walk crawl): on a screen a pixel wider than the Paper sheet, its side margins pushed it off the edge. */
    @Test fun aSheetAlmostAsWideAsTheScreenStaysOnIt() {
        for (short in listOf(0, 1, 5, 11, 40)) for (alignEnd in listOf(false, true)) {
            host.removeAllViews(); layout(2000)
            val popovers = Popovers(kit, host)
            val content = View(context).apply { layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 700) }
            popovers.showSheet(content, maxWidthDp = (1080 - short) / kit.dp(1f), alignEnd = alignEnd, modal = false)
            layout(2000)
            val sheet = content.parent as View
            assertTrue("$short px short: ${sheet.left} to ${sheet.right}", sheet.left >= 0 && sheet.right <= 1080)
            popovers.close()
        }
    }

    @Test fun aPanelBesideAButtonIsNotASheet() {
        layout(2000)
        val popovers = Popovers(kit, host)
        var told = 0
        popovers.onSheetMoved = { told++ }
        val anchor = View(context)
        host.addView(anchor, FrameLayout.LayoutParams(100, 100))
        layout(2000)
        popovers.show(View(context).apply { minimumHeight = 300 }, anchor)
        layout(2000)
        assertNull(popovers.sheetTopPx())
        shadowOf(Looper.getMainLooper()).idle()
        popovers.close()
        assertEquals(0, told)
    }
}
