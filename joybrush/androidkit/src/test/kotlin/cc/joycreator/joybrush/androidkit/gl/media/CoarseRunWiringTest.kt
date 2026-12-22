package cc.joycreator.joybrush.androidkit.gl.media

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * W1-MEDa (trial, off by default): the wet sheet's running water may move onto the coarse-water engine and back. The GL side
 * cannot run here, so this holds the wiring: the trial is off unless the owner turns it on, everything but a frame brings
 * the sheet back to full detail first, and the move keeps the paint exactly and the water's amount.
 */
class CoarseRunWiringTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }
    private val sheet by lazy { src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/WetSheet.kt") }
    private val engine by lazy { src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt") }

    private fun body(of: String, text: String) = text.substringAfter(of).substringBefore("\n    }\n")

    @Test fun offByDefault() {
        assertTrue("@Volatile @JvmStatic var coarseRunDefault = false" in engine)
        val act = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt")
        assertTrue("canvas.setMediaCoarseRun(prefs.getBoolean(PREF_COARSE_RUN, false))" in act, "today's look stays the default")
        // Resting still pools (ATL-e step 3) measured no faster on the Note 9 (12-22): bench only, no switch that does nothing.
        assertTrue("@Volatile @JvmStatic var poolRatesDefault = false" in engine)
        assertFalse("Standing water:" in act)
    }

    @Test fun everythingButAFrameComesBackToFullDetailFirst() {
        for (f in listOf("fun begin(", "fun print(", "fun <T> stamped(", "fun settle(", "fun dryOnly(", "private fun releaseEngine(")) {
            assertTrue("fineGrid()" in body(f, sheet).lines().take(4).joinToString("\n"), "$f does not bring the sheet back to full detail first")
        }
        assertTrue("fun strokeCancelled() { fineGrid(); history.strokeCancelled() }" in sheet)
        assertTrue("fun historyMoved(mark: Long, forward: Boolean) { fineGrid(); history.moved(mark, forward) }" in sheet)
        assertTrue("if (dryReadings >= 2 && e.wetActive && fineHeld == null)" in sheet, "the wash dries on full detail only")
    }

    @Test fun theFlowIsMeasuredAlikeOnBothGrids() {
        // The coarse engine never makes a cull map (culler() is null for it): the flow must not be asked of one.
        assertTrue("if (actGen == cullGen) waterFlow = cc.joycreator.joybrush.core.media.CoarseRun.flow(out, wf)" in engine)
        assertFalse("cull?.maxFlow" in engine)
        assertTrue("WaterCull.STILL_FLOW / wf)" in engine, "and a still pool is still by the same speed")
        assertTrue("fresh, cur.waterFlow)" in sheet)
    }

    @Test fun theBrushNeverPaintsOnTheCoarseGrid() {
        val gate = body("private fun coarseGate(", sheet)
        assertTrue("val brush = (batch?.count ?: 0) > 0 || lively > 0" in gate)
        assertTrue("else if (!want) fineGrid()" in gate)
        // The gate runs before the frame's water step takes the brush input.
        val frame = body("fun frame(", sheet)
        assertTrue(frame.indexOf("coarseGate(") in 0 until frame.indexOf("e.wetFrame("))
    }

    /**
     * The fibres' own water (the bleed's film, marked by a negative wet age) must keep its rules on the coarse grid, or the
     * bleed runs as open water there.
     */
    @Test fun theCoarseWaterKeepsThePapersFibres() {
        assertTrue("coarseWater = true, fibres = e.fibres)" in sheet)
        assertTrue("(spec.wet || spec.fibre) && !atlasMode) listOf(\"JB_WET_FIBRES\")" in engine)
        // The bakes are per pixel: outside the two helpers the fibre code never reads them at a (maybe coarse) cell.
        for (n in listOf("jb_wet_flux.frag", "jb_wet_update.frag")) {
            val t = src("joybrush/shaders/media/$n").replace("\r\n", "\n")
            assertTrue("vec4 fl = fluidAt(c);" in t, n)
            assertTrue(t.lines().count { ").g" in it && "jb_fetch(u_waterBake, q).g" in it } == 1, "$n: only fibreAt reads the fibre map by cell")
        }
        assertTrue("edge *= mix(1.0, u_bleedCarry, film);" in src("joybrush/shaders/media/jb_wet_update.frag"))
    }

    /**
     * The sheet's lean look reads the water at the pixel's own cell. Built without the coarse switch it read the half-size water
     * at full-size addresses: the wash drawn half as far from the corner, the grey ghost (Note 9, 12-22).
     */
    @Test fun theSheetsLookKnowsTheCoarseGrid() {
        assertTrue("if (coarseWater) listOf(\"JB_LOOK_SHEET\", \"JB_WET_COARSE\") else listOf(\"JB_LOOK_SHEET\")" in engine)
        val lines = src("joybrush/shaders/media/jb_media_render.frag").substringAfter("#ifdef JB_LOOK_SHEET").substringBefore("vec4 p0 = jb_bilinearL(").lines()
        // Every read of the water or the waiting input at a pixel's own address is in the half the coarse build leaves out.
        for ((i, l) in lines.withIndex()) if (Regex("texelFetch\\(u_(w0|w1|in[AB][01])").containsMatchIn(l))
            assertTrue(lines.take(i).last { it.startsWith("#") } == "#else", "read at full-size addresses on the coarse grid: $l")
    }

    @Test fun theMoveKeepsThePaintExactlyAndTheWater() {
        val take = body("fun takeState(", engine)
        assertTrue("for (store in listOf(\"p0\", \"p1\", \"paper\"))" in take && "blit(t, 0, 0, w, h, dst, 0, 0, w, h)" in take, "paint copied 1:1")
        // The water is drawn across cell by cell (jb_wet_regrid.frag), not left to a driver's filtering of 32-bit floats.
        assertTrue("regrid(water.w0, water.w1, src.wf)" in take && "GL_LINEAR" !in take && "/ b" !in take, "no scaled blit")
        assertTrue("resumeWater(rect, src.wetIdle)" in take, "the drying clock carries on")
        assertFalse("wetIdle = 0.0\n" in body("fun resumeWater(", engine), "resumeWater keeps the clock it is given")
    }
}
