package cc.joycreator.joybrush.core.media

import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.layers.LayerBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Lead's store-format ruling (2026-10-07): lazy stores per medium, a ground beside them (R51), a ceiling in words. */
class MediaBudgetTest {
    @Test fun eachMediumCreatesOnlyTheStoresItWrites() {
        assertEquals(listOf("paper"), MediaStores.forMedium(MEDIUM_DRY))
        assertFalse("paper" in MediaStores.forMedium(MEDIUM_WET), "a watercolour stroke makes no paper tiles")
        assertEquals(listOf("p0", "p1"), MediaStores.forMedium(MEDIUM_PASTE))
        assertTrue(MediaStores.WATER.all { it in MediaStores.forMedium(MEDIUM_PASTE, thinned = true) }, "thinned oil carries water")
        for (m in listOf(MEDIUM_DRY, MEDIUM_WET, MEDIUM_PASTE)) assertTrue(MediaStores.forMedium(m).all { it in MediaStores.ALL })
    }

    @Test fun aStoreTileIsHalfFloatsAtRest() {
        assertEquals(512 * 1024, MediaStores.tileBytes(256))
        assertEquals(".f16", MediaStores.EXT)
    }

    @Test fun theGroundIsRgba8AndPartOfThePayload() {
        assertEquals(256 * 1024, MediaStores.tileBytes(256, MediaStores.GROUND), "the ground is a look tile's size")
        assertEquals(512 * 1024, MediaStores.tileBytes(256, "p0"))
        assertEquals(MediaStores.ALL + "g", MediaStores.PAYLOAD)
        assertEquals("L1" to "g", MediaStores.parse("L1#g"))
        assertEquals(null, MediaStores.parse("L1#mask"), "a mask is not a payload")
    }

    @Test fun aDrawingTooBigToOpenAgainStopsTakingNewPaintInWords() {
        val heap = 512L shl 20
        val tile = 256L * 256 * 4
        // Measured on the Note 9 (ATL-j, 12-19): a drawing of 989 picture tiles and 206 paint tiles (about 350 MB) saved and opened again;
        // one of about 1,860 picture tiles saved (heap 181 MB while writing) but could not be opened again.
        val limit = LayerBudget.reopenBudgetBytes(heap)
        assertTrue(limit in (350L shl 20)..(420L shl 20), "the line sits between what opened and what did not: $limit")
        val opened = LayerBudget.reopenCostBytes(989, 206L * 512 * 1024, LayerBudget.savePaintBudgetBytes(heap))
        assertTrue(opened < limit, "the 989-tile drawing that opened again is under the line")
        val didNot = LayerBudget.reopenCostBytes(1857, 206L * 512 * 1024, LayerBudget.savePaintBudgetBytes(heap))
        assertTrue(didNot > limit, "the 1857-tile drawing that could not be opened is over it")
        assertEquals(tile * 10, LayerBudget.reopenCostBytes(10, 0L, 0L))
        // The paint counts only as much as a save keeps of it.
        assertEquals(tile + (128L shl 20), LayerBudget.reopenCostBytes(1, 900L shl 20, 128L shl 20))
        assertEquals(LayerBudget.reopenBudgetBytes(0L), LayerBudget.reopenBudgetBytes(-1L), "a phone that does not say its heap gets a floor")
        val said = LayerBudget.reopenFullMessage()
        assertTrue(listOf("MB", "memory", "heap", "tile").none { it in said }, said)
    }

    @Test fun theMediaCeilingIs384MbOnASixGbPhoneAndSaysSo() {
        assertEquals(384L shl 20, LayerBudget.mediaBudgetBytes(6L shl 30))
        assertEquals(LayerBudget.MIN_MEDIA_BYTES, LayerBudget.mediaBudgetBytes(0L))
        // The artist never reads megabytes or "memory" (the owner's bar, 2026-11-09): old paint sets to make room first.
        val said = LayerBudget.mediaFullMessage(256L shl 20) + LayerBudget.windowRefusal(true) + LayerBudget.windowRefusal(false)
        assertTrue(listOf("MB", "memory", "256").none { it in said }, said)
    }

    @Test fun theWindowIsItsOwnReservationAndIsCheckedBeforeItIsMade() {
        assertEquals(132L shl 20, LayerBudget.MEDIA_WINDOW_DRY_BYTES, "about 130 MB for pencil and oil")
        assertEquals(240L shl 20, LayerBudget.MEDIA_WINDOW_WET_BYTES, "about 240 MB once water runs")
        val mb = 1L shl 20
        assertTrue(LayerBudget.windowFits(availBytes = 600 * mb, thresholdBytes = 200 * mb, wet = false))
        assertFalse(LayerBudget.windowFits(availBytes = 500 * mb, thresholdBytes = 200 * mb, wet = true), "a low-memory margin of twice the threshold")
        assertTrue(LayerBudget.windowFits(availBytes = 520 * mb, thresholdBytes = 200 * mb, wet = true, haveBytes = LayerBudget.MEDIA_WINDOW_DRY_BYTES),
            "adding water to a dry window needs only the difference")
        assertTrue("watercolour" in LayerBudget.windowRefusal(wet = true))
    }
    @Test fun aSaveKeepsAQuarterOfTheHeapAsPaintAndNoMoreThanItsCap() {
        assertEquals(128L shl 20, LayerBudget.savePaintBudgetBytes(512L shl 20), "the Note 9's heap")
        assertEquals(64L shl 20, LayerBudget.savePaintBudgetBytes(256L shl 20), "a smaller heap keeps less")
        assertEquals(128L shl 20, LayerBudget.savePaintBudgetBytes(2048L shl 20), "a bigger heap does not keep more, until saves are incremental")
        assertEquals(64L shl 20, LayerBudget.savePaintBudgetBytes(0L), "a heap that does not say")
    }
}
