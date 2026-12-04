package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.core.brush.AngleFrame
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.DualMask
import cc.joycreator.joybrush.core.brush.SampledTipSet
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.symmetry.SymmetryLane
import cc.joycreator.joybrush.core.vector.InkReplay
import cc.joycreator.joybrush.core.vector.LiftShape
import cc.joycreator.joybrush.core.vector.ShapedReplayLimits

/**
 * The lift's redraw of a stroke that shapes its whole length (Unibrush U6: taper, dashes), for ONE stroke or for every
 * copy of a symmetry stroke (JBX-22).
 *
 * Each lane is redrawn from its OWN recording, in its own frame and with its own scatter handedness, so a copy's taper
 * and dashes are the original's seen in the copy's place. The lanes' dabs come back as ONE list with the original's
 * stroke-wide numbers (lane 0's), because the canvas begins ONE engine stroke for the whole fan-out: one undo step.
 *
 * All or nothing: if any lane cannot be shaped (past its allowances), [shaped] is null and the canvas keeps every copy
 * as drawn, never some copies shaped and some plain.
 */
class SymmetryLiftShape private constructor(private val lanes: List<Lane>) {

    /** One lane's recording, and how its live lane drew it. */
    class Lane(val record: StrokeRecord, val frame: AngleFrame = AngleFrame.IDENTITY, val flipAcross: Boolean = false)

    /** Every lane shaped, in lane order; null when any of them cannot be. */
    fun shapedEach(preset: BrushPreset, sampled: SampledTipSet?, dual: DualMask?,
                   limits: ShapedReplayLimits = LiftShape.LIMITS): List<InkReplay.Replayed>? =
        each { LiftShape.shaped(it.record, preset, sampled, dual, limits, it.frame, it.flipAcross) }

    /** The whole fan-out shaped, as one list of dabs with lane 0's stroke numbers; null when any lane cannot be shaped. */
    fun shaped(preset: BrushPreset, sampled: SampledTipSet?, dual: DualMask?,
               limits: ShapedReplayLimits = LiftShape.LIMITS): InkReplay.Replayed? =
        joined(shapedEach(preset, sampled, dual, limits))

    /** The whole fan-out unshaped, as drawn: the fallback when the shaped redraw fails at the lift. */
    fun plain(preset: BrushPreset, sampled: SampledTipSet?, dual: DualMask?): InkReplay.Replayed? =
        joined(each { LiftShape.plain(it.record, preset, sampled, dual, it.frame, it.flipAcross) })

    private inline fun each(one: (Lane) -> InkReplay.Replayed?): List<InkReplay.Replayed>? {
        val out = ArrayList<InkReplay.Replayed>(lanes.size)
        for (lane in lanes) out += one(lane) ?: return null
        return out
    }

    private fun joined(each: List<InkReplay.Replayed>?): InkReplay.Replayed? {
        if (each == null) return null
        if (each.size == 1) return each[0] // one stroke: exactly its own replay, as before symmetry
        val first = each[0]
        return InkReplay.Replayed(each.flatMap { it.dabs }, first.strokeHardness, first.strokeOpacity, first.strokeGrain)
    }

    companion object {
        /** An ordinary stroke: its one recording, drawn in no frame. Null when there is no recording. */
        fun single(record: StrokeRecord?): SymmetryLiftShape? = record?.let { SymmetryLiftShape(listOf(Lane(it))) }

        /**
         * A symmetry stroke: one recording per lane, in lane order. Null when they do not line up one to one (a lane
         * whose recording is missing is never shaped against another lane's frame).
         */
        fun lanes(records: List<StrokeRecord>, lanes: List<SymmetryLane>): SymmetryLiftShape? =
            if (records.isEmpty() || records.size != lanes.size) null
            else SymmetryLiftShape(records.indices.map { Lane(records[it], lanes[it].frame, lanes[it].flipAcross) })
    }
}
