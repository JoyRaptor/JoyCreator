package cc.joycreator.joybrush.androidkit.symmetry

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_TUFT
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TuftSpec
import cc.joycreator.joybrush.core.brush.TuftStroke
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.TuftStamp
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * JBX-22: the tuft brush under symmetry. Every copy is a tuft stroke of its own, fed the pen's path
 * mirrored (or turned) into the copy's place, and all their footprints are ONE list for ONE engine
 * stroke (one undo step). It used to be refused: "Symmetry is not available for this brush."
 */
class SymmetryTuftTest {
    private val p = BrushPreset(id = "t", name = "T", engine = ENGINE_TUFT, size = Param(18f), tuft = TuftSpec())

    /** A wavy stroke along +x between x = 0 and x = 60, far left of the mirror line at x = [AXIS]. */
    private val samples = (0..60).map { i ->
        PenSample(i.toFloat(), 40f + 6f * sin(i / 9f), timeMs = i * 2.0, pressure = 0.3f + 0.6f * sin(i / 60f * 3.14f))
    }
    private val mirror = Guide.Symmetry(Pt(AXIS, 0.0), Pt(AXIS, 100.0), count = 2)

    private fun drawWith(t: SymmetryTuft, batch: Int = 5): List<TuftStamp> {
        val out = ArrayList<TuftStamp>()
        for (part in samples.chunked(batch)) out += t.add(part)
        return out + t.finish()
    }

    private fun drawPlain(input: List<PenSample>, seed: Long = 7L): List<TuftStamp> {
        val t = TuftStroke(p, seed)
        val out = ArrayList<TuftStamp>()
        for (part in input.chunked(5)) out += t.add(part)
        return out + t.finish()
    }

    @Test fun withoutAGuideItIsExactlyTheTuftStroke() {
        assertEquals(drawPlain(samples), drawWith(SymmetryTuft(p, 7L, 1f, null)))
    }

    @Test fun theOriginalIsUnchangedAndTheCopyIsTheTuftOnTheMirroredPath() {
        val all = drawWith(SymmetryTuft(p, 7L, 1f, mirror))
        val original = all.filter { it.ax < AXIS }
        val copy = all.filter { it.ax > AXIS }
        assertEquals(drawPlain(samples), original, "the original stroke is exactly the stroke without symmetry")
        assertTrue(copy.isNotEmpty(), "the copy is drawn")
        // The copy is the same brush with the same seed, drawn along the path mirrored by hand: x' = 2 * AXIS - x.
        val expected = drawPlain(samples.map { it.copy(x = 2 * AXIS.toFloat() - it.x) })
        assertEquals(expected.size, copy.size, "as many footprints in the copy")
        for (k in expected.indices) {
            assertEquals(expected[k].ax, copy[k].ax, 1e-2f, "footprint $k"); assertEquals(expected[k].ay, copy[k].ay, 1e-2f, "footprint $k")
            assertEquals(expected[k].bx, copy[k].bx, 1e-2f, "footprint $k"); assertEquals(expected[k].by, copy[k].by, 1e-2f, "footprint $k")
            assertEquals(expected[k].ra, copy[k].ra, 1e-2f, "footprint $k"); assertEquals(expected[k].rb, copy[k].rb, 1e-2f, "footprint $k")
        }
        // And it lies across the line from the original, as far from it.
        val oc = original.map { it.ax }.average(); val cc = copy.map { it.ax }.average()
        assertEquals(2 * AXIS - oc, cc, 2.0)
    }

    @Test fun pressingInPlacePressesEveryCopy() {
        val t = SymmetryTuft(p, 7L, 1f, mirror)
        t.add(samples.take(20))
        val press = samples[19].copy(pressure = 1f, timeMs = samples[19].timeMs + 30)
        val stamps = t.dwell(press)
        // Each side is its own tuft stroke pressed in place: the original on the drawn path, the copy on the mirrored one.
        fun pressed(path: List<PenSample>, at: PenSample) = TuftStroke(p, 7L).let { it.add(path); it.dwell(at) }
        fun mirrored(s: PenSample) = s.copy(x = 2 * AXIS.toFloat() - s.x)
        assertEquals(pressed(samples.take(20), press), stamps.filter { it.ax < AXIS }, "the original grows its blot as before")
        val copy = stamps.filter { it.ax > AXIS }
        val expected = pressed(samples.take(20).map(::mirrored), mirrored(press))
        assertEquals(expected.size, copy.size, "the copy grows its blot too")
        for (k in expected.indices) assertEquals(expected[k].ax, copy[k].ax, 1e-2f, "blot $k")
    }

    @Test fun aKaleidoscopeDrawsEveryCopy() {
        val guide = Guide.Symmetry(Pt(AXIS, 0.0), Pt(AXIS, 100.0), count = 6, kaleido = true)
        val t = SymmetryTuft(p, 7L, 1f, guide)
        assertEquals(11, t.copies, "six turns with a mirror on each: eleven copies and the original")
        val all = drawWith(t)
        val one = drawPlain(samples).size
        // A turned copy's spacing can round differently by a footprint or two; twelve strokes' worth is the point.
        assertTrue(kotlin.math.abs(all.size - 12 * one) <= 12 * one / 10, "every lane lays about as many footprints as the original: ${all.size} vs 12 x $one")
    }

    private companion object { const val AXIS = 200.0 }
}
