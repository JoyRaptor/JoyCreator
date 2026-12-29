package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.android.JoyBrushActivity
import cc.joycreator.joybrush.android.chrome.ToolStripView
import cc.joycreator.joybrush.core.chrome.LastTool
import cc.joycreator.joybrush.core.chrome.PlacingHand
import cc.joycreator.joybrush.core.chrome.ToolSlot
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** JB-sel2: Select tapped while a photo is being placed was still taken away once the photo was down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h1200dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectAskedForTest {
    @Test fun selectTappedWhilePlacingStaysInTheHand() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        fun field(name: String) = JoyBrushActivity::class.java.getDeclaredField(name).also { it.isAccessible = true }
        val placing = field("placing").get(activity) as PlacingHand
        placing.begin(LastTool.Hand(LastTool.Kind.BRUSH, ToolSlot.BRUSH))
        placing.holding()
        field("selectInHand").setBoolean(activity, true)
        (field("stripHost").get(activity) as ToolStripView.Host).selectTapped(activity.window.decorView)
        assertNull("the brush does not come back", placing.back())
    }
}
