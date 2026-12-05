package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.SelectionMask
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Owner report 12-04 (Note 20): "I drew, selected, and could not move or copy the selection." Paint brushes (pencil,
 * paint, airbrush, every realistic brush) make pixels, not editable lines, so a lasso round them is a PAINT selection,
 * and the host answered every paint lift with null: the box could not move, Duplicate and Copy did nothing, and the
 * person was told "Paint can't be moved or edited yet". A paint selection must lift.
 */
class SelectPaintMoveTest {

    @Test fun aPaintSelectionLiftsSoTheBoxCanMoveIt() {
        val rig = Rig()
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertNotNull("a paint selection must lift, or the box cannot move it", lift)
    }

    @Test fun aPaintSelectionCanBeLiftedAsACopy() {
        val rig = Rig()
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = true)
        assertNotNull("Duplicate lifts a copy and leaves the paint where it was", lift)
    }
}
