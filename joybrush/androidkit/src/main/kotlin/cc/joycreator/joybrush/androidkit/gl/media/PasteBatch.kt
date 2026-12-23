package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.media.PasteBrush
import cc.joycreator.joybrush.core.media.PasteStep
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * MED-c (12-23): how a frame's blade steps are cut into runs one compute dispatch paints ([PasteBladeGl],
 * jb_paste_blade.comp), and what each step tells the shader. Pure arithmetic, tested apart from the GPU (PasteBatchTest).
 */
internal object PasteBatch {
    /** Floats a step takes in the shader's list (six vec4s). */
    const val STEP_FLOATS = 24
    /** Most steps in one dispatch, so none holds the GPU long. */
    const val MAX_STEPS = 64
    /** Cells (layer px) a run's work area grows to before the next run starts: 512 x 512. A single bigger step still gets [MAX_AREA]. */
    const val RUN_AREA = 512 * 512
    /** The largest work area at all (768 x 768, 19 MB of paint): a step past it is drawn by the passes. */
    const val MAX_AREA = 768 * 768
    /**
     * Cells a step looks at, up to which a run is the quicker way. Note 9 (queues 1356 and 1359, 24 to 440 px): a step costs
     * about 0.36 ms and 0.32 ms a thousand cells in a run, 1.0 (Scraper) to 2.1 ms (Palette knife 3) and 0.2 or less a
     * thousand by the passes; they meet near 5500. The picture is the same either way, so a stroke may change over as it goes.
     */
    const val QUICK_CELLS = 4500

    /** Whether [steps] steps that look at [cells] cells between them are quicker in runs than one by one. */
    fun quicker(cells: Long, steps: Int): Boolean = cells <= QUICK_CELLS.toLong() * steps

    /** Steps [from] until [to]; [box] = every cell they can change (layer px); [work] = the work area: x, y, width, height. */
    class Run(val from: Int, val to: Int, val box: FloatArray, val work: IntArray) { val area: Int get() = work[2] * work[3] }

    /**
     * The steps, whose boxes are [boxes] (layer px, whole), in runs, in order. Each run's work area is its steps' boxes and
     * [reach] around them (what they read). Null when some step's own area is past [MAX_AREA]: the passes draw such a frame.
     */
    fun runs(boxes: List<FloatArray>, reach: Int): List<Run>? {
        val out = ArrayList<Run>()
        var from = 0
        var box: FloatArray? = null
        for ((i, b) in boxes.withIndex()) {
            if (area(b, reach) > MAX_AREA) return null
            val u = box?.let { floatArrayOf(min(it[0], b[0]), min(it[1], b[1]), max(it[2], b[2]), max(it[3], b[3])) } ?: b.copyOf()
            if (box != null && (i - from >= MAX_STEPS || area(u, reach) > RUN_AREA)) {
                out += run(from, i, box, reach); from = i; box = b.copyOf()
            } else box = u
        }
        if (box != null) out += run(from, boxes.size, box, reach)
        return out
    }

    private fun area(b: FloatArray, reach: Int): Long = ((b[2] - b[0]).toLong() + 2 * reach) * ((b[3] - b[1]).toLong() + 2 * reach)
    private fun run(from: Int, to: Int, box: FloatArray, reach: Int) = Run(from, to, box,
        intArrayOf(box[0].toInt() - reach, box[1].toInt() - reach, (box[2] - box[0]).toInt() + 2 * reach, (box[3] - box[1]).toInt() + 2 * reach))

    /**
     * Writes [st] into [out] at [at]: what [MediaUniforms.paste] hands the passes that changes from step to step, then which
     * cells of its [box] the shader looks at. Those are a run of cells across the edge at each place along the box's longer side
     * (the edge's own slant), wide enough for everything [cc.joycreator.joybrush.core.media.PasteFootprint.orientedBox] says the
     * blade can change: a turned edge's box is mostly empty. Returns how many cells that is.
     */
    fun pack(st: PasteStep, b: PasteBrush, box: FloatArray, toothMm: Double, pxPerMm: Double, originX: Float, originY: Float, scale: Float,
             out: FloatArray, at: Int): Int {
        val half = st.bladeHalf ?: if (b.bladeHalfMm != 0.0) b.bladeHalfMm else 1.0
        val v = floatArrayOf(
            st.x.toFloat(), st.y.toFloat(), st.bladeDirX.toFloat(), st.bladeDirY.toFloat(),
            st.travelX.toFloat(), st.travelY.toFloat(), (st.bladeLen ?: if (b.bladeLenMm != 0.0) b.bladeLenMm else 1.0).toFloat(), half.toFloat(),
            (st.bladeH0 ?: 0.0).toFloat(), (st.bladeTan ?: 0.0).toFloat(),
            ((b.pressIn ?: 0.6) * toothMm * (st.pressK ?: (st.pressure * st.pressure))).toFloat(), st.lay.toFloat(),
            st.drag.toFloat(), st.slideMm.toFloat(), st.pressure.toFloat(),
        )
        v.copyInto(out, at)
        val k = pxPerMm * scale
        val wide = abs(st.bladeDirX) >= abs(st.bladeDirY)
        out[at + 15] = if (wide) 1f else 0f
        box.copyInto(out, at + 16)
        val a = if (wide) 0 else 1; val c = 1 - a                  // along and across
        val places = (box[a + 2] - box[a]).toInt(); val room = (box[c + 2] - box[c]).toInt()
        val along = if (wide) st.bladeDirX else st.bladeDirY; val across = if (wide) st.bladeDirY else st.bladeDirX
        val slope = across / along
        // How far the blade reaches either side of its middle line, measured across the box, and two cells for rounding.
        val reach = (half + max(1.0 / k, 1.2 * st.slideMm)) * k / abs(along) + 2.0
        val cx = (st.x - originX) * scale; val cy = (st.y - originY) * scale
        val mid = (if (wide) cy else cx) + (box[a] + 0.5 - (if (wide) cx else cy)) * slope
        var run = ceil(2 * reach).toInt() + 2
        var first = mid - reach - 0.5; var tilt = slope
        if (run >= room) { run = room; first = box[c] + 0.5; tilt = 0.0 }
        out[at + 20] = run.toFloat(); out[at + 21] = first.toFloat(); out[at + 22] = tilt.toFloat(); out[at + 23] = (places * run).toFloat()
        return places * run
    }

    /** The cell the shader's stepCell names for index [i] of the step packed at [at]; null past its box (the host's twin, for tests). */
    fun cell(p: FloatArray, at: Int, i: Int): Pair<Int, Int>? {
        val run = p[at + 20].toInt(); val along = i / run; val across = i - along * run
        val c = floor(p[at + 21] + p[at + 22] * along.toFloat()).toInt() + across
        val wide = p[at + 15] > 0.5f
        val x = if (wide) p[at + 16].toInt() + along else c; val y = if (wide) c else p[at + 17].toInt() + along
        return if (if (wide) c >= p[at + 17] && c < p[at + 19] else c >= p[at + 16] && c < p[at + 18]) x to y else null
    }
}
