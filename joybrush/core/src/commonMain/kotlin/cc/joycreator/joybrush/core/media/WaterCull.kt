package cc.joycreator.joybrush.core.media

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Which parts of the water's rectangle a step has to draw (the wet sheet, tasks/joybrush/specs/WET_SHEET_20261110.md).
 *
 * The water's passes ran over the one rectangle that holds all the water. Two marks at the top and the bottom of the page
 * made that the whole page, most of it dry paper: on the Note 9 the water fell to 0.37 of the clock (2026-11-10). This
 * keeps, per block of [block] cells, whether it held water or dampness at the last few measurements
 * (MediaLayerEngine.takeWaterActivity) or was just wetted by the brush, and gives the step the rectangles to draw: the
 * live blocks with a ring round them, in bigger squares so they are few.
 *
 * Why leaving a block out is safe. Every pass writes the other half of a ping-pong pair, so a block that is not drawn
 * keeps, in the half being written, what it held two steps before. That is the same as its current half only once the
 * block has been drawn at rest for at least two steps. So a block leaves the drawn set only after [HOLD] measurements in a
 * row found it dry, and measurements are taken steps apart; until then it is drawn like any other. Water cannot reach a
 * block that is not drawn: the passes move water (and dampness) at most one cell a step (four neighbours), so the ring is
 * a whole block wide PLUS one cell for every step run since the measurement was taken ([parts]' reach). A ring of one
 * block alone was too narrow: measurements come every 8 frames or so with several steps each, a thin film crept past the
 * ring into blocks that were not drawn, and the wash stopped dead on a straight line there (Note 9, 2026-12-06).
 *
 * Pure: tested on the JVM. Blocks are counted from the grid's origin, rows from the bottom, as the measurement's.
 */
class WaterCull(val bw: Int, val bh: Int, val block: Int = 16) {
    private val life = IntArray(bw * bh) { HOLD }
    // Still pools (WATER_POOL_RATES_20261222, ATL-e step 3): per block, measurements in a row it was still (no outflow over
    // the step's flow limit, its standing water unchanged), whether it stood (deeper than the wet minimum) at the last one,
    // and whether brush water came into it since then.
    private val still = IntArray(bw * bh)
    private val stood = BooleanArray(bw * bh)
    private val wetMark = BooleanArray(bw * bh)
    /** The blocks the last job left out as still pools ([schedule], [applied]). */
    private var skipped = BooleanArray(bw * bh)

    /** Measurements taken since the last [reset]: until there is one, everything is drawn. */
    var readings = 0
        private set
    /** At the last [reading], water somewhere ran faster than a settling pool (outflow over its flowEps). */
    var moving = false
        private set

    /** Nothing is known any more (the state was loaded, cleared or dried from outside): everything is drawn again. */
    fun reset() { life.fill(HOLD); readings = 0; moving = false; still.fill(0); stood.fill(false); wetMark.fill(false); skipped = BooleanArray(bw * bh) }

    /**
     * A measurement: per block (max water depth mm, max dampness, max outflow, -), [bw] x [bh] of them. Returns what the
     * whole sheet holds: [RUNNING] (water deeper than [minDepth] stands somewhere: it can still move), [DAMP] (only a film
     * or dampness is left) or [DRY]. A block is live while it holds any water or dampness at all.
     */
    fun reading(a: FloatArray, minDepth: Float = 0f, flowEps: Float = STILL_FLOW): Int {
        var water = false; var damp = false; var flows = false
        for (i in 0 until min(life.size, a.size / 4)) {
            if (a[i * 4 + 2] > flowEps) flows = true
            val live = a[i * 4] > 0f || a[i * 4 + 1] > 0f
            if (a[i * 4] > minDepth) water = true
            if (live) damp = true
            if (live) life[i] = HOLD else if (life[i] > 0) life[i]--
            val stands = a[i * 4] > minDepth
            still[i] = if (a[i * 4 + 2] > flowEps || stands != stood[i] || wetMark[i]) 0 else still[i] + 1
            stood[i] = stands
            wetMark[i] = false
        }
        readings++
        moving = flows
        return if (water) RUNNING else if (damp) DAMP else DRY
    }

    /** How many blocks are live, and how many are live or in the ring of [grow] blocks round a live one (a measure of what a step must draw at the least). */
    fun counts(grow: Int = 1): IntArray {
        var live = 0; var ringed = 0
        for (by in 0 until bh) for (bx in 0 until bw) {
            if (life[by * bw + bx] > 0) { live++; ringed++; continue }
            var near = false
            var ny = max(0, by - grow)
            while (!near && ny <= min(bh - 1, by + grow)) {
                for (nx in max(0, bx - grow)..min(bw - 1, bx + grow)) if (life[ny * bw + nx] > 0) { near = true; break }
                ny++
            }
            if (near) ringed++
        }
        return intArrayOf(live, ringed)
    }

    /** The brush put water on cells [x0], [y0] .. [x1], [y1]: those blocks are live at once. */
    fun wetted(x0: Float, y0: Float, x1: Float, y1: Float) {
        val bx0 = max(0, floor(x0 / block).toInt()); val by0 = max(0, floor(y0 / block).toInt())
        val bx1 = min(bw, ceil(x1 / block).toInt()); val by1 = min(bh, ceil(y1 / block).toInt())
        for (by in by0 until by1) for (bx in bx0 until bx1) { life[by * bw + bx] = HOLD; wetMark[by * bw + bx] = true; still[by * bw + bx] = 0 }
    }

    /**
     * Which blocks a job may leave out because they belong to a still pool (tasks/joybrush/specs/WATER_POOL_RATES_20261222.md),
     * and which of them start to sit out now (their halves must be made equal first: [Plan.pause], rectangles in cells).
     * A pool is a connected (8 neighbours) group of live blocks each grown by the ring of [ringBlocks]([reach]) blocks: water
     * cannot cross from one pool to another within a job, so they may step at different rates without a boundary that sees
     * two times. A pool is still when every live block of it has been still for [STILL_READINGS] measurements; a still pool
     * runs on one frame in [every] ([frame] counts the jobs). A still pool that shares a coarse square ([coarse] blocks) with
     * a running one is woken, so a pool is drawn whole or not at all. Nothing is left out before the first measurement.
     */
    fun schedule(frame: Long, every: Int, reach: Int = 0, coarse: Int = 4): Plan {
        val n = bw * bh
        val skip = BooleanArray(n)
        if (readings == 0 || every <= 1) return Plan(skip, emptyList())
        val grow = ringBlocks(reach)
        // The grown live region, and its pools.
        val region = BooleanArray(n)
        for (by in 0 until bh) for (bx in 0 until bw) {
            if (life[by * bw + bx] <= 0) continue
            for (ny in max(0, by - grow)..min(bh - 1, by + grow)) for (nx in max(0, bx - grow)..min(bw - 1, bx + grow)) region[ny * bw + nx] = true
        }
        val pool = IntArray(n) { -1 }
        var pools = 0
        val stack = IntArray(n)
        for (i in 0 until n) {
            if (!region[i] || pool[i] >= 0) continue
            var sp = 0; stack[sp++] = i; pool[i] = pools
            while (sp > 0) {
                val c = stack[--sp]; val cx = c % bw; val cy = c / bw
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = cx + dx; val ny = cy + dy
                    if (nx < 0 || ny < 0 || nx >= bw || ny >= bh) continue
                    val q = ny * bw + nx
                    if (region[q] && pool[q] < 0) { pool[q] = pools; stack[sp++] = q }
                }
            }
            pools++
        }
        if (pools == 0) return Plan(skip, emptyList())
        // Still pools: every live block still long enough, and none wetted since the last measurement.
        val quiet = BooleanArray(pools) { true }
        for (i in 0 until n) if (pool[i] >= 0 && life[i] > 0 && (still[i] < STILL_READINGS || wetMark[i])) quiet[pool[i]] = false
        val runsNow = frame % every == 0L
        val asleep = BooleanArray(pools) { quiet[it] && !runsNow }
        // Wake a sleeping pool that shares a coarse square with a drawn one, until nothing changes.
        val cw = (bw + coarse - 1) / coarse; val ch = (bh + coarse - 1) / coarse
        var changed = true
        while (changed) {
            changed = false
            val drawnSq = BooleanArray(cw * ch)
            for (i in 0 until n) if (pool[i] >= 0 && !asleep[pool[i]]) drawnSq[(i / bw / coarse) * cw + (i % bw) / coarse] = true
            for (i in 0 until n) {
                val p = pool[i]
                if (p >= 0 && asleep[p] && drawnSq[(i / bw / coarse) * cw + (i % bw) / coarse]) { asleep[p] = false; changed = true }
            }
        }
        for (i in 0 until n) if (pool[i] >= 0 && asleep[pool[i]]) skip[i] = true
        // Newly sitting out: their halves must be made equal before this job (rows of blocks joined into rectangles, in cells).
        val pause = ArrayList<IntArray>()
        for (by in 0 until bh) {
            var bx = 0
            while (bx < bw) {
                if (!(skip[by * bw + bx] && !skipped[by * bw + bx])) { bx++; continue }
                val start = bx
                while (bx < bw && skip[by * bw + bx] && !skipped[by * bw + bx]) bx++
                pause += intArrayOf(start * block, by * block, bx * block, (by + 1) * block)
            }
        }
        return Plan(skip, pause)
    }

    /** What [schedule] decided, and the job's own: [skip] the blocks the job really left out (none when it drew everything). */
    fun applied(skip: BooleanArray?) { skipped = skip?.copyOf() ?: BooleanArray(bw * bh) }

    /** [schedule]'s answer: the blocks to leave out, and the rectangles (cells) whose halves must be made equal first. */
    class Plan(val skip: BooleanArray, val pause: List<IntArray>) {
        val any: Boolean get() = skip.any { it }
    }

    /**
     * The rectangles (cells: x0, y0, x1, y1) a step over [cells] draws, or null for all of it: when nothing has been
     * measured yet, or when leaving the rest out would save under a sixth of the work.
     * [coarse]: the side of the squares the live blocks are gathered into, in blocks, so the rectangles are few.
     * [reach]: how many steps the water will have run, by the end of this step's job, since the newest measurement was
     * taken: water may have spread that many cells past what it found, so the ring grows by that much.
     */
    fun parts(cells: IntArray, coarse: Int = 4, reach: Int = 0, skip: BooleanArray? = null): List<IntArray>? {
        if (readings == 0) return null
        val grow = ringBlocks(reach)
        val cw = (bw + coarse - 1) / coarse; val ch = (bh + coarse - 1) / coarse
        val on = BooleanArray(cw * ch)
        // A live block and the ring of blocks round it, gathered into the coarse squares they touch; a still pool's blocks
        // that sit out this job ([skip], [schedule]) are left out whole (its ring is inside its own pool).
        for (by in 0 until bh) for (bx in 0 until bw) {
            if (life[by * bw + bx] <= 0) continue
            if (skip != null && skip[by * bw + bx]) continue
            for (ny in max(0, by - grow)..min(bh - 1, by + grow)) for (nx in max(0, bx - grow)..min(bw - 1, bx + grow)) on[(ny / coarse) * cw + nx / coarse] = true
        }
        // Runs along each row of squares, then runs that repeat on the next row joined into one rectangle.
        val side = block * coarse
        val out = ArrayList<IntArray>()
        val open = HashMap<Long, IntArray>()   // (x0, x1) of a run -> the rectangle it is still growing
        for (cy in 0 until ch) {
            val seen = HashSet<Long>()
            var cx = 0
            while (cx < cw) {
                if (!on[cy * cw + cx]) { cx++; continue }
                val start = cx
                while (cx < cw && on[cy * cw + cx]) cx++
                val key = start.toLong() shl 32 or cx.toLong()
                seen.add(key)
                val r = open[key]
                if (r != null) r[3] = (cy + 1) * side
                else intArrayOf(start * side, cy * side, cx * side, (cy + 1) * side).also { open[key] = it; out.add(it) }
            }
            open.keys.retainAll(seen)
        }
        // Inside the step's own rectangle only.
        val clipped = out.mapNotNull { r ->
            val x0 = max(r[0], cells[0]); val y0 = max(r[1], cells[1]); val x1 = min(r[2], cells[2]); val y1 = min(r[3], cells[3])
            if (x1 > x0 && y1 > y0) intArrayOf(x0, y0, x1, y1) else null
        }
        val whole = (cells[2] - cells[0]).toLong() * (cells[3] - cells[1])
        val drawn = clipped.sumOf { (it[2] - it[0]).toLong() * (it[3] - it[1]) }
        // With still pools sitting out, the parts are kept even when they are most of the rectangle (the pools must not be drawn).
        return if (drawn * 6 > whole * 5 && (skip == null || skip.none { it })) null else clipped
    }

    /** The ring's width in blocks for water that may have run [reach] steps (a cell each) past the measurement: at least one. */
    fun ringBlocks(reach: Int): Int = 1 + (max(0, reach) + block - 1) / block

    companion object {
        /** A block is drawn until this many measurements in a row found it dry. */
        const val HOLD = 3
        /** Fastest outflow (mm/s) a still pool may have: water always feeds its drying edge a little (0.2-0.4 mm/s settling). */
        const val STILL_FLOW = 1.0f
        /** Measurements in a row a block must be still before its pool may sit out. */
        const val STILL_READINGS = 2
        const val DRY = 0
        const val DAMP = 1
        const val RUNNING = 2
    }
}
