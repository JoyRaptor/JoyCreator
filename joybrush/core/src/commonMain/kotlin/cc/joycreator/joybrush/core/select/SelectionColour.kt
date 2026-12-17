package cc.joycreator.joybrush.core.select

import kotlin.math.abs
import kotlin.math.roundToInt

/** Relative HSB adjustment keeps each selected line's colour and alpha independent. */
object SelectionColour {
    fun shift(argb: Int, hueDegrees: Float, saturation: Float, brightness: Float): Int {
        if (!hueDegrees.isFinite() || !saturation.isFinite() || !brightness.isFinite()) return argb
        if (hueDegrees == 0f && saturation == 1f && brightness == 1f) return argb
        return (argb and 0xFF000000.toInt()) or shiftRgb(argb and 0xFFFFFF, hueDegrees, saturation, brightness)
    }

    /** [shift] on a straight (not premultiplied) 0xRRGGBB, with no allocation: EVD-c runs it once per pixel of paint. */
    fun shiftRgb(rgb: Int, hueDegrees: Float, saturation: Float, brightness: Float): Int {
        val r = ((rgb ushr 16) and 255) / 255f
        val g = ((rgb ushr 8) and 255) / 255f
        val b = (rgb and 255) / 255f
        val hi = maxOf(r, g, b)
        val delta = hi - minOf(r, g, b)
        val oldHue = when {
            delta == 0f -> 0f
            hi == r -> 60f * ((g - b) / delta)
            hi == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        val h = ((oldHue + hueDegrees) % 360f + 360f) % 360f
        val s = ((if (hi == 0f) 0f else delta / hi) * saturation).coerceIn(0f, 1f)
        val v = (hi * brightness).coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val r1: Float; val g1: Float; val b1: Float
        when {
            h < 60f -> { r1 = c; g1 = x; b1 = 0f }
            h < 120f -> { r1 = x; g1 = c; b1 = 0f }
            h < 180f -> { r1 = 0f; g1 = c; b1 = x }
            h < 240f -> { r1 = 0f; g1 = x; b1 = c }
            h < 300f -> { r1 = x; g1 = 0f; b1 = c }
            else -> { r1 = c; g1 = 0f; b1 = x }
        }
        return (channel(r1 + m) shl 16) or (channel(g1 + m) shl 8) or channel(b1 + m)
    }

    private fun channel(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)

    /**
     * EVD-c: premultiplied RGBA8 [tiles] with every pixel's colour shifted (its alpha kept): the paint, a picture or a
     * whole layer recoloured as lines are. Transparent pixels stay transparent; a neutral adjustment returns copies.
     */
    fun shiftTiles(tiles: Map<Long, ByteArray>, hueDegrees: Float, saturation: Float, brightness: Float): Map<Long, ByteArray> {
        val neutral = hueDegrees == 0f && saturation == 1f && brightness == 1f
        if (neutral || !hueDegrees.isFinite() || !saturation.isFinite() || !brightness.isFinite()) return tiles.mapValues { it.value.copyOf() }
        var lastIn = -1; var lastOut = 0
        return tiles.mapValues { (_, t) ->
            val out = t.copyOf()
            var i = 0
            while (i < out.size) {
                val a = out[i + 3].toInt() and 255
                if (a != 0) {
                    // straight colour from premultiplied, rounded
                    val r = ((out[i].toInt() and 255) * 255 + a / 2) / a
                    val g = ((out[i + 1].toInt() and 255) * 255 + a / 2) / a
                    val b = ((out[i + 2].toInt() and 255) * 255 + a / 2) / a
                    val key = (minOf(r, 255) shl 16) or (minOf(g, 255) shl 8) or minOf(b, 255)
                    val shifted = if (key == lastIn) lastOut else shiftRgb(key, hueDegrees, saturation, brightness).also { lastIn = key; lastOut = it }
                    out[i] = ((((shifted ushr 16) and 255) * a + 127) / 255).toByte()
                    out[i + 1] = ((((shifted ushr 8) and 255) * a + 127) / 255).toByte()
                    out[i + 2] = (((shifted and 255) * a + 127) / 255).toByte()
                }
                i += 4
            }
            out
        }
    }
}
