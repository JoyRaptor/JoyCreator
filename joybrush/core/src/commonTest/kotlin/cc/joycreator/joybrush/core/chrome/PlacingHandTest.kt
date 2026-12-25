package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlacingHandTest {
    private val p = PlacingHand()
    private val brush = LastTool.Hand(LastTool.Kind.BRUSH, ToolSlot.BRUSH, SlotState("pencil", 5f, 1f))

    @Test fun theBrushComesBackOnceThePhotoIsDown() {
        p.begin(brush); p.holding()
        assertEquals(brush, p.back())
        assertNull(p.back(), "only once: the next selection is the person's own")
    }

    @Test fun aSecondPhotoBroughtInMeanwhileStillGoesBackToTheBrush() {
        p.begin(brush); p.holding()
        p.begin(LastTool.Hand(LastTool.Kind.SELECT)); p.holding()
        assertEquals(brush, p.back())
    }

    @Test fun selectTakenByHandStays() {
        p.begin(LastTool.Hand(LastTool.Kind.SELECT)); p.holding()
        assertNull(p.back())
        p.begin(brush); p.holding(); p.forget()
        assertNull(p.back())
    }

    @Test fun anOlderSelectionEndingIsNotThePhotoGoingDown() {
        p.begin(brush)
        assertNull(p.back())
        p.holding()
        assertEquals(brush, p.back())
    }

    @Test fun aPhotoThatCouldNotBePlacedGivesTheBrushBackToo() {
        p.begin(brush)
        assertEquals(brush, p.back(nothingPlaced = true))
    }
}
