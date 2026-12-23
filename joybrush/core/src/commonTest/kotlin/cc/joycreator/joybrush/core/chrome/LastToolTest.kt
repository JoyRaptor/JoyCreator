package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LastToolTest {
    private val t = LastTool()
    private fun brush(id: String, size: Float = 5f, slot: ToolSlot = ToolSlot.BRUSH) = LastTool.Hand(LastTool.Kind.BRUSH, slot, SlotState(id, size, 1f))
    private val select = LastTool.Hand(LastTool.Kind.SELECT)

    @Test fun itGoesBackAndForth() {
        assertNull(t.back(brush("pencil")), "nothing else used yet")
        t.used(brush("eraser", slot = ToolSlot.ERASER))
        assertEquals("pencil", t.back(brush("eraser", slot = ToolSlot.ERASER))?.state?.brushId)
        assertEquals("eraser", t.back(brush("pencil"))?.state?.brushId)
    }

    @Test fun onlyWhatWasUsedCounts() {
        t.used(brush("pencil"))
        assertEquals("pencil", t.back(brush("marker"))?.state?.brushId, "sable and oil were looked at in between, never used")
    }

    @Test fun aNewSizeIsTheSameToolAndTheLatestOneComesBack() {
        t.used(brush("pencil", 5f)); t.used(brush("pencil", 9f)); t.used(select)
        assertEquals(9f, t.back(select)?.state?.sizePx)
    }
}
