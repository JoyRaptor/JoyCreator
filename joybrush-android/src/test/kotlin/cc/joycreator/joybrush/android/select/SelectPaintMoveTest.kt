package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner report 12-04 (Note 20): "I drew, selected, and could not move or copy the selection." Paint brushes (pencil,
 * paint, airbrush, every realistic brush) make pixels, not editable lines, so a lasso round them is a PAINT selection,
 * and the host answered every paint lift with null: the box could not move, Duplicate and Copy did nothing, and the
 * person was told "Paint can't be moved or edited yet". A paint selection must lift.
 */
class SelectPaintMoveTest {

    private val red = 0xFFFF0000.toInt()

    @Test fun aPaintSelectionLiftsSoTheBoxCanMoveIt() {
        val rig = Rig()
        rig.canvas.paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertNotNull("a paint selection must lift, or the box cannot move it", lift)
    }

    @Test fun aPaintSelectionCanBeLiftedAsACopy() {
        val rig = Rig()
        rig.canvas.paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = true)
        assertNotNull("Duplicate lifts a copy and leaves the paint where it was", lift)
    }

    @Test fun theBoxMovesThePaintAsOneStepAndASecondMoveStartsWhereTheFirstEnded() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)!!
        assertTrue("the floating paint is shown while it moves", paint.lifted)
        lift.setTransform(Homography.translate(100.0, 0.0))
        assertTrue(lift.commit())
        assertEquals(1, paint.steps)
        assertEquals(0, paint.alphaAt(15, 15))
        assertEquals(255, paint.alphaAt(115, 15))
        // The box's next gesture is measured from where the selection is now.
        lift.setTransform(Homography.translate(0.0, 50.0))
        assertTrue(lift.commit())
        assertEquals(2, paint.steps)
        assertEquals(0, paint.alphaAt(115, 15))
        assertEquals(255, paint.alphaAt(115, 65))
        assertTrue(rig.ui.notes.isEmpty())
    }

    @Test fun deleteTakesThePaintAwayInOneStep() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)!!
        assertTrue(lift.clear())
        assertEquals(1, paint.steps)
        assertEquals(0, paint.alphaAt(15, 15))
    }

    @Test fun copyThenPastePutsASecondCopyDownAsOneStep() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)!!
        var copied = false
        rig.host.copyPaint { copied = it }
        assertTrue(copied)
        assertEquals("Copy is not a step", 0, paint.steps)
        assertNotNull(rig.host.pastePaint(Homography.translate(200.0, 0.0)))
        assertEquals(1, paint.steps)
        assertEquals(255, paint.alphaAt(15, 15))
        assertEquals(255, paint.alphaAt(215, 15))
    }

    @Test fun emptyPaperIsSaidInWordsAndTheScreenLetsTheSelectionGo() {
        val rig = Rig()
        assertEquals(null, rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false))
        assertEquals(listOf(cc.joycreator.joybrush.core.select.PaintFloat.NO_PAINT), rig.ui.notes)
        assertEquals("said inside the lift: the lift itself is the no", 0, rig.ui.refusals.size)
    }

    @Test fun aChangeUnderneathIsNotOverwritten() {
        val rig = Rig()
        val paint = rig.canvas.paint
        paint.rect(10, 10, 10, 10, red)
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)!!
        paint.somethingElseChanged()
        lift.setTransform(Homography.translate(100.0, 0.0))
        lift.commit()
        assertEquals("nothing written over a drawing that changed", 0, paint.steps)
        assertFalse(rig.ui.refusals.isEmpty())
    }
}
