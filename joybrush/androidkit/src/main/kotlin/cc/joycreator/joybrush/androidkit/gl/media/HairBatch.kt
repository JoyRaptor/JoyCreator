package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.media.PasteBrush
import cc.joycreator.joybrush.core.media.PasteStep
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * MED-f (12-23): what each step of a hair brush (or the trowel) tells jb_paste_hair.comp, and how far a frame's steps read.
 * Cut into runs by [PasteBatch.runs]. Pure arithmetic, tested apart from the GPU (HairBatchTest).
 */
internal object HairBatch {
    /** Floats a step takes in the shader's list (seven vec4s). */
    const val STEP_FLOATS = 28
    /** Heap pushes of a step that draws none. */
    val NO_HEAP = IntArray(6)

    /** Writes [st] at [at] of [out]: what [MediaUniforms.paste] and [MediaUniforms.pasteHeap] hand the passes that changes
     *  from step to step, then its [box] (layer cells: first, then size). [ofs]: a heap step's pushes, or [NO_HEAP]. */
    fun pack(st: PasteStep, b: PasteBrush, box: FloatArray, ofs: IntArray, out: FloatArray, at: Int) {
        floatArrayOf(
            st.x.toFloat(), st.y.toFloat(), st.wDirX.toFloat(), st.wDirY.toFloat(),
            st.lDirX.toFloat(), st.lDirY.toFloat(), st.halfW.toFloat(), st.len.toFloat(),
            st.lenMax.toFloat(), st.pressure.toFloat(), st.slideMm.toFloat(), (st.thick ?: b.thickMm).toFloat(),
            (st.fingers ?: b.fingers ?: 1.0).toFloat(), st.lift.toFloat(), st.land.toFloat(), st.lean.toFloat(),
            st.curve.toFloat(), st.heapSteps.toFloat(), ofs[0].toFloat(), ofs[1].toFloat(),
            ofs[2].toFloat(), ofs[3].toFloat(), ofs[4].toFloat(), ofs[5].toFloat(),
            box[0], box[1], box[2] - box[0], box[3] - box[1],
        ).copyInto(out, at)
    }

    /**
     * How far past its box (layer px) a step reads: the surface taps ([scale] x 8 px away, bilinear), the pull a little way
     * back along the hairs, and a heap step's farthest push ([ofs]). Never less than [PASTE_REACH][cc.joycreator.joybrush.core.media.MediaAtlasPlacement.PASTE_REACH].
     */
    fun reach(st: PasteStep, ofs: IntArray, scale: Float, pxPerMm: Double, least: Int): Int {
        val push = max(max(abs(ofs[0]), abs(ofs[1])), max(abs(ofs[4]) + abs(ofs[2]), abs(ofs[5]) + abs(ofs[3])))
        return max(max(least, ceil(8 * scale).toInt() + 4), max(ceil(0.5 * st.slideMm * pxPerMm * scale).toInt() + 2, push + 2))
    }
}
