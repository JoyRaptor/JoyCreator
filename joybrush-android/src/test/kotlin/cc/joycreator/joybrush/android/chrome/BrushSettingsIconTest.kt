package cc.joycreator.joybrush.android.chrome

import android.widget.ImageView
import cc.joycreator.joybrush.core.chrome.BrushKnobGroups.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** ICON-a (12-18): the brush editor's title bar wears the brush-settings art (crossed brush and wrench, ICON-1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BrushSettingsIconTest {
    @Test fun theEditorHeaderShowsTheBrushSettingsArt() {
        val header = BrushEditorHeader(ChromeKit(RuntimeEnvironment.getApplication()), "Round", listOf(Group.SHAPE), {}, {})
        val art = header.findViewWithTag<ImageView>("brush-settings-art")
        assertNotNull("no brush-settings picture in the header", art)
        assertEquals(com.fadcam.studiokit.R.drawable.ic_brush_settings, shadowOf(art.drawable).createdFromResId)
    }
}
