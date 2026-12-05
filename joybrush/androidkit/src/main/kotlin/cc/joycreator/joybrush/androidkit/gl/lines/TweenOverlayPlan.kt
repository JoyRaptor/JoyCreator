package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * TWEEN-LIVE: which tiles of one line plane an in-between redraws, and with what (pure, no GL).
 *
 * The engine keeps every crossed tile as base ∘ (its items in seq order) (NativeLines). An in-between keeps that rule and
 * only swaps the lines that moved for their tweened selves: a tile is redrawn when a changed line crossed it before or
 * may reach it now, from the same base, the same slabs and the unchanged lines around it, in the same time order. Nothing
 * here touches the plane: the result is drawn into transient textures and never stored.
 */
internal object TweenOverlayPlan {
    /**
     * One tile to compose. [base] is the plane's recorded base (null on a crossed tile = transparent); when the tile was
     * not crossed before ([baseIsTile]) its base is the ordinary tile as it stands, which the engine copies.
     */
    class Tile(val key: Long, val base: Int?, val baseIsTile: Boolean, val lines: List<StrokeRecord>, val slabs: List<NativeLines.SlabAt>)

    /** [render]: every line any tile needs drawn, in seq order (tweened ones as tweened). */
    class Plan(val plane: LinePlane, val tiles: List<Tile>, val render: List<StrokeRecord>)

    /**
     * Null when [tweened] is the plane's own lines (nothing to redraw). [reach] says which tiles a tweened line may draw
     * on: the CPU estimate first, then the estimate widened by what the GPU actually drew, so a wide wash is never cut.
     */
    fun plan(lines: NativeLines, plane: LinePlane, tweened: List<StrokeRecord>, reach: (StrokeRecord) -> Set<Long>): Plan? {
        val original = lines.lines(plane).associateBy { it.id }
        val changed = tweened.filter { original[it.id] != it }
        if (changed.isEmpty()) return null
        val changedIds = changed.mapTo(HashSet()) { it.id }
        val reaches = changed.associate { it.id to reach(it) }
        val affected = sortedSetOf<Long>()
        for (c in changed) {
            affected += lines.footprint(plane, c.id)
            affected += reaches.getValue(c.id)
        }
        val render = LinkedHashMap<String, StrokeRecord>()
        val tiles = affected.map { key ->
            val standing = lines.linesAt(plane, key).filter { it.id !in changedIds }
            val moved = changed.filter { key in reaches.getValue(it.id) }
            val all = (standing + moved).sortedBy { it.seq }
            for (r in all) render.putIfAbsent(r.id, r)
            val crossedBefore = lines.isCrossed(plane, key)
            Tile(key, if (crossedBefore) lines.base(plane, key) else null, !crossedBefore, all, lines.slabsAt(plane, key))
        }
        return Plan(plane, tiles, render.values.sortedBy { it.seq })
    }
}
