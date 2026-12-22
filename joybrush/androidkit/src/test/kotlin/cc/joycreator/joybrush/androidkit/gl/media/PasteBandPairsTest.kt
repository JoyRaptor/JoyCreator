package cc.joycreator.joybrush.androidkit.gl.media

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MED-c 2 (2026-12-22): banded knife steps pair as boxes do. A B step copies into state[1] only what it reads beyond what
 * the A step left there (its grown bands less A's bands), and copies back only what is left of A's bands after its own.
 * Both are [PasteRegions.minusAll]: checked here pixel by pixel on random band sets, so the pieces never touch what A left
 * (that would overwrite A's paint with the old canvas) and never miss a pixel B reads (that would read a stale state).
 */
class PasteBandPairsTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }

    private fun inside(r: FloatArray, x: Int, y: Int) = x + 0.5f > r[0] && x + 0.5f < r[2] && y + 0.5f > r[1] && y + 0.5f < r[3]

    private fun bandsAt(rnd: Random, n: Int): List<FloatArray> = List(n) {
        val x = rnd.nextInt(0, 40).toFloat(); val y = rnd.nextInt(0, 40).toFloat()
        floatArrayOf(x, y, x + rnd.nextInt(1, 20), y + rnd.nextInt(1, 20))
    }

    @Test fun thePiecesCoverWhatIsReadAndNeverWhatTheStepBeforeLeft() {
        val rnd = Random(7)
        repeat(400) {
            val a = bandsAt(rnd, rnd.nextInt(1, 6)); val b = bandsAt(rnd, rnd.nextInt(1, 6))
            val pieces = PasteRegions.minusAll(a, b, Int.MAX_VALUE)!!
            for (y in -1..62) for (x in -1..62) {
                val inA = a.any { inside(it, x, y) }; val inB = b.any { inside(it, x, y) }; val inP = pieces.any { inside(it, x, y) }
                if (inB) assertFalse(inP, "a piece over what the step before left ($x, $y)")
                else assertEquals(inA, inP, "pixel ($x, $y): in a = $inA, in the pieces = $inP")
            }
        }
    }

    @Test fun tooManyPiecesSettleInstead() {
        // A comb of thin bands across another comb: more pieces than the cap.
        val a = List(8) { floatArrayOf(0f, it * 10f, 100f, it * 10f + 6f) }
        val b = List(8) { floatArrayOf(it * 12f + 3f, 0f, it * 12f + 5f, 100f) }
        assertNull(PasteRegions.minusAll(a, b, PasteRegions.CAP))
        assertTrue(PasteRegions.minusAll(a.take(1), b.take(1), PasteRegions.CAP)!!.size <= 4)
    }

    @Test fun bandedStepsPairAndTheProbeChecksIt() {
        val e = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt")
        val step = e.substringAfter("fun pasteStep(").substringBefore("\n    }\n")
        assertTrue("if (bands != null) { if (!pairBands) pasteSettle(); pasteBandedSteps++;" in step, "a banded step no longer settles the pair")
        assertTrue("PasteRegions.minusAll(drawn.map { PasteRegions.grow(it, MediaAtlasPlacement.PASTE_REACH.toFloat()) }, held)" in step,
            "the strip: what B reads (its grown bands) less what A left")
        assertTrue("val back = PasteRegions.minusAll(held!!, drawn!!, Int.MAX_VALUE)!!" in step, "the copy-back: A's bands less B's")
        assertTrue("pastePairs -> pasteHeld = drawn" in step, "an A step holds its bands")
        assertTrue("@Volatile @JvmStatic var pairBands = PAIR_BANDS_SHIPPED" in e)
        val p = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaAtlasProbe.kt")
        assertTrue("engines[2].pastePairedBandSteps > 0L" in p, "the parity probe fails if no banded pair ran")
    }
}
