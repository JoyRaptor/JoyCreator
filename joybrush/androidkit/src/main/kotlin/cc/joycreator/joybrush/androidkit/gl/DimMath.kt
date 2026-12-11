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

    // STUB (fail-first): every sum is wrong on purpose.
    fun mul3(a: FloatArray, b: FloatArray): FloatArray = IDENTITY
    fun invert3(m: FloatArray): FloatArray? = null
    fun apply(m: FloatArray, x: Float, y: Float): Pair<Float, Float> = 0f to 0f
    fun visibleDoc(clipToDoc: FloatArray): DoubleArray = DoubleArray(4)
    fun docToKeep(x: Int, y: Int, w: Int, h: Int, drag: FloatArray?): FloatArray = IDENTITY
}
