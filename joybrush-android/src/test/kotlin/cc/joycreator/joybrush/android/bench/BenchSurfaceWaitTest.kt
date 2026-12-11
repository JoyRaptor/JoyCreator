package cc.joycreator.joybrush.android.bench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DRG-e queue 343 (Note 9, 12-11): the lineParity bench logged "brushes available" and then nothing for 12 minutes; the
 * phone was on the launcher within 20 s (runner-note9.log) and at the end (bigline-end.png). With the screen not in front
 * the drawing surface never came, and the bench asked for it every 200 ms forever without a word: no row, no `done`.
 * A bench must always end with a row. These run the wait on a fake clock.
 */
class BenchSurfaceWaitTest {
    private var clock = 0L
    private val queue = ArrayList<Pair<Long, () -> Unit>>()
    private val said = ArrayList<String>()

    private fun wait(ready: () -> Boolean) = BenchSurfaceWait(ready, { d, step -> queue.add(clock + d to step) }, { clock }, { said.add(it) })

    /** Runs the posted steps in time order until [untilMs] or nothing is left. */
    private fun runUntil(untilMs: Long) {
        while (queue.isNotEmpty()) {
            val next = queue.minByOrNull { it.first }!!
            if (next.first > untilMs) return
            queue.remove(next)
            clock = next.first
            next.second()
        }
    }

    @Test fun aSurfaceThatNeverComesEndsTheWaitWithAReasonAndStopsPolling() {
        var readyCalls = 0; val gaveUp = ArrayList<String>()
        wait { false }.await(onReady = { readyCalls++ }, onGiveUp = { gaveUp.add(it) })
        runUntil(15 * 60_000L)   // longer than queue 343's 12 minutes
        assertEquals(0, readyCalls)
        assertEquals("the wait must end exactly once", 1, gaveUp.size)
        assertTrue(gaveUp[0], gaveUp[0].contains("surface"))
        assertTrue("it gives up within the limit, at ${clock} ms", clock <= BenchSurfaceWait.LIMIT_MS + BenchSurfaceWait.POLL_MS)
        assertTrue("nothing keeps polling after the give-up", queue.isEmpty())
    }

    @Test fun theLongWaitSaysSoAsItGoes() {
        wait { false }.await(onReady = {}, onGiveUp = {})
        runUntil(15 * 60_000L)
        assertTrue("heartbeat lines while waiting: $said", said.count { it.contains("waiting for the drawing surface") } >= 2)
    }

    @Test fun aSurfaceThatComesStartsTheRunOnceAndNeverGivesUp() {
        var readyCalls = 0; val gaveUp = ArrayList<String>()
        wait { clock >= 3_000L }.await(onReady = { readyCalls++ }, onGiveUp = { gaveUp.add(it) })
        runUntil(15 * 60_000L)
        assertEquals(1, readyCalls)
        assertTrue(gaveUp.isEmpty())
        assertTrue(queue.isEmpty())
    }
}
