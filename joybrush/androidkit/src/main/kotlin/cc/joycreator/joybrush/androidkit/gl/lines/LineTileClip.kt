package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.RegionTileRect
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.DabTravel
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.TipMath
import kotlin.math.ceil
import kotlin.math.floor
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

    /** Tile -> the part of it these dabs can paint (whole pixels, one to spare): the square [Tiles.touchedBy] reads. */
    fun areas(dabs: List<Dab>, tileSize: Int): Map<Long, RegionTileRect> {
        val boxes = HashMap<Long, IntArray>()
        for (d in dabs) {
            val e = TipMath.extent(d.radius, d.anchor, d.sampled, d.aspect)
            val x0 = floor(d.x - e).toInt() - 1; val x1 = ceil(d.x + e).toInt() + 1
            val y0 = floor(d.y - e).toInt() - 1; val y1 = ceil(d.y + e).toInt() + 1
            for (k in Tiles.touchedBy(d, tileSize)) {
                val ox = Tiles.tx(k) * tileSize; val oy = Tiles.ty(k) * tileSize
                val b = boxes.getOrPut(k) { intArrayOf(tileSize, tileSize, 0, 0) }
                b[0] = minOf(b[0], max(0, x0 - ox)); b[1] = minOf(b[1], max(0, y0 - oy))
                b[2] = maxOf(b[2], minOf(tileSize, x1 - ox)); b[3] = maxOf(b[3], minOf(tileSize, y1 - oy))
            }
        }
        return boxes.mapValues { (_, b) -> RegionTileRect(b[0], b[1], b[2] - b[0], b[3] - b[1]) }
    }

    /** Whether drawing just [area] and copying it back is less work than drawing the tile over. */
    fun small(area: RegionTileRect?, tileSize: Int): Boolean = area != null && area.w * area.h * 2 < tileSize * tileSize

    /**
     * The items of a tile, in order, in passes: neighbours in the order whose [areas] are small and touch nothing of each
     * other go together (each reads the tile as it was before the pass, which is what it would have read anyway).
     */
    fun passes(areas: List<RegionTileRect?>, tileSize: Int): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        var pass = ArrayList<Int>()
        for ((i, a) in areas.withIndex()) {
            val alone = a == null || !small(a, tileSize)
            if (pass.isNotEmpty() && (alone || pass.any { meet(areas[it]!!, a!!) })) { out += pass; pass = ArrayList() }
            if (alone) out += listOf(i) else pass += i
        }
        if (pass.isNotEmpty()) out += pass
        return out
    }

    /** [area] inside [clips] (null = no clips). */
    fun within(area: RegionTileRect, clips: List<RegionTileRect>?): List<RegionTileRect> = clips?.filter { meet(it, area) }?.map {
        val x = max(it.x, area.x); val y = max(it.y, area.y)
        RegionTileRect(x, y, minOf(it.right, area.right) - x, minOf(it.bottom, area.bottom) - y)
    } ?: listOf(area)

    private fun meet(a: RegionTileRect, b: RegionTileRect) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom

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
