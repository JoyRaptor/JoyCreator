package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Still pools step less often (ATL-e step 3, tasks/joybrush/specs/WATER_POOL_RATES_20261222.md): [WaterCull.schedule].
 * The crease the owner saw (10-21, 10-23) was one body of water stepping at two rates; these check a pool is only ever left
 * out whole, that a pool sharing a coarse square with running water is woken, that brush water wakes it, and that blocks
 * that start to sit out are reported once (their halves are made equal then).
 */
class WaterPoolRatesTest {
    private val bw = 39; private val bh = 80
    private val whole = intArrayOf(0, 0, 624, 1280)

    /** A measurement: water (0.2 mm) in [wet] blocks, and [flow] mm/s outflow in [running] ones. */
    private fun measure(wet: List<Pair<Int, Int>>, running: List<Pair<Int, Int>> = emptyList(), flow: Float = 3f): FloatArray {
        val a = FloatArray(bw * bh * 4)
        for ((x, y) in wet) { a[(y * bw + x) * 4] = 0.2f; a[(y * bw + x) * 4 + 2] = 0.3f }
        for ((x, y) in running) a[(y * bw + x) * 4 + 2] = flow
        return a
    }
    private fun block(x0: Int, y0: Int, x1: Int, y1: Int) = (y0 until y1).flatMap { y -> (x0 until x1).map { it to y } }
    private fun skipped(p: WaterCull.Plan, x: Int, y: Int) = p.skip[y * bw + x]

    // A still pool at the top of the page, a running drip at the bottom: far apart.
    private val pool = block(4, 4, 10, 10)
    private val drip = block(20, 60, 24, 70)

    private fun settled(): WaterCull {
        val c = WaterCull(bw, bh)
        repeat(WaterCull.HOLD + WaterCull.STILL_READINGS) { c.reading(measure(pool + drip, running = drip), 0.1f) }
        return c
    }

    @Test fun aStillPoolSitsOutTwoFramesInThreeAndTheDripNever() {
        val c = settled()
        for (f in 0L until 6L) {
            val p = c.schedule(f, 3)
            assertEquals(f % 3 != 0L, skipped(p, 6, 6), "frame $f: the still pool")
            assertFalse(skipped(p, 21, 65), "frame $f: the running drip always steps")
            c.applied(p.skip)
        }
    }

    @Test fun aPoolIsLeftOutWholeOrNotAtAll() {
        val c = settled()
        val p = c.schedule(1, 3)
        val inPool = (0 until bw * bh).filter { i -> pool.any { (x, y) -> y * bw + x == i } }
        assertTrue(inPool.all { p.skip[it] }, "every live block of the still pool sits out together")
        // And the parts drawn never reach into it.
        val parts = c.parts(whole, skip = p.skip)!!
        for ((x, y) in pool) assertFalse(parts.any { x * 16 >= it[0] && x * 16 < it[2] && y * 16 >= it[1] && y * 16 < it[3] }, "block ($x, $y) drawn")
        for ((x, y) in drip) assertTrue(parts.any { x * 16 >= it[0] && x * 16 < it[2] && y * 16 >= it[1] && y * 16 < it[3] }, "drip block ($x, $y) left out")
    }

    @Test fun waterThatTouchesRunningWaterIsOnePoolAndNeverPauses() {
        // A still wash with a drip running out of its bottom edge: the same pool, so none of it sits out.
        val c = WaterCull(bw, bh)
        val wash = block(4, 4, 14, 14); val tail = block(8, 14, 10, 24)
        repeat(6) { c.reading(measure(wash + tail, running = tail), 0.1f) }
        val p = c.schedule(1, 3)
        assertFalse(p.any, "a pool with running water in it steps at full rate everywhere")
    }

    @Test fun aStillPoolInARunningPoolsCoarseSquareIsWoken() {
        // Separate pools (their rings do not touch) inside one 4 x 4 square of blocks: the square is drawn, so both run.
        val c = WaterCull(bw, bh)
        // With reach 0 the ring is one block: (0,0) grows to 0..1 and (6,6) to 5..7, so two pools; at coarse = 8 one square.
        val a = listOf(0 to 0)
        val far = listOf(6 to 6)
        repeat(6) { c.reading(measure(a + far, running = a), 0.1f) }
        val p = c.schedule(1, 3, coarse = 8)
        assertFalse(skipped(p, 6, 6), "a pool that shares a square with running water is woken")
        val q = c.schedule(1, 3, coarse = 4)
        assertTrue(skipped(q, 6, 6), "in its own square it sits out")
    }

    @Test fun brushWaterWakesAPoolAtOnce() {
        val c = settled()
        assertTrue(skipped(c.schedule(1, 3), 6, 6))
        c.wetted(5 * 16f, 5 * 16f, 6 * 16f, 6 * 16f)
        assertFalse(skipped(c.schedule(1, 3), 6, 6), "the brush put water in it")
        // It stays awake until it is found still again: the measurement that saw the brush water does not count.
        c.reading(measure(pool + drip, running = drip), 0.1f)
        assertFalse(skipped(c.schedule(1, 3), 6, 6), "the measurement with the brush water in it")
        repeat(WaterCull.STILL_READINGS - 1) { c.reading(measure(pool + drip, running = drip), 0.1f) }
        assertFalse(skipped(c.schedule(1, 3), 6, 6), "not still long enough yet")
        c.reading(measure(pool + drip, running = drip), 0.1f)
        assertTrue(skipped(c.schedule(1, 3), 6, 6))
    }

    @Test fun blocksStartingToSitOutAreReportedOnce() {
        val c = settled()
        val p1 = c.schedule(1, 3)
        assertTrue(p1.pause.isNotEmpty(), "the pool's halves are made equal before it first sits out")
        val cells = p1.pause.sumOf { (it[2] - it[0]) * (it[3] - it[1]) }
        assertTrue(cells >= pool.size * 256, "at least the pool's own blocks ($cells cells)")
        c.applied(p1.skip)
        assertTrue(c.schedule(2, 3).pause.isEmpty(), "still sitting out: nothing more to copy")
        c.applied(c.schedule(3, 3).skip)   // frame 3 runs it
        assertTrue(c.schedule(4, 3).pause.isNotEmpty(), "after running it is made equal again before sitting out")
    }

    @Test fun offOrUnmeasuredLeavesNothingOut() {
        assertFalse(WaterCull(bw, bh).schedule(1, 3).any, "nothing measured yet")
        assertFalse(settled().schedule(1, 1).any, "every frame: the trial off")
    }
}
