package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A line made calmer after it was drawn: bumps first, then a straight line, or an oval when it goes round. */
class LineSmoothTest {
    private fun rec(n: Int, at: (Double) -> Pair<Double, Double>) = StrokeRecord("a", "ink", 7L, 0f, 1f,
        List(n) { i -> val (x, y) = at(i / (n - 1.0)); PenSample(x.toFloat(), y.toFloat(), i * 8.0, 0.2f + 0.6f * i / n, tilt = 0.3f) })

    /** A long gentle arch with a tremble on it. */
    private fun shaky() = rec(301) { t -> 600 * t to 120 * sin(PI * t) + 3 * sin(2 * PI * 40 * t) }
    private fun off(r: StrokeRecord, y: (Double) -> Double) = r.samples.maxOf { abs(it.y - y(it.x.toDouble())) }

    @Test fun nothingIsNothing() {
        val r = shaky()
        assertSame(r, LineSmooth.apply(r, 0f))
        assertSame(r, LineSmooth.apply(r, Float.NaN))
    }

    @Test fun halfTakesTheBumpsOutAndLeavesTheShape() {
        val r = LineSmooth.apply(shaky(), 0.5f)
        val arch = { x: Double -> 120 * sin(PI * x / 600) }
        assertTrue(off(shaky(), arch) > 2.8)
        assertTrue(off(r, arch) < 4.0, "the arch is still there: ${off(r, arch)}")
        val third = LineSmooth.apply(shaky(), 0.3f)
        assertTrue(off(third, arch) < 1.0, "the tremble is gone: ${off(third, arch)}")
    }

    @Test fun allTheWayIsAStraightLineBetweenTheEnds() {
        val was = shaky(); val r = LineSmooth.apply(was, 1f)
        assertEquals(0.0, off(r) { 0.0 }, 1e-3)
        for ((a, b) in was.samples.zip(r.samples)) assertEquals(a.copy(x = 0f, y = 0f), b.copy(x = 0f, y = 0f), "pressure, tilt and time stay")
        for (i in 1 until r.samples.size) assertTrue(r.samples[i].x >= r.samples[i - 1].x)
    }

    @Test fun theEndsStayAndMoreIsAlwaysCalmer() {
        val was = shaky()
        var last = Double.MAX_VALUE
        for (k in 1..20) {
            val r = LineSmooth.apply(was, k / 20f)
            for (e in listOf(0, 300)) assertEquals(0.0, hypot((r.samples[e].x - was.samples[e].x).toDouble(), (r.samples[e].y - was.samples[e].y).toDouble()), 1e-3)
            val long = (1 until 301).sumOf { hypot((r.samples[it].x - r.samples[it - 1].x).toDouble(), (r.samples[it].y - r.samples[it - 1].y).toDouble()) }
            assertTrue(long <= last + 1e-3, "at $k: $long after $last"); last = long
        }
        assertEquals(600.0, last, 0.01)
    }

    @Test fun aLoopBecomesAnOvalAndCloses() {
        // A hand's ring, wider than tall, with a wobble, stopping a little short of where it began.
        val ring = rec(201) { t -> val w = 2 * PI * t * 0.985; val r = 1 + 0.05 * sin(7 * w)
            300 + 200 * r * cos(w) to 300 + 120 * r * sin(w) }
        val one = LineSmooth.apply(ring, 1f).samples
        assertEquals(0.0, hypot((one.first().x - one.last().x).toDouble(), (one.first().y - one.last().y).toDouble()), 0.01)
        assertEquals(400.0, (one.maxOf { it.x } - one.minOf { it.x }).toDouble(), 30.0)
        assertEquals(240.0, (one.maxOf { it.y } - one.minOf { it.y }).toDouble(), 25.0)
        // Half way: the wobble is less, the ring is no smaller.
        val half = LineSmooth.apply(ring, 0.6f).samples
        assertTrue(half.maxOf { it.x } - half.minOf { it.x } > 370)
        assertTrue(half.all { it.x.isFinite() && it.y.isFinite() })
    }

    @Test fun oddLinesComeThroughWhole() {
        val dot = rec(5) { 10.0 to 10.0 }
        assertSame(dot, LineSmooth.apply(dot, 1f))
        val two = rec(2) { 100 * it to 0.0 }
        assertSame(two, LineSmooth.apply(two, 1f))
        // A pen that rested: many readings in one place, twice.
        val rested = rec(60) { t -> val x = if (t < 0.4) 0.0 else if (t < 0.6) (t - 0.4) * 500 else 100.0; x to if (x == 50.0) 20.0 else 0.0 }
        for (a in listOf(0.1f, 0.5f, 0.99f, 1f)) assertTrue(LineSmooth.apply(rested, a).samples.all { it.x in -1f..101f && it.y in -21f..21f })
        val lost = shaky().let { r -> r.copy(samples = r.samples + r.samples.last().copy(x = Float.NaN)) }
        assertSame(lost, LineSmooth.apply(lost, 0.5f))
    }
}
