package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.LineStyleSpec
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.ScatterSpec
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.symmetry.LaneBrush
import cc.joycreator.joybrush.core.symmetry.SymmetryFamily
import cc.joycreator.joybrush.core.symmetry.SymmetryLane
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes
import cc.joycreator.joybrush.core.vector.LiftShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * JBX-22: a tapered or dashed brush under symmetry is shaped at the lift in EVERY copy, not only
 * the original (it used to stay plain paint in all of them). Each copy is shaped from its own
 * lane's recording, drawn in its own frame, so every mirrored copy looks like the original.
 *
 * Oracles: a mirror in the vertical line x = [AXIS] is `x' = 2 * AXIS - x`, `y' = y`, the same
 * radius; and a copy's shaped dabs sit where that copy's LIVE lane put its dabs.
 */
class SymmetryLiftShapeTest {
    private val raw = (0..40).map { PenSample(it * 3.1f, 20f + (it % 7) * 1.3f, it * 8.0, (it % 9) / 8f) }
    private val mirror = Guide.Symmetry(Pt(AXIS, 0.0), Pt(AXIS, 100.0), count = 2)

    /** An oval tip at a fixed slant: the slant is what a copy must mirror, not keep. */
    private fun brush(line: LineStyleSpec, scatter: ScatterSpec = ScatterSpec()) = BrushPreset(
        id = "t", name = "Taper", size = Param(12f),
        tip = TipSpec(aspect = 0.4f, angle = Param(30f), followDirection = false),
        line = line, scatter = scatter,
    )

    /** The live stroke: every lane fed the pen, each recording its own copy, as the canvas does. */
    private class Drawn(val lanes: List<SymmetryLane>, val records: List<StrokeRecord>, val live: List<List<Dab>>)

    private fun draw(p: BrushPreset, guide: Guide.Symmetry = mirror): Drawn {
        val set = SymmetryLanes.build(guide, LaneBrush.File(p), SymmetryFamily.STAMP, 7L, .3f, 1f)
        val captures = set.lanes.mapIndexed { i, lane -> lane.capture("s$i", p.id, .3f, 1f, 0xff202020.toInt()) }
        val live = set.lanes.map { ArrayList<Dab>() }
        for (s in raw) for ((i, lane) in set.lanes.withIndex()) live[i] += lane.dabs(lane.feed(s, captures[i]))
        for ((i, lane) in set.lanes.withIndex()) live[i] += lane.finish()
        return Drawn(set.lanes, captures.map { assertNotNull(it.finish()) }, live)
    }

    private fun assertMirrored(original: List<Dab>, copy: List<Dab>) {
        assertEquals(original.size, copy.size, "the copy has as many dabs as the original")
        for (k in original.indices) {
            val o = original[k]; val c = copy[k]
            assertEquals(2 * AXIS.toFloat() - o.x, c.x, 1e-3f, "dab $k across the line")
            assertEquals(o.y, c.y, 1e-3f, "dab $k along the line")
            assertEquals(o.radius, c.radius, 1e-3f, "dab $k is as thick in the copy (the taper is copied)")
        }
    }

    @Test fun everyCopyOfATaperedStrokeIsTaperedLikeTheOriginal() {
        val p = brush(LineStyleSpec(taperIn = 1.5f, taperOut = 3f, taperTip = .05f))
        val drawn = draw(p)
        val each = assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes)).shapedEach(p, null, null)
        val lanes = assertNotNull(each, "both lanes are shaped")
        assertEquals(2, lanes.size)
        val original = lanes[0].dabs; val copy = lanes[1].dabs
        val mid = original.size / 2
        assertTrue(copy.first().radius < copy[mid].radius, "the copy tapers in")
        assertTrue(copy.last().radius < copy[mid].radius, "the copy tapers out")
        assertMirrored(original, copy)
    }

    @Test fun aShapedCopyKeepsItsOwnFrameSoItsTipSlantIsMirrored() {
        val p = brush(LineStyleSpec(taperIn = 1.5f, taperOut = 3f, taperTip = .05f))
        val drawn = draw(p)
        val lanes = assertNotNull(assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes)).shapedEach(p, null, null))
        for (lane in lanes.indices) {
            val shaped = lanes[lane].dabs; val live = drawn.live[lane]
            assertEquals(live.size, shaped.size, "lane $lane: a taper only thins dabs, it drops none")
            for (k in live.indices) {
                assertEquals(live[k].x, shaped[k].x, 1e-3f, "lane $lane dab $k sits where the live lane put it")
                assertEquals(live[k].y, shaped[k].y, 1e-3f, "lane $lane dab $k sits where the live lane put it")
                // A tip slant is only known modulo a half turn (an oval turned by 180 degrees is the same oval).
                val a = 2.0 * live[k].angle; val b = 2.0 * shaped[k].angle
                assertEquals(cos(a), cos(b), 1e-3, "lane $lane dab $k slants as the live lane drew it")
                assertEquals(sin(a), sin(b), 1e-3, "lane $lane dab $k slants as the live lane drew it")
            }
        }
        // The copy's slant really is mirrored: a fixed 30 degree slant reads as 150 degrees across a vertical line.
        val o = lanes[0].dabs[3].angle.toDouble(); val c = lanes[1].dabs[3].angle.toDouble()
        assertEquals(cos(2 * (Math.PI - o)), cos(2 * c), 1e-3)
        assertEquals(sin(2 * (Math.PI - o)), sin(2 * c), 1e-3)
    }

    @Test fun everyCopyOfADashedStrokeIsDashedLikeTheOriginal() {
        val p = brush(LineStyleSpec(dashOn = 2f, dashOff = 1.5f))
        val drawn = draw(p)
        val lanes = assertNotNull(assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes)).shapedEach(p, null, null))
        assertTrue(lanes[0].dabs.size < drawn.live[0].size, "the original has gaps")
        assertMirrored(lanes[0].dabs, lanes[1].dabs)
    }

    @Test fun aMirroredScatterGoesTheOtherWayRoundTheStroke() {
        val p = brush(LineStyleSpec(taperOut = 3f), ScatterSpec(amount = Param(0.6f), count = 2))
        val drawn = draw(p)
        val lanes = assertNotNull(assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes)).shapedEach(p, null, null))
        assertMirrored(lanes[0].dabs, lanes[1].dabs)
    }

    @Test fun theWholeFanOutIsOneListOfDabsWithTheOriginalsStrokeNumbers() {
        val p = brush(LineStyleSpec(taperIn = 1.5f, taperOut = 3f))
        val drawn = draw(p, Guide.Symmetry(Pt(AXIS, 0.0), Pt(AXIS, 100.0), count = 4))
        val shape = assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes))
        val each = assertNotNull(shape.shapedEach(p, null, null))
        assertEquals(4, each.size)
        val joined = assertNotNull(shape.shaped(p, null, null))
        assertEquals(each.flatMap { it.dabs }, joined.dabs)
        assertEquals(each[0].strokeOpacity, joined.strokeOpacity)
        assertEquals(each[0].strokeHardness, joined.strokeHardness)
    }

    @Test fun oneStrokeWithoutSymmetryIsExactlyTheOldLiftRedraw() {
        val p = brush(LineStyleSpec(taperIn = 1.5f, taperOut = 3f, taperTip = .05f))
        val record = StrokeRecord("s", p.id, 7, .3f, 1f, raw, colorArgb = 0xff202020.toInt())
        val shape = assertNotNull(SymmetryLiftShape.single(record))
        assertEquals(assertNotNull(LiftShape.shaped(record, p, null, null)).dabs, assertNotNull(shape.shaped(p, null, null)).dabs)
        assertEquals(assertNotNull(LiftShape.plain(record, p, null, null)).dabs, assertNotNull(shape.plain(p, null, null)).dabs)
    }

    @Test fun aCopyPastTheAllowancesKeepsTheWholeSetPlain() {
        val p = brush(LineStyleSpec(taperOut = 3f))
        val drawn = draw(p)
        val tiny = cc.joycreator.joybrush.core.vector.ShapedReplayLimits(10, 10_000, 10_000, 10_000)
        val shape = assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes))
        assertEquals(null, shape.shaped(p, null, null, tiny), "one lane that cannot be shaped keeps them all as drawn")
        // Records that do not line up with the lanes are never shaped against the wrong frame.
        assertEquals(null, SymmetryLiftShape.lanes(drawn.records.take(1), drawn.lanes))
    }

    @Test fun thePlainRedrawOfEveryCopyIsThatCopyAsDrawn() {
        val p = brush(LineStyleSpec(taperIn = 1.5f, taperOut = 3f))
        val drawn = draw(p)
        val plain = assertNotNull(assertNotNull(SymmetryLiftShape.lanes(drawn.records, drawn.lanes)).plain(p, null, null))
        val live = drawn.live.flatten()
        assertEquals(live.size, plain.dabs.size)
        for (k in live.indices) {
            assertEquals(live[k].x, plain.dabs[k].x, 1e-3f); assertEquals(live[k].y, plain.dabs[k].y, 1e-3f)
            assertEquals(live[k].radius, plain.dabs[k].radius, 1e-3f)
            assertTrue(abs(sin(2.0 * live[k].angle) - sin(2.0 * plain.dabs[k].angle)) < 1e-3, "dab $k slant")
        }
    }

    private companion object { const val AXIS = 200.0 }
}
