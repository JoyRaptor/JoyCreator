package cc.joycreator.joybrush.core.symmetry

import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.TipMath
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.floor
import kotlin.math.max

/**
 * Do two copies of one symmetry stroke share a pixel?
 *
 * Live, every lane's dabs go into ONE engine stroke (`JbCanvasView.paintLanes`): where the copies cross, their paint
 * merges in the stroke's one buffer and goes on the layer once. Kept as editable lines, each copy is its own line, and a
 * line edit redraws each line as its own unit and lays them one over the other (`GlPaintEngine.prepareRecordedLine`,
 * then the tile's composition): where the copies cross, the paint goes on twice. So copies that cross cannot be kept as
 * separate lines without the first edit changing their pixels (SET-b mirror, Note 9 queue 98: the Sponge's mirrored C
 * crossed itself on the axis). The fill pen keeps overlapping copies as pixels for the same reason (`FillLine.overlap`).
 *
 * Fed lane by lane with the dabs each lane lays, in any batches. A dab's reach is the square [TipMath.extent] gives (its
 * whole tip at any rotation, plus the edge's soft margin), taken as a circle round it: two lanes cross when two of their
 * dabs' circles meet. That can call copies that only come close "crossed" (they stay pixels); it never misses a shared
 * pixel. One lane meeting itself is not a crossing: its own line's buffer merges it on replay as the stroke did live.
 *
 * Pure and cheap: the dabs are kept in a grid of cells as three floats each, checked only against OTHER lanes' dabs in the
 * same cells, and let go the moment a crossing is found.
 */
class LaneCrossing {
    /** True once two different lanes' dabs have reached the same pixel. */
    var crossed: Boolean = false
        private set

    /** Cell side in document px, fixed by the first dab (twice its reach, at least [MIN_CELL_PX]). */
    private var cellPx = 0f
    /** Per cell, per lane: x, y, reach of every dab placed there. */
    private val cells = HashMap<Long, HashMap<Int, FloatList>>()

    /** [dabs] laid by lane [lane]. */
    fun add(lane: Int, dabs: List<Dab>) {
        if (crossed) return
        for (d in dabs) if (meets(lane, d)) {
            crossed = true
            cells.clear()
            return
        }
    }

    private fun meets(lane: Int, d: Dab): Boolean {
        val reach = TipMath.extent(d.radius, d.anchor, d.sampled, d.aspect)
        // A dab that cannot be placed draws nothing, so it reaches nothing.
        if (!d.x.isFinite() || !d.y.isFinite() || !reach.isFinite() || reach < 0f) return false
        if (cellPx == 0f) cellPx = max(MIN_CELL_PX, 2f * reach)
        val x0 = floor((d.x - reach) / cellPx).toInt(); val x1 = floor((d.x + reach) / cellPx).toInt()
        val y0 = floor((d.y - reach) / cellPx).toInt(); val y1 = floor((d.y + reach) / cellPx).toInt()
        for (ty in y0..y1) for (tx in x0..x1) {
            val here = cells[Tiles.key(tx, ty)] ?: continue
            for ((other, list) in here) {
                if (other == lane) continue
                var i = 0
                while (i < list.size) {
                    val dx = list[i] - d.x; val dy = list[i + 1] - d.y; val r = list[i + 2] + reach
                    if (dx * dx + dy * dy < r * r) return true
                    i += 3
                }
            }
        }
        for (ty in y0..y1) for (tx in x0..x1) {
            cells.getOrPut(Tiles.key(tx, ty)) { HashMap() }.getOrPut(lane) { FloatList() }.add(d.x, d.y, reach)
        }
        return false
    }

    /** A growable run of floats (three per dab), so a long stroke does not box every number. */
    private class FloatList {
        private var a = FloatArray(12)
        var size = 0
            private set
        operator fun get(i: Int): Float = a[i]
        fun add(x: Float, y: Float, r: Float) {
            if (size + 3 > a.size) a = a.copyOf(a.size * 2)
            a[size] = x; a[size + 1] = y; a[size + 2] = r
            size += 3
        }
    }

    private companion object {
        const val MIN_CELL_PX = 64f
    }
}
