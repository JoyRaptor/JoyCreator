package cc.joycreator.joybrush.android.select

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.JbArt
import cc.joycreator.joybrush.android.chrome.JbIcon
import cc.joycreator.joybrush.core.chrome.BrushShelf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ART-c: the selection row's brush chip wears ART-1's icon for the lines' brush kind, the path icon only as a fallback. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], qualifiers = "xxhdpi")
class SelectRowArtTest {
    private val actions = object : SelectRowView.Actions {
        override fun colour(anchor: View) {}
        override fun brush(anchor: View) {}
        override fun weight(factor: Float, done: Boolean) {}
        override fun weightSlider(anchor: View) {}
        override fun nudge() {}
        override fun duplicate() {}
        override fun delete() {}
        override fun flip(horizontal: Boolean) {}
        override fun more(anchor: View) {}
        override fun fill() {}
    }

    private fun descendants(v: View): List<View> = listOf(v) +
        if (v is ViewGroup) (0 until v.childCount).flatMap { descendants(v.getChildAt(it)) } else emptyList()

    /** The brush chip drawn alone, as pixels. */
    private fun brushChip(art: String?): IntArray {
        val row = SelectRowView(ChromeKit(RuntimeEnvironment.getApplication()), actions)
        row.showLines(listOf(0xFF336699.toInt()), JbIcon.BRUSH, 1f, chips = true, brushArt = art)
        val chip = descendants(row).single { it.contentDescription == "Swap the selected lines to another line brush" }
        val size = 120
        chip.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY))
        chip.layout(0, 0, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        chip.draw(Canvas(bmp))
        return IntArray(size * size).also { bmp.getPixels(it, 0, size, 0, 0, size, size) }
    }

    @Test fun theBrushChipWearsTheArtForTheLinesBrushKind() {
        val name = JbArt.category(BrushShelf.Kind.values().first { JbArt.has(RuntimeEnvironment.getApplication(), JbArt.category(it)) })
        val withArt = brushChip(name)
        val withPath = brushChip(null)
        assertTrue("the chip draws something", withArt.any { (it ushr 24) > 0x40 })
        assertFalse("the art chip must not be the old path icon", withArt.contentEquals(withPath))
    }

    @Test fun artThatIsNotInTheAppFallsBackToThePathIcon() {
        assertTrue(brushChip("ic_jb_cat_no_such_kind").contentEquals(brushChip(null)))
    }
}
