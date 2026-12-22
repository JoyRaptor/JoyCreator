package cc.joycreator.joybrush.androidkit.gl.media

import kotlin.math.max
import kotlin.math.min

/**
 * Rectangle lists for paired paste steps (MED-c 2, 2026-12-22): what a step reads or wrote, less what the step before it left
 * in the other state. Rectangles are (x0, y0, x1, y1) in layer px. Pure arithmetic, so it is unit-tested apart from GL.
 */
internal object PasteRegions {
    /** [a] less [b] as at most four rectangles. */
    fun minus(a: FloatArray, b: FloatArray): List<FloatArray> {
        val ix0 = max(a[0], b[0]); val iy0 = max(a[1], b[1]); val ix1 = min(a[2], b[2]); val iy1 = min(a[3], b[3])
        if (ix1 <= ix0 || iy1 <= iy0) return listOf(a)
        val out = ArrayList<FloatArray>(4)
        if (iy0 > a[1]) out += floatArrayOf(a[0], a[1], a[2], iy0)
        if (iy1 < a[3]) out += floatArrayOf(a[0], iy1, a[2], a[3])
        if (ix0 > a[0]) out += floatArrayOf(a[0], iy0, ix0, iy1)
        if (ix1 < a[2]) out += floatArrayOf(ix1, iy0, a[2], iy1)
        return out
    }

    /**
     * Every rectangle of [a] less every rectangle of [b]: disjoint from all of [b], and with [b] it covers all of [a]. Null when
     * the pieces would pass [cap] (many thin bands crossing at an angle): the caller then settles the pair instead, as a step
     * with no pair does. The pieces of one rectangle of [a] never overlap; pieces of different ones may (copied twice, the same
     * values both times).
     */
    fun minusAll(a: List<FloatArray>, b: List<FloatArray>, cap: Int = CAP): List<FloatArray>? {
        val out = ArrayList<FloatArray>()
        for (r in a) {
            var left = listOf(r)
            for (h in b) {
                left = left.flatMap { minus(it, h) }
                if (left.isEmpty()) break
                if (out.size + left.size > cap.toLong() * 4) return null   // Long: the copy-back passes Int.MAX_VALUE
            }
            out += left
            if (out.size > cap) return null
        }
        return out
    }

    /** Most pieces a pair's strip or copy-back may come to before it is settled instead (each piece is an atlas instance). */
    const val CAP = 24

    fun grow(r: FloatArray, d: Float) = floatArrayOf(r[0] - d, r[1] - d, r[2] + d, r[3] + d)
}
