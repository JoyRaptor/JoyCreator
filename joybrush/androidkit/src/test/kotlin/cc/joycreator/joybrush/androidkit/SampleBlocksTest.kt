package cc.joycreator.joybrush.androidkit

import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleBlocksTest {
    private val w = 1080
    private val h = 2220
    private var reads = 0
    private var pixels = 0L

    /** The screen as GL holds it: every place its own colour, y from the bottom, and an alpha that must not count. */
    private fun rgba(x: Int, y: Int) = ((x * 7349 + y * 104_729) * 2_654_435) xor (x shl 9) xor y

    private fun screen(b: SampleBlocks.Block): ByteBuffer {
        reads++
        pixels += b.w.toLong() * b.h
        assertTrue(b.x0 >= 0 && b.y0 >= 0 && b.x1 < w && b.y1 < h, "a block off the surface")
        val px = ByteBuffer.allocate(b.bytes)
        for (y in b.y0..b.y1) for (x in b.x0..b.x1) {
            val c = rgba(x, y)
            px.put(c.toByte()).put((c shr 8).toByte()).put((c shr 16).toByte()).put((c shr 24).toByte())
        }
        return px
    }

    /** One place at a time, as JbCanvasView read them before. */
    private fun oneByOne(pts: FloatArray): IntArray {
        val out = IntArray(pts.size / 2)
        for (i in out.indices) {
            val x = pts[2 * i].toInt()
            val y = h - 1 - pts[2 * i + 1].toInt()
            if (x < 0 || y < 0 || x >= w || y >= h) { out[i] = 0xFF shl 24; continue }
            val c = rgba(x, y)
            out[i] = (0xFF shl 24) or ((c and 0xFF) shl 16) or (((c shr 8) and 0xFF) shl 8) or ((c shr 16) and 0xFF)
        }
        return out
    }

    private fun same(pts: FloatArray) {
        reads = 0; pixels = 0
        assertContentEquals(oneByOne(pts), SampleBlocks.colours(pts, w, h, ::screen))
    }

    /** Nine places round each middle, as the icons ask. */
    private fun nine(middles: List<Pair<Float, Float>>, dx: Float, dy: Float) =
        middles.flatMap { (x, y) -> (-1..1).flatMap { j -> (-1..1).flatMap { i -> listOf(x + i * dx, y + j * dy) } } }.toFloatArray()

    @Test fun theTopIconsAreOneRead() {
        same(nine((0 until 9).map { 60f + it * 118f to 66.5f }, 19.25f, 19.25f))
        assertEquals(1, reads)
    }

    @Test fun theStripAtTheSideIsNotReadTogetherWithTheTop() {
        same(nine((0 until 9).map { 60f + it * 118f to 66f } + (0 until 9).map { 50f to 400f + it * 130f }, 19f, 19f))
        assertTrue(reads in 2..4, "$reads reads")
        assertTrue(pixels < w.toLong() * h / 6, "$pixels pixels")
    }

    @Test fun placesOffTheScreenAreBlackAndPartsOfAPixelAreCutAsBefore() {
        same(floatArrayOf(-0.4f, -0.9f, -1f, 5f, 5f, -1f, 1079.9f, 2219.9f, 1080f, 10f, 10f, 2220f, 0f, 0f, 1e9f, -1e9f, 1079f, 0f, 0f, 2219f))
        same(floatArrayOf(-5f, -5f))
        assertEquals(0, reads)
        same(floatArrayOf())
    }

    @Test fun oneAndTheSamePlaceTwice() {
        same(floatArrayOf(500f, 700f, 500f, 700f))
        assertEquals(1, reads)
        assertEquals(1L, pixels)
    }

    @Test fun anyPlacesGiveTheSameColours() {
        val r = Random(7)
        repeat(100) {
            val near = r.nextInt(20, 2500)
            val x = r.nextInt(-200, w); val y = r.nextInt(-200, h)
            same(FloatArray(2 * r.nextInt(1, 60)) { i -> (if (i % 2 == 0) x else y) + r.nextFloat() * near })
        }
    }
}
