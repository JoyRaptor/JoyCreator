package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * G12 Bend on the Select box's ring (JB-5.20e D10.7 / K7): the Studio's 3x3 bend net carried onto lines. The box here is
 * 100..300 x 50..150 (200 x 100 px), so a nudge of 0.1 across is 20 px.
 */
class LineBendTest {
    private val box = listOf(Pt(100.0, 50.0), Pt(300.0, 50.0), Pt(300.0, 150.0), Pt(100.0, 150.0))

    /** A horizontal line across the middle of the box, 51 samples from x 100 to 300. */
    private fun line() = StrokeRecord(
        id = "a", brushId = "joybrush.ink", seed = 7L, smoothing = 0f, screenPerDoc = 1f,
        samples = (0..50).map { PenSample(x = 100f + it * 4f, y = 100f, timeMs = it * 8.0, pressure = 0.2f + it * 0.01f, tilt = 0.5f, azimuth = 0f) },
        colorArgb = 0xFF000000.toInt(), widthScale = 1f,
    )

    private fun net(vararg dots: Pair<Int, Pair<Double, Double>>) = DoubleArray(LineBend.HANDLES * 2).also { n ->
        for ((i, d) in dots) { n[i * 2] = d.first; n[i * 2 + 1] = d.second }
    }

    private fun near(a: Float, b: Double, what: String, eps: Double = 1e-3) = assertTrue(abs(a - b) < eps, "$what: $a vs $b")

    @Test fun aFlatNetChangesNothing() {
        val r = line()
        val out = assertNotNull(LineBend.apply(r, box, net()))
        assertEquals(r, out)
        // and a net that is all zeros but evaluated anyway is the identity
        val p = LineBend.eval(net(), 0.37, 0.81)
        assertTrue(abs(p.x - 0.37) < 1e-12 && abs(p.y - 0.81) < 1e-12)
    }

    @Test fun theLineUnderTheMiddleDotGoesExactlyWhereTheDotWent() {
        // the middle dot (index 4) dragged down by a fifth of the box's height: 20 px
        val out = assertNotNull(LineBend.apply(line(), box, net(4 to (0.0 to 0.2))))
        val mid = out.samples[25]                    // x 200: under the middle dot
        near(mid.x, 200.0, "middle x"); near(mid.y, 120.0, "middle y")
        // the ends sit on the left and right edge dots, which did not move
        near(out.samples.first().x, 100.0, "left end x"); near(out.samples.first().y, 100.0, "left end y")
        near(out.samples.last().x, 300.0, "right end x"); near(out.samples.last().y, 100.0, "right end y")
        // in between it curves: a quarter of the way along is part of the way down
        val q = out.samples[12].y
        assertTrue(q > 100.5f && q < 120f, "a quarter along is part way down: $q")
    }

    @Test fun cornersLeftAloneStayPut() {
        val out = assertNotNull(LineBend.apply(line().copy(samples = listOf(
            PenSample(x = 100f, y = 50f, timeMs = 0.0), PenSample(x = 300f, y = 150f, timeMs = 1.0))), box, net(4 to (0.3 to -0.2))))
        near(out.samples[0].x, 100.0, "top-left x"); near(out.samples[0].y, 50.0, "top-left y")
        near(out.samples[1].x, 300.0, "bottom-right x"); near(out.samples[1].y, 150.0, "bottom-right y")
    }

    @Test fun timePressureAndTiltAreKeptAndTheLeanFollowsTheCurve() {
        val r = line()
        val out = assertNotNull(LineBend.apply(r, box, net(4 to (0.0 to 0.2))))
        for (i in r.samples.indices) {
            assertEquals(r.samples[i].timeMs, out.samples[i].timeMs)
            assertEquals(r.samples[i].pressure, out.samples[i].pressure)
            assertEquals(r.samples[i].tilt, out.samples[i].tilt)
        }
        assertEquals(r.widthScale, out.widthScale)
        // the lean was along the line (0); on the falling left half it now points down a little, at the middle it is flat
        assertTrue(out.samples[10].azimuth > 0.05f, "left half leans down: ${out.samples[10].azimuth}")
        near(out.samples[25].azimuth, 0.0, "middle lean", 1e-2)
    }

    @Test fun aDotCannotBeDraggedAwayToNowhere() {
        assertEquals(LineBend.MAX_NUDGE, LineBend.clampNudge(500.0))
        assertEquals(-LineBend.MAX_NUDGE, LineBend.clampNudge(-500.0))
        assertEquals(3.0, LineBend.clampNudge(3.0))          // a thin line's box: the dot still follows the pen far across
        assertEquals(0.0, LineBend.clampNudge(Double.NaN))
        assertEquals(0.5, LineBend.restU(4)); assertEquals(0.5, LineBend.restV(4))
        assertEquals(1.0, LineBend.restU(8)); assertEquals(0.0, LineBend.restV(2))
    }
}
