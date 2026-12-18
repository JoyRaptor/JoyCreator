package cc.joycreator.joybrush.androidkit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** L6: a graphics start that throws must not end the GL thread (it ends the app); it is told once and tried again. */
class GraphicsStartTest {
    @Test fun aFailedStartIsToldOnceAndTriedAgainAfterAGapUpToItsLimit() {
        var calls = 0
        val told = ArrayList<String>()
        val g = GraphicsStart(tries = 3, gapMs = 1000) { told += it }
        val failing = { calls++; throw IllegalStateException("shader did not compile") }
        assertFalse(g.start(0L, failing))
        assertEquals(1, told.size, "said once")
        assertFalse(g.retryDue(500L))
        assertTrue(g.retryDue(1000L))
        assertFalse(g.start(1000L, failing))
        assertFalse(g.start(2000L, failing))
        assertFalse(g.retryDue(9000L), "three tries, then it stops")
        assertEquals(3, calls)
        assertEquals(1, told.size)
    }

    @Test fun aLaterStartThatWorksClearsTheFailure() {
        val g = GraphicsStart(tries = 3, gapMs = 1000) { }
        assertFalse(g.start(0L) { throw RuntimeException("no memory") })
        assertTrue(g.start(1000L) { })
        assertFalse(g.retryDue(5000L))
        assertFalse(g.failed)
        // A new context (onSurfaceCreated) starts the count again.
        assertFalse(g.start(6000L) { throw RuntimeException("again") })
        assertTrue(g.retryDue(7000L))
    }

    @Test fun anOutOfMemoryErrorIsNotSwallowed() {
        val g = GraphicsStart(tries = 3, gapMs = 1000) { }
        var threw = false
        try { g.start(0L) { throw OutOfMemoryError("java heap") } } catch (e: OutOfMemoryError) { threw = true }
        assertTrue(threw)
    }
}
