package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.PaintFloat
import cc.joycreator.joybrush.core.select.SelectionMask
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * A picture as JoyBrush paint (BOT4-c: a picture from the Library back into a drawing): the premultiplied RGBA tiles and
 * coverage Select's own Paste puts down, so the picture arrives the way pasted paint does (floating, selected, one Undo).
 * Pure apart from the tile format: [tiles] takes plain ARGB pixels.
 */
object JoybotPaste {

    /** Where the picture goes on the page and how big, in document px. */
    data class Placement(val x: Int, val y: Int, val w: Int, val h: Int)

    /** The longest side a picture may have and still fit Paste's tile limit wherever it lands on the tile grid. */
    val maxSide: Int = run {
        val perSide = floor(kotlin.math.sqrt(PaintFloat.MAX_DESTINATION_TILES.toDouble())).toInt()   // 11 for 128
        (perSide - 1) * Tiles.SIZE                                                                     // a misaligned edge costs a tile
    }

    /**
     * The picture's place: inside [box] (document px; null = the whole page) and as large as fits it without stretching,
     * never larger than the picture itself or [maxSide], centred in the box.
     */
    fun place(picW: Int, picH: Int, pageW: Int, pageH: Int, box: RectPx?): Placement {
        require(picW > 0 && picH > 0) { "empty picture" }
        val b = box ?: RectPx(0, 0, pageW, pageH)
        val s = min(1.0, min(min(b.w.toDouble() / picW, b.h.toDouble() / picH), maxSide.toDouble() / max(picW, picH)))
        val w = max(1, (picW * s).toInt()); val h = max(1, (picH * s).toInt())
        return Placement(b.x + (b.w - w) / 2, b.y + (b.h - h) / 2, w, h)
    }

    /** [argb] ([w]×[h], straight alpha) at document ([x0],[y0]) as tiles: premultiplied RGBA, empty tiles left out. */
    fun tiles(argb: IntArray, w: Int, h: Int, x0: Int, y0: Int): Map<Long, ByteArray> {
        val out = HashMap<Long, ByteArray>()
        val n = Tiles.SIZE
        for (y in 0 until h) {
            val dy = y0 + y
            val ty = Math.floorDiv(dy, n); val iy = Math.floorMod(dy, n)
            for (x in 0 until w) {
                val c = argb[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val dx = x0 + x
                val tx = Math.floorDiv(dx, n); val ix = Math.floorMod(dx, n)
                val tile = out.getOrPut(Tiles.key(tx, ty)) { ByteArray(n * n * 4) }
                val i = (iy * n + ix) * 4
                tile[i] = ((c shr 16 and 0xFF) * a / 255).toByte()
                tile[i + 1] = ((c shr 8 and 0xFF) * a / 255).toByte()
                tile[i + 2] = ((c and 0xFF) * a / 255).toByte()
                tile[i + 3] = a.toByte()
            }
        }
        return out
    }

    /** The clip Paste takes: the picture's tiles, covered by its whole rectangle. Null when the picture is all see-through. */
    fun clip(argb: IntArray, w: Int, h: Int, at: Placement): PaintClip? {
        require(at.w == w && at.h == h) { "the pixels must already be at the placed size" }
        val t = tiles(argb, w, h, at.x, at.y)
        if (t.isEmpty()) return null
        return PaintClip(t, SelectionMask.rect(RectPx(at.x, at.y, at.w, at.h)))
    }
}
