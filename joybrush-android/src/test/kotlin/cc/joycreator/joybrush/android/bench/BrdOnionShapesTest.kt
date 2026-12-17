package cc.joycreator.joybrush.android.bench

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BRD onion bench: the three frame shapes stay in the board, read as strokes, and differ from each other. */
class BrdOnionShapesTest {
    private val cx = 500f; private val cy = 400f; private val r = 120f

    @Test fun everyShapeStaysInsideItsBox() {
        for (i in 0..2) for ((x, y) in BrdOnionShapes.shape(i, cx, cy, r)) {
            assertTrue("shape $i point $x,$y escaped the box", abs(x - cx) <= r + 0.01f && abs(y - cy) <= r + 0.01f)
        }
    }

    @Test fun pointsAreCloseEnoughToReadAsAStroke() {
        for (i in 0..2) BrdOnionShapes.shape(i, cx, cy, r).zipWithNext().forEach { (a, b) ->
            assertTrue("shape $i has a gap", hypot(b.first - a.first, b.second - a.second) <= BrdOnionShapes.STEP + 0.01f)
        }
    }

    @Test fun barRunsEdgeToEdgeInSteps() {
        val b = BrdOnionShapes.bar(10f, 910f, 300f)
        assertEquals(10f, b.first().first, 0.01f); assertEquals(910f, b.last().first, 0.01f)
        b.zipWithNext().forEach { (p, q) -> assertTrue(q.first - p.first <= BrdOnionShapes.STEP + 0.01f && p.second == 300f) }
    }

    @Test fun shapesAreClosedAndDifferent() {
        val all = (0..2).map { BrdOnionShapes.shape(it, cx, cy, r) }
        for (s in all) { assertEquals(s.first().first, s.last().first, 0.01f); assertEquals(s.first().second, s.last().second, 0.01f) }
        assertEquals("the three shapes must all differ", 3, all.toSet().size)
    }
}
