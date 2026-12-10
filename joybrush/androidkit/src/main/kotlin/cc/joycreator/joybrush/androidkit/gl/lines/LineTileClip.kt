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
     * affected tiles and a ring [ringRadius] wide around them; an unclipped one its whole reach.
     */
    fun scratchTiles(reach: Set<Long>, affected: Set<Long>, p: BrushPreset, tileSize: Int): Int {
        if (!clips(p)) return reach.size
        val ring = ring(affected, ringRadius(p, tileSize))
        return reach.count { it in ring }
    }

    /**
     * Tiles past a wanted tile that a kept dab may still paint: its centre is up to one extent away, and its square
     * reaches one more (TipMath.extent is at most about 1.2 diameters, so 2.5 diameters covers both), plus one tile.
     */
    fun ringRadius(p: BrushPreset, tileSize: Int): Int = ceil(maxDiameter(p) * 2.5f / tileSize).toInt() + 1

    /** A line standing in an edit: the tiles it reaches and its brush. */
    class Standing(val reach: Set<Long>, val brush: BrushPreset)

    /**
     * The affected tiles in batches, row by row, each as big as fits in [room] tiles: every standing line kept on the
     * batch's tiles at once, plus the biggest drawing scratch of one of them (lines draw one at a time). A batch is drawn,
     * composed and let go before the next, so a page-wide edit over many crossing lines holds one batch, not the page.
     * null = not even one tile fits.
     */
    fun batches(affected: Set<Long>, lines: List<Standing>, room: Long, tileSize: Int): List<Set<Long>>? {
        if (affected.isEmpty()) return emptyList()
        val perKey = HashMap<Long, Int>()
        for (l in lines) for (k in l.reach) if (k in affected) perKey[k] = (perKey[k] ?: 0) + 1
        val clipped = lines.filter { clips(it.brush) }
        val whole = lines.filterNot { clips(it.brush) }.maxOfOrNull { it.reach.size.toLong() } ?: 0L
        val radius = clipped.maxOfOrNull { ringRadius(it.brush, tileSize) } ?: 0
        val clippedReach = clipped.maxOfOrNull { it.reach.size.toLong() } ?: 0L
        val out = ArrayList<Set<Long>>()
        var batch = LinkedHashSet<Long>()
        var kept = 0L
        var ring = HashSet<Long>()
        for (k in affected.sortedWith(compareBy({ Tiles.ty(it) }, { Tiles.tx(it) }))) {
            val near = if (clipped.isEmpty()) emptyList() else ring(setOf(k), radius).toList()
            fun need(keptNow: Long, ringNow: Set<Long>): Long {
                val ringSize = ringNow.size + near.count { it !in ringNow }
                return keptNow + (perKey[k] ?: 0) + maxOf(whole, minOf(clippedReach, ringSize.toLong()))
            }
            if (batch.isNotEmpty() && need(kept, ring) > room) {
                out += batch; batch = LinkedHashSet(); kept = 0L; ring = HashSet()
            }
            if (need(kept, ring) > room) return null
            batch += k; kept += perKey[k] ?: 0; ring.addAll(near)
        }
        if (batch.isNotEmpty()) out += batch
        return out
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
