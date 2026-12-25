package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionPaintPlan
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkLine

/**
 * FRM-out (12-24): where a changed line belongs. An animation frame shows only what lies on its board, and the page's own
 * paint shows only beside the boards, so a line dragged across a board's edge and left where it was filed was not drawn
 * any more. A line DRAWN across an edge is kept on both sides, in one group (H11); a line changed so that it reaches
 * another side is now kept the same way: on every side it can be seen, and on no other. Letting go of a line therefore
 * leaves the picture the person saw while dragging it. Pure.
 */
object LineHomes {
    /** The cels of [plan] that show some of [line]: the page's own first, then the frames. */
    fun celsOf(line: InkLine, plan: RegionPaintPlan): List<String> {
        if (plan.frames.isEmpty()) return listOf(plan.shared.celId)
        val spots = if (line.filled) listOf(boundsOf(line)) else line.xs.indices.map { i ->
            val h = maxOf(line.halfWidths[i], LEAST_REACH)
            Box(line.xs[i] - h, line.ys[i] - h, line.xs[i] + h, line.ys[i] + h)
        }
        val out = ArrayList<String>()
        if (spots.any { s -> plan.roots.none { s.inside(it.rect) } }) out += plan.shared.celId
        for (f in plan.frames) if (f.celId !in out && spots.any { it.meets(f.rect) }) out += f.celId
        return out
    }

    /** One step's worth of lines: [stay] in place, [left] and [arrived] change sides. [homes]: every line handed in, and where it is now. */
    class Settled(val stay: List<AddressedStroke>, val left: Set<LineAddress>, val arrived: List<AddressedStroke>,
                  val homes: Map<LineAddress, List<LineAddress>>)

    /**
     * [after] settled into the cels that show each of them. [cels] names those of a line (null = leave it where it is),
     * [there] the line ids a cel of a layer holds now, [companions] whether a group has lines besides the ones handed in.
     * [asNew]: they are not in the drawing yet, so two equal ones of a group on one cel are one as well.
     */
    fun settle(after: List<AddressedStroke>, cels: (AddressedStroke) -> List<String>?, there: (layerId: String, celId: String) -> Set<String>,
               companions: (groupId: String) -> Boolean, newId: () -> String, asNew: Boolean = false): Settled {
        // The two halves of a line kept on both sides are one line: they are equal but for their name and place in time.
        val sets = ArrayList<MutableList<AddressedStroke>>()
        val byShape = HashMap<Pair<String, StrokeRecord>, ArrayList<MutableList<AddressedStroke>>>()
        for (a in after) {
            if (a.record.groupId == null) { sets += mutableListOf(a); continue }
            val alike = byShape.getOrPut(a.address.layerId to a.record.copy(id = "line", seq = 0L)) { ArrayList() }
            val home = alike.firstOrNull { set -> asNew || set.none { it.address.celId == a.address.celId } }
            if (home != null) home += a else mutableListOf(a).let { sets += it; alike += it }
        }
        val stay = ArrayList<AddressedStroke>()
        val arrived = ArrayList<AddressedStroke>()
        val left = LinkedHashSet<LineAddress>()
        val homes = HashMap<LineAddress, List<LineAddress>>()
        val taken = HashMap<Pair<String, String>, MutableSet<String>>()
        fun names(layerId: String, celId: String) = taken.getOrPut(layerId to celId) { there(layerId, celId).toHashSet() }
        val plans = sets.map { set -> set to cels(set.first())?.takeIf { it.isNotEmpty() } }
        // Every line that leaves goes first: two lines may change places.
        for ((set, wanted) in plans) if (wanted != null) {
            val kept = HashSet<String?>()
            for (a in set) if (a.address.celId !in wanted || !kept.add(a.address.celId)) {
                left += a.address
                if (!asNew) a.address.celId?.let { names(a.address.layerId, it) -= a.address.recordId }
            }
        }
        for ((set, wanted) in plans) {
            if (wanted == null) {
                stay += set
                set.forEach { homes[it.address] = listOf(it.address) }
                continue
            }
            val first = set.first()
            val own = first.record.groupId
            val group = when {
                wanted.size > 1 -> own ?: ("g-" + newId())
                own != null && set.size > 1 && !companions(own) && after.none { it !in set && it.record.groupId == own } -> null   // whole again: one line is no group
                else -> own
            }
            val now = ArrayList<LineAddress>()
            val here = set.filter { it.address !in left }
            for (a in here) { stay += a.copy(record = a.record.copy(groupId = group)); now += a.address }
            for (cel in wanted) if (here.none { it.address.celId == cel }) {
                val names = names(first.address.layerId, cel)
                val id = first.record.id.takeIf { it !in names } ?: newId()
                names += id
                val at = LineAddress(first.address.layerId, cel, id)
                arrived += AddressedStroke(at, first.record.copy(id = id, groupId = group))
                now += at
            }
            set.forEach { homes[it.address] = now }
        }
        return Settled(stay, left, arrived, homes)
    }

    private class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        fun inside(r: RectPx) = x0 >= r.x && y0 >= r.y && x1 <= r.x.toDouble() + r.w && y1 <= r.y.toDouble() + r.h
        fun meets(r: RectPx) = x1 > r.x && y1 > r.y && x0 < r.x.toDouble() + r.w && y0 < r.y.toDouble() + r.h
    }

    private fun boundsOf(l: InkLine): Box {
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (i in l.xs.indices) {
            x0 = minOf(x0, l.xs[i] - l.halfWidths[i]); x1 = maxOf(x1, l.xs[i] + l.halfWidths[i])
            y0 = minOf(y0, l.ys[i] - l.halfWidths[i]); y1 = maxOf(y1, l.ys[i] + l.halfWidths[i])
        }
        return Box(x0, y0, x1, y1)
    }

    private const val LEAST_REACH = 0.5
}
