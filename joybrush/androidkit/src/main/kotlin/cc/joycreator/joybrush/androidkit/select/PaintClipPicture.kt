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
    /** A picture handed over is never bigger than this (16 megapixels, 64 MB of pixels): past it, the paint's own box, made smaller. */
    const val MAX_PIXELS = 16L * 1024 * 1024

    /** The PNG, or null when there is nothing to show. */
    fun png(clip: PaintClip, most: Long = MAX_PIXELS): ByteArray? {
        val whole = clip.cover.bounds() ?: return null
        if (whole.w <= 0 || whole.h <= 0) return null
        if (whole.w.toLong() * whole.h <= most) return PngWriter.encode(whole.w, whole.h, straight(clip.tiles, whole.x, whole.y, whole.w, whole.h))
        // Until 12-23 a selection this large was silently not offered, and another app pasted whatever was copied before it.
        val b = clip.ink ?: return null
        var by = 1
        while ((b.w / by).toLong() * (b.h / by) > most) by++
        if (by == 1) return PngWriter.encode(b.w, b.h, straight(clip.tiles, b.x, b.y, b.w, b.h))
        val w = max(1, b.w / by); val h = max(1, b.h / by)
        val out = ByteArray(w * h * 4)
        val sum = IntArray(w * 4)
        for (y in 0 until h) {
            sum.fill(0)
            for (py in b.y + y * by until b.y + (y + 1) * by) addRow(clip.tiles, b.x, py, w, by, sum)
            for (x in 0 until w) {
                val a = sum[x * 4 + 3]
                if (a == 0) continue
                for (c in 0..2) out[(y * w + x) * 4 + c] = min(255, (sum[x * 4 + c] * 255 + a / 2) / a).toByte()
                out[(y * w + x) * 4 + 3] = (a / (by * by)).toByte()
            }
        }
        return PngWriter.encode(w, h, out)
    }

    /** Adds the premultiplied row [py] from [x0] into [sum], [by] pixels to each of its [w] places. */
    private fun addRow(tiles: Map<Long, ByteArray>, x0: Int, py: Int, w: Int, by: Int, sum: IntArray) {
        val s = Tiles.SIZE
        val ty = Math.floorDiv(py, s); val row = Math.floorMod(py, s) * s
        var tx = Int.MIN_VALUE; var tile: ByteArray? = null
        for (i in 0 until w * by) {
            val px = x0 + i
            val at = Math.floorDiv(px, s)
            if (at != tx) { tx = at; tile = tiles[Tiles.key(tx, ty)] }
            val t = tile ?: continue
            val o = (row + px - tx * s) * 4; val p = i / by * 4
            for (c in 0..3) sum[p + c] += t[o + c].toInt() and 0xFF
        }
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
