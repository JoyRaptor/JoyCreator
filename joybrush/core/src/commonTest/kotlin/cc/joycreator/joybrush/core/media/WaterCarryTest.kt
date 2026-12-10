package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WaterCarryTest {
    private val k = WaterCarry.keyOf("media:wet:Round", 2)

    @Test fun offEveryStrokeStartsAtItsStepAsBefore() {
        val c = WaterCarry()
        assertEquals(.8, c.startLoad(k, .8, on = false))
        c.ended(k, .3, on = false)
        assertEquals(.8, c.startLoad(k, .8, on = false))
        assertNull(c.resting(k, on = false))
    }

    @Test fun onTheNextStrokeStartsWithWhatTheLastLeftAndRunsDry() {
        val c = WaterCarry()
        assertEquals(.8, c.startLoad(k, .8, on = true))
        c.ended(k, .5, on = true)
        assertEquals(.5, c.startLoad(k, .8, on = true))
        c.ended(k, .2, on = true)
        assertEquals(.2, c.startLoad(k, .8, on = true))
        c.ended(k, 0.0, on = true)
        // Never nothing: a nearly dry brush still makes a scratchy mark.
        assertEquals(WaterCarry.FLOOR, c.startLoad(k, .8, on = true))
        assertEquals(WaterCarry.FLOOR, c.resting(k, on = true))
    }

    @Test fun anotherBrushAnotherStepOrTheJarStartsFull() {
        val c = WaterCarry()
        c.startLoad(k, .8, on = true); c.ended(k, .3, on = true)
        val other = WaterCarry.keyOf("media:wet:Wash", 2)
        assertEquals(.8, c.startLoad(other, .8, on = true), "another brush")
        c.startLoad(k, .8, on = true); c.ended(k, .3, on = true)
        assertEquals(1.0, c.startLoad(WaterCarry.keyOf("media:wet:Round", 3), 1.0, on = true), "another step")
        c.ended(WaterCarry.keyOf("media:wet:Round", 3), .4, on = true)
        c.refill()
        assertEquals(1.0, c.startLoad(WaterCarry.keyOf("media:wet:Round", 3), 1.0, on = true), "the jar")
    }

    @Test fun turningItOffThenOnStartsFullAndCarriedWaterNeverExceedsTheStep() {
        val c = WaterCarry()
        c.startLoad(k, .8, on = true); c.ended(k, .3, on = true)
        c.startLoad(k, .8, on = false)
        assertEquals(.8, c.startLoad(k, .8, on = true))
        c.ended(k, 1.4, on = true)
        assertTrue(c.startLoad(k, .8, on = true) <= .8)
    }
}
