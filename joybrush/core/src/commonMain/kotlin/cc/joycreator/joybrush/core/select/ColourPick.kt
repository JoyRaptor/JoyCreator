package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * DAY-9: select by colour. A tap takes the paint round it whose colour is close to the colour tapped, as far as it joins
 * up, and gives its outline: a selection like any other, so the box, + and - work on it.
 *
 * DAY-13: every pixel is looked at, however large the layer. A tile is read once, when the paint reaches it, and only one
 * bit a pixel is kept (close to the colour or not), so a 4096 x 4096 layer costs 4 MB. Looking at every second or third
 * pixel lost thin lines, and the edge of what was taken with them.
 */
object ColourPick {
    /** How far a colour may be from the one tapped, of `FillOptions.tolerance`'s 0..1. */
    const val REACH = 0.1f
    val REACHES = 0.01f..0.5f

    /** The most pixels of what was taken that its outline is drawn from; a larger piece is drawn more coarsely. */
    const val MOST_PIXELS = 16_777_216L
    /** An outline longer than this is drawn more simply: the ants walk it on every frame. */
    const val MOST_POINTS = 4_000
    /** So many pixel sides round the taken paint and it is grain: its outline is drawn from a coarser picture of it. */
    private const val MOST_SIDES = 600_000L
    /** On an area larger than this the colour does not run out over tiles that hold no paint at all. */
    private const val WIDE = 67_108_864L

    fun stepFor(area: RectPx, most: Long = MOST_PIXELS): Int {
        var step = 1
        while (((area.w + step - 1) / step).toLong() * ((area.h + step - 1) / step) > most) step++
        return step
    }

    /**
     * The outline (document px), or null where nothing is painted. [area] holds the layer's paint; [read] gives a tile's
     * premultiplied RGBA8, or null.
     */
    fun loop(area: RectPx, docX: Float, docY: Float, reach: Float, most: Long = MOST_PIXELS, read: (Long) -> ByteArray?): List<Pt>? =
        near(area, docX, docY, reach, 0, most, read)

    /** The same, where a tap on a bare pixel means the paint within [slack] px: on a large page a line is thinner on the screen than a pen's aim. */
    fun near(area: RectPx, docX: Float, docY: Float, reach: Float, slack: Int, most: Long = MOST_PIXELS, read: (Long) -> ByteArray?): List<Pt>? {
        val px = floor(docX).toInt(); val py = floor(docY).toInt()
        if (area.w <= 0 || area.h <= 0) return null
        if (px < area.x - slack || py < area.y - slack || px >= area.x + area.w + slack || py >= area.y + area.h + slack) return null
        val seed = tapped(area, px, py, slack, read) ?: return null
        val like = Like(area, seed.rgba, reach.coerceIn(REACHES), read)
        like.flood(seed.x, seed.y)
        val b = like.bounds()
        var step = stepFor(b, most)
        val sides = like.sides()
        while (sides / step > MOST_SIDES) step++
        val mask = if (step == 1) like.grown() else like.coarse(b, step)
        var rough = LoopShapes.NEAR
        var out = LoopShapes.trace(mask, rough, SPECK)
        while (out.size > MOST_POINTS && rough < 6.0) { rough *= 2; out = LoopShapes.trace(mask, rough, SPECK * rough * rough) }
        return if (out.size < 3) null else if (step == 1) out else out.map { Pt(b.x + it.x * step, b.y + it.y * step) }
    }

    private class Seed(val x: Int, val y: Int, val rgba: IntArray)

    /** The pixel meant: the one tapped, or where that is bare the nearest painted one in reach, and from a line's soft rim up to the line itself. */
    private fun tapped(area: RectPx, px: Int, py: Int, slack: Int, read: (Long) -> ByteArray?): Seed? {
        val tiles = HashMap<Long, ByteArray?>()
        fun at(x: Int, y: Int, channel: Int): Int {
            val key = Tiles.key(tileOfPx(x), tileOfPx(y))
            val t = tiles.getOrPut(key) { read(key) } ?: return 0
            return t[indexInTile(x, y) * 4 + channel].toInt() and 255
        }
        var x = px; var y = py
        if (at(px, py, 3) <= PaintExtent.SEEN) {
            var far = Int.MAX_VALUE
            for (ny in max(area.y, py - slack)..min(area.y + area.h - 1, py + slack)) for (nx in max(area.x, px - slack)..min(area.x + area.w - 1, px + slack)) {
                val d = (nx - px) * (nx - px) + (ny - py) * (ny - py)
                if (d <= slack * slack && d < far && at(nx, ny, 3) > PaintExtent.SEEN) { far = d; x = nx; y = ny }
            }
            if (far == Int.MAX_VALUE) return null
            for (i in 0 until slack) {
                var most = at(x, y, 3)
                if (most >= SOLID) break
                val fromX = x; val fromY = y
                for (ny in max(area.y, fromY - 1)..min(area.y + area.h - 1, fromY + 1)) for (nx in max(area.x, fromX - 1)..min(area.x + area.w - 1, fromX + 1))
                    if (at(nx, ny, 3) > most) { most = at(nx, ny, 3); x = nx; y = ny }
                if (x == fromX && y == fromY) break
            }
        }
        return Seed(x, y, IntArray(4) { at(x, y, it) })
    }

    /** One bit a pixel, in tiles of 256 rows of 4 words: which are close to [seed]'s colour, and which the flood has taken. */
    private class Like(private val area: RectPx, private val seed: IntArray, reach: Float, private val read: (Long) -> ByteArray?) {
        private val right = area.x + area.w - 1
        private val bottom = area.y + area.h - 1
        /** The same test as FloodFill's: the distance over all four channels, squared. */
        private val limit = 260_100.0 * reach.toDouble() * reach.toDouble()
        private val close = HashMap<Long, LongArray>()
        private val taken = HashMap<Long, LongArray>()
        private var minX = Int.MAX_VALUE
        private var minY = Int.MAX_VALUE
        private var maxX = Int.MIN_VALUE
        private var maxY = Int.MIN_VALUE

        /** A tile that holds no paint: all of it is close to the colour, or none. */
        private val bare: LongArray = run {
            val far = seed[0] * seed[0] + seed[1] * seed[1] + seed[2] * seed[2] + seed[3] * seed[3]
            if (far <= limit && area.w.toLong() * area.h <= WIDE) LongArray(WORDS) { -1L } else LongArray(WORDS)
        }

        private var lastKey = 0L
        private var last: LongArray? = null

        private fun closeIn(tx: Int, ty: Int): LongArray {
            val key = Tiles.key(tx, ty)
            last?.let { if (lastKey == key) return it }
            val t = close.getOrPut(key) { read(key)?.let { compared(it) } ?: bare }
            lastKey = key; last = t
            return t
        }

        private fun compared(t: ByteArray): LongArray {
            val out = LongArray(WORDS)
            val r = seed[0]; val g = seed[1]; val b = seed[2]; val a = seed[3]
            val most = limit.toInt()                                                        // (whole distances: the same answer as against the fraction)
            var o = 0
            for (w in 0 until WORDS) {
                var bits = 0L
                for (i in 0 until 64) {
                    val dr = (t[o].toInt() and 255) - r; val dg = (t[o + 1].toInt() and 255) - g
                    val db = (t[o + 2].toInt() and 255) - b; val da = (t[o + 3].toInt() and 255) - a
                    if (dr * dr + dg * dg + db * db + da * da <= most) bits = bits or (1L shl i)
                    o += 4
                }
                out[w] = bits
            }
            return out
        }

        private fun word(t: LongArray, x: Int, y: Int): Long = t[(y and 255) * 4 + ((x and 255) shr 6)]

        /** The last pixel of the run of close ones that [x] is in. */
        private fun runRight(x: Int, y: Int): Int {
            var at = x
            while (at <= right) {
                val no = word(closeIn(at shr 8, y shr 8), at, y).inv() ushr (at and 63)
                if (no != 0L) return min(right, at + no.countTrailingZeroBits() - 1)
                at = (at or 63) + 1
            }
            return right
        }

        private fun runLeft(x: Int, y: Int): Int {
            var at = x
            while (at >= area.x) {
                val no = word(closeIn(at shr 8, y shr 8), at, y).inv() shl (63 - (at and 63))
                if (no != 0L) return max(area.x, at - no.countLeadingZeroBits() + 1)
                at = (at and 63.inv()) - 1
            }
            return area.x
        }

        /** The first close pixel from [x] on; past [to] when there is none. */
        private fun nextClose(x: Int, y: Int, to: Int): Int {
            var at = x
            while (at <= to) {
                val yes = word(closeIn(at shr 8, y shr 8), at, y) ushr (at and 63)
                if (yes != 0L) return at + yes.countTrailingZeroBits()
                at = (at or 63) + 1
            }
            return at
        }

        private fun isTaken(x: Int, y: Int): Boolean {
            val t = taken[Tiles.key(x shr 8, y shr 8)] ?: return false
            return ((word(t, x, y) ushr (x and 63)) and 1L) != 0L
        }

        private fun take(l: Int, r: Int, y: Int) {
            var at = l
            while (at <= r) {
                val end = min(r, at or 63)
                val t = taken.getOrPut(Tiles.key(at shr 8, y shr 8)) { LongArray(WORDS) }
                val i = (y and 255) * 4 + ((at and 255) shr 6)
                t[i] = t[i] or ((-1L shl (at and 63)) and (-1L ushr (63 - (end and 63))))
                at = end + 1
            }
            minX = min(minX, l); maxX = max(maxX, r); minY = min(minY, y); maxY = max(maxY, y)
        }

        /** What joins up with the seed side to side, a whole run of a row at a time. */
        fun flood(seedX: Int, seedY: Int) {
            var stack = LongArray(256)
            var top = 0
            stack[top++] = Tiles.key(seedX, seedY)
            while (top > 0) {
                val p = stack[--top]
                val x = Tiles.tx(p); val y = Tiles.ty(p)
                if (isTaken(x, y)) continue
                val l = runLeft(x, y); val r = runRight(x, y)
                take(l, r, y)
                for (up in 0..1) {
                    val ny = if (up == 0) y - 1 else y + 1
                    if (ny < area.y || ny > bottom) continue
                    var at = nextClose(l, ny, r)
                    while (at <= r) {
                        if (!isTaken(at, ny)) {
                            if (top == stack.size) stack = stack.copyOf(stack.size * 2)
                            stack[top++] = Tiles.key(at, ny)
                        }
                        val end = runRight(at, ny)
                        if (end >= r) break
                        at = nextClose(end + 1, ny, r)
                    }
                }
            }
        }

        fun bounds() = RectPx(minX, minY, maxX - minX + 1, maxY - minY + 1)

        /** About how many pixel sides lie between what is taken and what is not. */
        fun sides(): Long {
            var n = 0L
            for (t in taken.values) for (i in 0 until WORDS) {
                val before = if (i % 4 == 0) t[i] and 1L else t[i - 1] ushr 63
                n += (t[i] xor ((t[i] shl 1) or before)).countOneBits()
                if (i >= 4) n += (t[i] xor t[i - 4]).countOneBits()
            }
            return n
        }

        /** What is taken and one pixel round it, under the soft rim of a line, as a fill's `grow` does. */
        fun grown(): SelectionMask {
            val x0 = max(area.x, minX - 1); val x1 = min(right, maxX + 1)
            val y0 = max(area.y, minY - 1); val y1 = min(bottom, maxY + 1)
            val tx0 = x0 shr 8; val n = ((x1 shr 8) - tx0 + 1) * 4
            val rows = Array(3) { LongArray(n) }
            fun wide(y: Int, into: LongArray) {
                into.fill(0L)
                if (y < minY || y > maxY) return
                for (c in 0 until n / 4) taken[Tiles.key(tx0 + c, y shr 8)]?.copyInto(into, c * 4, (y and 255) * 4, (y and 255) * 4 + 4)
                var before = 0L
                for (i in 0 until n) {
                    val w = into[i]; val after = if (i + 1 < n) into[i + 1] else 0L
                    into[i] = w or (w shl 1) or (w ushr 1) or (before ushr 63) or (after shl 63)
                    before = w
                }
            }
            wide(y0 - 1, rows[0]); wide(y0, rows[1])
            val out = HashMap<Long, ByteArray>()
            for (y in y0..y1) {
                wide(y + 1, rows[(y - y0 + 2) % 3])
                for (i in 0 until n) {
                    val w = rows[0][i] or rows[1][i] or rows[2][i]
                    if (w == 0L) continue
                    val from = tx0 * Tiles.SIZE + i * 64
                    val t = out.getOrPut(Tiles.key(from shr 8, y shr 8)) { ByteArray(Tiles.SIZE * Tiles.SIZE) }
                    val o = (y and 255) * Tiles.SIZE + (from and 255)
                    if (w == -1L && from >= x0 && from + 63 <= x1) t.fill(FULL, o, o + 64)
                    else for (k in 0 until 64) if (((w ushr k) and 1L) != 0L && from + k in x0..x1) t[o + k] = FULL
                }
            }
            return SelectionMask(finalise(out))
        }

        /** What is taken in squares of [step] px from [b]'s corner: one with any of it in it is taken, so a thin line stays. */
        fun coarse(b: RectPx, step: Int): SelectionMask {
            val w = (b.w + step - 1) / step; val h = (b.h + step - 1) / step
            val cells = ByteArray(w * h)
            for ((key, t) in taken) for (i in 0 until WORDS) {
                var bits = t[i]
                if (bits == 0L) continue
                val row = (Tiles.ty(key) * Tiles.SIZE + i / 4 - b.y) / step * w
                val from = Tiles.tx(key) * Tiles.SIZE + i % 4 * 64 - b.x
                while (bits != 0L) {
                    val cell = (from + bits.countTrailingZeroBits()) / step
                    cells[row + cell] = FULL
                    val next = (cell + 1) * step - from                                     // the first pixel of the square after it
                    bits = if (next >= 64) 0L else bits and (-1L shl next)
                }
            }
            return SelectionMask.fromMask(w, h, cells, 0, 0)
        }
    }

    private const val WORDS = Tiles.SIZE * Tiles.SIZE / 64
    private const val FULL: Byte = -1
    /** Paint at least this solid (of 255) is a line's own, not its soft rim. */
    private const val SOLID = 192

    /** Grain and dust in a photo leave crumbs this small (px). */
    private const val SPECK = 24.0
}
