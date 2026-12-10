package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.Param
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** P064: Joybot's brush words become exactly the settings sheet's slider positions, and a trial stroke is judged fairly. */
class JoybotBrushMakerTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", size = Param(12f), spacing = 0.04f)

    private fun refused(block: () -> Unit): String {
        try { block() } catch (e: HandsException) { return e.message ?: "" }
        fail("expected a refusal"); return ""
    }

    @Test fun readsEverySliderByKeyAndLabel() {
        val lines = JoybotBrushMaker.knobLines(ink)
        assertTrue(lines.any { it.startsWith("stamp.hardness: Hardness = ") })
        assertTrue(lines.any { it.startsWith("stamp.spacing: Spacing = ") })
    }

    @Test fun labelsKeysAndNudgesBecomeSliderPositions() {
        val s = JoybotBrushMaker.settings(ink, listOf("Hardness 80", "stamp.spacing = 0%", "Size jitter 20", "flow -10"))
        assertEquals(0.8f, s.positions.getValue("stamp.hardness"), 1e-4f)
        assertEquals(0f, s.positions.getValue("stamp.spacing"), 1e-4f)
        assertEquals(0.2f, s.positions.getValue("stamp.sizeJitter"), 1e-4f)
        assertEquals(0.9f, s.positions.getValue("stamp.flow"), 1e-4f)   // full flow nudged down 10
        val tuned = JoybotBrushMaker.apply(ink, s.positions)
        assertEquals(0.8f, tuned.tip.hardness.base, 1e-4f)
        assertEquals(0.01f, tuned.spacing, 1e-4f)
        assertEquals(4, s.said.size)
    }

    @Test fun anUnknownSettingListsTheBrushsOwn() {
        val why = refused { JoybotBrushMaker.settings(ink, listOf("Sparkle 50")) }
        assertTrue(why, why.contains("Hardness") && why.contains("Spacing"))
        assertTrue(refused { JoybotBrushMaker.settings(ink, listOf("hardness lots")) }.isNotEmpty())
        assertTrue(refused { JoybotBrushMaker.settings(ink, emptyList()) }.isNotEmpty())
    }

    @Test fun aMadeBrushIsSoundNamedAndLeavesTheBaseAlone() {
        val hardBefore = ink.tip.hardness.base
        val made = JoybotBrushMaker.make(ink, mapOf("stamp.hardness" to 0.3f), "  Soft   ink ")
        assertEquals("Soft ink", made.name)
        assertEquals("Joybot", made.author)
        assertEquals(0.3f, made.tip.hardness.base, 1e-4f)
        assertTrue(BrushValidate.validate(made).isEmpty())
        assertEquals(hardBefore, ink.tip.hardness.base, 1e-4f)
        assertTrue(refused { JoybotBrushMaker.make(ink, emptyMap(), "  ") }.isNotEmpty())
    }

    // ------------------------------------------------------------------ the trial stroke

    @Test fun brushesThatWorkOnPaintAlreadyThereAreNotJudgedByTheScore() {
        assertTrue(JoybotBrushMaker.judged(ink))
        assertFalse(JoybotBrushMaker.judged(ink.copy(engine = "smudge")))
        assertFalse(JoybotBrushMaker.judged(ink.copy(engine = "push")))
        assertFalse(JoybotBrushMaker.judged(ink.copy(blend = "erase")))
    }

    private val w = 100
    private val h = 40
    private val strip = 0x59F2F2F5

    /** A tinted strip with a dark band across columns [from]..[to], [thick] px tall, skipping every column in [holes]. */
    private fun picture(from: Int, to: Int, thick: Int, holes: Set<Int> = emptySet()): IntArray {
        val px = IntArray(w * h) { strip }
        for (x in from..to) if (x !in holes) for (y in 20 - thick / 2 until 20 - thick / 2 + thick) px[y * w + x] = 0xFF101820.toInt()
        return px
    }

    @Test fun aBlankStripDrewNothingAndIsRefused() {
        val t = JoybotBrushMaker.score(IntArray(w * h) { strip }, w, h)
        assertFalse(t.drew)
        assertNotNull(JoybotBrushMaker.refusal(t, null))
    }

    @Test fun anUnbrokenStrokeIsMeasuredAndHandedOver() {
        val t = JoybotBrushMaker.score(picture(10, 89, 6), w, h)
        assertTrue(t.drew)
        assertEquals(0f, t.gaps, 1e-4f)
        assertEquals(6, t.thick)
        assertTrue(t.words(), t.words().contains("unbroken"))
        assertNull(JoybotBrushMaker.refusal(t, null))
    }

    @Test fun gapsTheOldBrushDidNotHaveAreRefusedButAlwaysDottedIsFine() {
        val dotted = (10..89).filter { (it / 4) % 2 == 1 }.toSet()   // half the stroke missing
        val broken = JoybotBrushMaker.score(picture(10, 89, 6, dotted), w, h)
        val whole = JoybotBrushMaker.score(picture(10, 89, 6), w, h)
        assertTrue(broken.gaps > 0.4f)
        assertNotNull(JoybotBrushMaker.refusal(broken, whole))
        assertNull(JoybotBrushMaker.refusal(broken, broken))
    }
}
