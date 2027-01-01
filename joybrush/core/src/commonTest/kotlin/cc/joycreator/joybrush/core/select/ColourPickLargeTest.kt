package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.fill.FillOptions
import cc.joycreator.joybrush.core.fill.FloodFill
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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

    @Test fun aTapJustBesideALineMeansTheLine() {
        val line = layer { x, y -> if (x in 1001..1002 && y in 101..3000) ink else if (x == 1003 && y in 101..3000) 0x10020202 else 0 }
        assertNull(ColourPick.near(page, 1008f, 2000f, ColourPick.REACH, 3, read = line), "too far from it")
        assertNull(ColourPick.loop(page, 1008f, 2000f, ColourPick.REACH, read = line))
        val loop = assertNotNull(ColourPick.near(page, 1008f, 2000f, ColourPick.REACH, 8, read = line))
        assertTrue(SelectionMask.polygon(loop).coverage(1001, 500) > 127, "the line itself, not its soft rim")
    }

    @Test fun aTapBetweenTwoLinesTakesTheNearer() {
        // the right line is fainter, and still the one meant when the tap is nearer to it
        val two = layer { x, y -> if (y !in 101..3000) 0 else if (x in 1000..1002) ink else if (x in 1020..1022) 0x60202020 else 0 }
        fun at(x: Float) = SelectionMask.polygon(assertNotNull(ColourPick.near(page, x, 2000.5f, ColourPick.REACH, 24, read = two), "at $x"))
        for (x in listOf(1006.5f, 1009.5f)) at(x).let { assertTrue(it.coverage(1001, 500) > 127 && it.coverage(1021, 500) == 0, "the left one at $x") }
        for (x in listOf(1013.5f, 1016.5f, 1026.5f)) at(x).let { assertTrue(it.coverage(1021, 500) > 127 && it.coverage(1001, 500) == 0, "the right one at $x") }
    }

    @Test fun aTapOnBarePaperFarFromPaintStillTakesNothing() {
        val line = layer { x, y -> if (x in 1000..1002 && y in 101..3000) ink else 0 }
        for ((x, y) in listOf(970.5f to 2000.5f, 1040.5f to 2000.5f, 1001.5f to 60.5f, 3000.5f to 3900.5f, -40f to 2000f, 4200f to 10f))
            assertNull(ColourPick.near(page, x, y, ColourPick.REACH, 24, read = line), "at $x, $y")
    }

    /** The piece is the very one a fill would take, pixel for pixel: across tile edges, round blots, over bare places. */
    @Test fun itTakesWhatAFillTakes() {
        val area = RectPx(-300, -270, 700, 600)
        val blots = { x: Int, y: Int ->
            val n = (x * 31 + y * 17 + x * y / 9) and 63
            if (n < 9) ink else if (n < 14) 0 else if (((x + 400) / 40 + (y + 400) / 50) % 3 == 0) 0xFF70A8F0.toInt() else sky
        }
        val rgba = ByteArray(area.w * area.h * 4)
        for (y in 0 until area.h) for (x in 0 until area.w) {
            val c = blots(area.x + x, area.y + y); val i = (y * area.w + x) * 4
            rgba[i] = (c shr 16).toByte(); rgba[i + 1] = (c shr 8).toByte(); rgba[i + 2] = c.toByte(); rgba[i + 3] = (c ushr 24).toByte()
        }
        var picked = 0
        for (reach in listOf(.02f, .1f, .5f)) for ((x, y) in listOf(-300 to -270, -1 to -1, 255 to 3, 120 to 200, 399 to 329, 7 to 90)) {
            if (rgba[((y - area.y) * area.w + x - area.x) * 4 + 3].toInt() == 0) continue
            val fill = SelectionMask.fromMask(area.w, area.h, FloodFill.fill(area.w, area.h, rgba, x - area.x, y - area.y, FillOptions(reach, 0, 1)), 0, 0)
            var near = LoopShapes.NEAR
            var want = LoopShapes.trace(fill, near, 24.0)
            while (want.size > ColourPick.MOST_POINTS && near < 6.0) { near *= 2; want = LoopShapes.trace(fill, near, 24.0 * near * near) }
            val got = ColourPick.loop(area, x + .5f, y + .5f, reach, read = layer(blots)).orEmpty()
            assertEquals(want.map { Pt(it.x + area.x, it.y + area.y) }.toSet(), got.toSet(), "at $x, $y within $reach")
            assertEquals(got, ColourPick.near(area, x + .5f, y + .5f, reach, 24, read = layer(blots)).orEmpty(), "a tap on paint is not moved")
            if (got.isNotEmpty()) picked++
        }
        assertTrue(picked > 6, "$picked pieces compared")
    }

    /** What the first look at every fourth pixel finds is what the look at every pixel finds, point for point. */
    private fun sameAsTheFullLook(what: String, x: Float, y: Float, area: RectPx = RectPx(0, 0, 768, 768), colour: (Int, Int) -> Int): List<Pt> {
        val made = layer(colour); val kept = HashMap<Long, ByteArray?>()
        val read = { key: Long -> kept.getOrPut(key) { made(key) } }
        val full = ColourPick.near(area, x, y, ColourPick.REACH, 0, whole = Long.MAX_VALUE, read = read).orEmpty()
        assertEquals(full, ColourPick.near(area, x, y, ColourPick.REACH, 0, whole = 0, read = read).orEmpty(), what)
        return full
    }

    @Test fun aLineOfOnePixelIsTheSameAtAnyAngle() {
        for (degrees in 0 until 180 step 5) for (half in listOf(60, 200, 2000)) {
            val dx = cos(degrees * PI / 180); val dy = sin(degrees * PI / 180)
            val flat = abs(dx) >= abs(dy)
            val on = HashSet<Long>()
            for (i in -half..half) {
                val x = 383 + if (flat) i else (i * dx / dy).roundToInt(); val y = 390 + if (flat) (i * dy / dx).roundToInt() else i
                on += Tiles.key(x, y)
            }
            val line = { x: Int, y: Int -> if (Tiles.key(x, y) in on) ink else sky }
            sameAsTheFullLook("the line at $degrees, $half", 383.5f, 390.5f, colour = line)
            // it parts the sky, or only lies in it
            val one = sameAsTheFullLook("the sky round it at $degrees, $half", 20.5f, 60.5f, colour = line)
            assertTrue(one.isNotEmpty(), "the sky at $degrees")
        }
    }

    @Test fun aDotOfOneOrTwoPixelsChangesNothing() {
        for (ox in 0 until 8) for (oy in 0 until 8) for ((w, h) in listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2)) {
            val dot = { x: Int, y: Int -> if (x - 296 - ox in 0 until w && y - 344 - oy in 0 until h) ink else sky }
            sameAsTheFullLook("the sky with a dot $w x $h at $ox, $oy", 20.5f, 20.5f, RectPx(0, 0, 512, 512), dot)
            sameAsTheFullLook("the dot itself $w x $h at $ox, $oy", 296.5f + ox, 344.5f + oy, RectPx(0, 0, 512, 512), dot)
        }
    }

    @Test fun aGapOfOnePixelLetsTheColourThrough() {
        // a wall across the page, thin or thick, with one pixel open: straight, and as a crooked path through a thick one
        for (at in 296 until 304) for (thick in listOf(1, 8, 9, 40)) {
            fun open(x: Int, y: Int) = if (thick < 40) x == at else x == at && y <= 350 || y == 350 && x in at..at + 30 || x == at + 30 && y >= 350
            val wall = { x: Int, y: Int -> if (y in 336 until 336 + thick && !open(x, y)) ink else sky }
            val loop = sameAsTheFullLook("a wall of $thick, open at $at", 20.5f, 20.5f, colour = wall)
            assertTrue(loop.maxOf { it.y } > 700, "the other side is reached: $thick at $at")
            val shut = { x: Int, y: Int -> if (y in 336 until 336 + thick) ink else sky }
            assertTrue(sameAsTheFullLook("a shut wall of $thick", 20.5f, 20.5f, colour = shut).maxOf { it.y } < 340, "and a shut one holds: $thick")
        }
    }

    /** The same drawing on a page just small enough for the full look, and on one just too large for it. */
    @Test fun thePagesOnBothSidesOfTheLimitGiveTheSame() {
        val under = RectPx(0, 0, 2048, 2048); val over = RectPx(0, 0, 2049, 2048)
        assertTrue(under.w.toLong() * under.h <= ColourPick.WHOLE && over.w.toLong() * over.h > ColourPick.WHOLE)
        val drawing = { x: Int, y: Int ->
            val d = (x - 1000) * (x - 1000) + (y - 900) * (y - 900)
            if (d > 800 * 800) 0 else if (d > 797 * 797) ink
            else if (x == 1100 || y - 900 == (x - 1000) / 3 || (x * 31 + y * 17 + x * y / 9) % 97 == 0) ink else sky
        }
        for ((x, y) in listOf(700 to 600, 1100 to 300, 1400 to 1200, 1000 to 1500, 203 to 900)) {
            val small = ColourPick.loop(under, x + .5f, y + .5f, ColourPick.REACH, read = layer(drawing))
            assertEquals(small, ColourPick.loop(over, x + .5f, y + .5f, ColourPick.REACH, read = layer(drawing)), "at $x, $y")
            assertNotNull(small, "at $x, $y")
        }
    }

    @Test fun aWholePageIsLookedAtInTime() {
        val smooth = layer { x, y -> 0xFF000000.toInt() or (90 + x / 400 shl 16) or (150 + y / 400 shl 8) or 240 }
        val grain = layer { x, y -> if ((x * 7 + y * 3) % 5 == 0 && (x / 9 + y / 7) % 3 != 0) ink else sky }
        for ((name, read) in listOf("a page of one colour" to layer { _, _ -> sky }, "a smooth page" to smooth, "a page of grain" to grain)) {
            val tiles = HashMap<Long, ByteArray?>()
            for (ty in 0 until 16) for (tx in 0 until 16) Tiles.key(tx, ty).let { tiles[it] = read(it) }
            val (loop, took) = measureTimedValue { ColourPick.loop(page, 2f, 2f, ColourPick.REACH) { tiles[it] } }
            val again = measureTimedValue { ColourPick.loop(page, 2f, 2f, ColourPick.REACH) { tiles[it] } }.duration
            println("DAY-13: $name of 16 megapixels: ${took.inWholeMilliseconds} ms, the second time ${again.inWholeMilliseconds} ms, ${loop?.size} points")
            assertTrue(assertNotNull(loop, name).size <= ColourPick.MOST_POINTS, "$name: ${loop.size} points")
            assertTrue(took.inWholeSeconds < 30, "$name took $took")
        }
    }
}
