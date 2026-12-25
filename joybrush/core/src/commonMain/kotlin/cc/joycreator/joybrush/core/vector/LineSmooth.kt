package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * A line made calmer after it was drawn, by [amount]: 0 leaves it alone, half takes the bumps out, 1 is a straight line from
 * its first point to its last. A line that comes back to where it began is a loop: it closes, and 1 is a true oval.
 *
 * The line's departure from that straight line (or oval) is let flow out of it like heat, so small bumps go first and the
 * big shape last; the ends stay where they are. Every reading stays, with its pressure, tilt and time. Pure.
 */
object LineSmooth {
    fun apply(r: StrokeRecord, amount: Float): StrokeRecord {
        val s = r.samples
        val n = s.size
        if (!(amount > 0f) || n < 3 || s.any { !it.x.isFinite() || !it.y.isFinite() }) return r
        val a = amount.coerceAtMost(1f).toDouble()
        // How far along the line each reading is, 0 to 1.
        val u = DoubleArray(n)
        for (i in 1 until n) u[i] = u[i - 1] + hypot((s[i].x - s[i - 1].x).toDouble(), (s[i].y - s[i - 1].y).toDouble())
        val length = u[n - 1]
        if (!(length > 0.0)) return r
        for (i in 1 until n) u[i] /= length
        val ends = hypot((s[n - 1].x - s[0].x).toDouble(), (s[n - 1].y - s[0].y).toDouble())
        val loop = n >= 8 && ends < LOOP * length
        val heat = if (a >= 1.0) Double.POSITIVE_INFINITY else 10.0.pow(-6.0 + 7.0 * a.pow(1.25))
        val x = calm(DoubleArray(n) { s[it].x.toDouble() }, u, heat, a, loop)
        val y = calm(DoubleArray(n) { s[it].y.toDouble() }, u, heat, a, loop)
        return r.copy(samples = s.mapIndexed { i, p: PenSample -> p.copy(x = x[i].toFloat(), y = y[i].toFloat()) })
    }

    private fun calm(v: DoubleArray, u: DoubleArray, heat: Double, a: Double, loop: Boolean): DoubleArray {
        val n = v.size
        // What stays at 1: the straight line between the ends, or the loop's middle and its first harmonic (an oval).
        val rest: (Int) -> Double
        val gap = v[n - 1] - v[0]
        if (!loop) rest = { v[0] + gap * u[it] } else {
            var c0 = 0.0; var c1 = 0.0; var s1 = 0.0
            for (i in 1 until n) {
                val w = (u[i] - u[i - 1]) / 2
                for (k in i - 1..i) {
                    val f = v[k] - gap * (u[k] - 0.5)
                    c0 += w * f; c1 += 2 * w * f * cos(2 * PI * u[k]); s1 += 2 * w * f * sin(2 * PI * u[k])
                }
            }
            rest = { c0 + c1 * cos(2 * PI * u[it]) + s1 * sin(2 * PI * u[it]) }
        }
        // A loop's ends come together as it calms, so 1 closes it.
        val open: (Int) -> Double = { if (loop) gap * (u[it] - 0.5) else 0.0 }
        val d = DoubleArray(n) { v[it] - open(it) - rest(it) }
        if (heat.isInfinite()) d.fill(0.0) else repeat(2) { if (loop) flowRound(d, u, heat) else flow(d, u, heat) }
        return DoubleArray(n) { rest(it) + d[it] + open(it) * (1 - a) }
    }

    /** One implicit step of heat along [u], the two ends held at nothing. */
    private fun flow(d: DoubleArray, u: DoubleArray, heat: Double) {
        val n = d.size
        val left = DoubleArray(n); val mid = DoubleArray(n) { 1.0 }; val right = DoubleArray(n)
        for (i in 1 until n - 1) {
            val h0 = step(u, i); val h1 = step(u, i + 1)
            left[i] = -2 * heat / (h0 * (h0 + h1)); right[i] = -2 * heat / (h1 * (h0 + h1))
            mid[i] = 1 - left[i] - right[i]
        }
        d[0] = 0.0; d[n - 1] = 0.0
        solve(left, mid, right, d)
    }

    /** The same for a loop: the last reading is the first again, so the readings 0..n-2 go round (Sherman and Morrison). */
    private fun flowRound(d: DoubleArray, u: DoubleArray, heat: Double) {
        val m = d.size - 1
        val left = DoubleArray(m); val mid = DoubleArray(m); val right = DoubleArray(m)
        for (i in 0 until m) {
            val h0 = step(u, if (i == 0) m else i); val h1 = step(u, i + 1)
            left[i] = -2 * heat / (h0 * (h0 + h1)); right[i] = -2 * heat / (h1 * (h0 + h1))
            mid[i] = 1 - left[i] - right[i]
        }
        val corner = left[0]; val other = right[m - 1]
        val g = -mid[0]
        mid[0] -= g; mid[m - 1] -= corner * other / g
        val x = d.copyOf(m)
        val z = DoubleArray(m); z[0] = g; z[m - 1] = other
        solve(left, mid, right, x); solve(left, mid, right, z)
        val f = (x[0] + corner * x[m - 1] / g) / (1 + z[0] + corner * z[m - 1] / g)
        for (i in 0 until m) d[i] = x[i] - f * z[i]
        d[m] = d[0]
    }

    /** Readings on top of each other still have a place each. */
    private fun step(u: DoubleArray, i: Int) = maxOf(u[i] - u[i - 1], 1e-7)

    /** A tridiagonal system, its answer left in [d]; [left], [mid] and [right] are only read. */
    private fun solve(left: DoubleArray, mid: DoubleArray, right: DoubleArray, d: DoubleArray) {
        val n = d.size
        val c = DoubleArray(n)
        c[0] = right[0] / mid[0]; d[0] /= mid[0]
        for (i in 1 until n) {
            val m = mid[i] - left[i] * c[i - 1]
            c[i] = right[i] / m
            d[i] = (d[i] - left[i] * d[i - 1]) / m
        }
        for (i in n - 2 downTo 0) d[i] -= c[i] * d[i + 1]
    }

    /** Ends nearer than this part of the line's length are one place. */
    private const val LOOP = 0.06
}
