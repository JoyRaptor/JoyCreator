package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.DabTravel
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.ceil
import kotlin.math.max

/**
 * DRG-e (12-10): a Select edit re-renders every OTHER line that touches the tiles it recomposes, but needs those lines
 * only there. A stamp line is a row of dabs, and a dab paints only where it lands, so drawing just the dabs that reach
 * the needed tiles gives the same pixels on those tiles while the rest of a page-wide wash is never made. Watercolour
 * lines are drawn whole (their water moves along the line).
 */
internal object LineTileClip {

    /** Whether a line drawn with [p] may be clipped to some of its tiles without changing them. */
    fun clips(p: BrushPreset): Boolean = p.engine == "stamp"

    /**
     * The dabs of a line that reach [only]. Each dab first gets the travel direction it would have had in the whole line
     * (the engine reads it from the dab before it, which a dropped dab would otherwise change).
     */
    fun dabsFor(dabs: List<Dab>, only: Set<Long>, tileSize: Int): List<Dab> {
        val travel = DabTravel()
        return dabs.map { d ->
            travel.update(d.x, d.y)
            if (d.travelKnown) d else d.copy(travelX = travel.x, travelY = travel.y, travelKnown = true)
        }.filter { d -> Tiles.touchedBy(d, tileSize).any { it in only } }
    }

    /**
     * How many tiles a line reaching [reach] holds for a moment while it is drawn for [affected]: a clipped line makes the
     * affected tiles and a ring as wide as its biggest dab around them; an unclipped one its whole reach.
     */
    fun scratchTiles(reach: Set<Long>, affected: Set<Long>, p: BrushPreset, tileSize: Int): Int {
        if (!clips(p)) return reach.size
        val ring = ring(affected, ceil(maxDiameter(p) / 2f / tileSize).toInt() + 1)
        return reach.count { it in ring }
    }

    /** The biggest dab [p] can make, in px: its size with every size curve at its top, plus jitter. A safe upper bound. */
    fun maxDiameter(p: BrushPreset): Float {
        val curves = p.size.inputs.map { c -> max(1f, c.curve.maxOfOrNull { it.getOrElse(1) { 1f } } ?: 1f) }
        val scale = if (p.size.combine == "add") 1f + curves.sumOf { (it - 1f).toDouble() }.toFloat()
            else curves.fold(1f) { a, b -> a * b }
        return p.size.base * scale * (1f + p.sizeJitter)
    }

    /** [tiles] and every tile within [radius] tiles of one. */
    fun ring(tiles: Set<Long>, radius: Int): Set<Long> {
        if (radius <= 0) return tiles
        val out = HashSet<Long>(tiles.size * 4)
        for (k in tiles) {
            val tx = Tiles.tx(k); val ty = Tiles.ty(k)
            for (dy in -radius..radius) for (dx in -radius..radius) out += Tiles.key(tx + dx, ty + dy)
        }
        return out
    }
}
