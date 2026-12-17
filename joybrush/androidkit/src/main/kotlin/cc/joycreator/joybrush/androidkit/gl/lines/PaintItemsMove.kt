package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.core.paint.UndoLog

/**
 * SEL-b: moving paint on tiles that editable lines cross. There a tile is not plain pixels: it is the base (seq 0) and
 * pixel slabs (seq 1 and up) composed in time order with the lines between them. Moving the paint must leave every line
 * exactly where and how it is, so the move is made on the paint ITEMS, never on the composed tile:
 *
 * - where the paint was lifted from ([sourceCover], the selection's coverage there), the base and every paint slab let go
 *   of the covered part, each exactly as `core.select.Resample.lift` takes it off a plain tile (`v - round(v * m / 255)`).
 *   Erase slabs are left as they are: what an eraser took off a line stays taken off, so the lines look the same.
 *   This happens once per float: a float already cleared from its source is not cleared again.
 * - the paint floating there before ([placedSeq], the slab the last placement made) is taken away;
 * - the paint where it lands now ([placed]) is ONE new slab on top, at [newSeq], with the plain "over" operator, like a
 *   paste or a fill on a plane that holds items.
 *
 * Pure bookkeeping, no GL: textures are plain Ints; [clear] and [upload] are the engine's ([clear] returns a fresh texture the
 * change owns, the same texture when the cover takes nothing from it, or null when nothing is left; on a throw every
 * texture already made goes to [release]). Only [crossed] tiles are planned here; every other tile stays plain pixels.
 */
internal object PaintItemsMove {

    /** One paint item on a tile: the base is seq 0, op "normal". */
    class Item(val seq: Long, val op: String, val texture: Int)

    fun plan(
        layerId: String,
        celId: String?,
        crossed: (Long) -> Boolean,
        itemsAt: (Long) -> List<Item>,
        sourceCover: Map<Long, ByteArray>,
        placedSeq: Long?,
        placedKeys: Set<Long>,
        placed: Map<Long, ByteArray>,
        newSeq: Long,
        clear: (texture: Int, cover: ByteArray) -> Int?,
        upload: (ByteArray) -> Int,
        release: (Int) -> Unit,
    ): List<UndoLog.SlabChange<Int>> {
        require(placedSeq == null || newSeq > placedSeq) { "the new placement must lie above the old one" }
        val out = ArrayList<UndoLog.SlabChange<Int>>()
        try {
            for ((key, cover) in sourceCover) {
                if (!crossed(key)) continue
                for (item in itemsAt(key)) {
                    if (item.op == "erase" || item.seq == placedSeq) continue
                    val after = clear(item.texture, cover)
                    if (after == item.texture) continue
                    out += UndoLog.SlabChange(layerId, celId, key, item.seq, UndoLog.SlabValue(item.texture, item.op),
                        after?.let { UndoLog.SlabValue(it, item.op) })
                }
            }
            if (placedSeq != null) for (key in placedKeys) {
                if (!crossed(key)) continue
                val item = itemsAt(key).firstOrNull { it.seq == placedSeq } ?: continue
                out += UndoLog.SlabChange(layerId, celId, key, placedSeq, UndoLog.SlabValue(item.texture, item.op), null)
            }
            for ((key, bytes) in placed) {
                if (!crossed(key) || allZero(bytes)) continue
                out += UndoLog.SlabChange(layerId, celId, key, newSeq, null, UndoLog.SlabValue(upload(bytes), "normal"))
            }
        } catch (e: Throwable) {
            out.forEach { c -> c.after?.texture?.takeIf { t -> c.before?.texture != t }?.let(release) }
            throw e
        }
        return out
    }

    /** [tile] (premultiplied RGBA8) without what [cover] (one byte a pixel) takes; null = nothing left. */
    fun cleared(tile: ByteArray, cover: ByteArray): ByteArray? {
        require(tile.size == cover.size * 4) { "cover and tile sizes differ" }
        val out = tile.copyOf()
        var any = false
        for (p in cover.indices) {
            val m = cover[p].toInt() and 0xFF
            val at = p * 4
            if (m != 0) for (c in 0 until 4) {
                val v = out[at + c].toInt() and 0xFF
                out[at + c] = (v - (v * m + 127) / 255).toByte()
            }
            if (!any && (out[at].toInt() or out[at + 1].toInt() or out[at + 2].toInt() or out[at + 3].toInt()) != 0) any = true
        }
        return if (any) out else null
    }

    private fun allZero(t: ByteArray): Boolean { for (b in t) if (b.toInt() != 0) return false; return true }
}
