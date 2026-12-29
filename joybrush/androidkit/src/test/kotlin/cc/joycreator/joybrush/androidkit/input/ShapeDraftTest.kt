package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.core.brush.mediaScale
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.media.MediaPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * JB-2.11c: the quick line is as wide, as strong and of the colour of the brush it stands in for, so a held shape does not
 * jump when the paint arrives. The numbers are lines the media lab drew and measured (tools/standin_measure.js).
 */
class ShapeDraftTest {
    private val all = BrushLibrary.builtIn()
    private val heavy = all.filter { ShapeDraft.heavy(it) }
    private val paper = MediaPaper(DoubleArray(256) { 1 / 256.0 }, .07, .55)
    private fun by(id: String) = all.first { it.id == id }
    private fun hand(p: Float, tilt: Float = 0f) = List(80) { PenSample(100f + 6f * it, 500f, 8.0 * it, pressure = p, tilt = tilt, azimuth = -1.047f) }
    private fun channels(c: Int) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)
    private fun line(id: String, p: Float, argb: Int, tilt: Float = 0f) = ShapeDraft.of(by(id), hand(p, tilt), argb, paper, PAPER)

    /** What the line shows on the page. */
    private fun seen(l: ShapeDraft.Line) = channels(l.brush.argb).zip(channels(PAPER)) { c, bg -> (c * l.brush.opacity + bg * (1 - l.brush.opacity)).toInt() }

    @Test fun aPencilIsAsStrongAsItsPress() {
        // Red alone is enough for graphite: at a light touch it hardly shows, and the old line was near black (95 % cover).
        for ((p, red) in listOf(.2f to 234, .35f to 204, .5f to 158, .75f to 114, 1f to 96)) {
            val s = seen(line("media:dry:2B", p, BLACK))
            assertTrue("2B at $p shows $s, the lab $red", abs(s[0] - red) <= 22)
        }
    }

    @Test fun aLightColouredPencilIsPurerNotPaler() {
        for ((p, lab) in listOf(.2f to listOf(235, 48, 43), 1f to listOf(178, 42, 39))) {
            val s = seen(line("media:dry:2B", p, RED))
            assertTrue("red 2B at $p shows $s, the lab $lab", s.zip(lab).all { (a, b) -> abs(a - b) <= 22 })
        }
    }

    @Test fun oilIsAsWideAsItsBrushAtEveryPress() {
        for ((p, wide) in listOf(.2f to 16f, .35f to 32f, .5f to 52f, .75f to 94f, 1f to 147f)) {
            val b = by("media:paste:All-round")
            val own = wide * b.mediaScale().toFloat()
            val w = line(b.id, p, RED, tilt = .61f).wide(60)
            assertTrue("All-round at $p is $w wide, the lab $own", w in own * .85f - 2..own * 1.15f + 2)
        }
    }

    /** One stroke, harder toward its end: the line grows with it, not evenly with the pen but as the brush does. */
    @Test fun theLineFollowsThePressAlongTheStroke() {
        val b = by("media:paste:All-round")
        val pts = hand(.2f).mapIndexed { i, s -> s.copy(pressure = .2f + .8f * i / 79) }
        val l = ShapeDraft.of(b, pts, RED, paper, PAPER)
        assertTrue("${l.wide(20)} then ${l.wide(75)}", l.wide(75) > l.wide(20) * 2.5f)
    }

    @Test fun oilIsAsPaleAsItsPaint() {
        val c = channels(line("media:paste:All-round", .6f, RED).brush.argb)
        assertTrue("rose, not brick: $c", c[0] in 170..185 && c[1] in 66..73 && c[2] in 66..73)
        val white = channels(line("media:paste:All-round", .6f, -1).brush.argb)
        assertTrue("$white", white.all { it in 247..251 })
    }

    @Test fun everyPencilAndOilHasALine() {
        assertTrue(heavy.size > 20)
        for (b in heavy) for (p in listOf(0f, .1f, .5f, 1f)) for (tilt in listOf(0f, 1.1f)) for (on in listOf(null, paper)) {
            val l = ShapeDraft.of(b, hand(p, tilt), RED, on, PAPER)
            assertEquals(80, l.samples.size)
            assertTrue("${b.id} at $p", l.brush.sizePx.isFinite() && l.brush.sizePx in 1.5f..600f && l.samples.all { it.pressure in .02f..1f })
            if (p == .5f) assertTrue("${b.id} hides ${l.brush.opacity}", l.brush.opacity > .02f)
        }
        ShapeDraft.of(heavy[0], emptyList(), RED, paper, PAPER)
    }

    private companion object { val RED = 0xFFB02A1E.toInt(); val BLACK = 0xFF000000.toInt(); val PAPER = 0xFFF6F5F0.toInt() }
}
