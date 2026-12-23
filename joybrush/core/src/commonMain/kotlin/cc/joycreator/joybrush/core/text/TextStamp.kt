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
        /** The most words one text layer takes; the pop-up says so rather than cutting them. */
        const val MAX_CHARS = 2000
        /** A TextLab look draws one title: longer words would only come back squeezed into its picture. */
        const val MAX_LOOK_CHARS = 120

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

        /** The words as typed, ends trimmed; null when there is nothing to draw. Nothing is cut ([MAX_CHARS] is said). */
        fun words(typed: String): String? = typed.replace("\r\n", "\n").replace('\r', '\n').trim().takeIf { it.isNotEmpty() }

        /** The first [max] characters of [text] at most, never ending inside a letter: no half emoji or flag, no lost accent. */
        fun cut(text: String, max: Int): String {
            if (text.length <= max) return text
            var i = max.coerceAtLeast(0)
            while (i > 0 && !startsALetter(text, i)) i--
            return text.substring(0, i).trimEnd()
        }

        /** Whether a letter as the person sees it can start at [i]. */
        private fun startsALetter(t: String, i: Int): Boolean {
            val c = t[i]
            if (c.isLowSurrogate() && t[i - 1].isHighSurrogate()) return false
            if (c == ZWJ || t[i - 1] == ZWJ || c in '\uFE00'..'\uFE0F') return false
            if (c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK ||
                c.category == CharCategory.ENCLOSING_MARK) return false
            val now = codeAt(t, i)
            if (now in 0x1F3FB..0x1F3FF || now in 0xE0020..0xE007F) return false   // a skin tone, a flag's tag letters
            if (now in FLAGS) {   // two flag letters make one flag: an odd one before this belongs with it
                var n = 0; var j = i - 2
                while (j >= 0 && codeAt(t, j) in FLAGS) { n++; j -= 2 }
                if (n % 2 == 1) return false
            }
            return true
        }

        private fun codeAt(t: String, i: Int): Int =
            if (t[i].isHighSurrogate() && i + 1 < t.length && t[i + 1].isLowSurrogate())
                0x10000 + ((t[i].code - 0xD800) shl 10) + (t[i + 1].code - 0xDC00) else t[i].code

        private const val ZWJ = '\u200D'
        private val FLAGS = 0x1F1E6..0x1F1FF

        private fun premultiply(v: Int, a: Int): Byte = ((v * a + 127) / 255).toByte()

        private fun floorDiv(a: Int, b: Int): Int { val q = a / b; return if (a % b != 0 && (a < 0) != (b < 0)) q - 1 else q }
    }
}
