package cc.joycreator.joybrush.androidkit.tools

import cc.joycreator.joybrush.core.fill.FillOptions
import cc.joycreator.joybrush.core.fill.FloodFill
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Tap fill (the paint bucket, JB-2.06b): the pure half. Tap inside a closed shape, and the shape fills.
 *
 * The caller (the canvas, on the GL thread) hands over how to read each visible layer's tiles; this decides the
 * window around the tap, builds the picture the fill is bounded by (every visible layer, bottom to top, so line art on
 * a layer ABOVE the paint layer still stops the fill), runs the flood and returns a mask. Painting the mask is the
 * fill pen's own path ([FillPenRaster.plan] then `replaceTiles`), so the colour, opacity, Tile-board folding and the
 * one-undo-step rule are the same as for a fill pen stroke. No GL, no document and no history here.
 */
object TapFillRaster {
    /** The window is this many tiles square around the tap's tile: 8 x 8 = 2048 px, inside [FillPenRaster.MAX_TILES]. */
    const val WINDOW_TILES = 8

    /** What the person is told when the region runs out of the window, i.e. the shape is open or very large. */
    const val OPEN = "That area isn't closed in, so the fill would spill. Close the gap in the line, or zoom in and try again."

    /** What the person is told when the tap lands on something that cannot be filled. */
    const val NOTHING = "Nothing to fill there."

    /** The gap in a line that still counts as closed: a 2 px closing grows the wall on both sides, sealing about 4 px. */
    val DEFAULT_OPTIONS = FillOptions(tolerance = 0.1f, gapClosePx = 2, grow = 1)

    /** One visible layer: its opacity (0..1) and how to read a tile (null = nothing there). */
    class Source(val opacity: Float, val readTile: (Long) -> ByteArray?)

    /** The window the reference covers, in document pixels. Tile aligned, so each tile is read at most once. */
    class Window(val x: Int, val y: Int, val w: Int, val h: Int) {
        val tileKeys: List<Long>
            get() {
                val out = ArrayList<Long>()
                for (ty in y / Tiles.SIZE until (y + h) / Tiles.SIZE)
                    for (tx in x / Tiles.SIZE until (x + w) / Tiles.SIZE) out += Tiles.key(tx, ty)
                return out
            }
    }

    /** The window for a tap at ([docX], [docY]): the tap's tile sits in the middle, so a fill has room on every side. */
    fun windowFor(docX: Float, docY: Float): Window {
        val tx = floor(docX / Tiles.SIZE).toInt()
        val ty = floor(docY / Tiles.SIZE).toInt()
        val half = WINDOW_TILES / 2
        return Window((tx - half + 1) * Tiles.SIZE, (ty - half + 1) * Tiles.SIZE, WINDOW_TILES * Tiles.SIZE, WINDOW_TILES * Tiles.SIZE)
    }

    /**
     * Every visible layer, bottom to top, source-over in premultiplied RGBA8 (layer opacity applied), as a
     * `window.w x window.h` picture with row 0 at the top. Blend modes are ignored on purpose: the fill is bounded by
     * where there is ink or paint, not by how it is tinted.
     */
    fun reference(window: Window, bottomToTop: List<Source>): ByteArray {
        val out = ByteArray(window.w * window.h * 4)
        val size = Tiles.SIZE
        for (src in bottomToTop) {
            val o = src.opacity.coerceIn(0f, 1f)
            if (o <= 0f) continue
            for (key in window.tileKeys) {
                val tile = src.readTile(key) ?: continue
                if (tile.size < size * size * 4) continue
                val baseX = Tiles.tx(key) * size - window.x
                val baseY = Tiles.ty(key) * size - window.y
                for (row in 0 until size) {
                    var s = row * size * 4
                    var d = ((baseY + row) * window.w + baseX) * 4
                    for (col in 0 until size) {
                        val sa = (tile[s + 3].toInt() and 255)
                        if (sa != 0 || tile[s].toInt() != 0 || tile[s + 1].toInt() != 0 || tile[s + 2].toInt() != 0) {
                            // dst' = src * o + dst * (1 - src.a * o), all premultiplied.
                            val a = sa / 255f * o
                            for (c in 0..3) {
                                val sv = (tile[s + c].toInt() and 255) * o
                                val dv = (out[d + c].toInt() and 255)
                                out[d + c] = (sv + dv * (1f - a)).roundToInt().coerceIn(0, 255).toByte()
                            }
                        }
                        s += 4; d += 4
                    }
                }
            }
        }
        return out
    }

    /** What a tap found: a [mask] to paint, or a [message] to say (exactly one is set). */
    class Result(val mask: SelectionMask?, val message: String?)

    /**
     * The region under the tap. [reference] is [reference]'s picture over [window]. A region that reaches the edge of
     * the window is refused with [OPEN]: it is a shape with a hole in it (or a canvas-sized one), and painting the part
     * that happens to fit the window would look like a bug, not a fill.
     */
    fun region(window: Window, reference: ByteArray, docX: Float, docY: Float, options: FillOptions = DEFAULT_OPTIONS): Result {
        val sx = floor(docX).toInt() - window.x
        val sy = floor(docY).toInt() - window.y
        if (sx < 0 || sy < 0 || sx >= window.w || sy >= window.h) return Result(null, NOTHING)
        val mask = FloodFill.fill(window.w, window.h, reference, sx, sy, options)
        var count = 0L
        for (y in 0 until window.h) {
            val edgeRow = y == 0 || y == window.h - 1
            for (x in 0 until window.w) {
                if (mask[y * window.w + x].toInt() == 0) continue
                count++
                if (edgeRow || x == 0 || x == window.w - 1) return Result(null, OPEN)
            }
        }
        if (count == 0L) return Result(null, NOTHING)
        return Result(SelectionMask.fromMask(window.w, window.h, mask, window.x, window.y), null)
    }
}
