package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.Homography
import kotlin.math.abs

/**
 * What the canvas is asked before copied paint is put down (moving work between places, 12-23): is the same paint already
 * standing where it would land (then nobody would see a paste happen), and would anything there keep it out of sight.
 */
object PasteLook {
    /**
     * Where to paste: [step] of the moves offered. [hidden]: why nobody will see it there, in words; null = it shows.
     * [bare]: the layer asked about has no paint at all (a text layer whose words were cut away).
     */
    class Answer(val step: Int, val hidden: String?, val bare: Boolean = false)

    /** Something that can hide paint: [shows] gives, for a tile, whether a pixel of it (0 to 65,535) lets paint show. */
    class Veil(val words: String, val shows: (key: Long) -> ((pixel: Int) -> Boolean))

    /**
     * The step past the newest copy still standing: [from] is the step the newest one was put at, and a copy that was cut
     * away, undone or painted over is not standing, so its place is free. 0 when none stands at or below [from].
     * [ours]: copies of this clip were pasted here before.
     */
    fun step(clip: PaintClip, moves: List<Homography>, from: Int, ours: Boolean = false, read: (Long) -> ByteArray?): Int {
        for (k in from.coerceAtMost(moves.size - 2) downTo 0) if (if (ours) covered(clip, moves[k], read) else stands(clip, moves[k], read)) return k + 1
        return 0
    }

    /**
     * Copies were put here before, and they overlap: soft edges and see-through paint are blended with what is under them,
     * so they are not the same pixels any more. One stands where there is at least as much paint as the clip has, in its
     * colour where it is solid (1 pixel in 10 may differ: something drawn over a copy does not take it away).
     */
    private fun covered(clip: PaintClip, move: Homography, read: (Long) -> ByteArray?): Boolean {
        var same = 0L; var other = 0L
        eachPixel(clip, move, read) { t, i, there, j, x, y ->
            val a = t[i + 3].toInt() and 255
            val alike = there != null && (there[j + 3].toInt() and 255) >= a - 2 &&
                (a < 255 || (0..2).all { c -> abs((t[i + c].toInt() and 255) - (there[j + c].toInt() and 255)) <= 2 })
            if (alike) same++ else if (clip.cover.coverage(x, y) == 255) other++
            true
        }
        return same > 0 && other * 9L <= same
    }

    /** The clip's own paint, wholly selected, is what the layer holds there (1 pixel in 100 may differ). */
    fun stands(clip: PaintClip, move: Homography, read: (Long) -> ByteArray?): Boolean {
        var same = 0; var other = 0
        eachPixel(clip, move, read) { t, i, there, j, x, y ->
            val alike = there != null && (0..3).all { c -> abs((t[i + c].toInt() and 255) - (there[j + c].toInt() and 255)) <= 2 }
            // an edge pixel only partly selected was lifted thinner than it stands
            if (alike) same++ else if (clip.cover.coverage(x, y) == 255) other++
            other <= GIVE_UP
        }
        return same > 0 && other * 100L <= same
    }

    /** The first of [veils] behind which every pixel of the clip disappears, in words; null = some of it shows. */
    fun hidden(clip: PaintClip, move: Homography, veils: List<Veil>): String? {
        val s = Tiles.SIZE
        for (v in veils) {
            var shown = false
            val tiles = HashMap<Long, (Int) -> Boolean>()
            eachPixel(clip, move, null) { _, _, _, j, x, y ->
                val key = Tiles.key(Math.floorDiv(x + move.m[2].toInt(), s), Math.floorDiv(y + move.m[5].toInt(), s))
                if (tiles.getOrPut(key) { v.shows(key) }(j / 4)) shown = true
                !shown
            }
            if (!shown) return v.words
        }
        return null
    }

    /**
     * Every painted pixel of [clip] (one in nine of a large one) with the pixel it lands on; [see] answering false stops.
     * [move] is a plain move in whole pixels.
     */
    private fun eachPixel(clip: PaintClip, move: Homography, read: ((Long) -> ByteArray?)?,
                          see: (tile: ByteArray, i: Int, there: ByteArray?, j: Int, x: Int, y: Int) -> Boolean) {
        val s = Tiles.SIZE
        val mx = move.m[2].toInt(); val my = move.m[5].toInt()
        val by = if (clip.tiles.size > 16) 3 else 1
        val held = HashMap<Long, ByteArray?>()
        for ((key, t) in clip.tiles) {
            val ox = Tiles.tx(key) * s; val oy = Tiles.ty(key) * s
            held.clear()   // at most the four tiles this one lands on are in memory at a time
            for (py in 0 until s step by) for (px in 0 until s step by) {
                val i = (py * s + px) * 4
                if (t[i + 3].toInt() == 0) continue
                val dx = ox + px + mx; val dy = oy + py + my
                val k = Tiles.key(Math.floorDiv(dx, s), Math.floorDiv(dy, s))
                if (read != null && k !in held) held[k] = read(k)
                if (!see(t, i, held[k], (Math.floorMod(dy, s) * s + Math.floorMod(dx, s)) * 4, ox + px, oy + py)) return
            }
        }
    }

    private const val GIVE_UP = 40_000
}
