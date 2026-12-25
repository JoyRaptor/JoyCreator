package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.LineTransform
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.stroke.StrokeWashFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Several lines made into one: a cut line comes back as it was, and loose lines meet at their nearest ends. */
class LineJoinTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", engine = "stamp", size = Param(6f),
        tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.04f, accumulate = "wash")

    private fun rec(id: String, seq: Long, from: Pair<Int, Int>, to: Pair<Int, Int>, n: Int = 11) = StrokeRecord(id, "ink", 7L, 0f, 1f,
        List(n) { i ->
            val t = i / (n - 1f)
            PenSample(from.first + (to.first - from.first) * t, from.second + (to.second - from.second) * t, i * 8.0, 0.3f + 0.5f * t)
        }, seq = seq)

    /** 12-25, seen on the emulator: a line that was moved carries a frame, and Join refused any two that were not moved together. */
    @Test fun linesThatWereMovedApartJoinTheSame() {
        val a = rec("a", 1, 0 to 0, 100 to 0); val b = rec("b", 2, 0 to 50, 40 to 50)
        val movedA = LineTransform.apply(a, Homography.translate(0.0, 20.0), LineTransform.Weight.SCALE)!!
        val movedB = LineTransform.apply(b, Homography.translate(120.0, -30.0), LineTransform.Weight.SCALE)!!
        for (pair in listOf(listOf(movedA, b), listOf(a, movedB), listOf(movedA, movedB))) {
            assertNull(LineJoin.refusal(pair))
            assertEquals(pair[0].washFrame, LineJoin.join(pair).washFrame, "the longest line keeps its paper texture")
        }
        val tilted = StrokeWashFrame(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.001, 0.0, 1.0)
        assertNull(LineJoin.join(listOf(a.copy(washFrame = tilted), b)).washFrame)
        assertEquals(tilted, LineJoin.join(listOf(a.copy(washFrame = tilted), b.copy(washFrame = tilted))).washFrame)
    }

    private fun ends(r: StrokeRecord) = listOf(r.samples.first(), r.samples.last()).map { it.x.toInt() to it.y.toInt() }

    private fun sound(r: StrokeRecord) {
        for (i in 1 until r.samples.size) assertTrue(r.samples[i].timeMs >= r.samples[i - 1].timeMs, "the clock goes forward at $i")
    }

    private fun slicedAndJoined(whole: StrokeRecord, x: Double) {
        val pieces = LineSections.atCrossings(listOf(whole), doubleArrayOf(x, x), doubleArrayOf(-900.0, 900.0)) { ink }.getValue("a")
            .mapIndexed { i, r -> r.copy(seq = whole.seq + i) }
        assertTrue(pieces.size >= 2)
        val back = LineJoin.join(pieces.shuffled(Random(3)))
        assertEquals(listOf<Any>(whole.id, whole.seq, whole.seed), listOf(back.id, back.seq, back.seed))
        assertEquals(whole.samples, back.samples.filter { it in whole.samples }, "every reading the pen made, in its own time")
        assertTrue(back.samples.size - whole.samples.size in 0 until pieces.size, "at most one reading more for each cut")
        sound(back)
    }

    @Test fun aSlicedLineIsJoinedBackIntoTheLineItWas() {
        slicedAndJoined(rec("a", 4, 0 to 0, 300 to 40, n = 61), 140.0)
        slicedAndJoined(rec("a", 4, 0 to 0, 300 to 40, n = 4), 140.0)      // a fast hand: a reading was made at the cut
    }

    @Test fun aRingCutThroughIsTheRingAgain() {
        slicedAndJoined(StrokeRecord("a", "ink", 7L, 0f, 1f, List(73) { i ->
            val t = i * 5 * PI / 180
            PenSample(100f + 80f * cos(t).toFloat(), 100f + 80f * sin(t).toFloat(), i * 8.0)
        }, seq = 1), 101.0)
    }

    @Test fun looseLinesMeetAtTheirNearestEndsWhicheverWayTheyWereDrawn() {
        val a = rec("a", 1, 0 to 0, 100 to 0)
        for (b in listOf(rec("b", 2, 110 to 0, 200 to 0), rec("b", 2, 200 to 0, 110 to 0))) {
            val one = LineJoin.join(listOf(b, a))
            assertEquals(listOf(0 to 0, 200 to 0), ends(one)); assertEquals(22, one.samples.size); sound(one)
            for (i in 1 until one.samples.size) assertTrue(one.samples[i].x > one.samples[i - 1].x, "it never runs back on itself")
        }
        val c = LineJoin.join(listOf(rec("a", 1, 100 to 0, 0 to 0), rec("b", 2, 110 to 0, 200 to 0)))
        assertEquals(listOf(200 to 0, 0 to 0), ends(c), "the lowest line keeps its direction"); sound(c)
        val d = LineJoin.join(listOf(rec("a", 1, 100 to 0, 0 to 0), rec("b", 2, 200 to 0, 110 to 0)))
        assertEquals(listOf(200 to 0, 0 to 0), ends(d)); sound(d)
    }

    @Test fun aLineTurnedRoundKeepsItsPressureWhereItWas() {
        val one = LineJoin.join(listOf(rec("a", 1, 0 to 0, 100 to 0), rec("b", 2, 200 to 0, 110 to 0)))
        assertEquals(0.3f, one.samples.last().pressure, 1e-5f)
        assertEquals(0.8f, one.samples[11].pressure, 1e-5f)
    }

    @Test fun manyLinesAreChainedAlongTheWay() {
        val pieces = List(6) { rec("l$it", (6 - it).toLong(), it * 100 to 0, it * 100 + 90 to 0) }
        val one = LineJoin.join(pieces.shuffled(Random(1)))
        assertEquals(listOf(0 to 0, 590 to 0), ends(one)); assertEquals(66, one.samples.size); sound(one)
        assertEquals("l5" to 1L, one.id to one.seq)
    }

    @Test fun theLongestLinesLookIsKept() {
        val long = rec("b", 2, 110 to 0, 400 to 0).copy(colorArgb = -65536, widthScale = 2f, brushId = "marker")
        val one = LineJoin.join(listOf(rec("a", 1, 0 to 0, 100 to 0), long))
        assertEquals(listOf<Any>("a", 1L, -65536, 2f, "marker"), listOf(one.id, one.seq, one.colorArgb, one.widthScale, one.brushId))
    }

    @Test fun whatCannotBeJoinedSaysWhy() {
        val a = rec("a", 1, 0 to 0, 9 to 0); val b = rec("b", 2, 20 to 0, 29 to 0)
        assertNull(LineJoin.refusal(listOf(a, b)))
        assertNotNull(LineJoin.refusal(listOf(a)))
        assertNotNull(LineJoin.refusal(listOf(a, b.copy(locked = true))))
        assertNotNull(LineJoin.refusal(List(300) { a }))
    }
}
