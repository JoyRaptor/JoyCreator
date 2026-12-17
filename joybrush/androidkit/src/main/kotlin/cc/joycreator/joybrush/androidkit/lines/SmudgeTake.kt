package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.EraserPath
import cc.joycreator.joybrush.core.vector.LineSections

/**
 * DRG-d: what a smudge takes from one plane's lines (JB-5.20e K25). Each line it reached is cut at the edges of what it
 * reached ([cuts], the line erasers' cut: the first piece keeps the line's name, the others get free names of their own),
 * and the pieces it touched are [bake]d into paint. A line reached end to end is baked whole, uncut. Locked lines and
 * lines placed from a capture are left alone (the smudge paints over them, as before). Pure.
 */
object SmudgeTake {
    class Plan(val cuts: List<LineCutPlan.Cut>, val bake: Set<LineAddress>)

    fun plan(plane: LinePlane, lines: List<StrokeRecord>, path: EraserPath, brushOf: (StrokeRecord) -> BrushPreset?): Plan {
        val open = lines.filter { !it.locked && it.capturedPhysicalSource == null }
        val sections = LineSections.underPath(open, path, brushOf = brushOf)
        if (sections.isEmpty()) return Plan(emptyList(), emptySet())
        val taken = lines.mapTo(HashSet()) { it.id }
        val cuts = ArrayList<LineCutPlan.Cut>()
        val bake = LinkedHashSet<LineAddress>()
        for ((id, list) in sections) {
            if (list.size == 1) { bake += plane.address(id); continue }
            val pieces = list.mapIndexed { i, s -> if (i == 0) s.record else s.record.copy(id = freeName(id, taken)) }
            cuts += LineCutPlan.Cut(plane.address(id), pieces)
            list.forEachIndexed { i, s -> if (s.touched) bake += plane.address(pieces[i].id) }
        }
        return Plan(cuts, bake)
    }

    /** "[base]~n" for the smallest n from 2 that no line of the plane (nor an earlier piece) has. */
    private fun freeName(base: String, taken: MutableSet<String>): String {
        var n = 2
        while (!taken.add("$base~$n")) n++
        return "$base~$n"
    }
}
