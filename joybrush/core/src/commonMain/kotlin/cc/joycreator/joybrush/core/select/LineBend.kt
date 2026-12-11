package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * JB-5.20e D10.7 / K7 (gap G12): **Bend** on the Select box's ring, for lines. The Studio's 3x3 bend net, in the Select box:
 * nine dots in the box's own unit square, each dragged by a NUDGE `(du, dv)`; every sample of the selected lines goes
 * doc -> the box's unit square -> the lattice warp -> back through the box. The warp is the Studio's grid warp
 * (`LatticeDeformer`, `:app` mesh package): a Catmull-Rom tensor product with LINEAR end extrapolation, so it
 * interpolates (a line under a dot goes exactly where the dot went), a flat net is exactly no change, and the four corner
 * dots left alone keep the box's corners where they are. Ported, not imported: `joybrush-android` cannot see `:app`.
 *
 * Kept: time, pressure, tilt, the brush and its seed. The lean direction (`azimuth`) turns with the warp's local turn at
 * that sample. Weight is kept (a bend is local; it has no one scale). A line bent is densified first by the caller so a
 * long straight segment curves instead of keeping its two ends. A captured physical source (an imported stamp) cannot
 * bend: null, and the caller refuses in words.
 */
object LineBend {
    const val SIDE = 3
    const val HANDLES = SIDE * SIDE
    /** How far one dot may be dragged, in box widths (the Studio's `LatticeDeformer.MAX_NUDGE`). */
    const val MAX_NUDGE = 0.85

    fun restU(i: Int): Double = (i % SIDE) / (SIDE - 1).toDouble()
    fun restV(i: Int): Double = (i / SIDE) / (SIDE - 1).toDouble()

    fun clampNudge(v: Double): Double = if (v.isNaN()) 0.0 else v.coerceIn(-MAX_NUDGE, MAX_NUDGE)

    fun isFlat(nudges: DoubleArray): Boolean = nudges.all { it == 0.0 }

    // STUB (fail-first): bends nothing.
    fun eval(nudges: DoubleArray, u: Double, v: Double): Pt = Pt(u, v)
    fun apply(r: StrokeRecord, quad: List<Pt>, nudges: DoubleArray): StrokeRecord? = r

    /** The lean through the warp's local turn at (x, y): one small step along the lean, mapped. */
    private fun turnLean(azimuth: Float, x: Double, y: Double, q: Pt, map: (Double, Double) -> Pt?): Float {
        if (azimuth.isNaN()) return azimuth
        val step = 0.5
        val a = azimuth.toDouble()
        val p = map(x + cos(a) * step, y + sin(a) * step) ?: return azimuth
        val dx = p.x - q.x; val dy = p.y - q.y
        if (dx * dx + dy * dy < 1e-12) return azimuth
        return atan2(dy, dx).toFloat()
    }

    /** Uniform Catmull-Rom weights over the [SIDE] controls at [p], ghost controls linearly extrapolated. */
    private fun weights(p: Double): DoubleArray {
        val w = DoubleArray(SIDE)
        val n = SIDE - 1
        val g = p * n
        val seg = floor(g).toInt().coerceIn(0, n - 1)
        val t = g - seg; val tt = t * t; val ttt = tt * t
        tap(w, seg - 1, -0.5 * ttt + tt - 0.5 * t)
        tap(w, seg, 1.5 * ttt - 2.5 * tt + 1.0)
        tap(w, seg + 1, -1.5 * ttt + 2.0 * tt + 0.5 * t)
        tap(w, seg + 2, 0.5 * ttt - 0.5 * tt)
        return w
    }

    private fun tap(w: DoubleArray, k: Int, c: Double) {
        when {
            c == 0.0 -> {}
            k < 0 -> { w[0] += 2 * c; w[1] -= c }
            k >= SIDE -> { w[SIDE - 1] += 2 * c; w[SIDE - 2] -= c }
            else -> w[k] += c
        }
    }

    private val UNIT = listOf(Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(1.0, 1.0), Pt(0.0, 1.0))
}
