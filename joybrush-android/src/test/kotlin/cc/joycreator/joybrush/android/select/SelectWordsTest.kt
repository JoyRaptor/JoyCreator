package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.text.TextRecipe
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edge hunt 12-23: a text layer's words go where its paint goes, and a copy of the paint takes them along. */
class SelectWordsTest {
    private val red = 0xFFFF0000.toInt()
    private val words = TextRecipe("Joy", font = "sans-serif", argb = red, letterPx = 20.0, w = 10, h = 10).at(Homography.translate(10.0, 10.0))

    private fun rig(): Rig = Rig().also { it.canvas.paint.rect(10, 10, 10, 10, red); it.canvas.paint.rect(10, 10, 3, 3, 0xFF0000FF.toInt()); it.canvas.paint.text = words }
    private fun Rig.lift(w: Int = 40) = host.liftPixels(SelectionMask.rect(RectPx(0, 0, w, 40)), keepSource = false)!!

    @Test fun movingTurningAndSizingThePaintTakesTheWordsAlong() {
        val rig = rig(); val paint = rig.canvas.paint
        val lift = rig.lift()
        lift.setTransform(Homography.translate(100.0, 0.0)); assertTrue(lift.commit())
        assertEquals(Homography.translate(110.0, 10.0).m.toList(), paint.text!!.place)
        // twice the size about (115, 15), then a flip left to right about the same middle
        lift.setTransform(Homography(doubleArrayOf(2.0, 0.0, -115.0, 0.0, 2.0, -15.0, 0.0, 0.0, 1.0))); assertTrue(lift.commit())
        assertEquals(40.0, paint.text!!.letterPxOn(paint.text!!.map()!!), 1e-6)
        lift.setTransform(Homography(doubleArrayOf(-1.0, 0.0, 230.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))); assertTrue(lift.commit())
        val corner = paint.text!!.map()!!.apply(Pt(0.0, 0.0))
        assertEquals("the words' left is on the right now", 125.0, corner.x, 1e-6); assertEquals(5.0, corner.y, 1e-6)
        assertEquals("three presses, three steps", 3, paint.steps)
    }

    @Test fun aPartOfTheWordsMovedLeavesTheWordsWhereTheyAre() {
        val rig = rig()
        val lift = rig.lift(15)
        lift.setTransform(Homography.translate(100.0, 0.0)); assertTrue(lift.commit())
        assertEquals(words, rig.canvas.paint.text)
    }

    @Test fun aCopyOfTheWholeLayerTakesItsWordsAndAPartDoesNot() {
        for ((w, whole) in listOf(40 to true, 15 to false)) {
            val rig = rig(); rig.lift(w)
            rig.host.copyPaint { assertTrue(it) }
            val clip = PaintClipboard.clip!!
            if (!whole) { assertNull(clip.words); continue }
            assertEquals(words, clip.words)
            val moved = clip.moved(Homography.translate(30.4, 7.6))
            assertNotNull(moved)
            assertEquals("words and paint land on the same whole pixels", Homography.translate(40.0, 18.0).m.toList(), moved!!.words!!.place)
            assertEquals("the lasso's outline too", RectPx(30, 8, 40, 40), moved.cover.bounds())
        }
    }

    @Test fun pastedPaintLandsWhereItCanBeSeen() {
        val view = ViewTransform()   // zoom 1, no pan: a 200 x 100 screen shows document 0,0 to 200,100
        val beside = Homography.translate(16.0, 16.0)
        assertEquals("beside the original", beside.m.toList(), PastePlace.move(RectPx(20, 20, 10, 10), beside, view, 200, 100).m.toList())
        val still = Homography.translate(0.0, 0.0)
        val far = PastePlace.move(RectPx(5000, 4000, 20, 10), still, view, 200, 100).m
        assertEquals("out of sight: the middle of the screen", listOf(90.0, 45.0), listOf(5000 + far[2], 4000 + far[5]))
        val second = PastePlace.move(RectPx(5000, 4000, 20, 10), beside, view, 200, 100).m
        assertEquals("the next one out of sight is not on top of it", listOf(106.0, 61.0), listOf(5000 + second[2], 4000 + second[5]))
        val small = PastePlace.move(RectPx(150, 60, 20, 10), still, view, 200, 100, page = RectPx(0, 0, 80, 40)).m
        assertEquals("a smaller page: on it, not beside it", listOf(30.0, 15.0), listOf(150 + small[2], 60 + small[5]))
    }
}
