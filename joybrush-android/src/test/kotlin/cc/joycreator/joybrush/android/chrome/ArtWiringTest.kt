package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import cc.joycreator.joybrush.android.JbColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ART-1's round-3 art, wired (UI-JBRAND card "Art placeholders"): the drop's water drawn through its silhouette under
 * the graduated outline, the upright size wedge beside its number, the heading underline filled with the gradient.
 * Each test reads drawn pixels, so it fails while the art is drawn the old way.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], qualifiers = "xxhdpi")
class ArtWiringTest {

    private lateinit var ctx: Context

    @Before fun clear() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(JbLook.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun near(a: Int, b: Int, tol: Int = 40) =
        Math.abs(Color.red(a) - Color.red(b)) <= tol && Math.abs(Color.green(a) - Color.green(b)) <= tol &&
            Math.abs(Color.blue(a) - Color.blue(b)) <= tol

    @Test fun chipWordsEndWhereTheSwashBodyDoesNotOnItsTail() {
        // The editor's chosen "Shape" chip, emulator 12-05: its last letter sat out on the tapering tail.
        val before = 11f
        val content = 79f
        val after = ChosenMark.roomAfter(before, content, before)
        assertEquals(ChosenMark.BODY, (before + content) / (before + content + after), 1e-4f)
        assertEquals(30f, ChosenMark.roomAfter(10f, 10f, 30f), 0f)
    }

    @Test fun theArtIsLookedUpByTheNamesArt1Delivered() {
        for (name in listOf(JbArt.DROP_FILL, JbArt.DROP_LINE, JbArt.WEDGE, JbArt.UNDERLINE, JbArt.PALETTE, JbArt.TOOL_SELECT)) {
            assertTrue(name, JbArt.has(ctx, name))
        }
    }

    @Test fun theGaugeDrawsTheGraduationsOverTheWaterAndNothingOutsideTheDrop() {
        val kit = ChromeKit(ctx)
        val gauge = WaterGaugeView(kit)
        val size = 480
        gauge.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY))
        gauge.layout(0, 0, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        gauge.draw(Canvas(bmp))
        val pad = kit.dp(2f)
        val unit = (size - 2 * pad) / 24f
        fun at(x: Float, y: Float) = bmp.getPixel(Math.round(pad + x * unit), Math.round(pad + y * unit))
        // The 60 % graduation (ic_jb_drop_line: x 2.54..7.14 at y 14.25) is drawn in the ink over the water.
        fun lum(c: Int) = 0.3 * Color.red(c) + 0.59 * Color.green(c) + 0.11 * Color.blue(c)
        val mark = at(5.5f, 14.25f)
        val between = at(5.5f, 16.5f)
        assertTrue("graduation ink ${Integer.toHexString(mark)} over ${Integer.toHexString(between)}",
            Color.alpha(mark) > 150 && lum(mark) > lum(between) + 40)
        // Outside the silhouette (the box's top corners) stays empty: the water is drawn through the drop, not the box.
        assertEquals(0, Color.alpha(at(1f, 1f)))
        assertEquals(0, Color.alpha(at(23f, 1f)))
    }

    @Test fun theWedgeStandsUprightWithTheNumberBesideIt() {
        val kit = ChromeKit(ctx)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val size = 200
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val ink = Color.WHITE
        StripMarks.size(Canvas(bmp), kit, paint, size / 2f, size / 2f, 256f, wedge = true, ink = ink)
        val box = StripMarks.wedgeBox(kit, Paint(), size / 2f, size / 2f, StripMarks.sizeWords(256f))
        fun alphaAt(x: Float, y: Float) = Color.alpha(bmp.getPixel(Math.round(x), Math.round(y)))
        val w = box.width()
        // Upright: full at its wide top corners, empty at its narrow foot's corners.
        assertTrue(alphaAt(box.left + w * 0.08f, box.top + box.height() * 0.06f) > 200)
        assertTrue(alphaAt(box.right - w * 0.08f, box.top + box.height() * 0.06f) > 200)
        assertEquals(0, alphaAt(box.left + w * 0.1f, box.bottom - 2f))
        assertEquals(0, alphaAt(box.right - w * 0.1f, box.bottom - 2f))
        // The number beside it: ink to the right of the wedge.
        var inkRight = 0
        for (x in Math.round(box.right + kit.dp(StripMarks.WEDGE_GAP_DP)) until size) for (y in 0 until size) {
            if (Color.alpha(bmp.getPixel(x, y)) > 128) inkRight++
        }
        assertTrue("the number beside the wedge", inkRight > 20)
    }

    @Test fun theUnderlineWearsTheGradientNotWhite() {
        val p = JbColors.palette(ctx)
        val d = ctx.resources.displayMetrics.density
        val w = Math.round(96 * d)
        val h = Math.round(24 * d)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        BrushUnderline(ctx).apply { setBounds(0, 0, w, h) }.draw(Canvas(bmp))
        // The flick's middle row: nearest the start it is the gradient's start, nearest the end its end, never white.
        val y = Math.round(h - 6 * d + 3 * d)
        var opaque = 0
        for (x in 0 until w) {
            val c = bmp.getPixel(x, y)
            if (Color.alpha(c) > 200) {
                opaque++
                assertTrue("not white at $x: ${Integer.toHexString(c)}", !near(c, Color.WHITE, 30))
            }
        }
        assertTrue("the flick is drawn", opaque > w / 2)
        assertTrue(near(bmp.getPixel(Math.round(w * 0.1f), y), p.roomStart, 60))
        assertTrue(near(bmp.getPixel(Math.round(w * 0.9f), y), p.roomEnd, 60))
    }
}
