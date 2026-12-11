package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.androidkit.io.PngWriter
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.max
import kotlin.math.min

/**
 * SEL-f: copied paint as a picture other apps can paste. The clip's tiles (premultiplied RGBA8, cut out by the selection)
 * become one straight-alpha PNG the size of the selection's box; clear around the shape stays clear.
 */
object PaintClipPicture {
    /** Bigger than this is not offered to other apps (the in-app copy still works): 16 megapixels, 64 MB of pixels. */
    const val MAX_PIXELS = 16L * 1024 * 1024

    /** The PNG, or null when there is nothing to show or the box is too large to hand over. */
    fun png(clip: PaintClip): ByteArray? {
        val b = clip.cover.bounds() ?: return null
        if (b.w <= 0 || b.h <= 0 || b.w.toLong() * b.h > MAX_PIXELS) return null
        return PngWriter.encode(b.w, b.h, straight(clip.tiles, b.x, b.y, b.w, b.h))
    }

    /**
     * W1-P037 (Text look…): the clip's box and its pixels as straight ARGB ints, rows top to bottom (an Android
     * Bitmap's order); null when there is nothing or the box is past [MAX_PIXELS].
     */
    fun argb(clip: PaintClip): Pair<cc.joycreator.joybrush.core.doc.RectPx, IntArray>? {
        val b = clip.cover.bounds() ?: return null
        if (b.w <= 0 || b.h <= 0 || b.w.toLong() * b.h > MAX_PIXELS) return null
        val rgba = straight(clip.tiles, b.x, b.y, b.w, b.h)
        val out = IntArray(b.w * b.h)
        for (i in out.indices) {
            val o = i * 4
            out[i] = (rgba[o + 3].toInt() and 255 shl 24) or (rgba[o].toInt() and 255 shl 16) or
                (rgba[o + 1].toInt() and 255 shl 8) or (rgba[o + 2].toInt() and 255)
        }
        return b to out
    }

    /** The region (x, y, w, h) of [tiles], un-premultiplied; a pixel with no tile is clear. */
    internal fun straight(tiles: Map<Long, ByteArray>, x: Int, y: Int, w: Int, h: Int): ByteArray {
        val s = Tiles.SIZE
        val out = ByteArray(w * h * 4)
        for ((key, tile) in tiles) {
            val ox = Tiles.tx(key) * s; val oy = Tiles.ty(key) * s
            val x0 = max(ox, x); val x1 = min(ox + s, x + w)
            val y0 = max(oy, y); val y1 = min(oy + s, y + h)
            if (x0 >= x1 || y0 >= y1) continue
            for (py in y0 until y1) for (px in x0 until x1) {
                val i = ((py - oy) * s + (px - ox)) * 4
                val a = tile[i + 3].toInt() and 0xFF
                if (a == 0) continue
                val o = ((py - y) * w + (px - x)) * 4
                for (c in 0 until 3) {
                    val v = tile[i + c].toInt() and 0xFF
                    out[o + c] = min(255, (v * 255 + a / 2) / a).toByte()
                }
                out[o + 3] = a.toByte()
            }
        }
        return out
    }
}
