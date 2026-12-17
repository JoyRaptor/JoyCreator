package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.brush.BrushInput
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.InputCurve
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** BRUSH-UI item 2: the hover outline is the largest or the smallest mark the brush can make, by the owner's setting. */
class HoverReachTest {
    private fun brush(size: Param, jitter: Float = 0f, minPx: Float = 1f) =
        BrushPreset(id = "t", name = "t", size = size, sizeJitter = jitter, tip = TipSpec(minPx = minPx))

    @Test fun aBrushWhoseSizeNeverChangesHasOneOutline() {
        val b = brush(Param(40f))
        assertEquals(40f, HoverReach.diameter(b, 0.3f, largest = true))
        assertEquals(40f, HoverReach.diameter(b, 0.3f, largest = false))
    }

    @Test fun pressureSizedInkIsFullAtTheHardestPressAndThinAtTheLightest() {
        // Size follows pressure straight from 10 % to 100 %.
        val b = brush(Param(40f, listOf(InputCurve(BrushInput.pressure, listOf(listOf(0f, 0.1f), listOf(1f, 1f))))))
        assertEquals(40f, HoverReach.diameter(b, 0f, largest = true), 0.01f)
        val small = HoverReach.diameter(b, 0f, largest = false)
        assertTrue(small < 6f && small > 4f, "the lightest press of a 10..100 % pressure size is about 4-5 px, was $small")
    }

    @Test fun speedThatThinsTheLineIsCountedToo() {
        // Krita-style: the faster, the thinner (100 % still, 20 % at full speed).
        val b = brush(Param(30f, listOf(InputCurve(BrushInput.speed, listOf(listOf(0f, 1f), listOf(1f, 0.2f))))))
        assertEquals(30f, HoverReach.diameter(b, 0f, largest = true), 0.01f)
        assertEquals(6f, HoverReach.diameter(b, 0f, largest = false), 0.01f)
    }

    @Test fun theOutlineFollowsTheTiltThePenHasNow() {
        // Wider as the pen lies over (tilt 0 = upright = 50 %, flat = 100 %).
        val b = brush(Param(20f, listOf(InputCurve(BrushInput.tilt, listOf(listOf(0f, 0.5f), listOf(1f, 1f))))))
        assertEquals(10f, HoverReach.diameter(b, 0f, largest = true), 0.01f)
        assertTrue(HoverReach.diameter(b, 1.2f, largest = true) > 17f)
    }

    @Test fun sizeJitterWidensTheLargestAndNarrowsTheSmallest() {
        val b = brush(Param(20f), jitter = 0.25f)
        assertEquals(25f, HoverReach.diameter(b, 0f, largest = true), 0.01f)
        assertEquals(15f, HoverReach.diameter(b, 0f, largest = false), 0.01f)
    }

    @Test fun theTipsFloorIsKept() {
        val b = brush(Param(10f, listOf(InputCurve(BrushInput.pressure, listOf(listOf(0f, 0f), listOf(1f, 1f))))), minPx = 2f)
        assertEquals(2f, HoverReach.diameter(b, 0f, largest = false))
    }
}
