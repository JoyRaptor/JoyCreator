package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.androidkit.tools.FillPenRaster
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.symmetry.SymmetryFamily
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes

/**
 * The fill pen's shape and, under a symmetry guide, every copy of it, as ONE shape (JBX-22).
 *
 * Each copy is the fill pen's own outline of the pen's samples moved into the copy's place; the copies are joined by
 * coverage ([SelectionMask.add], a per-pixel max), so where they overlap the paint goes on once. The canvas plans and
 * commits the joined shape exactly as it does one shape: one `replaceTiles`, one undo step, and the fill pen's own size
 * limits apply to the whole of it (a fan-out too large to fill is said in words, never half-filled).
 *
 * With no guide it is exactly [FillPenRaster.prepare].
 */
object SymmetryFill {
    fun prepare(samples: List<PenSample>, smoothing: Float, screenPerDoc: Float, guide: Guide.Symmetry?,
                actualStabilizer: cc.joycreator.joybrush.core.input.StabilizerSpec? = null): SelectionMask {
        var shape = FillPenRaster.prepare(samples, smoothing, screenPerDoc, actualStabilizer)
        if (guide == null || guide.count < 2) return shape
        for (copy in SymmetryMath.copies(guide).take(SymmetryLanes.copyCapFor(SymmetryFamily.FILL))) {
            val moved = samples.map { SymmetryMath.apply(it, copy, guide.symmetric) }
            shape = shape.add(FillPenRaster.prepare(moved, smoothing, screenPerDoc, actualStabilizer))
        }
        return shape
    }
}
