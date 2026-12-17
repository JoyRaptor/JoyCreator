package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.vector.EraserPath
import kotlin.math.hypot

/**
 * DRG-d: where a smudge stroke went over a layer holding editable lines, in document px: its dab centres (a point is kept
 * only once the smudge has moved a quarter of its widest dab from the last one) and its widest dab's radius. The lines it
 * reached drop a section at pen-up ([SmudgeTake]). The widest radius errs on the side of reaching: a section a little
 * longer becomes paint, never a copy of the line left behind. GL thread, one stroke.
 */
class SmudgeTrail {
    private val xs = ArrayList<Double>()
    private val ys = ArrayList<Double>()
    private var radius = 0.0

    fun add(dabs: List<Dab>) {
        for (d in dabs) {
            val x = d.x.toDouble(); val y = d.y.toDouble(); val r = d.radius.toDouble()
            if (!x.isFinite() || !y.isFinite() || !r.isFinite() || r <= 0.0) continue
            if (r > radius) radius = r
            val n = xs.size
            if (n > 0 && hypot(x - xs[n - 1], y - ys[n - 1]) < radius * 0.25) continue
            if (n >= MAX_POINTS) continue
            xs += x; ys += y
        }
    }

    /** The path a line eraser would take, or null when the smudge laid no dab. */
    fun path(): EraserPath? = if (xs.isEmpty() || radius <= 0.0) null else EraserPath(xs.toDoubleArray(), ys.toDoubleArray(), radius)

    private companion object {
        /** About a page across and back many times at the smallest smudge; 16 bytes a point. */
        const val MAX_POINTS = 100_000
    }
}
