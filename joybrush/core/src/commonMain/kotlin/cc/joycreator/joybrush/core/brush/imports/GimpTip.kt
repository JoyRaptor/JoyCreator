package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushException

/**
 * JBR-1: the picture of a GIMP brush (`.gbr`, or the first of a `.gih` set), which many Krita presets stamp with. Big
 * endian: header length, version, width, height, bytes a pixel, then from version 2 "GIMP" and a spacing, the name to
 * the header's end, the pixels. One byte a pixel is how much paint; four are a colour, whose see-through is.
 */
internal class GimpTip(val width: Int, val height: Int, val alpha: ByteArray, val pictures: Int) {
    companion object {
        fun read(bytes: ByteArray): GimpTip {
            if (looksLikeOne(bytes, 0)) return one(bytes, 0, 1)
            // A set: its name on one line, "7 ncells:7 …" on the next, then its pictures one after another.
            var at = 0
            var second = ""
            repeat(2) { line ->
                val end = (at until minOf(bytes.size, at + MAX_LINE)).firstOrNull { bytes[it] == '\n'.code.toByte() }
                    ?: throw BrushException("it is neither a PNG nor a GIMP brush")
                if (line == 1) second = bytes.decodeToString(at, end)
                at = end + 1
            }
            if (!looksLikeOne(bytes, at)) throw BrushException("it is neither a PNG nor a GIMP brush")
            return one(bytes, at, second.trim().substringBefore(' ').toIntOrNull()?.coerceAtLeast(1) ?: 1)
        }

        private fun int(b: ByteArray, at: Int): Int = if (at < 0 || at + 4 > b.size) -1 else
            ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
                ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

        private fun looksLikeOne(b: ByteArray, at: Int): Boolean =
            int(b, at) in 20..MAX_LINE && int(b, at + 4) in 1..3 && int(b, at + 16) in setOf(1, 4)

        private fun one(b: ByteArray, at: Int, pictures: Int): GimpTip {
            val header = int(b, at)
            val w = int(b, at + 8)
            val h = int(b, at + 12)
            val each = int(b, at + 16)
            if (w !in 1..MAX_SIDE || h !in 1..MAX_SIDE) throw BrushException("its tip is ${w}x$h px")
            val from = at + header
            if (from.toLong() + w.toLong() * h * each > b.size) throw BrushException("its tip ends early")
            val alpha = ByteArray(w * h) { if (each == 1) b[from + it] else b[from + it * 4 + 3] }
            return GimpTip(w, h, alpha, pictures)
        }

        private const val MAX_LINE = 4_096
        private const val MAX_SIDE = 5_000
    }
}
