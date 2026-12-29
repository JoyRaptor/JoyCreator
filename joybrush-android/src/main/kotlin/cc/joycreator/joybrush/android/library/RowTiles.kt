package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.render.TileSource

/**
 * The tiles of a picture drawn a row at a time from the top down: every layer's tiles in the band the rows are in are kept
 * until the band is passed, so a tile that is still in its file is unpacked once, however many layers there are.
 *
 * (It was the 48 last used, empty ones counted. A page of ten layers asks for more than that in one row, so every row
 * unpacked the whole band again, and the next drawing waited behind it to open: over 35 s on a cloud phone, 12-25.)
 *
 * At most [most] are kept. Past that the ones already here stay and the rest are read again: rows ask in the same order
 * each time, so dropping the oldest would drop just what comes next.
 */
internal class RowTiles(
    private val tiles: Map<Triple<String, String, String>, ByteArray>,
    private val most: Int = room(Runtime.getRuntime().maxMemory()),
) : TileSource {
    private var band = Int.MIN_VALUE
    private val kept = HashMap<Triple<String, String, String>, ByteArray>()
    private val empty = HashSet<Triple<String, String, String>>()

    override fun tile(layerId: String, celId: String, tx: Int, ty: Int): ByteArray? {
        if (ty != band) { band = ty; kept.clear(); empty.clear() }
        val key = Triple(layerId, celId, DocOps.key(tx, ty))
        kept[key]?.let { return it }
        if (key in empty) return null
        val read = tiles[key]
        if (read == null) empty.add(key) else if (kept.size < most) kept[key] = read
        return read
    }

    companion object {
        /** An eighth of the memory the app may use, and never fewer than the 48 it always had. */
        fun room(heapBytes: Long): Int = (heapBytes / 8 / (TILE_SIZE * TILE_SIZE * 4)).toInt().coerceIn(48, 512)
    }
}
