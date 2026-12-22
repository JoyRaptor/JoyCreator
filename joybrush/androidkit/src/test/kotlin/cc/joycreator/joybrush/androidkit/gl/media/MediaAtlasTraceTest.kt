package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.paint.Tiles
import java.nio.FloatBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** L2: the trace names the first tile that differs, and the tiles the roomy atlas moves while the squeezed one has let them go. */
class MediaAtlasTraceTest {
    private val a = Tiles.key(0, 0)
    private val b = Tiles.key(1, 0)
    private fun tile(at: Int = 0, v: Float = 0f): MediaAtlasTrace.Blocks {
        val px = FloatArray(32 * 32 * 4); px[at * 4] = v
        return MediaAtlasTrace.blocks(FloatBuffer.wrap(px), 32)
    }

    @Test fun aTracedRunMayStopAtTheTracesLastFrame() {
        val t = MediaAtlasTrace(5, 9)
        assertEquals(listOf(false, false, true, true), listOf(1, 8, 9, 10).map(t::over))
        assertEquals(true, t.wants(9))   // the last frame is compared before the run stops
    }

    @Test fun theSameWaterIsNoDifference() {
        val t = MediaAtlasTrace(1, 3)
        for (f in 1..3) t.roomy(f, mapOf(a to "WET", b to "DRY")) { _, _ -> tile(5, 1f) }
        for (f in 1..3) t.squeezed(f, mapOf(a to "WET")) { _, _ -> tile(5, 1f) }
        assertEquals(-1, t.firstDiffFrame)
        assertEquals(0, t.movedAwayTiles, "the tile let go stood still in the roomy run too")
        assertTrue(t.compared > 0)
    }

    @Test fun aTileTheRoomyRunMovesWhileItIsAwayIsNamed() {
        val t = MediaAtlasTrace(1, 3)
        for (f in 1..3) t.roomy(f, mapOf(a to "WET", b to "DRY")) { k, _ -> if (k == b) tile(5, 0.001f * f) else tile() }
        for (f in 1..3) t.squeezed(f, mapOf(a to "WET")) { _, _ -> tile() }
        assertEquals(1, t.movedAwayTiles)
        assertTrue("frame 2 tile 1,0 w0" in t.movedAway.first() && "DRY" in t.movedAway.first(), t.movedAway.first())
    }

    @Test fun theFirstDifferenceSaysWhereAndWhichNeighbourIsGone() {
        val t = MediaAtlasTrace(1, 3)
        for (f in 1..3) t.roomy(f, mapOf(a to "WET", b to "DRY")) { _, _ -> tile(31, 1f) }
        for (f in 1..3) t.squeezed(f, mapOf(a to "WET")) { _, _ -> tile(31, if (f == 1) 1f else 2f) }
        assertEquals(2, t.firstDiffFrame)
        assertEquals(2, t.firstDiff.size, "one line a plane, of the first frame only")
        assertTrue("x 15..15 y 0..0" in t.firstDiff[0] && "(1,0) DRY" in t.firstDiff[0], t.firstDiff[0])
    }
}
