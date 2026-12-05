package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * OIL-KNIFE ledger E2 made cheap (2026-12-05): a heaping brush draws its heap on one step in [PasteHeap.EVERY], that step
 * standing for the others, so the big oil brushes keep the speed they had before the heap (drawn every step it cost Oil
 * round 41 % a frame on the Note 9). Every other step must be exactly the step from before the heap.
 */
class PasteHeapTest {
    @Test fun oneStepInEveryDrawsTheHeapForAllOfThem() {
        val c = PasteHeapCadence(5)
        val out = (1..15).map { c.next(0.3) }
        assertEquals(listOf(4, 9, 14), out.indices.filter { out[it] != null }, "the 5th, 10th and 15th steps heap")
        for (h in out.filterNotNull()) { assertEquals(5, h.first); assertEquals(1.5, h.second, 1e-9) }
    }

    @Test fun aHeapStepComesSoonerOnceTheStepsSlidTheFarthestItPushes() {
        val c = PasteHeapCadence(5)
        assertNull(c.next(0.9))
        assertNull(c.next(0.9))
        val h = c.next(0.9)!!   // 2.7 mm >= MAX_AHEAD_MM: the shader's reads stay in reach
        assertEquals(3, h.first)
        assertTrue(h.second >= PasteHeap.MAX_AHEAD_MM)
    }

    @Test fun everyStepHeapsWhileThePenEasesOff() {
        val c = PasteHeapCadence(5)
        assertNull(c.next(0.3, lift = 0.0))
        val h = c.next(0.3, lift = PasteHeap.LIFT_EVERY_STEP)!!
        assertEquals(2, h.first); assertEquals(0.6, h.second, 1e-9)
        assertEquals(1, c.next(0.3, lift = 0.5)!!.first)
        assertEquals(1, c.next(0.3, lift = 0.9)!!.first)
    }

    private fun stroke(name: String, heap: Double? = null): List<PasteStep> {
        val b = PasteBrushes.ALL.getValue(name).let { if (heap != null) it.copy(heap = heap) else it }
        val ps = PasteStroke(b, DOC_PX_PER_MM)
        val out = ArrayList<PasteStep>()
        for (i in 0..80) { ps.add(MediaSample(100.0 + i * 4.0, 200.0, 0.6, 0.4, 0.0, i * 8.0)); out.addAll(ps.take()) }
        return out
    }

    @Test fun aHeapingBrushMarksItsHeapStepsAndTheyCoverEveryStep() {
        val steps = stroke("Oil round")
        val marked = steps.filter { it.heapSteps > 0 }
        assertTrue(marked.isNotEmpty() && marked.size * 3 < steps.size, "about one step in five heaps (${marked.size} of ${steps.size})")
        // Every step is counted by exactly one heap step (up to the run still open at the end).
        val counted = marked.sumOf { it.heapSteps }
        assertTrue(counted in steps.size - PasteHeap.EVERY + 1..steps.size, "heap steps stand for $counted of ${steps.size}")
        for (m in marked) assertTrue(m.heapSlideMm > 0.0 && m.heapSlideMm <= PasteHeap.MAX_AHEAD_MM + 0.7, "slid ${m.heapSlideMm}")
    }

    @Test fun noOtherBrushAndNoHeapSettingMarksAStep() {
        for (name in listOf("Fan blender", "Palette knife 1", "Palette knife 2", "Scraper"))
            assertTrue(stroke(name).none { it.heapSteps > 0 }, "$name never heaps")
        assertTrue(stroke("Oil round", heap = 0.0).none { it.heapSteps > 0 }, "Thick paint: Picked up flat")
    }
}
