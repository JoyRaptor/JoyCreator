package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** JB-sel2: a picture borrows Select; the tool that was in the hand comes back when the picture is let go. */
class LentSelectTest {
    private val brush = LastTool.Hand(LastTool.Kind.BRUSH, ToolSlot.BRUSH)
    private val select = LastTool.Hand(LastTool.Kind.SELECT)

    @Test fun theBrushComesBackOnce() {
        val l = LentSelect(); l.lend(brush)
        assertEquals(brush, l.back())
        assertNull(l.back())
    }

    @Test fun aSecondPictureBeforeTheFirstIsLetGoKeepsTheBrush() {
        val l = LentSelect(); l.lend(brush); l.lend(select)
        assertEquals(brush, l.back())
    }

    @Test fun selectChosenByThePersonStays() {
        val l = LentSelect(); l.lend(select)
        assertNull(l.back())
        l.lend(brush); l.forget()
        assertNull(l.back())
    }
}
