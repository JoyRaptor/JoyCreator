package cc.joycreator.joybrush.core.fill

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * A colour for each document pixel, which [MaskPaint] paints instead of one flat colour (GOTO-a, gradient fill).
 * Returns STRAIGHT sRGB `0xAARRGGBB`; [MaskPaint] multiplies by the coverage and opacity exactly as for a flat colour,
 * so the three composites (fill, erase, behind) and the undo story are unchanged.
 */
fun interface PixelColour {
    fun argbAt(x: Int, y: Int): Int
}

/**
 * GOTO-a: a linear or radial gradient between two or more colour stops, in document px.
 *
 * - LINEAR: colour 1 at ([x0], [y0]), the last colour at ([x1], [y1]); the line between them is the gradient's axis and
 *   every pixel takes the colour of its projection on it (clamped at the ends, so the colour runs on past them).
 * - RADIAL: colour 1 at the centre ([x0], [y0]), the last colour at the distance to ([x1], [y1]) and beyond.
 *
 * Stops are blended in straight sRGB, alpha included, so a stop with alpha 0 fades the paint out (a "to clear" gradient).
 * A 4x4 ordered dither of up to half a level is added before rounding: long gentle ramps (sky, shading under a photo)
 * otherwise show bands on an 8-bit layer. The dither is a pure function of the pixel, so a fill and its tests repeat.
 *
 * Immutable; [stops] is copied and sorted by position.
 */
class GradientShade(
    val kind: Kind,
    val x0: Double,
    val y0: Double,
    val x1: Double,
    val y1: Double,
    stops: List<Stop>,
    val dither: Boolean = true,
) : PixelColour {

    enum class Kind { LINEAR, RADIAL }

    /** A colour at [at] (0 = the start, 1 = the end). [argb] is straight sRGB with its own alpha. */
    data class Stop(val at: Float, val argb: Int)

    val stops: List<Stop> = stops.map { Stop(if (it.at.isNaN()) 0f else it.at.coerceIn(0f, 1f), it.argb) }.sortedBy { it.at }

    private val dx = x1 - x0
    private val dy = y1 - y0
    private val len2 = dx * dx + dy * dy

    init {
        require(this.stops.size >= 2) { "a gradient needs at least two colours" }
        require(x0.isFinite() && y0.isFinite() && x1.isFinite() && y1.isFinite()) { "a gradient's ends must be on the page" }
    }

    /** Where the pixel centre (x + 0.5, y + 0.5) falls along the gradient, 0..1. A zero-length axis is all colour 1. */
    fun position(x: Int, y: Int): Double {
        if (len2 <= 1e-12) return 0.0
        val px = x + 0.5 - x0
        val py = y + 0.5 - y0
        val t = when (kind) {
            Kind.LINEAR -> (px * dx + py * dy) / len2
            Kind.RADIAL -> sqrt((px * px + py * py) / len2)
        }
        return if (t.isNaN()) 0.0 else t.coerceIn(0.0, 1.0)
    }

    override fun argbAt(x: Int, y: Int): Int {
        val t = position(x, y)
        var hi = 1
        while (hi < stops.size - 1 && stops[hi].at < t) hi++
        val a = stops[hi - 1]
        val b = stops[hi]
        val span = (b.at - a.at).toDouble()
        val f = if (span <= 1e-9) (if (t >= b.at) 1.0 else 0.0) else ((t - a.at) / span).coerceIn(0.0, 1.0)
        val d = if (dither) BAYER[(y and 3) * 4 + (x and 3)] else 0.0
        return (channel(a.argb, b.argb, 24, f, d) shl 24) or (channel(a.argb, b.argb, 16, f, d) shl 16) or
            (channel(a.argb, b.argb, 8, f, d) shl 8) or channel(a.argb, b.argb, 0, f, d)
    }

    private fun channel(a: Int, b: Int, shift: Int, f: Double, d: Double): Int {
        val ca = (a ushr shift) and 0xFF
        val cb = (b ushr shift) and 0xFF
        if (ca == cb) return ca   // a flat run stays exactly its colour: no dither noise where nothing changes
        return floor(ca + (cb - ca) * f + 0.5 + d).toInt().coerceIn(0, 255)
    }

    companion object {
        /** 4x4 Bayer thresholds centred on zero, within (-0.5, 0.5): at most half a level either way. */
        private val BAYER = doubleArrayOf(0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0)
            .map { (it + 0.5) / 16.0 - 0.5 }.toDoubleArray()

        /** Evenly spaced stops for [colours] (two or more), colour 1 first. */
        fun even(colours: List<Int>): List<Stop> {
            require(colours.size >= 2) { "a gradient needs at least two colours" }
            return colours.mapIndexed { i, c -> Stop(i / (colours.size - 1).toFloat(), c) }
        }
    }
}
