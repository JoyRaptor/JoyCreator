package cc.joycreator.joybrush.androidkit

import java.nio.ByteBuffer

/**
 * The screen's colours at many places, read in a few blocks instead of one place at a time: every glReadPixels is a wait for
 * the graphics chip of its own, and the icons ask for nine places each. Places near each other share a block; far ones (the
 * bar on top and the strip at the side) do not, or nearly the whole screen would be read for a few of them.
 */
internal object SampleBlocks {
    /** One more read is taken to be worth about this many pixels read in vain. */
    private const val A_READ_PX = 1L shl 16

    private const val OPAQUE = 0xFF shl 24

    /** SCRATCH: the measurement's switch. */
    @JvmField @Volatile var scratchOn = true

    /** A block as glReadPixels takes it: its left and BOTTOM edge counted from the surface's lower left. */
    class Block(var x0: Int, var y0: Int, var x1: Int, var y1: Int) {
        val w get() = x1 - x0 + 1
        val h get() = y1 - y0 + 1
        val bytes get() = w * h * 4
        private val px get() = w.toLong() * h
        /** What a block round both would read that neither needs. */
        internal fun waste(b: Block) = (maxOf(x1, b.x1) - minOf(x0, b.x0) + 1L) * (maxOf(y1, b.y1) - minOf(y0, b.y0) + 1L) - px - b.px
        internal fun take(b: Block) { x0 = minOf(x0, b.x0); y0 = minOf(y0, b.y0); x1 = maxOf(x1, b.x1); y1 = maxOf(y1, b.y1) }
        internal fun holds(x: Int, y: Int) = x in x0..x1 && y in y0..y1
    }

    /**
     * Opaque ARGB at each of [points] (x,y pairs from the top left of a surface of [viewW] by [viewH]); black for one off it.
     * [read] gives a block's pixels, RGBA, its bottom row first; what it gives is used before it is asked again.
     */
    fun colours(points: FloatArray, viewW: Int, viewH: Int, read: (Block) -> ByteBuffer): IntArray {
        val n = points.size / 2
        val xs = IntArray(n) { points[2 * it].toInt() }
        val ys = IntArray(n) { viewH - 1 - points[2 * it + 1].toInt() }
        val out = IntArray(n) { OPAQUE }
        val on = (0 until n).filter { xs[it] >= 0 && ys[it] >= 0 && xs[it] < viewW && ys[it] < viewH }
        val left = on.toMutableSet()
        for (b in blocks(on.map { Block(xs[it], ys[it], xs[it], ys[it]) })) {
            val px = read(b)
            val mine = left.filter { b.holds(xs[it], ys[it]) }
            for (i in mine) {
                val at = ((ys[i] - b.y0) * b.w + xs[i] - b.x0) * 4
                out[i] = OPAQUE or ((px.get(at).toInt() and 0xFF) shl 16) or ((px.get(at + 1).toInt() and 0xFF) shl 8) or (px.get(at + 2).toInt() and 0xFF)
            }
            left -= mine.toSet()
        }
        return out
    }

    /** Joined as long as joining any two costs less than a read. */
    private fun blocks(places: List<Block>): List<Block> {
        if (!scratchOn) return places
        val all = ArrayList<Block>()
        for (p in places) {
            val near = all.minByOrNull { it.waste(p) }
            if (near != null && near.waste(p) <= A_READ_PX) near.take(p) else all.add(p)
        }
        while (joinTwo(all)) { /* until no two are near */ }
        return all
    }

    private fun joinTwo(all: MutableList<Block>): Boolean {
        for (i in all.indices) for (k in i + 1 until all.size) if (all[i].waste(all[k]) <= A_READ_PX) {
            all[i].take(all.removeAt(k))
            return true
        }
        return false
    }
}
