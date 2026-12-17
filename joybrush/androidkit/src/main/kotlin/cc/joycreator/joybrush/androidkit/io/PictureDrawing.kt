package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.TILE_SIZE

/**
 * DOOR-4: a picture becomes a new drawing, ready to paint on. The picture is the bottom PAINT layer ("Studio frame"),
 * cut into the archive's own tiles; the new document's empty "Layer 1" sits on top and is the active layer, so the
 * first stroke never lands on the picture. Pure: no Android, no GL; the caller decodes and saves.
 */
object PictureDrawing {
    const val FRAME_LAYER_NAME = "Studio frame"

    /**
     * [rgba] is [w] x [h] pixels, row 0 at the top, PREMULTIPLIED RGBA8: exactly a tile's own format
     * ([TILE_BYTES]), and what an Android ARGB_8888 bitmap's `copyPixelsToBuffer` writes. A tile with nothing in it
     * is not stored, as the engine never stores one. [layerName] names the picture's layer (EVD-a: "Photo").
     */
    fun contents(id: String, name: String, rgba: ByteArray, w: Int, h: Int, ids: () -> String,
                 layerName: String = FRAME_LAYER_NAME): JbContents {
        require(w > 0 && h > 0) { "a picture needs some size: ${w}x$h" }
        require(rgba.size.toLong() == w.toLong() * h * 4) { "the picture's pixels do not match its size" }
        return contents(id, name, w, h, ids, layerName) { y0, rows, into -> System.arraycopy(rgba, y0 * w * 4, into, 0, rows * w * 4) }
    }

    /**
     * EVD-p: the same drawing with the picture read a tile row at a time: [readRows] fills `into` with rows `y0 until
     * y0 + rows` (premultiplied RGBA8, `rows * w * 4` bytes). So a 4096 x 4096 photo never needs a second whole copy
     * of itself beside its tiles: one 256-row strip is all that is alive.
     */
    fun contents(id: String, name: String, w: Int, h: Int, ids: () -> String, layerName: String = FRAME_LAYER_NAME,
                 readRows: (y0: Int, rows: Int, into: ByteArray) -> Unit): JbContents {
        require(w > 0 && h > 0) { "a picture needs some size: ${w}x$h" }
        val strip = ByteArray(w * TILE_SIZE * 4)
        val base = DocOps.newDocument(id, name, w, h, ids)
        val frameLayerId = ids()
        val frameCelId = ids()
        val tiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        val keys = ArrayList<String>()
        for (ty in 0 until (h + TILE_SIZE - 1) / TILE_SIZE) {
            val y0 = ty * TILE_SIZE
            readRows(y0, minOf(TILE_SIZE, h - y0), strip)
            for (tx in 0 until (w + TILE_SIZE - 1) / TILE_SIZE) {
                val tile = ByteArray(TILE_BYTES)
                var any = false
                val x0 = tx * TILE_SIZE
                val cols = minOf(TILE_SIZE, w - x0)
                for (row in 0 until minOf(TILE_SIZE, h - y0)) {
                    val from = (row * w + x0) * 4
                    val to = row * TILE_SIZE * 4
                    System.arraycopy(strip, from, tile, to, cols * 4)
                    if (!any) for (i in 0 until cols * 4) if (tile[to + i].toInt() != 0) { any = true; break }
                }
                if (!any) continue
                val key = DocOps.key(tx, ty)
                keys.add(key)
                tiles[Triple(frameLayerId, frameCelId, key)] = tile
            }
        }
        val frame = Layer(id = frameLayerId, name = layerName, kind = LayerKind.PAINT,
            cels = listOf(Cel(id = frameCelId, tiles = keys)))
        val doc = base.copy(layers = listOf(frame) + base.layers, activeLayerId = base.layers.last().id)
        return JbContents(doc, tiles, emptyMap(), null)
    }
}
