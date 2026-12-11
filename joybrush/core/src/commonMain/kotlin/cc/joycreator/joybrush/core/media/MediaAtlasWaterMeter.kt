package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.paint.Tiles

/**
 * L2 (B2), the water's measurements in the atlas: which tiles one measurement speaks for, where each is read from, and what
 * a tile's reading tells the ledger ([MediaAtlasWater.observe]). Pure bookkeeping; the host ([MediaAtlas]) starts the GPU's
 * reading of each [Source] and hands back the readings.
 *
 * The rule as [MediaAtlas.applyActivity] applied it until 12-11: the tiles resident when the measurement started, each only
 * if it is still in the same slot when the measurement arrives.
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
        for ((k, s) in resident) out[k] = Source.Slot(s)
        pending = out
        brushed.clear()
        return out
    }

    /** The brush put water on [keys] while a measurement is on its way: it says nothing of the water there now. */
    fun brushed(keys: Collection<Long>) { if (pending != null) brushed += keys }

    /** The measurement arrived: the tiles it speaks for and where each was read. [resident]: tile -> atlas slot now. */
    fun take(resident: Map<Long, Int>): Map<Long, Source> {
        val p = pending ?: return emptyMap()
        pending = null
        return p.filter { (k, src) -> k !in brushed && (src !is Source.Slot || resident[k] == src.slot) }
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
