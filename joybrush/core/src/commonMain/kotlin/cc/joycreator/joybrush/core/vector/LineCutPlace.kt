package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.input.Angles
import cc.joycreator.joybrush.core.input.PenSample
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.round

/**
 * Where in a pen's own readings a place on the line drawn from them is.
 *
 * Distance along the two is not enough: a slow hand trembles and smoothing takes the trembling out, so its readings travel
 * much further than the line does, and unevenly. The place is the point of the readings' path nearest the place on the
 * line; how far along it is only decides between arms of a line that crosses itself or runs back over itself.
 *
 * A place is a fractional reading: 3.25 is a quarter of the way from reading 3 to reading 4.
 */
internal class LineCutPlace(private val samples: List<PenSample>, private val sampleArc: DoubleArray,
                            private val line: InkLine, private val lineArc: DoubleArray) {
    private val last = samples.size - 1

    /** The place of fractional point [param] of the line. */
    fun at(param: Double): Double {
        if (last < 1) return 0.0
        val end = line.xs.size - 1
        if (param.isNaN() || param <= 0.0) return 0.0
        if (param >= end) return last.toDouble()
        val i = param.toInt().coerceAtMost(end - 1)
        val f = param - i
        val x = line.xs[i] + f * (line.xs[i + 1] - line.xs[i]); val y = line.ys[i] + f * (line.ys[i + 1] - line.ys[i])
        val along = InkErase.arcAt(lineArc, param)
        val scale = if (sampleArc[last] > 0.0) lineArc[end] / sampleArc[last] else 0.0
        var best = Double.POSITIVE_INFINITY; var place = 0.0
        for (s in 0 until last) {
            val ax = samples[s].x.toDouble(); val ay = samples[s].y.toDouble()
            val dx = samples[s + 1].x - ax; val dy = samples[s + 1].y - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0.0) (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val off = hypot(ax + t * dx - x, ay + t * dy - y)
            val drift = ARC_WEIGHT * ((sampleArc[s] + t * (sampleArc[s + 1] - sampleArc[s])) * scale - along)
            val cost = off * off + drift * drift
            if (cost < best) { best = cost; place = s + t }   // a reading with no place gives NaN, which is never less
        }
        if (best.isInfinite()) return InkErase.lastIndexAtOrBefore(sampleArc, along).toDouble()
        val whole = round(place)
        return if (abs(place - whole) < SNAP) whole else place
    }

    /**
     * The readings from [from] to [to]: the pen's own, out to the one just past each cut. When that one is further than
     * [REACH_PX] past it (a fast hand, readings far apart) a reading is made at the cut instead, or the ink that was rubbed
     * out would still be there. Two readings or more, or none.
     */
    fun between(from: Double, to: Double): List<PenSample> {
        if (!(to > from)) return emptyList()
        val first = floor(from).toInt(); val end = ceil(to).toInt()
        val out = samples.subList(first, end + 1).toMutableList()
        if (gap(end, to) > REACH_PX) out[out.size - 1] = made(to)
        if (gap(first, from) > REACH_PX) out[0] = made(from)
        return out
    }

    /** The reading nearest [place] (the earlier on a tie) when it is within [REACH_PX], else [place] itself. */
    fun nearest(place: Double): Double {
        val a = floor(place); val b = ceil(place)
        val da = gap(a.toInt(), place); val db = gap(b.toInt(), place)
        return if (minOf(da, db) > REACH_PX) place else if (da <= db) a else b
    }

    private fun gap(reading: Int, place: Double): Double {
        val p = made(place)
        return hypot((samples[reading].x - p.x).toDouble(), (samples[reading].y - p.y).toDouble())
    }

    private fun made(place: Double): PenSample {
        val i = floor(place).toInt().coerceIn(0, last); val t = (place - i).toFloat()
        val a = samples[i]
        if (t <= 0f || i == last) return a
        val b = samples[i + 1]
        return b.copy(x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t, timeMs = a.timeMs + (b.timeMs - a.timeMs) * t,
            pressure = a.pressure + (b.pressure - a.pressure) * t, tilt = a.tilt + (b.tilt - a.tilt) * t,
            azimuth = Angles.lerp(a.azimuth, b.azimuth, t), barrel = Angles.lerp(a.barrel, b.barrel, t))
    }

    private companion object {
        /** What a pixel of difference in distance along counts against a pixel of distance: enough to tell arms apart. */
        const val ARC_WEIGHT = .1
        const val REACH_PX = 2.0
        const val SNAP = 1e-3
    }
}
