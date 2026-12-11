package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.os.Build
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.TipShape
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DRG-e GPU load (Note 9 queue 345, 12-11): after a 2.3 s main-thread stall one live stroke pass of a 300 px soft airbrush
 * sent 13,646 tile dabs over 32 tiles to the GPU as one command stream; the next submit failed with
 * "IOCTL_KGSL_GPU_COMMAND failed: errno 35" (queue 344: the process was then killed). A stroke pass now flushes the GL
 * queue at least every [BUDGET] tile dabs, splitting inside a tile when one tile alone holds more, and each tile still gets
 * exactly its dabs in stroke order (the pixels are those of the unsplit pass). Runs the real pass on the host GPU stand-in,
 * which records each instanced draw (its target, count and uploaded floats) and each flush; GL programs are stubbed.
 */
class StrokePassSubmitBudgetTest {
    private val layer = "layer-1"

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { GLES30.reset(); Build.VERSION.SDK_INT = 29 }

    /** A GlProgram with no GL program behind it: use() and its uniforms reach the stand-in, which draws nothing. */
    private fun stubProgram(): GlProgram {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null)
        val p = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, GlProgram::class.java) as GlProgram
        GlProgram::class.java.getDeclaredField("uniforms").also { it.isAccessible = true }.set(p, HashMap<String, Int>())
        return p
    }

    private fun engine(): GlPaintEngine = GlPaintEngine().also { e ->
        e.initWith { }
        e.addLayer(layer)
        for (name in listOf("dabProg", "commitProg", "recordedComposeProg", "tileProg", "smudgeProg", "tuftProg", "compositeProg"))
            GlPaintEngine::class.java.getDeclaredField(name).also { it.isAccessible = true }.set(e, stubProgram())
    }

    /**
     * The bench's burst: a 300 px soft wash zigzagging over about 6 x 6 tiles, then the pen held still (an airbrush keeps
     * laying dabs where it rests), so one tile alone gets more than [BUDGET]. Travel is known, so the engine paints these
     * very dabs and [Tiles.bucket] is the pass's own per-tile order.
     */
    private fun burst(): List<Dab> {
        val out = ArrayList<Dab>()
        val n = 2400
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val zig = (t * 8f).let { val f = it - kotlin.math.floor(it); if (it.toInt() % 2 == 0) f else 1f - f }
            out += Dab(200f + 1300f * zig, 200f + 1300f * t, 150f, flow = 0.05f, travelX = 1f, travelKnown = true)
        }
        for (i in 0 until 1500) out += Dab(900f + (i % 7), 900f + (i % 5), 150f, flow = 0.05f, travelX = 1f, travelKnown = true)
        return out
    }

    @Test fun aBigStrokePassFlushesAtLeastEveryBudgetTileDabsAndPaintsEachTileTheSameDabsInOrder() {
        val e = engine()
        val dabs = burst()
        val expected = Tiles.bucket(dabs, Tiles.SIZE)
        val total = expected.values.sumOf { it.size }
        assertTrue(total >= 13_000, "the burst must be as big as the Note 9's pass: $total tile dabs")
        assertTrue(expected.values.maxOf { it.size } > BUDGET, "one tile alone must hold more than the budget")

        e.beginStroke(layer, 0xFF2040E0.toInt(), 1f, Accumulate.WASH, StrokeBlend.NORMAL, TipShape(hardness = 0f))
        e.addDabs(dabs)
        @Suppress("UNCHECKED_CAST")
        val tiles = HashMap(GlPaintEngine::class.java.getDeclaredField("strokeTiles").also { it.isAccessible = true }.get(e) as Map<Long, Int>)
        assertEquals(expected.keys, tiles.keys)

        // The waiting dabs are one pass, as the live stroke paints them once a frame.
        GLES30.recordSubmits = true
        GlPaintEngine::class.java.getDeclaredMethod("paintWaitingTileStroke").also { it.isAccessible = true }.invoke(e)
        GLES30.recordSubmits = false

        // No more than BUDGET tile dabs between two flushes.
        var since = 0
        var most = 0
        for (s in GLES30.submits) {
            if (s == "flush") { since = 0; continue }
            since += (s as GLES30.Draw).instances
            most = maxOf(most, since)
        }
        assertTrue(most <= BUDGET, "$most tile dabs went to the GPU with no flush between (budget $BUDGET)")

        // Each tile: the same dabs in the same order as the unsplit pass (x, y, radius of every instance drawn into it).
        val drawn = HashMap<Int, ArrayList<Float>>()
        var instances = 0
        for (s in GLES30.submits) {
            if (s !is GLES30.Draw) continue
            instances += s.instances
            val into = drawn.getOrPut(s.target) { ArrayList() }
            for (i in 0 until s.instances) {
                val at = i * StampPass.FLOATS
                into += s.data[at]; into += s.data[at + 1]; into += s.data[at + 2]
            }
        }
        assertEquals(total, instances, "every tile dab drawn once")
        for ((key, list) in expected) {
            val want = ArrayList<Float>(list.size * 3)
            for (d in list) { want += d.x; want += d.y; want += d.radius }
            assertEquals(want, drawn[tiles.getValue(key)], "tile ${Tiles.tx(key)},${Tiles.ty(key)}: dabs or their order changed")
        }
        e.endStroke()
    }

    private companion object { const val BUDGET = 1024 }
}
