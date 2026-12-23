package cc.joycreator.joybrush.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.hypot

class JoybotPathsTest {

    private fun near(a: Pair<Float, Float>, x: Float, y: Float, tol: Float = 0.01f) {
        assertTrue("expected ($x,$y) got $a", hypot((a.first - x).toDouble(), (a.second - y).toDouble()) <= tol)
    }

    private fun refuses(d: String, words: String) {
        try { JoybotPaths.svg(d); fail("“$d” should be refused") } catch (e: JoybotPaths.PathError) {
            assertTrue("“${e.message}” should mention “$words”", e.message!!.contains(words))
        }
    }

    @Test fun triangleClosesOnItsStart() {
        val s = JoybotPaths.svg("M 10 10 L 90 10 L 50 80 Z")
        assertEquals(1, s.size)
        assertEquals(4, s[0].size)
        near(s[0][0], 10f, 10f); near(s[0][2], 50f, 80f); near(s[0][3], 10f, 10f)
    }

    @Test fun relativeAndHorizontalVertical() {
        val s = JoybotPaths.svg("m10,10 h20 v30 h-20 z")[0]
        near(s[1], 30f, 10f); near(s[2], 30f, 40f); near(s[3], 10f, 40f); near(s[4], 10f, 10f)
    }

    @Test fun extraPairsAfterMoveAreLines() {
        val s = JoybotPaths.svg("M0 0 10 0 10 10")[0]
        assertEquals(3, s.size); near(s[2], 10f, 10f)
    }

    @Test fun eachMoveIsItsOwnStroke() {
        val s = JoybotPaths.svg("M0 0 L10 0 M20 20 L30 20 Z M40 40 L50 50")
        assertEquals(3, s.size)
        near(s[1][0], 20f, 20f); near(s[2][1], 50f, 50f)
    }

    @Test fun cubicPassesThroughItsMidpointAndEnds() {
        // symmetric S-free cubic: at t=0.5 the point is (0.125*0 + 0.375*0 + 0.375*100 + 0.125*100, 0.75*50) = (50, 37.5)
        val s = JoybotPaths.svg("M0 0 C 0 50 100 50 100 0")[0]
        near(s.last(), 100f, 0f)
        val mid = s.minByOrNull { kotlin.math.abs(it.first - 50f) }!!
        near(mid, 50f, 37.5f, 0.6f)
    }

    @Test fun smoothCubicReflectsTheControlPoint() {
        // S after C reflects (100,50) about (100,0) to (100,-50): the curve dips ABOVE y=0 between 100 and 200
        val s = JoybotPaths.svg("M0 0 C 0 50 100 50 100 0 S 200 -50 200 0")[0]
        val second = s.filter { it.first > 140f && it.first < 160f }
        assertTrue("the smooth half should rise above 0: $second", second.all { it.second < -20f })
    }

    @Test fun quadraticAndSmoothQuadratic() {
        val s = JoybotPaths.svg("M0 0 Q 50 100 100 0 T 200 0")[0]
        val peak = s.filter { it.first in 45f..55f }.maxOf { it.second }
        assertEquals(50f, peak, 1f)                        // a quad's apex is half its control height
        val dip = s.filter { it.first in 145f..155f }.minOf { it.second }
        assertEquals(-50f, dip, 1f)                        // T reflects the control point
    }

    @Test fun halfCircleArcStaysOnTheCircle() {
        val s = JoybotPaths.svg("M 0 50 A 50 50 0 0 1 100 50")[0]
        near(s.last(), 100f, 50f)
        for (p in s) assertEquals(50.0, hypot((p.first - 50f).toDouble(), (p.second - 50f).toDouble()), 0.05)
        // sweep 1 from the left to the right goes over the TOP on a y-down page
        assertTrue(s.any { it.second < 5f })
    }

    @Test fun arcTooSmallIsScaledUp() {
        val s = JoybotPaths.svg("M 0 0 A 1 1 0 0 1 20 0")[0]
        near(s.last(), 20f, 0f)
        assertTrue(s.any { it.second < -9f })              // radius grew to 10: a half circle 10 high
    }

    @Test fun starAlternatesTipAndInnerCorner() {
        val s = JoybotPaths.star(50f, 50f, 40f, 5, 0.5f)
        assertEquals(11, s.size)
        near(s[0], 50f, 10f)                               // first tip straight up
        assertEquals(20.0, hypot((s[1].first - 50f).toDouble(), (s[1].second - 50f).toDouble()), 0.01)
        near(s.last(), 50f, 10f)
    }

    @Test fun hexagonHasEqualSides() {
        val s = JoybotPaths.regular(0f, 0f, 10f, 6)
        assertEquals(7, s.size)
        for (i in 1 until s.size) assertEquals(10.0, hypot((s[i].first - s[i - 1].first).toDouble(), (s[i].second - s[i - 1].second).toDouble()), 0.01)
    }

    @Test fun arcGoesClockwiseFromThreeOClock() {
        val s = JoybotPaths.arc(0f, 0f, 10f, 0f, 90f)
        near(s.first(), 10f, 0f); near(s.last(), 0f, 10f)  // y-down: 90° clockwise is straight down
    }

    @Test fun refusesWhatItCantRead() {
        refuses("", "empty")
        refuses("L 10 10", "starts with M")
        refuses("M 10 10 L 20", "missing a number")
        refuses("M 10 10 X 5 5", "can't read")
        refuses("M 0 0 L 10 0 Z 5 5", "Z takes no numbers")
        refuses("M 5 5", "nothing to draw")
        try { JoybotPaths.star(0f, 0f, 1f, 2, 0.5f); fail() } catch (e: JoybotPaths.PathError) { }
        try { JoybotPaths.star(0f, 0f, 1f, 5, 1.5f); fail() } catch (e: JoybotPaths.PathError) { }
        try { JoybotPaths.arc(0f, 0f, 1f, 30f, 30f); fail() } catch (e: JoybotPaths.PathError) { }
    }

    @Test fun scientificNumbersAndCommas() {
        val s = JoybotPaths.svg("M1e1,1e1L.5e2,10")[0]
        near(s[0], 10f, 10f); near(s[1], 50f, 10f)
    }

    // Edge hunt 12-23: shapes at tiny and huge sizes.

    /** The way tools (and AIs) pack an arc: its two flags run into the numbers after them. */
    @Test fun packedArcFlagsReadAsFlags() {
        val spaced = JoybotPaths.svg("M10 50 a 20 20 0 0 1 40 0 a 20 20 0 1 0 -40 0")
        assertEquals(spaced, JoybotPaths.svg("M10 50a20 20 0 0140 0a20 20 0 10-40 0"))
    }

    /** A circle 1% of a 4000 px page across the radius is 40 px: its flat sides must stay under a quarter of a pixel. */
    @Test fun aSmallCircleIsRound() {
        for (r in listOf(0.5f, 1f, 3f, 20f, 100f)) {
            val c = JoybotPaths.svg("M ${50 + r} 50 A $r $r 0 1 1 ${50 - r} 50 A $r $r 0 1 1 ${50 + r} 50")[0]
            val a = JoybotPaths.arc(50f, 50f, r, 0f, 360f)
            for (pts in listOf(c, a)) for (i in 1 until pts.size) {
                val mx = (pts[i].first + pts[i - 1].first) / 2 - 50; val my = (pts[i].second + pts[i - 1].second) / 2 - 50
                val flat = (r - hypot(mx.toDouble(), my.toDouble())) * 40
                assertTrue("radius $r%: a side is $flat px flat", flat < 0.25)
            }
        }
    }

    /** A number too big to be a place, or a shape of millions of points, is refused in words, not a frozen app. */
    @Test fun aHugeShapeStaysAShape() {
        val big = JoybotPaths.arc(0f, 0f, 1_000_000f, 0f, 360f)
        assertTrue("${big.size} points", big.size < 100_000)
        refuses("M 0 0 L 1e60 0", "too big")
    }
}
