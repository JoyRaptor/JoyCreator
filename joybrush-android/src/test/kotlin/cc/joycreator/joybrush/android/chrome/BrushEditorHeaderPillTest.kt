package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.widget.LinearLayout
import cc.joycreator.joybrush.core.chrome.BrushKnobGroups.Group
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The editor's group pills keep their side room, and the chosen one on the swash leaves the words clear of its tail
 * (emulator 12-05: setting the background after the padding wiped it, so the "e" of "Shape" sat on the tail).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], qualifiers = "xxhdpi")
class BrushEditorHeaderPillTest {

    private lateinit var ctx: Context

    @Before fun clear() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(JbLook.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun theChosenPillHasMoreRoomAfterItsWordsThanBeforeAndTheOthersKeepTheirs() {
        val kit = ChromeKit(ctx)
        val header = BrushEditorHeader(kit, "Round", listOf(Group.SHAPE, Group.COLOUR), {}, {})
        val pills = mutableListOf<LinearLayout>()
        fun walk(v: android.view.View) {
            if (v is LinearLayout && v.isClickable && v.childCount == 2) pills += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(header)
        val chosen = pills.first { it.isSelected }
        val other = pills.first { !it.isSelected }
        assertTrue("side room kept: ${chosen.paddingLeft}", chosen.paddingLeft >= kit.dpi(11f))
        assertTrue("tail room: ${chosen.paddingRight} vs ${chosen.paddingLeft}", chosen.paddingRight > chosen.paddingLeft)
        assertTrue(other.paddingLeft >= kit.dpi(9f) && other.paddingRight >= kit.dpi(9f))
    }
}
