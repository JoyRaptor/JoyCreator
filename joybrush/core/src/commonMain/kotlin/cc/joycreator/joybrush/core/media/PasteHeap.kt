package cc.joycreator.joybrush.core.media

import kotlin.math.max

/**
 * When a heaping brush ([PasteBrush.heapNow], OIL-KNIFE ledger E2) pushes thick wet paint ahead and squeezes it out at its
 * sides (jb_paste_dab.frag, built with JB_PASTE_HEAP). Not every step: one step in [every] draws the heap, standing for
 * the steps since the last one ([PasteStep.heapSteps], [PasteStep.heapSlideMm]); the shader compounds one step's shares
 * over them and pushes the paint as far as they slid together. Every other step draws the program it had before the heap,
 * over the box it had before. Drawn on every step (with bilinear reads) the heap made Oil round 41 % and Impasto flat 55 %
 * slower a frame on the Note 9 (2026-12-04), and the owner's rule is that the big brushes only ever get faster.
 * Lab twin: paste.js `PASTE_HEAP`, `heapCadence`.
 */
object PasteHeap {
    /** One step in this many draws the heap. */
    const val EVERY = 5

    /** Bench only (`jb_paste_heap_every`): the heap on one step in this many, to measure what each spacing costs. */
    var every: Int = EVERY

    /**
     * The farthest a heap step pushes paint ahead (mm): a heap step comes sooner once the steps since the last have slid
     * this far, so the shader's reads stay within its reach (MediaLayerEngine HEAP_READ_PX, layer px).
     */
    const val MAX_AHEAD_MM = 2.0

    /** From this far eased off ([PasteStep.lift]) every step draws the heap, so it is left where the brush stops. */
    const val LIFT_EVERY_STEP = 0.2

    /** How far squeezed paint moves outward in a step, of the brush's half-width (jb_paste_dab.frag u_heapSide). */
    const val SIDE_REACH = 0.15

    /** How far (mm) a heap step squeezes paint outward past where it lay: a share of the half-width, at least one step. */
    fun sideMm(st: PasteStep): Double = max(st.slideMm, SIDE_REACH * st.halfW)
}

/**
 * One stroke's count toward its next heap step ([PasteHeap]). While the pen eases off ([PasteStep.lift] at least
 * [PasteHeap.LIFT_EVERY_STEP]) every step draws the heap: one big push on the last steps threw the heap ahead of where the
 * brush stopped (lab sheet oilheap, 2026-12-05), and that end is a short stretch of a stroke.
 */
class PasteHeapCadence(private val every: Int = PasteHeap.every) {
    private var steps = 0
    private var slideMm = 0.0

    /** Counts one step sliding [slide] mm at [lift]. Returns how many steps and how far (mm) this one heaps for, or null. */
    fun next(slide: Double, lift: Double = 0.0): Pair<Int, Double>? {
        steps++
        slideMm += slide
        if (steps < max(1, every) && slideMm < PasteHeap.MAX_AHEAD_MM && lift < PasteHeap.LIFT_EVERY_STEP) return null
        return (steps to slideMm).also { steps = 0; slideMm = 0.0 }
    }
}
