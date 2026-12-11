package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.media.MediaAtlasPlacement
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * L2 (tasks/joybrush/ROADMAP.md): queue 93 (12-11) ran the park ledger probe with watercolour and got differing 0, but
 * parked 0 and evictions 0, its atlas never made ("slots":"?") and only 6 tiles painted: the wet sheet (WetSheet, on by
 * the app's default) took the strokes, so the atlas was never squeezed and the parity proved nothing. Here, on the host:
 * a run that squeezed nothing is never a pass and says why; the probe's strokes cover more tiles than the squeezed atlas
 * holds; and the probe sends its watercolour to the atlas, not the wet sheet.
 */
class MediaAtlasLedgerPlanTest {

    private fun ok() = MediaAtlasLedgerPlan.Outcome(
        roomyRefused = null, squeezedRefused = null, unexplained = 0, paintedLookTiles = 107,
        squeezedAtlas = true, evictions = 18, parked = 3, wet = true, roomyFrames = 672, squeezedFrames = 672, glOk = true,
    )

    @Test fun aSqueezedRunWithParityPasses() {
        assertEquals(emptyList<String>(), MediaAtlasLedgerPlan.failures(ok()))
        assertEquals(emptyList<String>(), MediaAtlasLedgerPlan.failures(ok().copy(wet = false, parked = 0)), "oil has no water to park")
    }

    @Test fun nothingSqueezedIsNeverAPassAndSaysSo() {
        // Queue 93's watercolour: same pixels, but no tile ever left the atlas.
        val why = MediaAtlasLedgerPlan.failures(ok().copy(evictions = 0, parked = 0))
        assertTrue(why.isNotEmpty(), "a vacuous run is not a pass")
        assertTrue(why.any { "nothing was squeezed" in it }, "the reason is said plainly: $why")
    }

    @Test fun waterThatNeverParkedIsNotProof() {
        val why = MediaAtlasLedgerPlan.failures(ok().copy(parked = 0))
        assertTrue(why.any { "never parked" in it }, why.toString())
    }

    @Test fun noAtlasIsSaidAsSuch() {
        val why = MediaAtlasLedgerPlan.failures(ok().copy(squeezedAtlas = false, evictions = 0, parked = 0, paintedLookTiles = 6))
        assertTrue(why.any { "no atlas" in it }, why.toString())
        assertTrue(why.any { "nothing was squeezed" in it }, why.toString())
    }

    @Test fun theStrokeCoversMoreTilesThanTheSqueezedAtlasHolds() {
        // 6 x 4 slots, one kept back (MediaLayerEngine.slotCount): 23 tiles at once. The stroke's tiles with only the wet
        // reach around its centre line (a lower bound: the brush's own radius adds more) must be well past that.
        val slots = 6 * 4 - 1
        val reach = MediaAtlasPlacement.WET_REACH.toDouble()
        val wc = MediaAtlasLedgerPlan.path(0, wet = true)
        val wet = MediaAtlasLedgerPlan.footprintTiles(wc, reach)
        assertTrue(wet > 2 * slots, "watercolour stroke covers $wet tiles, the squeezed atlas holds $slots")
        val bare = MediaAtlasLedgerPlan.footprintTiles(wc, 0.0)
        assertTrue(bare > slots, "even the bare centre line crosses $bare tiles")
        // The single stroke is only just past the slots: why watercolour gets the long one.
        assertTrue(MediaAtlasLedgerPlan.footprintTiles(MediaAtlasLedgerPlan.path(0), reach) < wet)
    }

    @Test fun oilKeepsQueue93sStroke() {
        val oil = MediaAtlasLedgerPlan.path(1)
        assertEquals(360, oil.size)
        assertEquals(-700.0 + 90, oil.first().x)
        assertEquals(-700.0 + 90 + 2100.0, oil.last().x, 1e-9)
        assertEquals(720, MediaAtlasLedgerPlan.path(1, wet = true).size, "same spacing, twice as long")
    }

    @Test fun theProbeSendsItsWatercolourToTheAtlasAndPutsTheSheetBack() {
        val probe = source("gl/media/MediaAtlasLedgerProbe.kt")
        assertTrue("WetSheet.enabled = false" in probe, "the wet sheet takes watercolour away from the atlas (MediaCanvas.begin)")
        assertTrue("WetSheet.enabled = sheetBefore" in probe, "the user's switch is put back")
        assertTrue("MediaAtlasLedgerPlan.failures(" in probe, "the verdict is the tested one")
    }

    private fun source(rel: String): String {
        val tail = "androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/$rel"
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (c in listOf(File(dir, tail), File(dir, "joybrush/$tail"))) if (c.isFile) return c.readText()
            dir = dir.parentFile
        }
        error("source not found: $tail")
    }

    @Test fun aRefusalOrADifferenceFails() {
        assertFalse(MediaAtlasLedgerPlan.failures(ok().copy(unexplained = 2)).isEmpty())
        assertFalse(MediaAtlasLedgerPlan.failures(ok().copy(squeezedRefused = "frame 3: no room")).isEmpty())
    }
}
