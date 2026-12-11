package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.paint.Tiles

/**
 * L2 (B2), the water's measurements in the atlas: which tiles one measurement speaks for, where each is read from, and what
 * a tile's reading tells the ledger ([MediaAtlasWater.observe]). Pure bookkeeping; the host ([MediaAtlas]) starts the GPU's
 * reading of each [Source] and hands back the readings.
 *
 * The rule: a measurement covers exactly the tiles the water's rules need ([MediaAtlasWater.mustStay] of what runs), each
 * read where it is when the measurement starts (its slot, its park unit, or its stores), and speaks for each of them when
 * it arrives, wherever the tile has gone since; only fresh brush water makes a tile's reading stale. Until 12-11 it covered
 * the tiles that happened to be resident, and only those still in the same slot when it arrived: a squeezed atlas, whose
 * tiles move every frame, almost never measured its water, which then never dried or split, so its pools paused and its
 * water jobs ended on other frames than in a roomy atlas (L2, queue 101: 44 wet tiles against 21, 0 pools paused against 13).
 */
class MediaAtlasWaterMeter {
    /** Where a tile's water is read: an atlas slot, a park unit, or the tile's stores. */
    sealed interface Source {
        data class Slot(val slot: Int) : Source
        data class Park(val unit: Int) : Source
        data object Stores : Source
    }

    private var pending: Map<Long, Source>? = null
    private val brushed = HashSet<Long>()

    /** A measurement is on its way. */
    val waiting: Boolean get() = pending != null

    /**
     * A measurement starts. [measured]: the tiles the water's rules need measured; [resident]: tile -> atlas slot now;
     * [parked]: tile -> park unit now. Returns what to read, and where.
     */
    fun request(measured: Collection<Long>, resident: Map<Long, Int>, parked: Map<Long, Int>): Map<Long, Source> {
        val out = LinkedHashMap<Long, Source>()
        for (k in measured) out[k] = resident[k]?.let { Source.Slot(it) } ?: parked[k]?.let { Source.Park(it) } ?: Source.Stores
        pending = out
        brushed.clear()
        return out
    }

    /** The brush put water on [keys] while a measurement is on its way: it says nothing of the water there now. */
    fun brushed(keys: Collection<Long>) { if (pending != null) brushed += keys }

    /**
     * The measurement arrived: the tiles it speaks for and where each was read. Where they are now does not matter: a
     * reading describes the tile as it was when read.
     */
    fun take(): Map<Long, Source> {
        val p = pending ?: return emptyMap()
        pending = null
        return p.filterKeys { it !in brushed }
    }

    fun reset() { pending = null; brushed.clear() }

    companion object {
        /** A tile's measurement: one value per 16 px block, [BLOCKS] x [BLOCKS] of them. */
        const val BLOCKS = Tiles.SIZE / 16

        /**
         * One tile's reading into [water]: [a] holds (max depth mm, max dampness, max outflow mm/s, _) per 16 px block, block
         * (i, j) (j down the tile) at [at]`(i, j)`. Where the water is: the blocks holding any, as one rectangle (layer px).
         */
        fun observe(water: MediaAtlasWater, key: Long, a: FloatArray, at: (Int, Int) -> Int, nowMs: Long, minMm: Float, flowEps: Float) {
            var mw = 0f; var ms = 0f; var mf = 0f
            var ext: IntArray? = null
            var wetExt: IntArray? = null
            val tx0 = Tiles.tx(key) * Tiles.SIZE; val ty0 = Tiles.ty(key) * Tiles.SIZE
            for (j in 0 until BLOCKS) for (i in 0 until BLOCKS) {
                val o = at(i, j)
                mw = maxOf(mw, a[o]); ms = maxOf(ms, a[o + 1]); mf = maxOf(mf, a[o + 2])
                if (a[o] > minMm || a[o + 1] > MediaAtlasWater.DAMP_S) {
                    val b = intArrayOf(tx0 + i * 16, ty0 + j * 16, tx0 + i * 16 + 16, ty0 + j * 16 + 16)
                    ext = MediaAtlasWater.union(ext, b)
                    if (a[o] > minMm) wetExt = MediaAtlasWater.union(wetExt, b)
                }
            }
            water.observe(key, mw, ms, mf, nowMs, minMm, flowEps, ext, wetExt)
        }
    }
}
