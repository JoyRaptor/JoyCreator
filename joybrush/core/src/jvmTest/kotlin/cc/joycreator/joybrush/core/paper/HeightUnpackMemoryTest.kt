package cc.joycreator.joybrush.core.paper

import java.lang.management.ManagementFactory
import kotlin.math.round
import kotlin.random.Random
import kotlin.test.*

/**
 * PAP-c: a paper's height file (2048 px a side for 40 of them) is unpacked on the phone, for the brushes and again for the
 * screen's own copy. It used to hold three lists of doubles beside the picture, about 118 MB at once for one paper.
 */
class HeightUnpackMemoryTest {
    private fun entry(size: Int) = SurfaceEntry(id = "t", name = "T", file = "height_t.png", size = size, texelPx = 1f,
        slopeRange = 0.1f, hexTexels = 512f, rotatable = true, packed = false)

    private fun grey(size: Int): ByteArray {
        val r = Random(7); val out = ByteArray(size * size * 4)
        for (i in 0 until size * size) { val v = r.nextInt(256).toByte(); out[i * 4] = v; out[i * 4 + 1] = v; out[i * 4 + 2] = v; out[i * 4 + 3] = -1 }
        return out
    }

    @Test fun unpackingTheBiggestPaperTakesLittleMoreThanItsAnswer() {
        val rgba = grey(2048); val e = entry(2048)
        SurfaceMaps.expand(entry(64), grey(64), 64, 64)   // classes loaded
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val me = Thread.currentThread().id
        val before = threads.getThreadAllocatedBytes(me)
        val out = SurfaceMaps.expand(e, rgba, 2048, 2048)
        val took = (threads.getThreadAllocatedBytes(me) - before) / (1024 * 1024)
        assertEquals(2048 * 2048 * 4, out.size)
        assertTrue(took <= 24, "unpacking took $took MB; the answer itself is 16 MB")
    }

    /** Every byte as before: the same Scharr slopes in doubles, worked out here the plain way, wrapping at each edge. */
    @Test fun theBytesAreTheOnesItAlwaysMade() {
        for ((w, h) in listOf(3 to 3, 17 to 5, 64 to 64)) {
            val r = Random(w * 31 + h); val b = ByteArray(w * h) { r.nextInt(256).toByte() }
            val v = { x: Int, y: Int -> (b[((y + h) % h) * w + (x + w) % w].toInt() and 255) / 255.0 }
            val out = SurfaceMaps.pack(b, w, h, 0.1f)
            fun code(s: Double) = round(127.0 + 127.0 * (s / 0.1).coerceIn(-1.0, 1.0)).toInt()
            for (y in 0 until h) for (x in 0 until w) {
                val dx = (3.0 * (v(x + 1, y - 1) - v(x - 1, y - 1)) + 10.0 * (v(x + 1, y) - v(x - 1, y)) + 3.0 * (v(x + 1, y + 1) - v(x - 1, y + 1))) / 32.0
                val dy = (3.0 * (v(x - 1, y + 1) - v(x - 1, y - 1)) + 10.0 * (v(x, y + 1) - v(x, y - 1)) + 3.0 * (v(x + 1, y + 1) - v(x + 1, y - 1))) / 32.0
                val i = (y * w + x) * 4
                assertEquals(listOf(code(dx), code(dy), (v(x, y) * 255).let { round(it).toInt() }, round(255.0 * v(x, y) * v(x, y)).toInt()),
                    List(4) { out[i + it].toInt() and 255 }, "$w x $h at $x,$y")
            }
        }
    }
}
