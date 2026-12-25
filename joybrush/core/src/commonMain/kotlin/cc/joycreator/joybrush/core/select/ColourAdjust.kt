package cc.joycreator.joybrush.core.select

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * GOTO-b: Select's Adjust colour, all of it: the old hue / saturation / brightness (EVD-c, [SelectionColour]) plus the
 * photo tools a painter reaches for after a photo comes in: contrast, levels (shadows, midtones, highlights) and
 * temperature / tint. One value, so the live preview (`jb_tile.frag` JB_TONE), the paint commit ([tiles]) and the lines
 * ([argb]) apply exactly the same maths, in the same order:
 *
 *  1. hue / saturation / brightness, as [SelectionColour.shiftRgb] (unchanged, so old adjustments repeat byte for byte);
 *  2. levels: `(c - black) / (white - black)`, clamped, raised to `1 / gamma` (gamma > 1 lightens the midtones);
 *  3. contrast about middle grey: `(c - 0.5) * contrast + 0.5`;
 *  4. temperature and tint, Studio's colour grade maths (`EffectStack.toEffects`): warm = red up, blue down by 18% at
 *     full; tint = green down (magenta) or up (green) by 18% at full.
 *
 * Straight colour; alpha is never touched, so a picture's soft edge stays soft. [VECTOR] is the order of the floats the
 * GL preview takes.
 */
data class ColourAdjust(
    val hueDegrees: Float = 0f,
    val saturation: Float = 1f,
    val brightness: Float = 1f,
    val contrast: Float = 1f,
    /** -1 cool .. 0 .. 1 warm. */
    val temperature: Float = 0f,
    /** -1 magenta .. 0 .. 1 green. */
    val tint: Float = 0f,
    /** Levels in: what becomes black, 0..1. */
    val black: Float = 0f,
    /** Levels in: what becomes white, 0..1, above [black]. */
    val white: Float = 1f,
    /** Levels midtones: 1 = as is, > 1 lighter, < 1 darker. */
    val gamma: Float = 1f,
    /** DAY-10, paint only ([PaintFocus]), first of all; not in [vector]: there is no live preview of these. */
    val blur: Int = 0,
    val sharpen: Float = 0f,
    val softEdge: Int = 0,
) {
    val finite: Boolean get() = vector().all { it.isFinite() } && sharpen.isFinite()

    val isNeutral: Boolean get() = this == NEUTRAL || !finite

    /** Only hue / saturation / brightness moved: the old path (and the old shader) does it all. */
    val hsbOnly: Boolean get() = copy(hueDegrees = 0f, saturation = 1f, brightness = 1f) == NEUTRAL

    /** [hueDegrees, saturation, brightness, contrast, temperature, tint, black, white, gamma]. */
    fun vector(): FloatArray = floatArrayOf(hueDegrees, saturation, brightness, contrast, temperature, tint, black, white, gamma)

    /** A straight 0xRRGGBB adjusted (no allocation; run once per pixel). */
    fun rgb(rgb: Int): Int {
        if (isNeutral) return rgb
        val shifted = if (hueDegrees == 0f && saturation == 1f && brightness == 1f) rgb
            else SelectionColour.shiftRgb(rgb, hueDegrees, saturation, brightness)
        if (hsbOnly) return shifted
        val lo = black.coerceIn(0f, 0.99f)
        val hi = white.coerceIn(lo + 0.01f, 1f)
        val inv = 1f / gamma.coerceIn(0.1f, 10f)
        val k = contrast.coerceIn(0f, 4f)
        val t = temperature.coerceIn(-1f, 1f) * WARMTH
        val g = tint.coerceIn(-1f, 1f) * WARMTH
        fun tone(c: Int, gain: Float): Int {
            var v = (c / 255f - lo) / (hi - lo)
            v = v.coerceIn(0f, 1f)
            if (inv != 1f) v = v.pow(inv)
            v = (v - 0.5f) * k + 0.5f
            v *= gain
            return (v * 255f).roundToInt().coerceIn(0, 255)
        }
        return (tone((shifted ushr 16) and 255, 1f + t) shl 16) or
            (tone((shifted ushr 8) and 255, 1f + g) shl 8) or
            tone(shifted and 255, 1f - t)
    }

    /** A straight 0xAARRGGBB adjusted, alpha kept: a line's colour. */
    fun argb(argb: Int): Int = if (isNeutral) argb else (argb and 0xFF000000.toInt()) or rgb(argb and 0xFFFFFF)

    /**
     * Premultiplied RGBA8 [tiles] with every pixel adjusted, alpha kept; transparent pixels stay transparent. A neutral
     * adjustment returns copies. The same rounding as [SelectionColour.shiftTiles], which a hue-only adjustment matches.
     */
    fun tiles(tiles: Map<Long, ByteArray>): Map<Long, ByteArray> {
        if (isNeutral) return tiles.mapValues { it.value.copyOf() }
        if (blur > 0 || sharpen > 0f || softEdge > 0) {
            val focused = PaintFocus.tiles(tiles, blur, sharpen, softEdge)
            val colours = copy(blur = 0, sharpen = 0f, softEdge = 0)
            return if (colours.isNeutral) focused else colours.tiles(focused)
        }
        var lastIn = -1; var lastOut = 0
        return tiles.mapValues { (_, t) ->
            val out = t.copyOf()
            var i = 0
            while (i < out.size) {
                val a = out[i + 3].toInt() and 255
                if (a != 0) {
                    val r = ((out[i].toInt() and 255) * 255 + a / 2) / a
                    val g = ((out[i + 1].toInt() and 255) * 255 + a / 2) / a
                    val b = ((out[i + 2].toInt() and 255) * 255 + a / 2) / a
                    val key = (minOf(r, 255) shl 16) or (minOf(g, 255) shl 8) or minOf(b, 255)
                    val done = if (key == lastIn) lastOut else rgb(key).also { lastIn = key; lastOut = it }
                    out[i] = ((((done ushr 16) and 255) * a + 127) / 255).toByte()
                    out[i + 1] = ((((done ushr 8) and 255) * a + 127) / 255).toByte()
                    out[i + 2] = (((done and 255) * a + 127) / 255).toByte()
                }
                i += 4
            }
            out
        }
    }

    companion object {
        val NEUTRAL = ColourAdjust()
        /** How far full warmth / tint moves a channel (Studio's colour grade uses the same 18%). */
        const val WARMTH = 0.18f

        /** From the GL preview's float order ([vector]); a 3-float array is the old hue / saturation / brightness. */
        fun of(v: FloatArray): ColourAdjust = when {
            v.size >= 9 -> ColourAdjust(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8])
            v.size >= 3 -> ColourAdjust(v[0], v[1], v[2])
            else -> NEUTRAL
        }
    }
}
