package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.SampledTipSet
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * DRG-d (JB-5.20e K25 and D24): a line cut into the sections something touched, every section still a recording.
 *
 * - **Smudge** ([underPath]) drops what it touches: each line its path reaches is cut at the edges of what it reached, the
 *   touched sections are baked into paint by the caller and the rest stay editable lines.
 * - **Slice** ([atCrossings]) is the eraser at width 0: a line is cut where the slice crosses its middle, and nothing goes.
 *
 * A section is the line's own samples between two of them (the same `seed`, colour, width and brush), as [InkErase]'s
 * survivors are, so each stays re-brushable and re-smoothable. Neighbouring sections SHARE their boundary sample: nothing
 * of the line is lost between them, and a section's boundary is chosen on the touched side of the cut, so a section that
 * stays a line reaches at most one sample into what the smudge touched (never a copy of the touched part left behind).
 * The first section keeps the line's id; the others are `id~2`, `id~3` in path order (the caller's cut plan gives each a
 * name and a place in time order of its own).
 *
 * Pure: no layers, no pixels, no undo.
 */
object LineSections {

    /** One section of a cut line, in path order; [touched] = under the smudge (to become paint). */
    data class Section(val record: StrokeRecord, val touched: Boolean)

    /**
     * Every line of [records] that [path] reaches (its radius plus the line's half-width), as its sections in path order.
     * An absent id was not reached. A line reached from end to end is ONE touched section holding the record itself.
     * Lines that cannot be measured (no brush, a replay that refuses, a fill shape) are absent: they are left as they are.
     */
    fun underPath(
        records: List<StrokeRecord>,
        path: EraserPath,
        sampledLookup: ((String) -> SampledTipSet?)? = null,
        brushOf: (StrokeRecord) -> BrushPreset?,
    ): Map<String, List<Section>> {
        if (records.isEmpty() || path.xs.isEmpty() || path.ys.isEmpty()) return emptyMap()
        if (!path.radius.isFinite() || path.radius <= 0.0) return emptyMap()
        val candidates = measured(records, sampledLookup, null, brushOf)
        val result = VectorEraser.erase(candidates.map { it.line!! }, path, EraseMode.PARTIAL)
        val out = LinkedHashMap<String, List<Section>>()
        for (c in candidates) {
            val survivors = result.survivors[c.record.id] ?: continue
            val n = c.record.samples.size
            val last = (c.line!!.xs.size - 1).toDouble()
            // What the smudge reached: the gaps between the pieces that survive (specks the eraser drops join the gaps).
            val touched = ArrayList<Pair<Double, Double>>()
            var at = 0.0
            for (p in survivors.sortedBy { it.from }) {
                if (p.from > at) touched += at to p.from
                at = maxOf(at, p.to)
            }
            if (at < last) touched += at to last
            if (touched.isEmpty()) continue
            // Each reached stretch as sample indices, boundaries on its own (touched) side; widened outward only when no
            // sample lies inside it, and merged when the untouched piece between two would hold fewer than two samples.
            val ranges = ArrayList<IntArray>()
            for ((from, to) in touched) {
                val a = InkErase.arcAt(c.lineArc, from)
                val b = InkErase.arcAt(c.lineArc, to)
                var s0 = if (from <= 0.0) 0 else InkErase.firstIndexAtOrAfter(c.sampleArc, a)
                var s1 = if (to >= last) n - 1 else InkErase.lastIndexAtOrBefore(c.sampleArc, b)
                if (s1 <= s0) {
                    s0 = minOf(s0, InkErase.lastIndexAtOrBefore(c.sampleArc, a))
                    s1 = maxOf(s1, InkErase.firstIndexAtOrAfter(c.sampleArc, b))
                }
                if (s1 <= s0) { s0 = maxOf(0, s0 - 1); s1 = minOf(n - 1, s0 + 1) }
                val prev = ranges.lastOrNull()
                if (prev != null && s0 - prev[1] < 1) prev[1] = maxOf(prev[1], s1) else ranges += intArrayOf(s0, s1)
            }
            // An untouched head or tail of one sample is no line: it joins the touched section beside it.
            if (ranges.first()[0] < 1) ranges.first()[0] = 0
            if (ranges.last()[1] > n - 2) ranges.last()[1] = n - 1
            if (ranges.size == 1 && ranges[0][0] == 0 && ranges[0][1] == n - 1) {
                out[c.record.id] = listOf(Section(c.record, touched = true))
                continue
            }
            val sections = ArrayList<Section>()
            fun add(from: Int, to: Int, isTouched: Boolean) {
                val id = if (sections.isEmpty()) c.record.id else "${c.record.id}~${sections.size + 1}"
                sections += Section(c.record.copy(id = id, samples = c.record.samples.subList(from, to + 1).toList()), isTouched)
            }
            var s = 0
            for (r in ranges) {
                if (r[0] > s) add(s, r[0], false)
                add(r[0], r[1], true)
                s = r[1]
            }
            if (s < n - 1) add(s, n - 1, false)
            out[c.record.id] = sections
        }
        return out
    }

    /**
     * Every line of [records] the zero-width path ([xs], [ys]) crosses, cut at those crossings into its pieces (two or
     * more), in path order; nothing is removed. A crossing within one sample of a line's end cuts nothing (no piece of one
     * sample). An absent id was not crossed. Lines that cannot be measured are absent.
     */
    fun atCrossings(
        records: List<StrokeRecord>,
        xs: DoubleArray,
        ys: DoubleArray,
        sampledLookup: ((String) -> SampledTipSet?)? = null,
        geometryOf: ((StrokeRecord) -> InkLine?)? = null,
        brushOf: (StrokeRecord) -> BrushPreset?,
    ): Map<String, List<StrokeRecord>> {
        val m = minOf(xs.size, ys.size)
        if (records.isEmpty() || m < 2) return emptyMap()
        val out = LinkedHashMap<String, List<StrokeRecord>>()
        val hit = DoubleArray(4)
        for (c in measured(records, sampledLookup, geometryOf, brushOf)) {
            val line = c.line!!
            val n = c.record.samples.size
            val cuts = HashSet<Int>()
            for (i in 0 until line.xs.size - 1) for (j in 0 until m - 1) {
                val k = segmentIntersections(line.xs[i], line.ys[i], line.xs[i + 1], line.ys[i + 1],
                    xs[j], ys[j], xs[j + 1], ys[j + 1], hit)
                for (q in 0 until k) {
                    val arc = InkErase.arcAt(c.lineArc, i + hit[q * 2])
                    val s = nearestSample(c.sampleArc, arc)
                    if (s in 1..n - 2) cuts += s
                }
            }
            if (cuts.isEmpty()) continue
            val pieces = ArrayList<StrokeRecord>()
            var from = 0
            for (s in cuts.sorted() + (n - 1)) {
                val id = if (pieces.isEmpty()) c.record.id else "${c.record.id}~${pieces.size + 1}"
                pieces += c.record.copy(id = id, samples = c.record.samples.subList(from, s + 1).toList())
                from = s
            }
            out[c.record.id] = pieces
        }
        return out
    }

    /** The records that can be measured as lines of two samples or more, with their geometry. */
    private fun measured(records: List<StrokeRecord>, sampledLookup: ((String) -> SampledTipSet?)?,
                         geometryOf: ((StrokeRecord) -> InkLine?)?,
                         brushOf: (StrokeRecord) -> BrushPreset?): List<InkErase.Candidate> = records.mapNotNull { r ->
        if (r.samples.size < 2) return@mapNotNull null
        val c = try { InkErase.classify(r, sampledLookup, geometryOf, brushOf) } catch (e: InkReplayException) { return@mapNotNull null }
        c.takeIf { it.line != null && it.line.xs.size >= 2 && it.sampleArc.size == r.samples.size }
    }

    /** The sample whose arc length is nearest [value] (the earlier on a tie). */
    private fun nearestSample(arc: DoubleArray, value: Double): Int {
        val before = InkErase.lastIndexAtOrBefore(arc, value)
        val after = InkErase.firstIndexAtOrAfter(arc, value)
        return if (value - arc[before] <= arc[after] - value) before else after
    }
}
