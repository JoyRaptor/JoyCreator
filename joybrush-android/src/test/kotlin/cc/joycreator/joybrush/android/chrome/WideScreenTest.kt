package cc.joycreator.joybrush.android.chrome

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import cc.joycreator.joybrush.android.board.BoardUnderChrome
import cc.joycreator.joybrush.android.select.testBrush
import cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_PUSH
import cc.joycreator.joybrush.core.brush.ENGINE_SMUDGE
import cc.joycreator.joybrush.core.chrome.BrushShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** JBW (12-23): what the walks on a phone held sideways and on a tablet found (tools/cloud/emulator/jbwide.py). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w1127dp-h548dp-mdpi")
class WideScreenTest {
    private val context = RuntimeEnvironment.getApplication()
    private val kit = ChromeKit(context)
    private val host = FrameLayout(context)

    private fun layout(w: Int, h: Int) {
        host.layoutParams?.let { it.width = w; it.height = h; host.layoutParams = it }
        repeat(2) {
            host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            host.layout(0, 0, w, h)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    /** JBW-2: the test pad took 180 dp of the sheet and left the settings 73. */
    @Test fun sidewaysTheBrushSettingsShowMoreThanASliver() {
        val sheet = BrushSettingsView(kit, testBrush("ink", name = "Ink"), emptyMap(), View(context),
            onChange = { _, _ -> }, onReset = {}, onTest = {}, onDone = {})
        sheet.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST))
        val list = all(sheet).first { it is ScrollView }
        assertTrue("the settings get ${list.measuredHeight} dp", list.measuredHeight >= 140)
        assertTrue("and the sheet is no taller than it was: ${sheet.measuredHeight}", sheet.measuredHeight <= 344)
    }

    /** JBW-3: over a hidden phone bar the sheet stopped short and a strip of bare page showed under it. */
    @Test fun aSheetReachesTheScreensEdgeAndKeepsItsWordsAboveTheBar() {
        host.setPadding(0, 0, 0, 48); layout(1000, 1000)
        val content = View(context).apply { layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 300) }
        Popovers(kit, host).showSheet(content, maxWidthDp = 600f, alignEnd = false, modal = false)
        layout(1000, 1000)
        val sheet = content.parent as View
        assertEquals("the glass ends at the edge", 1000, sheet.bottom)
        assertTrue("its content ends above the bar: ${sheet.top + content.bottom}", sheet.top + content.bottom <= 952)
    }

    /** JBW-4: a menu opened sideways was off the screen once the phone was turned upright. */
    @Test fun whatIsOpenFollowsATurn() {
        // in a window (posts run only there), at sizes of its own
        org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            .setContentView(FrameLayout(context).apply { addView(host, FrameLayout.LayoutParams(1127, 548)) })
        val anchor = View(context)
        host.addView(anchor, FrameLayout.LayoutParams(40, 40, android.view.Gravity.END))
        layout(1127, 548)
        val popovers = Popovers(kit, host)
        val menu = View(context).apply { layoutParams = FrameLayout.LayoutParams(200, 300) }
        popovers.show(menu, anchor, Popovers.Side.BELOW)
        layout(1127, 548)
        layout(548, 1127)
        val card = menu.parent as View
        assertTrue("the menu is on the screen: ${card.x} + ${card.width}", card.x >= 0 && card.x + card.width <= 548)
        popovers.close()

        layout(1127, 548)
        val sheet = View(context)
        popovers.showSheet(sheet, maxWidthDp = 600f, alignEnd = false, modal = false)
        layout(548, 1127)
        assertEquals("a sheet wider than the upright screen becomes full width", 548, (sheet.parent as View).width)
    }

    /** JBW-5: the chosen Smudge row was a black block. */
    @Test fun aChosenSmudgeKeepsItsPicture() {
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        fun picture(engine: String, arrives: Boolean = true): ImageView {
            val b = testBrush("x", name = "Brush").copy(engine = engine)
            val d = BrushDrawerView(kit, listOf(b), BrushShelf.Kind.ALL, "x", onPick = {}, previews = object : PreviewSource<Bitmap> {
                override fun request(preset: BrushPreset, width: Int, height: Int, style: BrushPreviewStyle, onReady: (Bitmap) -> Unit): PreviewCancel {
                    if (arrives) onReady(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
                    return PreviewCancel { }
                }
            })
            activity.setContentView(d)
            shadowOf(Looper.getMainLooper()).idle()
            return all(d).filterIsInstance<ImageView>().first()
        }
        assertNotNull("the light stand-in stays dark on the light card until then", picture(ENGINE_SMUDGE, arrives = false).colorFilter)
        assertNull("a smudge's checkerboard is not tinted", picture(ENGINE_SMUDGE).colorFilter)
        assertNull("nor push, pinch and bloat", picture(ENGINE_PUSH).colorFilter)
        assertNotNull("a plain stroke still turns dark on the light card", picture("stamp").colorFilter)
    }

    /** JBW-6: a board's icon showed between the tools on the see-through strip. */
    @Test fun nothingOfABoardIsDrawnUnderTheStrip() {
        val strip = View(context)
        val boards = BoardUnderChrome(context) { listOf(strip) }
        host.addView(boards, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        host.addView(strip, FrameLayout.LayoutParams(40, 200).apply { topMargin = 50 })
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        activity.setContentView(host)
        shadowOf(Looper.getMainLooper()).idle()
        boards.look()
        assertEquals(listOf(Rect(0, 50, 40, 250)), boards.holes)
        strip.visibility = View.GONE
        boards.look()
        assertEquals("with the strip hidden the boards are whole", emptyList<Rect>(), boards.holes)
    }
}
