package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [Resample] gives the bytes it always gave ([ResampleBefore]), whatever the map: only the work is less. */
class ResampleSameBytesTest {
    private fun noise(r: Random, vararg at: Pair<Int, Int>): Map<Long, ByteArray> = at.associate { (x, y) ->
        Tiles.key(x, y) to ByteArray(Tiles.SIZE * Tiles.SIZE * 4).also { t ->
            // paint with holes in it, as letters are
            for (i in t.indices step 4) if ((i / 4 / 37 + i / 4 / Tiles.SIZE / 23) % 3 != 0) r.nextBytes(t, i, i + 4)
        }
    }

    private fun same(a: Map<Long, ByteArray>, b: Map<Long, ByteArray>, what: String) {
        assertEquals(a.keys, b.keys, "$what: the tiles")
        for ((k, t) in a) assertContentEquals(t, b.getValue(k), "$what: tile ${Tiles.tx(k)},${Tiles.ty(k)}")
    }

    private val pictures = Random(7).let { r ->
        listOf(noise(r, 0 to 0), noise(r, -1 to -1, 0 to -1, -1 to 0, 0 to 0), noise(r, 3 to 2, 5 to 2, 4 to 4),
            noise(r, 0 to 0) + mapOf(Tiles.key(1, 0) to ByteArray(Tiles.SIZE * Tiles.SIZE * 4)))
    }

    @Test
    fun slides() {
        for ((n, src) in pictures.withIndex()) for ((x, y) in listOf(0 to 0, 300 to -17, -1 to 1, 256 to 0, 0 to -512, -255 to -257, 31 to 700)) for (f in Resample.Filter.entries) {
            val h = Homography.translate(x.toDouble(), y.toDouble())
            val now = Resample.warp(src, h, f)
            same(ResampleBefore.warp(src, h, ResampleBefore.Filter.valueOf(f.name)), now, "picture $n by $x,$y, $f")
            assertTrue(now.values.none { t -> src.values.any { it === t } }, "no array is shared with the source")
        }
    }

    @Test
    fun everythingElse() {
        val r = Random(11)
        val about = Pt(130.0, 90.0)
        val maps = mutableListOf(Homography.translate(.5, 0.0), Homography.translate(10.25, -3.75), Homography.scale(2.0, 2.0, about), Homography.scale(-1.0, 1.0, about),
            Homography.scale(.3, .3, about), Homography.scale(1.7, .4, about), Homography.rotate(.6, about), Homography.rotate(kotlin.math.PI / 2, Pt(0.0, 0.0)))
        repeat(6) {
            fun near(x: Double, y: Double) = Pt(x + r.nextDouble(-60.0, 60.0), y + r.nextDouble(-60.0, 60.0))
            Homography.fromQuads(listOf(Pt(0.0, 0.0), Pt(256.0, 0.0), Pt(256.0, 256.0), Pt(0.0, 256.0)), listOf(near(0.0, 0.0), near(300.0, 0.0), near(256.0, 256.0), near(0.0, 200.0)))?.let(maps::add)
        }
        for ((n, src) in pictures.withIndex()) for ((i, h) in maps.withIndex()) for (f in Resample.Filter.entries)
            same(ResampleBefore.warp(src, h, ResampleBefore.Filter.valueOf(f.name)), Resample.warp(src, h, f), "picture $n, map $i, $f")
    }

    @Test
    fun bends() {
        for ((n, src) in pictures.withIndex()) {
            val bend = { x: Double, y: Double -> Pt(x + 20 * kotlin.math.sin(y / 70), y + x * x / 4000) as Pt? }
            same(ResampleBefore.warpMesh(src, bend), Resample.warpMesh(src, bend), "picture $n bent")
        }
    }
}
