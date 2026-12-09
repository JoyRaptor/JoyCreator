package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.layers.LayerBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaAtlasMemoryTest {
    private val slot = 256 * 256

    @Test
    fun aSlotWithEverythingMadeCostsWhatTheNote9Measured() {
        // memoryReport on the Note 9 with the input doubled at RGBA16F: 15,400,960 bytes per slot (235 B per px).
        val w = 256; val h = 256
        val all = MediaAtlasMemory.dryBytes(w, h) + MediaAtlasMemory.deltaBytes(w, h) + MediaAtlasMemory.bakeBytes(w, h, false) +
            MediaAtlasMemory.waterBytes(w, h, 1, capInput = false) + MediaAtlasMemory.lookBytes(w, h)
        assertEquals(15_400_960L, all)
        assertEquals(100L * slot, MediaAtlasMemory.dryBytes(w, h))
    }

    @Test
    fun theParkAtItsDefaultIsAbout138MB() {
        assertEquals(24L * 92 * slot, MediaAtlasMemory.parkBytes(24, 1))
        assertEquals(0L, MediaAtlasMemory.parkBytes(-1, 1))
    }

    @Test
    fun theSmallestAtlasIsTwentyFourSlots() {
        assertEquals(24L * 100 * slot, MediaAtlasMemory.minAtlasDryBytes())
        assertEquals(24L * (112 + 11) * slot, MediaAtlasMemory.minAtlasWaterBytes(false))
        assertTrue(MediaAtlasMemory.minAtlasWaterBytes(true) < MediaAtlasMemory.minAtlasWaterBytes(false), "coarse water is cheaper")
    }

    @Test
    fun waterOnABigAtlasIsRefusedWhereTheOldWindowCountLetItThrough() {
        // The review's case (E3): 600 MB free, a 226 MB threshold. The old check asked 108 MB for water and let it through;
        // a 36-slot atlas's water and bakes are ~280 MB, the park up to ~145 MB more.
        val mb = 1L shl 20
        val w = 6 * 256; val h = 6 * 256
        val need = MediaAtlasMemory.waterBytes(w, h, 1, false) + MediaAtlasMemory.bakeBytes(w, h, false) + MediaAtlasMemory.parkBytes(24, 1)
        assertTrue(LayerBudget.windowFits(600 * mb, 226 * mb, true, LayerBudget.MEDIA_WINDOW_DRY_BYTES), "the old count")
        assertFalse(LayerBudget.fits(600 * mb, 226 * mb, need))
        assertTrue(LayerBudget.fits(2760 * mb, 226 * mb, need), "a Note 9 with 2.76 GB free still makes it")
        assertTrue(LayerBudget.fits(0, 0, 0))
    }
}
