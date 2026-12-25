package cc.joycreator.joybrush.androidkit.gl

/**
 * SEL-d "Dim the rest" (JB-5.20e D17 / G7): the matrix sums behind `GlPaintEngine.drawDim`, kept apart so they can be
 * checked off the phone. Matrices are 3x3, column-major (GL's `glUniformMatrix3fv` with transpose false).
 */
internal object DimMath {
    /** The selection's region is held as one texture at most this many texels a side (bigger ones are sampled). */
    const val KEEP_MAX = 2048

    /** Past this many visible tiles (zoomed far out on a huge drawing) the dim is skipped rather than slow the frame. */
    const val MAX_TILES = 4096L

    val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** [a] x [b] (apply [b] first). */
    fun mul3(a: FloatArray, b: FloatArray): FloatArray = FloatArray(9).also { out ->
        for (c in 0 until 3) for (r in 0 until 3) {
            var acc = 0.0
            for (k in 0 until 3) acc += a[k * 3 + r].toDouble() * b[c * 3 + k].toDouble()
            out[c * 3 + r] = acc.toFloat()
        }
    }

    /** The inverse of [m], or null when it has none. */
    fun invert3(m: FloatArray): FloatArray? {
        val a = m.map { it.toDouble() }
        // column-major: element (row r, col c) = a[c * 3 + r]
        fun e(r: Int, c: Int) = a[c * 3 + r]
        val c00 = e(1, 1) * e(2, 2) - e(1, 2) * e(2, 1)
        val c01 = e(1, 2) * e(2, 0) - e(1, 0) * e(2, 2)
        val c02 = e(1, 0) * e(2, 1) - e(1, 1) * e(2, 0)
        val det = e(0, 0) * c00 + e(0, 1) * c01 + e(0, 2) * c02
        if (det == 0.0 || !det.isFinite()) return null
        val inv = DoubleArray(9)
        fun set(r: Int, c: Int, v: Double) { inv[c * 3 + r] = v / det }
        set(0, 0, c00)
        set(0, 1, e(0, 2) * e(2, 1) - e(0, 1) * e(2, 2))
        set(0, 2, e(0, 1) * e(1, 2) - e(0, 2) * e(1, 1))
        set(1, 0, c01)
        set(1, 1, e(0, 0) * e(2, 2) - e(0, 2) * e(2, 0))
        set(1, 2, e(0, 2) * e(1, 0) - e(0, 0) * e(1, 2))
        set(2, 0, c02)
        set(2, 1, e(0, 1) * e(2, 0) - e(0, 0) * e(2, 1))
        set(2, 2, e(0, 0) * e(1, 1) - e(0, 1) * e(1, 0))
        return FloatArray(9) { inv[it].toFloat() }
    }

    /** [m] applied to the point ([x], [y]). */
    fun apply(m: FloatArray, x: Float, y: Float): Pair<Float, Float> {
        val z = m[2] * x + m[5] * y + m[8]
        return (m[0] * x + m[3] * y + m[6]) / z to (m[1] * x + m[4] * y + m[7]) / z
    }

    /** The document box the screen shows (minX, minY, maxX, maxY), from clip space through [clipToDoc]. */
    fun visibleDoc(clipToDoc: FloatArray): DoubleArray {
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for ((cx, cy) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
            val (px, py) = apply(clipToDoc, cx, cy)
            x0 = minOf(x0, px.toDouble()); x1 = maxOf(x1, px.toDouble()); y0 = minOf(y0, py.toDouble()); y1 = maxOf(y1, py.toDouble())
        }
        return doubleArrayOf(x0, y0, x1, y1)
    }

    /**
     * Document point -> uv (0..1) over the selection's bounds ([x], [y], [w], [h]), where the selection is drawn moved by
     * [drag] (the lift's live homography; null = where it was made): the point is first taken back through the drag.
     */
    fun docToKeep(x: Int, y: Int, w: Int, h: Int, drag: FloatArray?): FloatArray {
        val sw = w.coerceAtLeast(1).toFloat(); val sh = h.coerceAtLeast(1).toFloat()
        val toUv = floatArrayOf(1f / sw, 0f, 0f, 0f, 1f / sh, 0f, -x / sw, -y / sh, 1f)
        val back = drag?.let(::invert3) ?: return toUv
        return mul3(toUv, back)
    }
}

/**
 * How far the lifted paint has come since its region was told. The lift keeps the paint as it was picked up and the whole way
 * from there, so a second move is as sharp as the first; the region is told anew where the paint lies after every move. Moved
 * by the whole way again it would be bright twice as far off (12-25). Matrices as in [DimMath]; null = no move.
 */
internal class KeepPlace {
    private var at: FloatArray = DimMath.IDENTITY
    private var now: FloatArray? = null
    private var up = false
    private var waits = true
    private var letGoAt: FloatArray? = null

    /** The region is told for the paint as it lies now; with nothing lifted yet, for where the next lift begins. */
    fun regionTold() {
        waits = !up || now == null
        now?.let { if (up) at = it }
    }

    fun lifted() { up = true; now = null }

    fun moved(m: FloatArray?) {
        val to = m ?: DimMath.IDENTITY
        // The first word after a lift is where it rests. The same place as the last one was let go at: it goes on.
        if (up && now == null && (waits || letGoAt?.contentEquals(to) != true)) { at = to; waits = false }
        now = to
    }

    fun letGo() { letGoAt = now; up = false; now = null }

    /** What the region is moved by to lie on the paint, or null when it already does. */
    fun since(): FloatArray? {
        val to = now ?: return null
        if (to.contentEquals(at)) return null
        return DimMath.mul3(to, DimMath.invert3(at) ?: return null)
    }
}
