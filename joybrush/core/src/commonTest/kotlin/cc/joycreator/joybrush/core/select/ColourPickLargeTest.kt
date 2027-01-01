package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue

/** DAY-13: select by colour on a page of 16 megapixels looks at every pixel, as it does on a small one. */
class ColourPickLargeTest {
    private val page = RectPx(0, 0, 4096, 4096)
    private val ink = 0xFF202020.toInt(); private val sky = 0xFF60A0F0.toInt()

    private fun layer(colour: (Int, Int) -> Int): (Long) -> ByteArray? = { key ->
        val s = Tiles.SIZE
        ByteArray(s * s * 4).also { t ->
            for (y in 0 until s) for (x in 0 until s) {
                val c = colour(Tiles.tx(key) * s + x, Tiles.ty(key) * s + y); val i = (y * s + x) * 4
                t[i] = (c shr 16).toByte(); t[i + 1] = (c shr 8).toByte(); t[i + 2] = c.toByte(); t[i + 3] = (c ushr 24).toByte()
            }
        }
    }

    private fun sides(loop: List<Pt>) = listOf(loop.minOf { it.x }, loop.minOf { it.y }, loop.maxOf { it.x }, loop.maxOf { it.y })

    @Test fun aThinLineIsFoundAndTakenWhole() {
        // one pixel wide, on bare paper: down, then across
        val line = layer { x, y -> if (x == 1001 && y in 101..3000 || y == 3000 && x in 1001..3500) ink else 0 }
        val loop = assertNotNull(ColourPick.loop(page, 1001.5f, 2000.5f, ColourPick.REACH, read = line), "the line under the tap is paint")
        val m = SelectionMask.polygon(loop)
        for (y in 102..2999 step 7) assertTrue(m.coverage(1001, y) > 127, "the line at $y")
        for (x in 1001..3499 step 7) assertTrue(m.coverage(x, 3000) > 127, "its foot at $x")
        assertTrue(m.coverage(996, 2000) == 0 && m.coverage(1006, 2000) == 0, "and not the paper beside it")
    }

    @Test fun theEdgeIsWhereThePaintEnds() {
        // a fill takes one pixel more all round, under a line's soft rim: 1001 to 3003 and no further
        val block = layer { x, y -> if (x in 1002..3002 && y in 1002..3002) sky else ink }
        val s = sides(assertNotNull(ColourPick.loop(page, 2000f, 2000f, ColourPick.REACH, read = block)))
        for ((at, want) in s.zip(listOf(1001.0, 1001.0, 3004.0, 3004.0))) assertTrue(abs(at - want) <= 0.6, "the edges are at $s")
    }

    @Test fun aThinLineInTheSkyIsNotTakenWithIt() {
        // five pixels of ink across a whole sky: the sky grows one pixel under each side of it, and three stay out
        val crossed = layer { x, y -> if (x in 1001..1005 && y in 500..3500) ink else sky }
        val m = SelectionMask.polygon(assertNotNull(ColourPick.loop(page, 50f, 50f, ColourPick.REACH, read = crossed)))
        assertTrue(m.coverage(995, 2000) > 127 && m.coverage(1012, 2000) > 127, "the sky on both sides")
        for (y in 510..3490 step 20) assertTrue(m.coverage(1003, y) < 128, "the line at $y is left out")
    }

    @Test fun aWholePageIsLookedAtInTime() {
        val smooth = layer { x, y -> 0xFF000000.toInt() or (90 + x / 400 shl 16) or (150 + y / 400 shl 8) or 240 }
        val grain = layer { x, y -> if ((x * 7 + y * 3) % 5 == 0 && (x / 9 + y / 7) % 3 != 0) ink else sky }
        for ((name, read) in listOf("a smooth page" to smooth, "a page of grain" to grain)) {
            val tiles = HashMap<Long, ByteArray?>()
            for (ty in 0 until 16) for (tx in 0 until 16) Tiles.key(tx, ty).let { tiles[it] = read(it) }
            val (loop, took) = measureTimedValue { ColourPick.loop(page, 2f, 2f, ColourPick.REACH) { tiles[it] } }
            println("DAY-13: $name of 16 megapixels: ${took.inWholeMilliseconds} ms, ${loop?.size} points")
            assertTrue(assertNotNull(loop, name).size <= ColourPick.MOST_POINTS, "$name: ${loop.size} points")
            assertTrue(took.inWholeSeconds < 30, "$name took $took")
        }
    }
}
