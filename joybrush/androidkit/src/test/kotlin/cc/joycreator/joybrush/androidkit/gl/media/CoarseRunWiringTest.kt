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
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText()
    }
    private val sheet by lazy { src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/WetSheet.kt") }
    private val engine by lazy { src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt") }

    private fun body(of: String, text: String) = text.substringAfter(of).substringBefore("\n    }\n")

    @Test fun offByDefault() {
        assertTrue("@Volatile @JvmStatic var coarseRunDefault = false" in engine)
        val act = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt")
        assertTrue("canvas.setMediaCoarseRun(prefs.getBoolean(PREF_COARSE_RUN, false))" in act, "today's look stays the default")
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

    @Test fun theMoveKeepsThePaintExactlyAndTheWater() {
        val take = body("fun takeState(", engine)
        assertTrue("for (store in listOf(\"p0\", \"p1\", \"paper\"))" in take && "blit(t, 0, 0, w, h, dst, 0, 0, w, h)" in take, "paint copied 1:1")
        assertTrue("val filter = if (b > a) GLES30.GL_LINEAR else GLES30.GL_NEAREST" in take, "coarse: 2 x 2 mean; fine: each cell on its pixels")
        assertTrue("resumeWater(rect, src.wetIdle)" in take, "the drying clock carries on")
        assertFalse("wetIdle = 0.0\n" in body("fun resumeWater(", engine), "resumeWater keeps the clock it is given")
    }
}
