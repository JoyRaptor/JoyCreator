package cc.joycreator.joybrush.androidkit.gl.media

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * MED-b (12-18): "Paint detail: Fast (trial)". The realistic paint's two paint planes (state p0/p1) in 16-bit floats
 * instead of 32: Note 9, a 512 px oil step 22.4 -> 16.6 ms, Palette knife 2 at 440 px 2.9 -> 2.1, Scraper 3.2 -> 1.7.
 * The look can change (half floats round small mixes), so it is a setting, off by default (house rule: unsure calls
 * become settings). Off must be exactly the shipped engine: 32-bit planes. The third plane (pp) stays 32-bit either way.
 */
class MediaFastPaintTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }
    private val engine get() = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt")

    @Test fun offIsTheDefaultAndKeepsFullFloatPlanes() {
        assertFalse(MediaLayerEngine.fastPaintDefault, "the identical look is the default")
        val e = engine
        assertTrue("val fastPaint: Boolean = fastPaintDefault" in e, "each engine takes the setting when it is made")
        val alloc = e.substringAfter("private fun allocate() {").substringBefore("\n    }\n")
        assertTrue("if (fastPaint) MediaTex.make(w, h, GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_FLOAT, GLES30.GL_NEAREST) else MediaTex.full(w, h)" in alloc)
        assertTrue("val pp = MediaTex.full(w, h)" in alloc, "the third plane stays full float")
        assertEquals(2, Regex("plane\\(\\)").findAll(alloc).count(), "p0 and p1 only")
    }

    @Test fun theOwnerCanSwitchItInTheMoreMenu() {
        val view = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/JbCanvasView.kt")
        val set = view.substringAfter("fun setMediaFastPaint(on: Boolean) {").substringBefore("\n    }\n")
        assertTrue("fastPaintDefault = on" in set && "releaseEngine()" in set, "takes effect at once: the engine is let go and remade")
        val act = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt")
        assertTrue("private const val PREF_FAST_PAINT = \"joybrush.fastPaint\"" in act)
        assertTrue("canvas.setMediaFastPaint(prefs.getBoolean(PREF_FAST_PAINT, false))" in act, "applied at start, off by default")
        assertTrue("Paint detail: Fast (trial)" in act && "Paint detail: Full" in act, "a ⋯ menu row with both states")
        val bench = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/bench/BenchRunner.kt")
        assertTrue("jb_fast_paint" in bench, "the bench can A/B it")
    }
}
