package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.LayerDrawable
import android.widget.SeekBar
import cc.joycreator.joybrush.android.JbColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** UI-JBRAND: sliders wear the chosen fill (the JoyBrush gradient by default), never the old cyan. */
@RunWith(RobolectricTestRunner::class)
class JbSliderTest {

    private lateinit var ctx: Context

    @Before fun clear() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(JbLook.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun theFilledTrackIsTheChosenFillAndTheThumbItsFarEnd() {
        val kit = ChromeKit(ctx)
        val p = JbColors.palette(ctx)
        val seek = SeekBar(ctx).apply { max = 100; progress = 37 }
        JbSlider.style(seek, kit)
        val layers = seek.progressDrawable as LayerDrawable
        assertTrue(layers.findDrawableByLayerId(android.R.id.progress) is ClipDrawable)
        assertEquals(p.roomEnd, seek.thumbTintList!!.defaultColor)
        assertNotEquals(p.stateSelected, seek.thumbTintList!!.defaultColor)
        assertEquals(37, seek.progress)
    }

    @Test fun yourColourEverywhereTakesTheBrushColourButNotAGrey() {
        val kit = ChromeKit(ctx)
        JbLook.of(ctx).set(JbLook.Setting.CHOSEN_COLOUR, "mine")
        val red = 0xFFD03030.toInt()
        val seek = SeekBar(ctx)
        JbSlider.style(seek, kit) { red }
        assertEquals(red, seek.thumbTintList!!.defaultColor)
        JbSlider.style(seek, kit) { 0xFF808080.toInt() }
        assertEquals(JbColors.palette(ctx).roomEnd, seek.thumbTintList!!.defaultColor)
    }
}
