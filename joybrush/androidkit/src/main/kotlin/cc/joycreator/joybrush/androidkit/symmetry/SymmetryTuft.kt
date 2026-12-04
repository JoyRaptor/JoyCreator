package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.TuftStroke
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.SymmetryCopy
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.TuftStamp
import cc.joycreator.joybrush.core.symmetry.SymmetryFamily
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes

/**
 * A tuft stroke and, under a symmetry guide, every copy of it (JBX-22).
 *
 * The tuft lays footprints, not dabs, so it has no [cc.joycreator.joybrush.core.symmetry.SymmetryLane]: each copy is a
 * [TuftStroke] of its own, fed the canvas's smoothed points moved into the copy's place ([SymmetryMath.apply]: the
 * position, and the lean and twist when the guide is symmetric). The seed is the lane's ([SymmetryLanes.seedFor]):
 * the same for every copy when the guide is symmetric. Every call hands back the original's footprints first, then each
 * copy's, as ONE list, which the canvas lays as ONE engine stroke: one undo step.
 *
 * With no guide it is exactly the one [TuftStroke] it wraps.
 */
class SymmetryTuft(preset: BrushPreset, seed: Long, screenPerDoc: Float, guide: Guide.Symmetry?) {

    private val symmetric = guide?.symmetric ?: true
    private val maps: List<SymmetryCopy?>
    private val strokes: List<TuftStroke>

    init {
        val copies = guide?.takeIf { it.count >= 2 }?.let { g ->
            SymmetryMath.copies(g).take(SymmetryLanes.copyCapFor(SymmetryFamily.TUFT))
        }.orEmpty()
        maps = listOf<SymmetryCopy?>(null) + copies
        strokes = maps.indices.map { i ->
            TuftStroke(preset, if (guide == null || i == 0) seed else SymmetryLanes.seedFor(guide, i, seed), screenPerDoc)
        }
    }

    /** How many copies are drawn besides the original. */
    val copies: Int get() = strokes.size - 1

    fun add(samples: List<PenSample>): List<TuftStamp> = fanOut { t, map -> t.add(moved(samples, map)) }

    fun dwell(sample: PenSample): List<TuftStamp> = fanOut { t, map -> t.dwell(map?.let { SymmetryMath.apply(sample, it, symmetric) } ?: sample) }

    fun finish(): List<TuftStamp> = fanOut { t, _ -> t.finish() }

    private fun moved(samples: List<PenSample>, map: SymmetryCopy?): List<PenSample> =
        if (map == null) samples else samples.map { SymmetryMath.apply(it, map, symmetric) }

    private inline fun fanOut(one: (TuftStroke, SymmetryCopy?) -> List<TuftStamp>): List<TuftStamp> {
        if (strokes.size == 1) return one(strokes[0], null)
        val out = ArrayList<TuftStamp>()
        for (i in strokes.indices) out += one(strokes[i], maps[i])
        return out
    }
}
