package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.brush.TestStroke
import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * BUI-c, wet oil on the brush settings stage (12-10 probe, queue 83, Z Fold 4): a 1008 x 354 stage, a 4 x 3 slot preview
 * atlas, Oil round laid with its thinner. Thinner 0 laid the whole test; thinner 1-3 laid the four marks and never the curve.
 */
class MediaPreviewAtlasTest {
    private val stageW = 1008
    private val stageH = 354
    private val sizePx = 12f
    /** A 4 x 3 atlas: 12 slots, the last the zero slot, one kept for staging. */
    private val capacity = MediaAtlasSlots(4 * 3 - 1, 1L, 11L).capacity

    /** The tiles the marks' thinner water holds and reads: their dabs + 48 px (MediaLayerEngine.wetNeed), WET_REACH round. */
    private fun marksWater(): Set<Long> {
        val pts = TestStroke.marks(stageW, stageH, sizePx).flatten()
        val pad = 48.0
        return MediaAtlasPlacement.tiles(pts.minOf { it.x } - pad, pts.minOf { it.y } - pad, pts.maxOf { it.x } + pad, pts.maxOf { it.y } + pad,
            MediaAtlasPlacement.WET_REACH).toSet()
    }

    @Test
    fun theCurveStartingBesideTheMarksWaterIsNotRefusedByTheStartsPreload() {
        assertEquals(10, capacity)
        val water = marksWater()
        assertEquals(9, water.size, "the phone logged 9 tiles that hold water or are within its reach")
        val pen = TestStroke.pen(stageW, stageH, sizePx).first()
        val x = pen.x.toDouble(); val y = pen.y.toDouble()
        val ring = MediaAtlasPlacement.tiles(x, y, x + 1, y + 1, Tiles.SIZE)
        val own = MediaAtlasPlacement.tiles(x, y, x + 1, y + 1, 0)
        // The cause: MediaAtlas.place held the pen's 3 x 3 ring beside the water's 9 tiles, 12 areas of 10, and threw; the stroke
        // was refused at its start (MediaCanvas.begin), in words the bench never listened for.
        assertFalse(MediaAtlasPlacement.fits(capacity, ring.toSet(), water))
        val load = MediaAtlasPlacement.startLoad(ring, own, capacity, water)
        assertTrue(MediaAtlasPlacement.fits(capacity, load.toSet(), water), "what the start loads must fit beside the water")
        assertEquals(own, load, "the pen's own tile, not its ring")
    }

    @Test
    fun aStartWithRoomStillLoadsTheWholeRing() {
        val ring = MediaAtlasPlacement.tiles(300.0, 300.0, 301.0, 301.0, Tiles.SIZE)
        val own = MediaAtlasPlacement.tiles(300.0, 300.0, 301.0, 301.0, 0)
        assertEquals(ring, MediaAtlasPlacement.startLoad(ring, own, capacity, emptySet()))
        assertEquals(ring, MediaAtlasPlacement.startLoad(ring, own, 64, marksWater()), "a drawing-sized atlas loads the ring as before")
        val full = (0 until capacity).map { Tiles.key(20 + it, 20) }.toSet()
        assertEquals(emptyList(), MediaAtlasPlacement.startLoad(ring, own, capacity, full), "no room at all: nothing loaded, nothing refused")
    }

    @Test
    fun aPreviewsWaterStaysNearTheSizeTheStageWasSignedFor() {
        val mb = { b: Long -> b shr 20 }
        // The phone's own count: 86 MB dry (Oil round), 170 MB once its water was made at full resolution for all 12 slots.
        assertEquals(86L, mb(MediaPreviewAtlas.bytes(4, 3, water = false)))
        val w = 4 * MediaAtlasDraw.SIDE; val h = 3 * MediaAtlasDraw.SIDE
        assertEquals(170L, mb(MediaPreviewAtlas.bytes(4, 3, water = false) + MediaAtlasMemory.waterBytes(w, h, 1, capInput = false)))
        // Sized like a drawing's atlas, its water and park at their most came to 308 MB (the 24-unit park alone 138 MB).
        assertEquals(308L, mb(MediaPreviewAtlas.bytes(4, 3, water = false) + MediaAtlasMemory.waterBytes(w, h, 1, capInput = false) +
            MediaAtlasMemory.parkBytes(24, 1)))
        // A preview's own: coarse water (the atlas with water 117 MB; the session signed ~110 MB) and one 8-tile park chunk.
        assertTrue(MediaPreviewAtlas.COARSE_WATER)
        assertEquals(117L, mb(MediaPreviewAtlas.bytes(4, 3, water = true) - MediaAtlasMemory.parkBytes(MediaPreviewAtlas.PARK_UNITS, 2)))
        val most = mb(MediaPreviewAtlas.bytes(4, 3, water = true))
        assertTrue(most <= 147, "a 4 x 3 preview with water and a full park: $most MB")
    }

    @Test
    fun aPreviewsWaterStopsSoonAfterThePenLifts() {
        // Queue 87 (Note 9, 12-10): thinner 1-3 drew the whole wet curve but stayed busy past 33 s, because running water stops
        // only after 240 simulated seconds with no brush input (MediaLayerEngine.wetFrame). A settings preview must not keep the
        // GPU simulating water for minutes; it settles after 10 simulated seconds. A drawing keeps its 240.
        assertEquals(10.0, MediaPreviewAtlas.maxWetSeconds(preview = true))
        assertEquals(240.0, MediaPreviewAtlas.maxWetSeconds(preview = false))
        assertTrue(MediaPreviewAtlas.maxWetSeconds(preview = true) < MediaPreviewAtlas.maxWetSeconds(preview = false))
    }
}
