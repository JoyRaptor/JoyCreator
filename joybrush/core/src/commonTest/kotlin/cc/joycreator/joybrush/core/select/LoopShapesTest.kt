package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopShapesTest {
    private fun box(x: Double, y: Double, w: Double, h: Double) = listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + h), Pt(x, y + h))
    private fun round(cx: Double, cy: Double, r: Double) = (0 until 90).map { Pt(cx + r * cos(it * 0.0698131700797), cy + r * sin(it * 0.0698131700797)) }
    private fun covers(loop: List<Pt>, x: Int, y: Int) = SelectionMask.polygon(loop).coverage(x, y) > 127

    /** Pixels the two masks read differently. */
    private fun differ(a: SelectionMask, b: SelectionMask, w: Int, h: Int): Int {
        var n = 0
        for (y in -20 until h) for (x in -20 until w) if (abs(a.coverage(x, y) - b.coverage(x, y)) > 140) n++
        return n
    }

    @Test fun anotherLoopIsAddedWhetherItTouchesOrNot() {
        val both = LoopShapes.add(box(10.0, 10.0, 60.0, 60.0), box(50.0, 50.0, 60.0, 60.0))
        assertEquals(1, LoopShapes.contours(both).size)
        assertEquals(8, both.size, "two boxes that overlap have eight corners: $both")
        val apart = LoopShapes.add(box(10.0, 10.0, 30.0, 30.0), box(100.0, 10.0, 40.0, 30.0))
        assertEquals(2, LoopShapes.contours(apart).size)
        assertTrue(covers(apart, 20, 20) && covers(apart, 120, 20))
        assertTrue(!covers(apart, 70, 20) && !covers(apart, 70, 10), "the step between them selects nothing")
    }

    @Test fun aHoleStaysAHoleThroughMovingTurningAndMirroring() {
        val ring = LoopShapes.cut(round(200.0, 200.0, 150.0), round(200.0, 200.0, 60.0))
        assertEquals(2, LoopShapes.contours(ring).size)
        assertTrue(!covers(ring, 200, 200) && covers(ring, 100, 200) && covers(ring, 300, 200))
        for (h in listOf(Homography.translate(40.5, -7.25), Homography(doubleArrayOf(-1.0, 0.0, 400.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)),
            Homography(doubleArrayOf(0.0, -1.5, 600.0, 1.5, 0.0, 0.0, 0.0, 0.0, 1.0)))) {
            val moved = ring.map(h::apply); val c = h.apply(Pt(200.0, 200.0))
            assertEquals(2, LoopShapes.contours(moved).size)
            assertTrue(!covers(moved, c.x.toInt(), c.y.toInt()))
            val side = h.apply(Pt(100.0, 200.0)); assertTrue(covers(moved, side.x.toInt(), side.y.toInt()))
        }
    }

    @Test fun theTracedShapeIsTheShape() {
        val a = round(150.3, 140.7, 97.0); val b = listOf(Pt(20.0, 260.0), Pt(280.0, 30.0), Pt(300.0, 220.0))
        val want = SelectionMask.polygon(a).add(SelectionMask.polygon(b))
        val got = LoopShapes.add(a, b)
        assertTrue(differ(want, SelectionMask.polygon(got), 330, 300) < 12)
        assertTrue(got.size < 120, "a hundred points or so, not one a pixel: ${got.size}")
    }

    @Test fun theRestIsThePageWithoutIt() {
        val page = RectPx(0, 0, 400, 300)
        val rest = LoopShapes.rest(box(100.0, 100.0, 50.0, 50.0), page)
        assertTrue(covers(rest, 5, 5) && !covers(rest, 120, 120))
        assertEquals(box(100.0, 100.0, 50.0, 50.0).toSet(), LoopShapes.rest(rest, page).toSet(), "and back again")
        assertTrue(LoopShapes.rest(box(-10.0, -10.0, 500.0, 500.0), page).isEmpty())
    }

    @Test fun aLoopByHandIsNeverTakenApart() {
        val eight = listOf(Pt(0.0, 0.0), Pt(50.0, 50.0), Pt(100.0, 0.0), Pt(100.0, 100.0), Pt(50.0, 50.0), Pt(0.0, 100.0))
        assertEquals(listOf(eight), LoopShapes.contours(eight))
        val closed = box(0.0, 0.0, 9.0, 9.0) + Pt(0.0, 0.0)
        assertEquals(1, LoopShapes.contours(closed).size)
    }

    @Test fun withAddOnALoopGrowsThePaintSelectionAndWithCutOnItTakesAway() {
        val s = SelectionState()
        s.adoptPixels(box(0.0, 0.0, 100.0, 100.0))
        val paint = SelectionState.Reading()
        assertTrue(s.loop(box(200.0, 0.0, 50.0, 50.0), emptyList(), emptyList(), paint, adding = true))
        assertEquals(2, LoopShapes.contours(assertIs<SelectionState.Pixels>(s.current).loop).size)
        assertTrue(!s.tap(500.0, 500.0, 1.0, emptyList(), adding = true) { _, _ -> false }, "a slip while adding loses nothing")
        assertTrue(s.loop(box(20.0, 20.0, 30.0, 30.0), emptyList(), emptyList(), paint, adding = true, cutting = true))
        assertEquals(3, LoopShapes.contours(assertIs<SelectionState.Pixels>(s.current).loop).size)
        assertTrue(s.bent { x, y -> Pt(x + 3 * sin(y / 20), y) })
        val bent = assertIs<SelectionState.Pixels>(s.current).loop
        assertEquals(3, LoopShapes.contours(bent).size, "a bend keeps the pieces")
        assertTrue(!covers(bent, 38, 35) && covers(bent, 80, 80))
        s.loop(box(-50.0, -50.0, 400.0, 400.0), emptyList(), emptyList(), paint, adding = true, cutting = true)
        assertNull(s.current, "cut away whole, nothing is selected")
    }
}
