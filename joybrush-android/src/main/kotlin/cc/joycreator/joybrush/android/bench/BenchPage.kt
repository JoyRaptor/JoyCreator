package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.paint.Tiles

/** One layer's paint as a bench read it (premultiplied tiles) and how many undo steps there were. */
internal class BenchPage(val tiles: Map<Long, ByteArray>, val undo: Int) {
    /** x0, y0, x1, y1 (inclusive) of what is painted; null = nothing. */
    val box: IntArray? = run {
        val s = Tiles.SIZE; var b: IntArray? = null
        for ((k, t) in tiles) for (i in 3 until t.size step 4) if (t[i].toInt() != 0) {
            val p = i / 4; val x = Tiles.tx(k) * s + p % s; val y = Tiles.ty(k) * s + p / s
            val o = b ?: intArrayOf(x, y, x, y).also { b = it }
            if (x < o[0]) o[0] = x; if (y < o[1]) o[1] = y; if (x > o[2]) o[2] = x; if (y > o[3]) o[3] = y
        }
        b
    }

    fun same(o: BenchPage): Boolean {
        val clear = { t: ByteArray? -> t == null || t.all { it.toInt() == 0 } }
        return (tiles.keys + o.tiles.keys).all { k -> val a = tiles[k]; val b = o.tiles[k]; if (a != null && b != null) a.contentEquals(b) else clear(a) && clear(b) }
    }

    /** This is [o]'s paint, [dx], [dy] px on, pixel for pixel. */
    fun sameMoved(o: BenchPage, dx: Int, dy: Int): Boolean {
        val s = Tiles.SIZE
        for ((k, t) in o.tiles) for (p in 0 until s * s) {
            val x = Tiles.tx(k) * s + p % s + dx; val y = Tiles.ty(k) * s + p / s + dy
            val there = tiles[Tiles.key(Math.floorDiv(x, s), Math.floorDiv(y, s))]
            val j = (Math.floorMod(y, s) * s + Math.floorMod(x, s)) * 4
            for (c in 0..3) if (t[p * 4 + c] != (there?.get(j + c) ?: 0.toByte())) return false
        }
        return true
    }
}
