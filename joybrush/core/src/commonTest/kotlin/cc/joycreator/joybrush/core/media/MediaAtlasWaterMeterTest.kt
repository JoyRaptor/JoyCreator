package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L2 (B2): the water's pause, dry and split decisions must not depend on where its tiles happen to be. The same water,
 * measured through a roomy atlas (every tile in a slot, never moving) and a squeezed one (three slots, tiles moving every
 * frame, some parked, the rest in their stores), must give the same ledger frame by frame. Device evidence (queue 101,
 * 12-11): the squeezed run counted 44 wet tiles where the roomy one counted 21, and paused 0 pools while painting against 13.
 */
class MediaAtlasWaterMeterTest {
    private fun k(x: Int, y: Int) = Tiles.key(x, y)
    private val minMm = 0.002f
    private val eps = 1f
    private val n = MediaAtlasWaterMeter.BLOCKS
    private val poolA = listOf(k(0, 0), k(1, 0))
    private val poolB = listOf(k(4, 0), k(5, 0))
    private val domain = (0..6).map { k(it, 0) }
    private val reads = (-1..7).flatMap { x -> (-1..1).map { y -> k(x, y) } }

    /** The water as it is at frame [f], whatever holds it: pool A runs throughout; pool B stands still and dries at frame 20. */
    private fun truth(key: Long, f: Int): FloatArray {
        val a = FloatArray(n * n * 4)
        val wet = key in poolA || (key in poolB && f < 20)
        if (wet) for (b in 0 until n * n) { a[b * 4] = 0.2f; a[b * 4 + 1] = 0.5f; a[b * 4 + 2] = if (key in poolA) 2f else 0f }
        return a
    }

    /** The host's loop (MediaAtlas: admit, then measureWater at the frame's end), with [residency] saying where tiles are. */
    private fun run(residency: (Int) -> Pair<Map<Long, Int>, Map<Long, Int>>): List<String> {
        val water = MediaAtlasWater()
        val meter = MediaAtlasWaterMeter()
        var readings: Map<Long, FloatArray> = emptyMap()
        val log = ArrayList<String>()
        for (f in 0 until 120) {
            val now = f * 16L
            val painting = f in 40 until 80
            val frame = if (painting) setOf(k(0, 0)) else emptySet()
            if (f == 0) water.touched(poolA + poolB, now)
            if (painting) { water.touched(frame, now); meter.brushed(frame) }
            for (key in domain) if (water.state(key) == null) water.entered(key, now)
            water.schedule(domain, reads, frame, emptySet(), painting, capacity = 99, penX = 128.0, penY = 128.0, nowMs = now, aside = false)
            val measured = water.mustStay(domain, reads, 0)
            val (resident, parked) = residency(f)
            for (key in meter.take(resident).keys) MediaAtlasWaterMeter.observe(water, key, readings.getValue(key), { i, j -> (j * n + i) * 4 }, now, minMm, eps)
            // The GPU reads each tile where the meter says it is: its water is the same wherever it waits.
            if (f % 8 == 0) readings = meter.request(measured, resident, parked).mapValues { (key, _) -> truth(key, f) }
            log += "frame $f: paused ${water.paused.sorted()}; states " + reads.joinToString(" ") { "${Tiles.tx(it)},${Tiles.ty(it)}=${water.state(it)}" } +
                "; must stay ${water.mustStay(domain, reads, 0).sorted()}; components ${water.components(domain)}"
        }
        return log
    }

    @Test fun theSameWaterGivesTheSameDecisionsInARoomyAndASqueezedAtlas() {
        val roomy = run { _ -> reads.withIndex().associate { (i, key) -> key to i } to emptyMap() }
        val squeezed = run { f ->
            // Three slots, the tiles in them changing every frame; the next four parked; the rest in their stores.
            val order = reads.indices.map { reads[(it + f * 5) % reads.size] }
            order.take(3).withIndex().associate { (i, key) -> key to i } to order.drop(3).take(4).withIndex().associate { (i, key) -> key to i }
        }
        assertTrue("4,0=DRY" in roomy.last() && "5,0=DRY" in roomy.last(), "the roomy atlas saw pool B dry: ${roomy.last()}")
        for (f in roomy.indices) assertEquals(roomy[f], squeezed[f], "frame $f: the squeezed atlas decided otherwise")
    }

    @Test fun aMeasurementSpeaksForEveryTileTheRulesNeedWhereverItIsButNotForFreshBrushWater() {
        val meter = MediaAtlasWaterMeter()
        val asked = meter.request(listOf(k(0, 0), k(1, 0), k(2, 0)), resident = mapOf(k(0, 0) to 4, k(9, 9) to 5), parked = mapOf(k(1, 0) to 0))
        assertEquals(mapOf(k(0, 0) to MediaAtlasWaterMeter.Source.Slot(4), k(1, 0) to MediaAtlasWaterMeter.Source.Park(0),
            k(2, 0) to MediaAtlasWaterMeter.Source.Stores), asked, "each where it is; a resident tile the rules do not need is not read")
        meter.brushed(listOf(k(1, 0)))
        // Moved since (another slot, back in the park, out to its stores): the reading still describes it when it was read.
        assertEquals(setOf(k(0, 0), k(2, 0)), meter.take(resident = mapOf(k(0, 0) to 7)).keys)
        assertEquals(emptyMap(), meter.take(emptyMap()), "one measurement, taken once")
    }
}
