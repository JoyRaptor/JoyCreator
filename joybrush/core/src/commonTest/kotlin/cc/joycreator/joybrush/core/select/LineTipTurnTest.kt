package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.anim.Tween
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.ScatterSpec
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeCodec
import cc.joycreator.joybrush.core.stroke.StrokeLaneFrame
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkReplay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * ANIM-H: a line turned or flipped is the picture of it turned or flipped. A flat nib held at 40 degrees kept standing at 40
 * on the page, so the thick and thin of a turned line (and of a mirror pair flipped together) changed places when it was let go.
 */
class LineTipTurnTest {
    private val nib = BrushPreset(id = "nib", name = "Nib", size = Param(20f),
        tip = TipSpec(aspect = 0.8f, angle = Param(40f)), spacing = 0.5f)
    private val line = StrokeRecord(id = "a", brushId = "nib", seed = 7L, smoothing = 0f, screenPerDoc = 1f,
        samples = (0 until 20).map { PenSample(20f + it * 6f, 40f + it * it * 0.4f, it * 8.0, pressure = 0.5f) })

    /** The same line as a mirror copy keeps it: its tip mirrored about an upright line. */
    private val copy = line.copy(laneFrame = StrokeLaneFrame(mirrorAxis = PI / 2, flipAcross = true))

    private val turn = Homography.rotate(0.9, Pt(50.0, 50.0))
    private val flip = Homography.scale(-1.0, 1.0, Pt(80.0, 0.0))

    /** Every dab of [r] carried through [h] lands on the dab [r]'s own carried line draws: place and angle (a nib has two ends). */
    private fun assertCarried(r: StrokeRecord, h: Homography, tip: BrushPreset, what: String) {
        val moved = assertNotNull(LineTransform.apply(r, h, LineTransform.Weight.SCALE))
        val before = InkReplay.dabs(r, tip); val after = InkReplay.dabs(moved, tip)
        assertEquals(before.size, after.size, what)
        assertTrue(before.size > 5)
        for ((a, b) in before.zip(after)) {
            val at = h.apply(Pt(a.x.toDouble(), a.y.toDouble()))
            assertTrue(abs(at.x - b.x) < 0.05 && abs(at.y - b.y) < 0.05, "$what: dab at ${b.x}, ${b.y}, want $at")
            val tipEnd = h.apply(Pt(a.x + cos(a.angle.toDouble()), a.y + sin(a.angle.toDouble())))
            val across = (tipEnd.x - at.x) * sin(b.angle.toDouble()) - (tipEnd.y - at.y) * cos(b.angle.toDouble())
            assertTrue(abs(across) < 0.01, "$what: the nib stands at ${angle(b)}, its picture was carried to ${tipEnd.x - at.x}, ${tipEnd.y - at.y}")
        }
    }

    private fun angle(d: Dab) = "${(d.angle * 180 / PI).toInt()} degrees"

    @Test
    fun aTurnedOrFlippedLineKeepsItsThickAndThin() {
        assertCarried(line, turn, nib, "turned")
        assertCarried(line, flip, nib, "flipped")
    }

    @Test
    fun aMirrorCopyTurnedOrFlippedKeepsItsThickAndThin() {
        assertCarried(copy, turn, nib, "copy turned")
        assertCarried(copy, flip, nib, "copy flipped")
    }

    @Test
    fun aTipThatFollowsTheLineAndItsScatterAreCarriedToo() {
        val leaf = nib.copy(tip = nib.tip.copy(followDirection = true), scatter = ScatterSpec(amount = Param(0.8f)))
        for (r in listOf(line, copy)) { assertCarried(r, turn, leaf, "leaf turned"); assertCarried(r, flip, leaf, "leaf flipped") }
    }

    @Test
    fun aMoveChangesNothingAndTurningBackOrFlippingTwiceIsTheLineItWas() {
        for (r in listOf(line, copy)) {
            val w = LineTransform.Weight.SCALE
            assertEquals(r.laneFrame, LineTransform.apply(r, Homography.translate(31.0, -7.0), w)!!.laneFrame)
            assertEquals(r.laneFrame, LineTransform.apply(r, Homography.scale(2.0, 0.5, Pt(9.0, 9.0)), w)!!.laneFrame)
            assertEquals(r.laneFrame, LineTransform.apply(LineTransform.apply(r, flip, w)!!, flip, w)!!.laneFrame)
            val back = LineTransform.apply(LineTransform.apply(r, turn, w)!!, Homography.rotate(-0.9, Pt(50.0, 50.0)), w)!!.laneFrame
            assertEquals(r.laneFrame?.flipAcross, back?.flipAcross)
            assertEquals(r.laneFrame?.mirrorAxis ?: 0.0, back?.mirrorAxis ?: 0.0, 1e-6)
        }
    }

    @Test
    fun aTurnedLineIsSavedAndOpenedAsItWas() {
        val moved = LineTransform.apply(copy, turn, LineTransform.Weight.SCALE)!!
        assertEquals(moved, StrokeCodec.decode(StrokeCodec.encode(moved)))
    }

    /** A tween into a line turned in the next frame turns the nib with it, instead of holding it and snapping at the end. */
    @Test
    fun aTweenTurnsTheTipWithTheLine() {
        for (r in listOf(line, copy)) {
            val turned = LineTransform.apply(r, turn, LineTransform.Weight.SCALE)!!
            val want = LineTransform.apply(r, Homography.rotate(0.45, Pt(50.0, 50.0)), LineTransform.Weight.SCALE)!!
            val half = InkReplay.dabs(Tween.between(listOf(r), listOf(turned), 0.5f).single(), nib)
            for ((a, b) in half.zip(InkReplay.dabs(want, nib))) assertTrue(abs(sin((a.angle - b.angle).toDouble())) < 0.01, "${angle(a)}, want ${angle(b)}")
            val end = InkReplay.dabs(Tween.between(listOf(r), listOf(turned), 1f).single(), nib)
            for ((a, b) in end.zip(InkReplay.dabs(turned, nib))) assertTrue(abs(sin((a.angle - b.angle).toDouble())) < 0.01, "${angle(a)}, want ${angle(b)}")
        }
    }
}
