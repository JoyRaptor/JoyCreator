package cc.joycreator.joybrush.core.vector

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.SampledTipSpec
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.brush.UnibrushModes
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.input.StabilizerMode
import cc.joycreator.joybrush.core.input.StabilizerSpec
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** L6-c: [InkReplay.replayRefusal] answers what a whole replay would, without laying the stroke's dabs. */
class ReplayRefusalTest {
    private fun stroke(brush: BrushPreset, n: Int = 60) = StrokeRecord("s", brush.id, 7L, .2f, 1f,
        (0 until n).map { PenSample(it * 9f, 40f + (it % 13) * 6f, it * 8.0, pressure = .1f + (it % 9) * .1f) })

    private fun whole(r: StrokeRecord, b: BrushPreset?): String? =
        try { InkReplay.replay(r, b); null } catch (e: Exception) { e.message ?: "the replay refused" }

    @Test
    fun everyShippedBrushGetsTheSameAnswer() {
        val answers = UnibrushModes.presets().map { b -> val r = stroke(b); assertEquals(whole(r, b), InkReplay.replayRefusal(r, b), b.id); whole(r, b) }
        // Both kinds are among them, or nothing was compared.
        assertTrue(answers.any { it == null } && answers.any { it != null }, "$answers")
    }

    @Test
    fun aStampThatCannotBeReplayedIsStillRefused() {
        val pen = BrushPreset(id = "pen", name = "Pen", size = Param(10f))
        val r = stroke(pen)
        val picture = pen.copy(tip = TipSpec(sampled = SampledTipSpec(images = listOf("missing.png"))))
        val broken = r.copy(stabilizer = StabilizerSpec(mode = StabilizerMode.movingAverage, strength = 9f, windowSize = -4))
        for ((record, brush) in listOf(r to picture, r to null, broken to pen)) {
            assertNotNull(whole(record, brush))
            assertEquals(whole(record, brush), InkReplay.replayRefusal(record, brush))
        }
        assertEquals(null, InkReplay.replayRefusal(r, pen))
    }
}
