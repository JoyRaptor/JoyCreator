package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Lines as an unsteady hand draws them are cut where the eraser went: a very fast line has readings far apart, a very slow
 * one trembles, so its raw path is much longer than the line on the page. Half-width 3, eraser radius 3: a dot takes 6 px
 * either side of itself.
 */
class UnsteadyLineCutTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", engine = "stamp", size = Param(6f),
        tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.04f, accumulate = "wash")
    private val brushes: (StrokeRecord) -> BrushPreset? = { ink }
    private fun rec(points: List<Pair<Double, Double>>, smoothing: Float = 0f, pressure: (Int) -> Float = { 1f }) =
        StrokeRecord("a", ink.id, 7L, smoothing, 1f,
            points.mapIndexed { i, (x, y) -> PenSample(x.toFloat(), y.toFloat(), i * 8.0, pressure(i)) }, colorArgb = -1, seq = 1L)
    private fun dot(x: Double, y: Double) = EraserPath(doubleArrayOf(x), doubleArrayOf(y), 3.0)
    private fun part(r: StrokeRecord, at: EraserPath) =
        (InkErase.run("cel", listOf(r), at, InkEraseMode.PARTIAL, brushes) as InkEraseOutcome.Erased).pieces.getValue("a")
    private fun drawn(r: StrokeRecord) = InkReplay.dabs(r, ink, null)

    @Test fun aVeryFastLineIsCutWhereItWasRubbedNotAtTheNextReading() {
        val pieces = part(rec(listOf(0.0 to 0.0, 300.0 to 0.0, 600.0 to 0.0)), dot(150.0, 0.0))
        assertEquals(2, pieces.size)
        assertEquals(144.0, pieces[0].samples.last().x.toDouble(), 2.1)
        assertEquals(156.0, pieces[1].samples.first().x.toDouble(), 2.1)
        assertEquals(listOf(156, 300, 600), pieces[1].samples.map { (it.x + .5f).toInt() / 2 * 2 }, "what stays is the line as it was")
    }

    @Test fun theReadingMadeAtACutIsBetweenItsNeighbours() {
        val pieces = part(rec(listOf(0.0 to 0.0, 200.0 to 0.0)) { if (it == 0) .2f else 1f }, dot(100.0, 0.0))
        val end = pieces[0].samples.last()
        assertEquals(94.0, end.x.toDouble(), 2.1)
        assertEquals(.2 + .8 * .47, end.pressure.toDouble(), .02)
        assertTrue(end.timeMs > 0.0 && end.timeMs < 8.0)
    }

    /** Trembling at first, then steady: the raw path to any place is longer than the line, and unevenly so. */
    private fun trembling() = rec((0..400).map { i -> i * .5 to if (i < 200) (if (i % 2 == 0) 4.0 else -4.0) else 0.0 }, smoothing = .8f)

    @Test fun aSlowTremblingLineIsCutWhereItWasRubbed() {
        for (at in listOf(50.0, 90.0, 150.0)) {
            val r = trembling()
            val y = drawn(r).minBy { abs(it.x - at) }.y.toDouble()
            val pieces = part(r, dot(at, y))
            assertEquals(2, pieces.size, "at $at")
            val left = drawn(pieces[0]).maxOf { it.x }.toDouble(); val right = drawn(pieces[1]).minOf { it.x }.toDouble()
            assertEquals(at - 6, left, 3.0, "left of $at"); assertEquals(at + 6, right, 3.0, "right of $at")
        }
    }

    @Test fun aSlowTremblingLineIsSlicedWhereItWasCrossed() {
        val pieces = LineSections.atCrossings(listOf(trembling()), doubleArrayOf(150.0, 150.0), doubleArrayOf(-30.0, 30.0), brushOf = brushes).getValue("a")
        assertEquals(150.0, pieces[1].samples.first().x.toDouble(), 3.0)
    }

    @Test fun aLineOfTwoReadingsCanBeSliced() {
        val pieces = LineSections.atCrossings(listOf(rec(listOf(0.0 to 0.0, 200.0 to 0.0))), doubleArrayOf(60.0, 60.0), doubleArrayOf(-9.0, 9.0), brushOf = brushes)["a"]
        assertEquals(listOf(60f, 60f), pieces?.let { listOf(it[0].samples.last().x, it[1].samples.first().x) }?.map { (it + .5f).toInt().toFloat() })
    }

    /** A loop crosses itself: rubbing the first arm away from the crossing must not cut the second. */
    @Test fun aScribbleOverItselfIsCutOnlyWhereItWasRubbed() {
        val there = (0..50).map { it * 4.0 to 0.0 }; val back = (0..50).map { 200 - it * 4.0 to it * .6 }
        val r = rec(there + back)
        val pieces = part(r, dot(60.0, -4.0))
        assertEquals(2, pieces.size)
        assertEquals(55.0, pieces[0].samples.last().x.toDouble(), 4.1)
        assertTrue(pieces[1].samples.size > 80, "the way back is kept: ${pieces[1].samples.size}")
    }

    /** Whatever the hand did, nothing drawn stays well under the eraser and nothing away from it goes. */
    @Test fun whatIsCutIsWhatWasRubbedForManyHands() {
        for (k in 0 until 40) {
            val wobble = (k % 5) * 1.5; val gap = listOf(.4, 2.0, 9.0, 40.0)[k % 4]; val smoothing = (k % 3) * .4f
            val n = (240 / gap).toInt() + 2
            val r = rec((0 until n).map { i -> val x = i * gap; x to 30 * sin(x / 60) + wobble * sin(i * 2.1 + k) }, smoothing)
            val dabs = drawn(r)
            val at = dabs[(dabs.size * (.25 + .5 * (k % 7) / 7)).toInt()]
            val pieces = part(r, dot(at.x.toDouble(), at.y.toDouble()))
            val left = pieces.flatMap { drawn(it) }
            val near = left.minOf { hypot((it.x - at.x).toDouble(), (it.y - at.y).toDouble()) }
            assertTrue(near > 1.5, "hand $k: ink still $near px from the middle of the eraser (gap $gap wobble $wobble smoothing $smoothing)")
            for (d in dabs) if (hypot((d.x - at.x).toDouble(), (d.y - at.y).toDouble()) > 14 + 2 * wobble) {
                val off = left.minOf { hypot((it.x - d.x).toDouble(), (it.y - d.y).toDouble()) }
                assertTrue(off < 4 + 2 * wobble, "hand $k: ink ${d.x},${d.y} went, ${off} px away; rubbed ${at.x},${at.y} (gap $gap wobble $wobble smoothing $smoothing)")
            }
        }
    }

    @Test fun aClosedCircleRubbedOnceStaysOneRoundTheRest() {
        val r = rec((0..60).map { 100 * cos(it * 2 * PI / 60) to 100 * sin(it * 2 * PI / 60) })
        val pieces = part(r, dot(0.0, 100.0))
        assertEquals(2, pieces.size)
        assertEquals(100f, pieces[0].samples.first().x); assertEquals(100.0, pieces[1].samples.last().x.toDouble(), .01)
    }
}
