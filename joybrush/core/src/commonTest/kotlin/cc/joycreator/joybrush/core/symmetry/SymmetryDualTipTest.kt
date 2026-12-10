package cc.joycreator.joybrush.core.symmetry

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.DualImageSpec
import cc.joycreator.joybrush.core.brush.DualTipSpec
import cc.joycreator.joybrush.core.brush.DualTips
import cc.joycreator.joybrush.core.brush.ImageMask
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.SampledTipSet
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * P029: a dual-tip brush (Unibrush Dry) draws every symmetry copy, all through the stroke's one baked mask. Before, the
 * canvas drew only the original: the lanes had no mask, and a copy's own seed would have needed a mask of its own.
 */
class SymmetryDualTipTest {
    private val secondary = SampledTipSet(listOf("dual.png"), listOf(ImageMask.fromR8(3, 2, byteArrayOf(0, -1, 32, -1, 0, 100))))
    private val pen = BrushPreset(id = "dual", name = "Dual", size = Param(13f), sizeJitter = .2f, angleJitter = 35f,
        tip = TipSpec(dual = DualTipSpec(shape = null, image = DualImageSpec("dual.png"))))
    private val seed = 933L
    private val samples = (0..11).map { PenSample(it * 10f, 0f, it * 10.0, pressure = 0.8f) }

    private fun run(lanes: List<SymmetryLane>): List<List<Dab>> {
        val out = lanes.map { ArrayList<Dab>() }
        for (s in samples) for (i in lanes.indices) {
            val released = lanes[i].feed(s)
            if (released.isNotEmpty()) out[i].addAll(lanes[i].dabs(released))
        }
        for (i in lanes.indices) out[i].addAll(lanes[i].finish())
        return out
    }

    @Test fun everyCopyDrawsThroughTheStrokesOneMaskWithTheStrokesSeed() {
        val mask = DualTips.bake(pen.tip.dual!!, seed, secondary)
        for (symmetric in listOf(true, false)) for (count in listOf(2, 6)) {
            val guide = Guide.Symmetry(Pt(200.0, -100.0), Pt(200.0, 100.0), count = count, symmetric = symmetric)
            val set = SymmetryLanes.build(guide, LaneBrush.File(pen, dual = mask), SymmetryFamily.STAMP, seed, 0f, 1f)
            assertTrue(set.lanes.size >= 2, "copies made")
            // Each lane's seed is what its recording keeps and what a replay bakes the mask from: the stroke's, for all.
            assertTrue(set.lanes.all { it.seed == seed }, "symmetric=$symmetric count=$count: one seed")
            val dabs = run(set.lanes)
            for ((i, lane) in dabs.withIndex()) {
                assertTrue(lane.isNotEmpty(), "lane $i draws")
                assertTrue(lane.all { it.dual === mask }, "lane $i draws through the stroke's mask")
            }
        }
    }

    @Test fun aBrushWithoutADualTipKeepsEachCopysOwnSeedWithSymmetricOff() {
        val plain = pen.copy(tip = TipSpec())
        val guide = Guide.Symmetry(Pt(200.0, -100.0), Pt(200.0, 100.0), count = 4, symmetric = false)
        val set = SymmetryLanes.build(guide, LaneBrush.File(plain), SymmetryFamily.STAMP, seed, 0f, 1f)
        assertEquals(set.lanes.size, set.lanes.map { it.seed }.toSet().size)
    }
}
