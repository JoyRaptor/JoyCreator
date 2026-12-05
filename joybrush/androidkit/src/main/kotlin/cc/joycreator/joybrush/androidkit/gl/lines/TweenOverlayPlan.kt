package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/** STUB (failing-first). */
internal object TweenOverlayPlan {
    class Tile(val key: Long, val base: Int?, val baseIsTile: Boolean, val lines: List<StrokeRecord>, val slabs: List<NativeLines.SlabAt>)
    class Plan(val plane: LinePlane, val tiles: List<Tile>, val render: List<StrokeRecord>)

    fun plan(lines: NativeLines, plane: LinePlane, tweened: List<StrokeRecord>, reach: (StrokeRecord) -> Set<Long>): Plan? = null
}
