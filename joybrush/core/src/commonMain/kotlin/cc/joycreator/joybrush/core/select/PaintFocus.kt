package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.paint.Tiles

/**
 * DAY-10: a picture's focus: blurred, sharpened, or its edge softened. Works tile by tile with the ring of tiles round it,
 * so a big photo costs a few MB of working room. Pure.
 *
 * Blur and Sharpen keep every pixel's alpha and mix only the colours that are there: a face cut from a photo blurs without
 * a pale rim, and a picture's own edge stays where it was. Soft edge is the opposite: colours stay, the edge fades inward.
 */
object PaintFocus {
    /** The most [blur] reaches: three boxes of this radius still end inside the next tile. */
    const val MOST = 40
    private const val FINE = 2

    /** [blur] and [soft] in px (0..[MOST]), [sharpen] 0 up. [tiles] are premultiplied RGBA8; new ones come back. */
    fun tiles(tiles: Map<Long, ByteArray>, blur: Int, sharpen: Float, soft: Int): Map<Long, ByteArray> {
        var out = tiles
        if (blur > 0) out = coloured(out, blur.coerceAtMost(MOST), null)
        if (sharpen > 0f) out = coloured(out, FINE, sharpen)
        if (soft > 0) out = softened(out, soft.coerceAtMost(MOST))
        return if (out === tiles) tiles.mapValues { it.value.copyOf() } else out
    }

    /** Every pixel's colour is the colour round it ([sharpen] null), or pushed away from it. */
    private fun coloured(tiles: Map<Long, ByteArray>, r: Int, sharpen: Float?): Map<Long, ByteArray> {
        val s = Tiles.SIZE
        val room = Room(r)
        val near = Array(4) { IntArray(s * s) }
        return tiles.mapValues { (key, t) ->
            for (c in 0..3) room.blurred(tiles, key, near[c]) { b, i -> b[i + c].toInt() and 255 }
            val out = t.copyOf()
            for (p in 0 until s * s) {
                val i = p * 4
                val a = t[i + 3].toInt() and 255
                val round = near[3][p]
                if (a == 0 || round == 0) continue
                for (c in 0..2) {
                    val there = near[c][p].toFloat() / round * a          // the colour round it, at this pixel's alpha
                    val v = if (sharpen == null) there else { val own = (t[i + c].toInt() and 255).toFloat(); own + sharpen * (own - there) }
                    out[i + c] = (v + 0.5f).toInt().coerceIn(0, a).toByte()
                }
            }
            out
        }
    }

    private fun softened(tiles: Map<Long, ByteArray>, r: Int): Map<Long, ByteArray> {
        val s = Tiles.SIZE
        val room = Room(r)
        val near = IntArray(s * s)
        val full = 255 * SCALE
        return tiles.mapValues { (key, t) ->
            room.blurred(tiles, key, near) { b, i -> if (b[i + 3].toInt() != 0) 255 else 0 }
            val out = t.copyOf()
            for (p in 0 until s * s) {
                val k = (near[p] * 2 - full).coerceIn(0, full)
                if (k == full) continue
                for (c in 0..3) { val i = p * 4 + c; out[i] = (((t[i].toInt() and 255).toLong() * k + full / 2) / full).toInt().toByte() }
            }
            out
        }
    }

    private const val SCALE = 256

    /** The working room for one tile and [r] * 3 px round it. */
    private class Room(private val r: Int) {
        private val margin = r * 3
        private val w = Tiles.SIZE + margin * 2
        private var a = IntArray(w * w)
        private var b = IntArray(w * w)

        /** Three box blurs each way of one channel, 0..255 times [SCALE]; [out] gets the tile itself. */
        fun blurred(tiles: Map<Long, ByteArray>, key: Long, out: IntArray, read: (ByteArray, Int) -> Int) {
            val s = Tiles.SIZE
            a.fill(0)
            val tx = Tiles.tx(key); val ty = Tiles.ty(key)
            for (dy in -1..1) for (dx in -1..1) {
                val t = tiles[Tiles.key(tx + dx, ty + dy)] ?: continue
                val ox = margin + dx * s; val oy = margin + dy * s
                for (y in maxOf(0, -oy) until minOf(s, w - oy)) {
                    val row = (oy + y) * w + ox
                    for (x in maxOf(0, -ox) until minOf(s, w - ox)) a[row + x] = read(t, (y * s + x) * 4) * SCALE
                }
            }
            repeat(3) { pass(a, b, 1, w); swap() }
            repeat(3) { pass(a, b, w, 1); swap() }
            for (y in 0 until s) a.copyInto(out, y * s, (y + margin) * w + margin, (y + margin) * w + margin + s)
        }

        private fun swap() { val t = a; a = b; b = t }

        private fun pass(from: IntArray, to: IntArray, along: Int, across: Int) {
            val n = r * 2 + 1
            for (line in 0 until w) {
                val start = line * across
                var sum = 0
                for (i in 0 until minOf(r, w)) sum += from[start + i * along]
                for (i in 0 until w) {
                    if (i + r < w) sum += from[start + (i + r) * along]
                    if (i - r - 1 >= 0) sum -= from[start + (i - r - 1) * along]
                    to[start + i * along] = (sum + n / 2) / n
                }
            }
        }
    }
}
