package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class LineGroupsTest {
    @Test fun aGroupInsideAGroupIsThereAgainWhenTheOuterOneIsTakenOff() {
        val inner = LineGroups.wrap("b", LineGroups.wrap("a", null))
        val both = LineGroups.wrap("c", inner)
        assertEquals("c", LineGroups.outer(both))
        assertEquals("c", LineGroups.outer(LineGroups.wrap("c", null)), "a line that was in no group is in the same one")
        assertEquals(inner, LineGroups.unwrap(both))
        assertEquals("a", LineGroups.unwrap(inner))
        assertNull(LineGroups.unwrap("a"))
        assertNull(LineGroups.unwrap(null))
        assertNull(LineGroups.outer(null))
    }

    @Test fun copiesGetNewNamesAtEveryDepthAndStayTogether() {
        var n = 0
        val m = LineGroups.forCopies(listOf("out/one", "out/two", "out")) { "n${n++}" }
        assertEquals(1, m.values.map { LineGroups.outer(it) }.toSet().size)
        assertNotEquals(LineGroups.unwrap(m["out/one"]), LineGroups.unwrap(m["out/two"]))
        assertNull(LineGroups.unwrap(m["out"]))
        assertEquals(0, m.values.flatMap { it.split('/') }.count { it in setOf("out", "one", "two") })
    }

    @Test fun oneLineIsFilledAsAskedAndHundredsAreFilledToWhatAPhoneHolds() {
        val line = StrokeRecord(id = "a", brushId = "b", seed = 1L, smoothing = 0f, screenPerDoc = 1f,
            samples = List(100) { PenSample(it * 10f, 0f, it.toDouble()) })
        assertEquals(0.1f, LineDensify.gapFor(listOf(line), 0.1f))
        assertEquals(990_000f / LineDensify.MOST_ADDED, LineDensify.gapFor(List(1000) { line }, 0.1f), 1e-3f)
    }
}
