package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Media Atlas v2 B3 steps 3-5: which tiles water keeps, and what settles first when the atlas is short of room. */
class MediaAtlasWaterTest {
    private fun k(x: Int, y: Int) = Tiles.key(x, y)
    private fun block(x0: Int, y0: Int, x1: Int, y1: Int) = (y0..y1).flatMap { y -> (x0..x1).map { x -> k(x, y) } }
    private val minMm = 0.002f
    private val eps = 0.05f

    @Test fun waterKeepsItselfAndItsNeighboursDryTilesAwayFromItMayLeave() {
        val w = MediaAtlasWater()
        val domain = block(0, 0, 5, 5)
        for (t in domain) w.observe(t, 0f, 0f, 0f, 0, minMm, eps)
        assertTrue(w.mustStay(domain, domain).isEmpty(), "no water: nothing has to stay")
        w.observe(k(2, 2), 0.2f, 0.5f, 1f, 0, minMm, eps)
        assertEquals(block(1, 1, 3, 3).toSet(), w.mustStay(domain, domain), "a wet tile and its 8 neighbours")
        // Damp paper (no standing water) still lends its dampness to its neighbours (the wick reads them).
        w.observe(k(2, 2), 0f, 0.3f, 0f, 0, minMm, eps)
        assertEquals(MediaAtlasWater.State.DAMP, w.state(k(2, 2)))
        assertEquals(9, w.mustStay(domain, domain).size)
        // Dampness too faint to see is dry: it no longer holds the tile (or its neighbours) in the atlas.
        w.observe(k(2, 2), 0f, MediaAtlasWater.DAMP_S, 0f, 0, minMm, eps)
        assertEquals(MediaAtlasWater.State.DRY, w.state(k(2, 2)))
        assertTrue(w.mustStay(domain, domain).isEmpty())
        w.observe(k(2, 2), 0f, 0.3f, 0f, 0, minMm, eps)
        // Neighbours are only kept as far as the water reads...
        assertEquals(setOf(k(2, 2), k(3, 2), k(2, 3), k(3, 3)), w.mustStay(domain, block(2, 2, 3, 3)))
        // ...and as far as its look reads, whatever the water does (a look reading a tile already gone drew wrong edges).
        assertEquals(block(1, 1, 3, 3).toSet(), w.mustStay(domain, block(2, 2, 3, 3), lookReach = 109))
        w.observe(k(2, 2), 0f, 0.3f, 0f, 0, minMm, eps, extent = intArrayOf(2 * 256 + 150, 2 * 256 + 150, 2 * 256 + 160, 2 * 256 + 160))
        assertEquals(setOf(k(2, 2)), w.mustStay(domain, setOf(k(2, 2)), lookReach = 90), "a pool in the middle of its tile reads no neighbour")
    }

    @Test fun aTileEnteringTheWaterIsWaterOnlyWhereWaterCanBe() {
        val w = MediaAtlasWater()
        w.touched(listOf(k(1, 1)), 0)
        w.entered(k(2, 2), nowMs = 0)                       // next to water: it may run in before it is measured
        w.entered(k(5, 5), nowMs = 0)                       // far from any: dry
        w.entered(k(9, 9), nowMs = 0, stored = true)        // its own stores hold water
        assertEquals(MediaAtlasWater.State.UNKNOWN, w.state(k(2, 2)))
        assertEquals(MediaAtlasWater.State.DRY, w.state(k(5, 5)))
        assertEquals(MediaAtlasWater.State.UNKNOWN, w.state(k(9, 9)))
        assertTrue(k(2, 2) in w.mustStay(listOf(k(1, 1), k(2, 2), k(5, 5)), block(0, 0, 6, 6)))
        assertTrue(k(5, 5) !in w.mustStay(listOf(k(1, 1), k(2, 2), k(5, 5)), block(0, 0, 6, 6)))
        w.observe(k(5, 5), 0.1f, 0f, 1f, 5, minMm, eps)
        w.entered(k(5, 5), nowMs = 9)
        assertEquals(MediaAtlasWater.State.WET, w.state(k(5, 5)), "entering again changes nothing")
    }

    @Test fun shortOfRoomTheFarthestWholeQuietComponentDriesFirst() {
        val w = MediaAtlasWater(quietMs = 2000)
        val domain = block(0, 0, 9, 0)
        for (t in domain) w.observe(t, 0f, 0f, 0f, 0, minMm, eps)
        // Two separate pools, the far one painted first (t = 0), the near one at 0.5 s, both still since; the pen is at the left.
        for (t in listOf(k(7, 0), k(8, 0))) w.observe(t, 0.1f, 0.4f, 0f, 0, minMm, eps)
        for (t in listOf(k(2, 0), k(3, 0))) w.observe(t, 0.1f, 0.4f, 0f, 500, minMm, eps)
        assertEquals(2, w.components(domain).size)
        val plan = w.plan(domain, domain, frame = setOf(k(0, 0)), held = emptySet(), capacity = 6, penX = 10.0, penY = 128.0, nowMs = 3000)
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(7, 0), k(8, 0)), drain = false)), plan, "the far pool, whole")
        assertEquals(MediaAtlasWater.State.WET, w.state(k(7, 0)), "planning changes nothing until the host has dried it")
        // At 1 s nothing has been still for 2 s: the oldest pool (the far one) still goes whole, never a tile of it (10-21).
        val early = w.plan(domain, domain, setOf(k(0, 0)), emptySet(), 6, 10.0, 128.0, nowMs = 1000)!!
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(7, 0), k(8, 0)), false)), early)
    }

    @Test fun connectedWaterIsNeverCutAQuietTileNextToFlowingWaterWaits() {
        val w = MediaAtlasWater(quietMs = 2000)
        val domain = block(0, 0, 9, 0)
        for (t in domain) w.observe(t, 0f, 0f, 0f, 0, minMm, eps)
        w.observe(k(5, 0), 0.1f, 0.4f, 0f, 0, minMm, eps)        // quiet since 0
        w.observe(k(6, 0), 0.1f, 0.4f, 1f, 2900, minMm, eps)     // still running at 2.9 s, connected to it
        val plan = w.plan(domain, domain, setOf(k(0, 0)), emptySet(), 4, 10.0, 128.0, nowMs = 3000)!!
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(5, 0), k(6, 0)), false)), plan,
            "no quiet component: the oldest pool goes whole, flowing or not; a tile of it alone made a straight edge (10-21)")
    }

    @Test fun waterUnderThePenNeverSettlesAndAFrameTooBigIsRefused() {
        val w = MediaAtlasWater()
        val domain = block(0, 0, 3, 0)
        for (t in domain) w.observe(t, 0f, 0f, 0f, 0, minMm, eps)
        w.observe(k(1, 0), 0.1f, 0.4f, 0f, 0, minMm, eps)
        assertNull(w.plan(domain, domain, frame = setOf(k(0, 0), k(1, 0)), held = emptySet(), capacity = 2, penX = 0.0, penY = 0.0, nowMs = 10_000))
    }

    @Test fun theBrushBringsADrainedTileBack() {
        val w = MediaAtlasWater()
        w.dried(listOf(k(3, 3)), drain = true)
        assertTrue(k(3, 3) in w.excluded)
        w.touched(listOf(k(3, 3)), 50)
        assertTrue(k(3, 3) !in w.excluded)
        assertEquals(MediaAtlasWater.State.WET, w.state(k(3, 3)))
    }
    @Test fun aLongWetTrailUnderThePenIsNeverCut() {
        // One continuous trail from (0,0) to (7,0), painted left to right; the pen is at the right end now. Cutting its old end
        // off tile by tile was the crease the owner saw (S-shaped wash, a sweep back up, 10-21): the trail stays whole, and a
        // separate older pool goes first.
        val w = MediaAtlasWater()
        val domain = block(0, 0, 7, 0) + listOf(k(0, 3))
        w.touched(listOf(k(0, 3)), 0)
        for (x in 0..7) w.touched(listOf(k(x, 0)), 100 + x * 300L)
        val frame = setOf(k(6, 0), k(7, 0))
        assertNull(w.plan(block(0, 0, 7, 0), block(0, 0, 7, 0), frame, emptySet(), capacity = 6, penX = 7.5 * 256, penY = 128.0, nowMs = 2400),
            "only the trail: nothing may go")
        val plan = w.plan(domain, domain, frame, emptySet(), capacity = 8, penX = 7.5 * 256, penY = 128.0, nowMs = 2400)!!
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(0, 3)), false)), plan, "the separate older pool, whole")
    }
    @Test fun quietMeansStoppedSpreadingNotNoFlow() {
        // A pool keeps a slow outflow feeding its drying edge for as long as it is wet: that is not "moving".
        val w = MediaAtlasWater(quietMs = 2000)
        val pool = intArrayOf(300, 300, 400, 400)
        w.touched(pool, 0)
        w.observe(k(1, 1), 0.2f, 0.5f, 0.3f, 300, minMm, flowEps = 1f, extent = intArrayOf(256, 256, 432, 432))   // still spreading
        w.observe(k(1, 1), 0.2f, 0.5f, 0.3f, 600, minMm, flowEps = 1f, extent = intArrayOf(256, 256, 448, 448))   // still spreading
        for (t in 900..3000 step 300) w.observe(k(1, 1), 0.2f, 0.5f, 0.3f, t.toLong(), minMm, flowEps = 1f, extent = intArrayOf(256, 256, 448, 448))
        val domain = block(0, 0, 3, 3)
        // Quiet 2.4 s after it stopped spreading at 0.6 s: a frame elsewhere that needs the room settles it whole.
        val plan = w.plan(domain, domain, setOf(k(3, 3)), emptySet(), capacity = 2, penX = 900.0, penY = 900.0, nowMs = 3000)!!
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(1, 1)), drain = false)), plan)
        // A drip runs faster than eps: moving, whatever its extent.
        w.observe(k(1, 1), 0.2f, 0.5f, 2.5f, 3300, minMm, flowEps = 1f, extent = intArrayOf(256, 256, 448, 448))
        assertEquals(listOf(MediaAtlasWater.Action(listOf(k(1, 1)), drain = false)),
            w.plan(domain, domain, setOf(k(3, 3)), emptySet(), capacity = 2, penX = 900.0, penY = 900.0, nowMs = 3400), "moving or not, whole")
    }

    @Test fun waterNotMeasuredYetStillGivesWayToTheStrokeBeingPainted() {
        // Just after the engine is made again every tile of old water is UNKNOWN (stored, not measured): nothing measured can
        // settle, and the stroke under the pen was refused frame after frame until that water dried (Note 9, 2026-10-20).
        val w = MediaAtlasWater()
        val old = block(4, 0, 7, 1)
        for (t in old) w.entered(t, nowMs = 0, stored = true)
        val frame = setOf(k(0, 0))
        val domain = old + frame
        val plan = w.plan(domain, domain, frame, emptySet(), capacity = 4, penX = 10.0, penY = 10.0, nowMs = 100)
        assertTrue(plan != null, "old water gives way")
        assertTrue(plan!!.flatMap { it.keys }.none { it in frame }, "never what the pen paints")
        assertEquals(old.toSet(), plan.flatMap { it.keys }.toSet(), "the old pool, whole")
        assertTrue(plan.none { it.drain })
    }

    @Test fun whilePaintingOnlyThePoolsByThePenRunTheRestPauseWhole() {
        // Three pools on one row: by the pen (tiles 0-1), close by (3), far (7-8). The owner's crowded drawing ran them all.
        val w = MediaAtlasWater()
        val domain = block(0, 0, 9, 0)
        w.touched(listOf(k(0, 0), k(1, 0)), 0); w.touched(listOf(k(3, 0)), 0); w.touched(listOf(k(7, 0), k(8, 0)), 0)
        val frame = setOf(k(1, 0), k(2, 0))
        val (paused, resumed) = w.schedule(domain, domain, frame, emptySet(), painting = true, capacity = 99, penX = 1.5 * 256, penY = 128.0)
        assertEquals(setOf(k(7, 0), k(8, 0)), paused, "the far pool pauses, whole")
        assertTrue(resumed.isEmpty())
        assertEquals(setOf(k(7, 0), k(8, 0)), w.paused)
        assertTrue(k(8, 0) !in w.mustStay(domain, block(0, 0, 4, 0)), "a paused pool need not stay")
        // The pen lifts: everything runs again.
        val (p2, r2) = w.schedule(domain, domain, emptySet(), emptySet(), painting = false, capacity = 99, penX = 1.5 * 256, penY = 128.0)
        assertTrue(p2.isEmpty()); assertEquals(setOf(k(7, 0), k(8, 0)), r2); assertTrue(w.paused.isEmpty())
    }

    @Test fun withThePenUpTheNearestPoolsRunFirstAsFarAsRoomAllows() {
        val w = MediaAtlasWater()
        val domain = block(0, 0, 9, 0)
        w.touched(listOf(k(0, 0)), 0); w.touched(listOf(k(4, 0)), 0); w.touched(listOf(k(8, 0)), 0)
        // Each lone wet tile keeps itself and its neighbours: 2 or 3 tiles. Room for the two nearest the pen only.
        w.schedule(domain, domain, emptySet(), emptySet(), painting = false, capacity = 5, penX = 10.0, penY = 128.0)
        assertEquals(setOf(k(8, 0)), w.paused, "the farthest waits")
        assertTrue(k(0, 0) !in w.paused && k(4, 0) !in w.paused)
    }

    @Test fun aPoolUnderThePenTooBigForTheRoomSetsAsideItsFarTilesNotTheStroke() {
        // One pool ten tiles long; the pen paints at its left end; room for six tiles. It used to be refused.
        val w = MediaAtlasWater()
        val domain = block(0, 0, 9, 0)
        w.touched(domain, 0)
        val frame = setOf(k(0, 0))
        val (aside, _) = w.schedule(domain, domain, frame, emptySet(), painting = true, capacity = 6, penX = 128.0, penY = 128.0)
        assertTrue(w.paused.isEmpty(), "the pool is not paused whole")
        assertTrue(aside.isNotEmpty() && aside == w.setAside, "its far tiles wait")
        assertTrue(w.setAside.none { it == k(0, 0) || it == k(1, 0) }, "never what the pen paints, nor beside it")
        assertTrue(k(9, 0) in w.setAside, "the farthest first")
        assertTrue((frame + w.mustStay(domain, domain)).size <= 6, "and the rest fits")
        // Room again: everything runs.
        val (_, back) = w.schedule(domain, domain, frame, emptySet(), painting = true, capacity = 99, penX = 128.0, penY = 128.0)
        assertTrue(w.setAside.isEmpty()); assertEquals(aside, back)
    }

    @Test fun withABlockHostThePenUpRunsEveryPoolWhateverTheRoom() {
        // L2 (12-11, queues 97/99): a host that runs water too big for it block by block (the atlas's park, aside = false)
        // must decide what runs exactly as a roomy atlas does, or the same strokes give different pixels. The squeezed run
        // paused its far pools with the pen up (4 tiles, "water: 22 resident ... 4 paused"); the roomy run paused none.
        fun pausedWith(capacity: Int): Set<Long> {
            val w = MediaAtlasWater()
            val domain = block(0, 0, 9, 0)
            w.touched(listOf(k(0, 0)), 0); w.touched(listOf(k(4, 0)), 0); w.touched(listOf(k(8, 0)), 0)
            w.schedule(domain, domain, emptySet(), emptySet(), painting = false, capacity = capacity, penX = 10.0, penY = 128.0, aside = false)
            return w.paused.toSet()
        }
        assertEquals(pausedWith(99), pausedWith(5), "a small atlas with blocks runs the same pools as a roomy one")
        assertTrue(pausedWith(5).isEmpty(), "with the pen up every pool runs (blocks take what does not fit)")
    }

    @Test fun waterThatOnlyLeftForRoomDoesNotStartAgainWhenItComesBack() {
        val w = MediaAtlasWater()
        assertTrue(w.startsAgain(k(0, 0), running = true), "stored water met for the first time")
        w.touched(listOf(k(0, 0)), 0)
        assertFalse(w.startsAgain(k(0, 0), running = true), "it was running all along")
        assertTrue(w.startsAgain(k(0, 0), running = false), "everything had stopped")
        w.reset()
        assertTrue(w.startsAgain(k(0, 0), running = true))
    }

    @Test fun thePoolUnderThePenNeverPausesEvenShortOfRoom() {
        val w = MediaAtlasWater()
        val domain = block(0, 0, 9, 0)
        w.touched(listOf(k(0, 0), k(1, 0), k(2, 0)), 0)
        w.schedule(domain, domain, setOf(k(1, 0)), emptySet(), painting = true, capacity = 1, penX = 300.0, penY = 128.0)
        assertTrue(w.paused.isEmpty(), "too big for the room, but it is what the pen paints: the host refuses or splits, never pauses it")
    }
}
