package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import kotlin.math.round

/**
 * JB-TEXT (W1-P037): lettering drawn by TextLab, turned into paint JoyBrush can paste.
 *
 * TextLab hands back a see-through picture (straight ARGB, as Android's `Bitmap.getPixels` gives it). JoyBrush layers
 * hold premultiplied RGBA8 in [Tiles.SIZE] tiles, and its paste ([cc.joycreator.joybrush.core.select.PaintFloat.pasted])
 * takes those tiles plus a coverage mask. This is that conversion, and the two small choices around it: where the
 * picture goes (centred where the person is looking) and how large TextLab should draw the letters. Pure: no GL, no
 * Android, no document.
 */
class TextStamp private constructor(
    /** Premultiplied RGBA8 tiles in document space, only the tiles the picture touches. */
    val tiles: Map<Long, ByteArray>,
    /** How much of each pixel the picture covers (its alpha): the Select box's outline comes from its bounds. */
    val cover: SelectionMask,
) {
    companion object {
        /** The letter size TextLab is asked for stays inside these, px to the em. */
        const val MIN_LETTER_PX = 24.0
        const val MAX_LETTER_PX = 400.0
        /** A tenth of the height on screen: a headline that leaves room to scale it up or down with the handles. */
        private const val LETTER_SHARE = 0.1
        /** Longer words are cut here: a picture wider than TextLab's cap would only come back squeezed. */
        const val MAX_CHARS = 120

        /**
         * The picture [argb] ([w] x [h], straight ARGB, rows top to bottom) with its top-left at document ([x], [y]).
         * Null when it covers nothing (a look that drew no letters) or the array is shorter than [w] x [h].
         */
        fun of(argb: IntArray, w: Int, h: Int, x: Int, y: Int): TextStamp? {
            if (w <= 0 || h <= 0 || argb.size.toLong() < w.toLong() * h) return null
            val size = Tiles.SIZE
            val tiles = HashMap<Long, ByteArray>()
            val cover = ByteArray(w * h)
            var any = false
            for (row in 0 until h) {
                val dy = y + row
                val ty = floorDiv(dy, size)
                val inY = dy - ty * size
                for (col in 0 until w) {
                    val c = argb[row * w + col]
                    val a = (c ushr 24) and 0xFF
                    if (a == 0) continue
                    any = true
                    cover[row * w + col] = a.toByte()
                    val dx = x + col
                    val tx = floorDiv(dx, size)
                    val tile = tiles.getOrPut(Tiles.key(tx, ty)) { ByteArray(size * size * 4) }
                    val i = (inY * size + (dx - tx * size)) * 4
                    tile[i] = premultiply((c shr 16) and 0xFF, a)
                    tile[i + 1] = premultiply((c shr 8) and 0xFF, a)
                    tile[i + 2] = premultiply(c and 0xFF, a)
                    tile[i + 3] = a.toByte()
                }
            }
            if (!any) return null
            return TextStamp(tiles, SelectionMask.fromMask(w, h, cover, x, y))
        }

        /** The top-left corner that centres a [w] x [h] picture on document ([cx], [cy]), on whole pixels. */
        fun originCentredOn(cx: Double, cy: Double, w: Int, h: Int): Pair<Int, Int> =
            Pair(round(cx - w / 2.0).toInt(), round(cy - h / 2.0).toInt())

        /** The letter size to ask TextLab for when [visibleDocHeight] document px are on screen. */
        fun letterPx(visibleDocHeight: Double): Double {
            if (!visibleDocHeight.isFinite()) return MIN_LETTER_PX
            return (visibleDocHeight * LETTER_SHARE).coerceIn(MIN_LETTER_PX, MAX_LETTER_PX)
        }

        /** The words as typed, ends trimmed and cut at [MAX_CHARS]; null when there is nothing to draw. */
        fun words(typed: String): String? {
            val t = typed.trim()
            if (t.isEmpty()) return null
            return if (t.length > MAX_CHARS) t.substring(0, MAX_CHARS).trimEnd() else t
        }

        private fun premultiply(v: Int, a: Int): Byte = ((v * a + 127) / 255).toByte()

        private fun floorDiv(a: Int, b: Int): Int { val q = a / b; return if (a % b != 0 && (a < 0) != (b < 0)) q - 1 else q }
    }
}
