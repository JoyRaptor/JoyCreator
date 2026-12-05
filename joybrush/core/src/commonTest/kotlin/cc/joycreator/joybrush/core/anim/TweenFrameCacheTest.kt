package cc.joycreator.joybrush.core.anim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** TWEEN-LIVE piece 1: in-between textures are freed exactly once, never while shown, within a budget. */
class TweenFrameCacheTest {
    private class Frame(val name: String, val bytes: Long)

    private fun cache(budget: Long, released: MutableList<String>) =
        TweenFrameCache<String, Frame>(budget, bytesOf = { it.bytes }, release = { released += it.name })

    @Test
    fun theLeastRecentlyUsedGoesFirstWhenTheBudgetIsFull() {
        val released = mutableListOf<String>()
        val c = cache(300, released)
        c.put("a", Frame("a", 100)); c.put("b", Frame("b", 100)); c.put("c", Frame("c", 100))
        assertEquals("a", c.get("a")?.name) // touch a: b is now the oldest
        c.put("d", Frame("d", 100))
        assertEquals(listOf("b"), released)
        assertNull(c.get("b"))
        assertEquals(300, c.heldBytes)
    }

    @Test
    fun whatIsOnScreenIsNeverFreedEvenOverBudget() {
        val released = mutableListOf<String>()
        val c = cache(150, released)
        c.put("shown", Frame("shown", 100)); c.show("shown")
        c.put("next", Frame("next", 100)) // over budget: the shown one stays, the newcomer is all that can go
        assertEquals(listOf("next"), released)
        assertSame(c.get("shown"), c.get("shown"))
        val big = Frame("big", 400)
        assertTrue(c.put("big", big, show = true)) // shown at once: kept even over budget
        // The old shown frame is no longer pinned, and the budget frees it.
        assertEquals(listOf("next", "shown"), released)
        assertEquals(400, c.heldBytes)
    }

    @Test
    fun aFrameBiggerThanTheWholeBudgetIsRefusedUnlessItIsShownAtOnce() {
        val released = mutableListOf<String>()
        val c = cache(100, released)
        assertFalse(c.put("huge", Frame("huge", 500)))
        assertEquals(listOf("huge"), released, "the caller's textures are freed, not leaked")
        assertNull(c.get("huge"))
    }

    @Test
    fun playAllCanPinSeveralFramesBeforeTheyAreRendered() {
        val released = mutableListOf<String>()
        val c = cache(100, released)
        c.put("old", Frame("old", 50))
        c.pin(listOf("t1", "t2"))
        assertTrue(c.put("t1", Frame("t1", 80)))
        assertTrue(c.put("t2", Frame("t2", 80)), "pinned frames are kept even past the budget")
        assertEquals(listOf("old"), released)
        c.pin(emptyList())
        assertEquals(listOf("old", "t1"), released)
    }

    @Test
    fun replacingAKeyFreesTheOldTexturesOnce() {
        val released = mutableListOf<String>()
        val c = cache(1_000, released)
        c.put("k", Frame("old", 10)); c.put("k", Frame("new", 10))
        assertEquals(listOf("old"), released)
        assertEquals("new", c.get("k")?.name)
    }

    @Test
    fun clearFreesEverythingExactlyOnceIncludingTheShownFrame() {
        val released = mutableListOf<String>()
        val c = cache(1_000, released)
        c.put("a", Frame("a", 10)); c.put("b", Frame("b", 10)); c.show("b")
        c.clear()
        c.clear()
        assertEquals(listOf("a", "b"), released.sorted())
        assertEquals(0, c.heldBytes)
        assertNull(c.get("b"))
    }
}
