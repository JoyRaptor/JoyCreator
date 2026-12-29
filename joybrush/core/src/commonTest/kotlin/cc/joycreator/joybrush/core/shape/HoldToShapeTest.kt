package cc.joycreator.joybrush.core.shape

import cc.joycreator.joybrush.core.input.PenSample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JB-2.11b: which held strokes become shapes. Lengths are millimetres on the glass of a phone at density 2.75 (17.3 px/mm). */
class HoldToShapeTest {
    private val density = 2.75f
    private val mm = 160.0 / 25.4 * density

    /** [path] (mm) drawn at [speed] mm/s by a hand with a tremble, 240 readings a second. */
    private fun drawn(path: (Double) -> Pt, speed: Double, seed: Int = 1, zoom: Float = 1f, tremble: Double = 0.12): List<PenSample> {
        val rnd = Random(seed)
        val p = List(2001) { path(it / 2000.0) }
        val cum = Geometry.cumulative(p)
        val n = (cum.last() / speed * 240).toInt().coerceAtLeast(6)
        val a = rnd.nextDouble() * 6; val b = rnd.nextDouble() * 6
        return List(n + 1) { i ->
            val q = Geometry.pointAlong(p, cum, cum.last() * i / n * 0.999999)
            val x = q.x + tremble * sin(a + i / 9.0); val y = q.y + tremble * cos(b + i / 11.0)
            PenSample((x * mm / zoom).toFloat(), (y * mm / zoom).toFloat(), i * 1000.0 / 240, pressure = 0.5f)
        }
    }

    private fun corners(vararg c: Pt): (Double) -> Pt {
        val p = c.toList(); val cum = Geometry.cumulative(p)
        return { t -> Geometry.pointAlong(p, cum, t * cum.last() * 0.999999) }
    }

    /** Draws it, then holds with the pen trembling on the spot; the shape, if one was made. */
    private fun held(s: List<PenSample>, zoom: Float = 1f, holdMs: Long = 800, forMs: Int = 1500): Shape? {
        val h = HoldToShape(zoom, density, holdMs)
        var found: Shape? = null
        for (q in s) { h.add(q); found = found ?: h.tick(q.timeMs) }
        val last = s.last()
        for (k in 1..forMs / 10) {
            val t = last.timeMs + k * 10
            if (k % 3 == 0) h.add(last.copy(x = last.x + (0.15 * mm / zoom * sin(k / 5.0)).toFloat(), y = last.y + (0.1 * mm / zoom * cos(k / 4.0)).toFloat(), timeMs = t))
            found = found ?: h.tick(t)
        }
        return found
    }

    @Test fun aHeldLineCircleOvalBoxTriangleArcAndCurve() {
        for (seed in 1..12) for (zoom in listOf(0.4f, 1f, 5f)) {
            val say = "seed $seed zoom $zoom"
            assertIs<Shape.Line>(held(drawn(corners(Pt(5.0, 10.0), Pt(48.0, 31.0)), 120.0, seed, zoom), zoom), say)
            val c = assertIs<Shape.Ellipse>(held(drawn({ t -> Pt(40 + 14 * cos(t * 6.4), 40 + 14.5 * sin(t * 6.4)) }, 150.0, seed, zoom), zoom), say)
            assertEquals(c.rx, c.ry, say)
            assertIs<Shape.Ellipse>(held(drawn({ t -> Pt(40 + 22 * cos(t * 6.35), 40 + 11 * sin(t * 6.35)) }, 150.0, seed, zoom), zoom), say)
            assertEquals(4, assertIs<Shape.Polygon>(held(drawn(corners(Pt(10.0, 10.0), Pt(45.0, 10.4), Pt(44.6, 34.0), Pt(10.3, 33.5), Pt(10.2, 10.6)), 140.0, seed, zoom), zoom), say).corners.size, say)
            assertEquals(3, assertIs<Shape.Polygon>(held(drawn(corners(Pt(10.0, 40.0), Pt(30.0, 8.0), Pt(50.0, 41.0), Pt(10.5, 40.5)), 140.0, seed, zoom), zoom), say).corners.size, say)
            assertIs<Shape.Arc>(held(drawn({ t -> Pt(30 + 20 * cos(3.4 + t * 2.3), 30 + 20 * sin(3.4 + t * 2.3)) }, 120.0, seed, zoom), zoom), say)
            assertIs<Shape.Curve>(held(drawn({ t -> Pt(10 + 45 * t, 30 + 9 * sin(t * 2 * PI)) }, 120.0, seed, zoom), zoom), say)
        }
    }

    /** An arrow [long] mm long, pointing [deg], its head's sides [side] mm at [open] degrees; the hand misses the tip on its way back. */
    private fun arrow(long: Double, deg: Double, side: Double, open: Double, side2: Double = side, open2: Double = open, miss: Double = 0.6): (Double) -> Pt {
        val a = deg * PI / 180
        val tail = Pt(60.0, 60.0); val tip = Pt(60 + long * cos(a), 60 + long * sin(a))
        fun out(l: Double, d: Double) = Pt(tip.x - l * cos(a + d * PI / 180), tip.y - l * sin(a + d * PI / 180))
        return corners(tail, tip, out(side, open), Pt(tip.x + miss, tip.y - miss / 2), out(side2, -open2))
    }

    @Test fun aHeldArrow() {
        for (seed in 1..12) for (zoom in listOf(0.4f, 1f, 5f)) for (deg in listOf(0.0, 35.0, 90.0, 200.0, 310.0)) for (side in listOf(5.0, 9.0, 14.0)) {
            val say = "seed $seed zoom $zoom pointing $deg, side $side"
            val a = assertIs<Shape.Arrow>(held(drawn(arrow(42.0, deg, side, 32.0, side * 1.2, 40.0), 120.0, seed, zoom), zoom), say)
            val px = mm / zoom
            assertEquals(42.0 * px, Geometry.dist(a.tail, a.tip), 1.5 * px, say)
            assertEquals(Geometry.dist(a.tip, a.first), Geometry.dist(a.tip, a.second), 1e-6 * px, "an even head, $say")
            assertEquals(Geometry.dist(a.tail, a.first), Geometry.dist(a.tail, a.second), 1e-6 * px, "even about the shaft, $say")
            assertEquals(side * 1.1 * px, Geometry.dist(a.tip, a.first), 1.5 * px, say)
        }
    }

    @Test fun zigzagsTicksAndBentLinesAreNoArrows() {
        val no = mapOf(
            "a zigzag" to corners(Pt(0.0, 0.0), Pt(10.0, 30.0), Pt(20.0, 0.0), Pt(30.0, 30.0), Pt(40.0, 0.0)),
            "a flat zigzag" to corners(Pt(0.0, 0.0), Pt(40.0, 0.0), Pt(30.0, 8.0), Pt(50.0, 14.0), Pt(38.0, 20.0)),
            "both sides on one side" to corners(Pt(0.0, 0.0), Pt(40.0, 0.0), Pt(32.0, 6.0), Pt(40.0, 0.0), Pt(36.0, 9.0)),
            "a cross bar" to corners(Pt(0.0, 0.0), Pt(40.0, 0.0), Pt(40.0, 10.0), Pt(40.0, 0.0), Pt(40.0, -10.0)),
            "a head as big as the shaft" to corners(Pt(0.0, 0.0), Pt(20.0, 0.0), Pt(5.0, 12.0), Pt(20.0, 0.0), Pt(5.0, -12.0)),
        )
        for ((name, path) in no) for (seed in 1..8) assertFalse(held(drawn(path, 120.0, seed)) is Shape.Arrow, "$name, seed $seed")
    }

    /** The pen passes the tip twice, close together in a small head: each side must settle onto its own side. */
    @Test fun anArrowSettlesWithoutASideCollapsing() {
        for (side in listOf(4.0, 8.0, 15.0)) for (seed in 1..6) {
            val s = drawn(arrow(45.0, 20.0, side, 34.0), 120.0, seed)
            val shape = assertIs<Shape.Arrow>(held(s), "side $side, seed $seed")
            val settle = ShapeSettle(s, shape, 1f, density)
            val clean = settle.at(1.0)
            for (c in shape.way) assertTrue(near(clean, c.x, c.y) < 0.01, "every corner is there, side $side, seed $seed")
            for (q in clean) assertTrue((0..3).minOf { Geometry.segmentDistance(Pt(q.x.toDouble(), q.y.toDouble()), shape.way[it], shape.way[it + 1]) } < 0.01)
            val rough = settle.at(0.0)
            for (i in clean.indices) assertTrue(hypot(clean[i].x - rough[i].x, clean[i].y - rough[i].y) < 3 * mm, "nothing goes far, side $side, seed $seed")
            assertEquals(shape.tail.x, clean.first().x.toDouble(), 0.01)
            val moved = settle.at(1.0, (12 * mm).toFloat(), 0f)
            assertEquals(clean.first().x, moved.first().x, 0.01f, "it swings and grows about its tail")
        }
    }

    @Test fun onlyAfterTheHoldAndOnlyOnce() {
        val s = drawn(corners(Pt(5.0, 10.0), Pt(48.0, 31.0)), 120.0)
        val h = HoldToShape(1f, density, 800)
        s.forEach(h::add)
        val from = h.drawn().last().timeMs
        assertEquals(100L, h.msLeft(from + 700))
        assertNull(h.tick(from + 799))
        assertNotNull(h.tick(from + 800))
        assertNull(h.msLeft(from + 900))
        assertNull(h.tick(from + 5000), "one look")
        assertNull(held(s, holdMs = 0), "switched off")
        assertNotNull(held(s, holdMs = 1400, forMs = 1500))
        assertNull(held(s, holdMs = 1700, forMs = 1500), "its own time")
    }

    /** Letters and joined-up words, 3 to 9 mm tall, each held at its end for a second and a half. */
    @Test fun handwritingIsNeverAShape() {
        val letters: Map<String, (Double) -> (Double) -> Pt> = mapOf(
            "l" to { h -> corners(Pt(0.0, 0.0), Pt(0.3, h)) },
            "o" to { h -> { t -> Pt(h * .5 * cos(t * 6.4), h * .5 * sin(t * 6.4)) } },
            "c" to { h -> { t -> Pt(h * .5 * cos(-.8 - t * 4.6), h * .5 * sin(-.8 - t * 4.6)) } },
            "s" to { h -> { t -> Pt(h * .3 * sin(-t * 6.0), h * t) } },
            "D" to { h -> { t -> Pt(h * .6 * sin(t * PI), h * t) } },
            "-" to { h -> corners(Pt(0.0, 0.0), Pt(h, 0.2)) },
            "7" to { h -> corners(Pt(0.0, 0.0), Pt(h * .6, 0.0), Pt(h * .2, h)) },
        )
        for ((name, make) in letters) for (h in listOf(3.0, 5.0, 7.0, 9.0)) for (seed in 1..5)
            assertNull(held(drawn(make(h), 60.0, seed)), "$name $h mm, seed $seed")
        val words: Map<String, (Double, Double) -> (Double) -> Pt> = mapOf(
            "mmm" to { h, w -> { t -> Pt(w * t, -h * abs(sin(t * PI * w / h))) } },
            "eee" to { h, w -> { t -> val a = t * 2 * PI * w / h; Pt(w * t + h * .45 * sin(a), h * .5 * cos(a)) } },
            "uvw" to { h, w -> { t -> Pt(w * t, h * .5 * sin(t * 2 * PI * w / h)) } },
            "lll" to { h, w -> { t -> val a = t * 2 * PI * w / (h * .5); Pt(w * t + h * .2 * sin(a), h * .5 * cos(a)) } },
        )
        for ((name, make) in words) for (h in listOf(3.0, 5.0, 8.0)) for (w in listOf(14.0, 25.0, 45.0)) for (seed in 1..5)
            assertNull(held(drawn(make(h, w), 70.0, seed)), "$name $h mm tall, $w mm wide, seed $seed")
    }

    @Test fun aSlowCarefulLineIsLeftAlone() {
        for (speed in listOf(0.4, 1.0, 3.0, 6.0, 8.5)) {
            val s = drawn(corners(Pt(5.0, 10.0), Pt(25.0, 14.0)), speed)
            assertNull(held(s), "$speed mm/s, held at the end")
            val h = HoldToShape(1f, density, 800)
            assertTrue(s.none { h.add(it); h.tick(it.timeMs) != null }, "$speed mm/s, under way")
        }
        assertNotNull(held(drawn(corners(Pt(5.0, 10.0), Pt(45.0, 14.0)), 25.0)), "an unhurried one still may")
    }

    @Test fun aScribbleIsLeftAlone() {
        for (seed in 1..20) {
            val h = HoldToShape(1f, 1f, 800)
            val s = StrokeMaker.scribble(seed)
            s.forEach(h::add)
            assertNull(h.tick(s.last().timeMs + 2000), "seed $seed")
            assertTrue(h.decided)
        }
    }

    @Test fun nearlyUprightIsUprightAndALineKeepsItsSlant() {
        fun box(deg: Double): Shape.Polygon {
            val a = deg * PI / 180
            fun p(x: Double, y: Double) = Pt(40 + x * cos(a) - y * sin(a), 40 + x * sin(a) + y * cos(a))
            return assertIs<Shape.Polygon>(held(drawn(corners(p(-18.0, -12.0), p(18.0, -12.0), p(18.0, 12.0), p(-18.0, 12.0), p(-18.0, -11.5)), 140.0, tremble = 0.02)))
        }
        val c = box(2.0).corners
        assertTrue((0..3).all { abs(c[it].x - c[(it + 1) % 4].x) < 1e-6 || abs(c[it].y - c[(it + 1) % 4].y) < 1e-6 }, "$c")
        val t = box(12.0).corners
        assertTrue((0..3).none { abs(t[it].x - t[(it + 1) % 4].x) < 1 || abs(t[it].y - t[(it + 1) % 4].y) < 1 }, "$t")
        val l = assertIs<Shape.Line>(held(drawn(corners(Pt(5.0, 10.0), Pt(55.0, 11.5)), 120.0, tremble = 0.02)))
        assertEquals(1.5 * mm, l.b.y - l.a.y, 0.1 * mm)
    }

    // ── the settling ──

    private fun near(s: List<PenSample>, x: Double, y: Double) = s.minOf { hypot(it.x - x, it.y - y) }

    @Test fun itStartsAsDrawnAndEndsClean() {
        val s = drawn(corners(Pt(20.0, 10.0), Pt(45.0, 10.6), Pt(44.6, 34.0), Pt(10.3, 33.5), Pt(10.2, 10.6), Pt(19.0, 10.2)), 140.0)
        val shape = assertIs<Shape.Polygon>(held(s))
        val settle = ShapeSettle(s, shape, 1f, density)
        val rough = settle.at(0.0)
        for (q in rough) assertTrue(near(s, q.x.toDouble(), q.y.toDouble()) < 0.6 * mm, "as drawn")
        val clean = settle.at(1.0)
        assertEquals(rough.size, clean.size)
        for (c in shape.corners) assertTrue(near(clean, c.x, c.y) < 0.01, "the corner is there, not cut")
        val ring = shape.corners + shape.corners.first()
        for (q in clean) assertTrue((0..3).minOf { Geometry.segmentDistance(Pt(q.x.toDouble(), q.y.toDouble()), ring[it], ring[it + 1]) } < 0.01)
        assertTrue(hypot(clean.first().x - s.first().x, clean.first().y - s.first().y) < 1.5 * mm, "begins where the hand did, in the middle of a side")
        // No part of it jumps: from one moment to the next nothing goes further than its share of the way.
        val steps = (0..20).map { settle.at(ShapeSettle.ease(it / 20.0)) }
        for (k in 1..20) for (i in rough.indices) {
            val whole = hypot(clean[i].x - rough[i].x, clean[i].y - rough[i].y)
            assertTrue(hypot(steps[k][i].x - steps[k - 1][i].x, steps[k][i].y - steps[k - 1][i].y) <= whole * 0.16 + 0.01)
        }
    }

    @Test fun pressureTiltAndTimeStayWithTheirPlace() {
        val s = StrokeMaker.ellipse(400.0, 300.0, 100.0, 100.0, 0.0, 1.02, 3, startDeg = 40.0)
        val settle = ShapeSettle(s, assertNotNull(ShapeRecognizer.recognize(s)), 1f, 1f)
        val clean = settle.at(1.0)
        assertEquals(0.3f, clean.first().pressure, 0.02f); assertEquals(0.4f, clean.last().pressure, 0.03f)
        assertEquals(0.9f, clean[clean.size / 2].pressure, 0.03f)
        assertEquals(0.45f, clean[clean.size / 2].tilt, 0.02f)
        for (i in 1 until clean.size) assertTrue(clean[i].timeMs >= clean[i - 1].timeMs)
        assertTrue(clean[10].let { q -> Geometry.wrap(kotlin.math.atan2(q.y - 300.0, q.x - 400.0) - 40 * PI / 180) } > 0, "the way it was drawn")
    }

    @Test fun aLineSwingsAboutItsStart() {
        val s = drawn(corners(Pt(5.0, 10.0), Pt(45.0, 10.0)), 120.0, tremble = 0.02)
        val settle = ShapeSettle(s, assertNotNull(held(s)), 1f, density)
        val still = settle.at(1.0)
        assertEquals(still, settle.at(1.0, 10f, -8f), "a trembling pen moves nothing")
        val moved = settle.at(1.0, 0f, (20 * mm + 8 * density).toFloat())
        assertEquals(still.first().x, moved.first().x, 0.01f); assertEquals(still.first().y, moved.first().y, 0.01f)
        assertEquals(still.last().y + 20 * mm, moved.last().y.toDouble(), 0.5)
        val before = settle.at(1.0, 0f, 8f * density); val after = settle.at(1.0, 0f, 8f * density + 1f)
        assertTrue(hypot(after.last().x - before.last().x, after.last().y - before.last().y) < 1.1f, "it follows from where it is")
    }

    @Test fun aBoxGrowsAndTurnsAboutItsMiddleWithThePen() {
        val zoom = 2f
        val s = drawn(corners(Pt(10.0, 10.0), Pt(40.0, 10.0), Pt(40.0, 30.0), Pt(10.0, 30.0), Pt(10.0, 10.4)), 140.0, zoom = zoom, tremble = 0.02)
        val settle = ShapeSettle(s, assertNotNull(held(s, zoom)), zoom, density)
        fun box(q: List<PenSample>) = listOf(q.minOf { it.x }, q.minOf { it.y }, q.maxOf { it.x }, q.maxOf { it.y })
        val b = box(settle.at(1.0))
        // The pen is at the top left corner: pulled straight out from the middle it doubles, on the spot.
        val out = hypot(15.0, 10.0) * mm + 8 * density
        val g = box(settle.at(1.0, (-out * 15 / hypot(15.0, 10.0)).toFloat(), (-out * 10 / hypot(15.0, 10.0)).toFloat()))
        assertEquals((b[2] - b[0]) * 2f, g[2] - g[0], 3f); assertEquals((b[3] - b[1]) * 2f, g[3] - g[1], 3f)
        assertEquals(b[0] + b[2], g[0] + g[2], 1f); assertEquals(b[1] + b[3], g[1] + g[3], 1f)
        val turned = settle.at(1.0, (30 * mm).toFloat(), 0f)
        assertFalse(turned.any { hypot(it.x - settle.at(1.0)[0].x, it.y - settle.at(1.0)[0].y) < 1f }, "pulled across, it turns")
    }
}
