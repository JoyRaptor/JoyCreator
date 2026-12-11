package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintLift
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.text.TextStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W1-P037 ink as letters: Select paint > Text look… dresses the selected drawing in a TextLab look. The dressed
 * picture takes the old marks' place as ONE undo step (owner rule: one press, one step), and then floats in the Select
 * box like a paste, so the handles move and size it. A drawing that changed meanwhile is never written over.
 */
class PaintDressTest {

    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    /** A 30 x 6 blue picture at (5, 12): the "dressed" marks. */
    private fun dressed(): PaintClip {
        val s = TextStamp.of(IntArray(30 * 6) { blue }, 30, 6, 5, 12)!!
        return PaintClip(s.tiles, s.cover)
    }

    @Test fun dressingSwapsTheSelectedPaintForThePictureInOneStep() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false) as PaintLift
        val next = lift.replaceWith(dressed())
        assertNotNull(next)
        assertEquals("one press, one step", 1, paint.steps)
        assertEquals("the old marks are gone", 0, paint.alphaAt(15, 11))
        assertEquals("the old marks are gone", 0, paint.alphaAt(15, 19))
        assertEquals("the dressed picture is there", 255, paint.alphaAt(30, 14))
        assertTrue("it floats in the box", paint.lifted)
        assertTrue(rig.ui.refusals.isEmpty())
        // the box moves the dressed picture, not the old marks
        next!!.setTransform(Homography.translate(100.0, 0.0))
        assertTrue(next.commit())
        assertEquals(2, paint.steps)
        assertEquals(0, paint.alphaAt(30, 14))
        assertEquals(255, paint.alphaAt(130, 14))
        assertEquals(0, paint.alphaAt(115, 11))
    }

    @Test fun theOldLiftIsDoneOnceDressed() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false) as PaintLift
        lift.replaceWith(dressed())
        assertFalse("the old lift cannot write the old marks back", lift.commit())
        assertEquals(1, paint.steps)
    }

    @Test fun aChangeUnderneathIsNotWrittenOver() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false) as PaintLift
        paint.somethingElseChanged()
        lift.replaceWith(dressed())
        assertEquals("nothing written over a drawing that changed", 0, paint.steps)
        assertEquals("the old marks stay", 255, paint.alphaAt(15, 15))
        assertFalse(rig.ui.refusals.isEmpty())
    }
}
