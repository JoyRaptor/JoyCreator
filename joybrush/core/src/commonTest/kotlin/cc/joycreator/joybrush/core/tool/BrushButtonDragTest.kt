package cc.joycreator.joybrush.core.tool

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The brush button's drag (owner, 2026-12-04): up/down = size, sideways = colour pick, back = size again. Density 1. */
class BrushButtonDragTest {
    private val eps = 1e-3f
    private fun drag(start: Float = 10f) = BrushButtonDrag(start, screenPerDoc = 1f, density = 1f)

    @Test fun aTinyWobbleIsStillATap() {
        val d = drag()
        val s = d.move(3f, -4f)
        assertEquals(BrushButtonDrag.Mode.PENDING, s.mode)
        assertEquals(BrushButtonDrag.Lift.TAP, d.lift())
    }

    @Test fun draggingUpGrowsTheBrushAndDownShrinksIt() {
        val d = drag()
        d.move(0f, -10f)                      // past the 8 dp start: the scrubber anchors here
        assertEquals(BrushButtonDrag.Mode.SIZE, d.mode)
        d.move(0f, -22f)                      // 12 px on: SizeOpacityDrag locks to size here, without a jump
        // SizeOpacityDrag locks after 12 px from the anchor, then doubles every 160 px up from that lock point.
        val up = d.move(0f, -10f - 12f - 160f)
        assertEquals(20f, up.sizePx, eps)
        val down = d.move(0f, 138f)           // 160 px below the lock point: half
        assertEquals(5f, down.sizePx, eps)
        assertEquals(BrushButtonDrag.Lift.KEEP_SIZE, d.lift())
    }

    @Test fun goingSidewaysPastTheThresholdCancelsTheSizeAndPicksColour() {
        val d = drag()
        d.move(0f, -10f)
        d.move(0f, -22f)
        d.move(0f, -10f - 12f - 160f)
        assertEquals(20f, d.sizePx, eps)
        val s = d.move(49f, -182f)
        assertEquals(BrushButtonDrag.Mode.COLOUR, s.mode)
        assertTrue(s.sizeCancelled, "the size snaps back the moment the drag turns into a colour pick")
        assertEquals(10f, s.sizePx, eps)
        assertEquals(BrushButtonDrag.Lift.TAKE_COLOUR, d.lift())
    }

    @Test fun aStraightSidewaysDragGoesStraightToColour() {
        val d = drag()
        val s = d.move(-60f, 2f)               // the strip on the right edge: the drawing is to the left
        assertEquals(BrushButtonDrag.Mode.COLOUR, s.mode)
        assertFalse(s.sizeCancelled)
    }

    @Test fun comingBackInsideCancelsTheColourAndScrubsSizeFromTheOriginalWithoutAJump() {
        val d = drag()
        d.move(60f, 0f)
        val back = d.move(30f, -40f)
        assertEquals(BrushButtonDrag.Mode.SIZE, back.mode)
        assertTrue(back.colourCancelled)
        assertEquals(10f, back.sizePx, eps)    // anchored where it came back, not at finger-down
        d.move(30f, -52f)                      // the lock, 12 px on from the re-entry
        val up = d.move(30f, -40f - 12f - 160f)
        assertEquals(20f, up.sizePx, eps)
        assertEquals(BrushButtonDrag.Lift.KEEP_SIZE, d.lift())
    }

    @Test fun theGapBetweenTheThresholdsStopsFlicker() {
        val d = drag()
        d.move(60f, 0f)
        assertEquals(BrushButtonDrag.Mode.COLOUR, d.move(40f, 0f).mode)   // between 36 and 48: still colour
        d.move(20f, 0f)
        assertEquals(BrushButtonDrag.Mode.SIZE, d.mode)
        assertEquals(BrushButtonDrag.Mode.SIZE, d.move(40f, 0f).mode)     // between: still size
    }

    @Test fun thresholdsScaleWithDensity() {
        val d = BrushButtonDrag(10f, 1f, density = 2f)
        assertEquals(BrushButtonDrag.Mode.SIZE, d.move(90f, -20f).mode)   // 90 px = 45 dp: not past 48 dp
        assertEquals(BrushButtonDrag.Mode.COLOUR, d.move(97f, -20f).mode)
    }

    @Test fun brokenNumbersAreIgnored() {
        val d = drag()
        d.move(0f, -10f)
        val s = d.move(Float.NaN, -200f)
        assertEquals(BrushButtonDrag.Mode.SIZE, s.mode)
        assertEquals(10f, s.sizePx, eps)
    }
}
