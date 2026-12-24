package cc.joycreator.joybrush.android

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import cc.joycreator.joybrush.android.library.SuppliesPalettes
import cc.joycreator.joybrush.androidkit.JbCanvasView
import com.fadcam.joyfolder.PaletteFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The colour in hand is the colour that lands, whichever way it was picked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColourPickTest {
    private fun room(): JoyBrushActivity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()

    private fun canvas(a: JoyBrushActivity) = JoyBrushActivity::class.java.getDeclaredField("canvas")
        .also { it.isAccessible = true }.get(a) as JbCanvasView

    /** Paint ignores a colour's see-through part while lines and fills keep it, so the two would not match. */
    @Test fun aSeeThroughColourPaintsSolid() {
        val view = canvas(room())
        view.colorArgb = 0x80123456.toInt()
        assertEquals(0xFF123456.toInt(), view.strokeColor)
    }

    @Test fun thePaintColourPickerHasNoOpacityControl() {
        val a = room()
        JoyBrushActivity::class.java.getDeclaredMethod("openFullColourPicker").also { it.isAccessible = true }.invoke(a)
        val root = ShadowDialog.getLatestDialog().window!!.decorView
        assertFalse("an Opacity control that paint does not obey", shown(root).any { it == "Opacity" })
    }

    @Test fun theWheelAndTheFullPickerShowTheSameColours() {
        assertEquals(PaletteFile.MAX_COLOURS, SuppliesPalettes.MAX_COLOURS)
    }

    private fun shown(v: View): List<String> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is ViewGroup -> (0 until v.childCount).flatMap { shown(v.getChildAt(it)) }
        v is TextView -> listOf(v.text.toString())
        else -> emptyList()
    }
}
