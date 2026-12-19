package cc.joycreator.joybrush.androidkit.gl.media

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ATL-e step 1 (WATER_SPEED_20261110 step 1), a trial: while the paper is tilted the flux pass read the bead field in five
 * bilinear taps a cell (the bead and a four-cell slope). With quick tilt the bead's blur passes also take its slope (the
 * derivative of the same Gaussian), and the flux pass reads both in one tap. Off by default: a slightly different picture.
 */
class QuickTiltTrialTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText()
    }

    @Test fun offByDefaultAndOnlyTheTwoRunningWaterPassesChange() {
        val e = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt")
        assertTrue("@Volatile @JvmStatic var quickTiltDefault = false" in e, "the trial is off unless asked for")
        assertTrue("val quickTilt: Boolean = quickTiltDefault" in e)
        assertTrue("(if (quickTilt && (spec.frag == \"jb_wet_bead.frag\" || spec.frag == \"jb_wet_flux.frag\")) listOf(\"JB_BEAD_SLOPE\") else emptyList())" in e,
            "the define reaches the bead and flux builds only")
    }

    @Test fun theOwnersSwitchTakesHoldOnlyOnAnEmptySheet() {
        val w = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/WetSheet.kt")
        assertTrue("engine?.quickTilt != MediaLayerEngine.quickTiltDefault) {" in w, "a sheet remade when the switch moved")
        assertTrue("it.quickTilt == MediaLayerEngine.quickTiltDefault" in w, "a prewarmed engine of the other kind is not taken")
        val v = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/JbCanvasView.kt")
        assertTrue("fun setMediaQuickTilt(on: Boolean)" in v)
        val a = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt")
        assertTrue("\"Running water: Quick (trial)\" else \"Running water: Full\"" in a, "the ⋯ menu row")
        assertTrue("canvas.setMediaQuickTilt(prefs.getBoolean(PREF_QUICK_TILT, false))" in a, "off unless the owner turned it on")
    }

    @Test fun theBeadPassKeepsItsSlopeAndTheFluxReadsItInOneTap() {
        val bead = src("joybrush/shaders/media/jb_wet_bead.frag")
        val on = bead.substringAfter("#ifdef JB_BEAD_SLOPE").substringBefore("#else")
        val off = bead.substringAfter("#ifdef JB_BEAD_SLOPE").substringAfter("#else").substringBefore("#endif")
        assertTrue("v.r * fk / (u_sigma * u_sigma)" in on, "the derivative of the Gaussian")
        assertTrue("o_bead = vec4(sum / wsum, dx / wsum, u_pass == 2 ? dy / wsum : 0.0, 1.0);" in on)
        assertTrue("o_bead = vec4(sum / wsum, 0.0, 0.0, 1.0);" in off, "off: the blur as always")
        val flux = src("joybrush/shaders/media/jb_wet_flux.frag")
        val fon = flux.substringAfter("#ifdef JB_BEAD_SLOPE").substringBefore("#else")
        val foff = flux.substringAfter("#ifdef JB_BEAD_SLOPE").substringAfter("#else").substringBefore("#endif")
        assertTrue("gb = bb.gb * (JB_BEAD_SCALE / u_cellMm);" in fon, "per half-resolution cell to mm per mm")
        assertFalse("beadSlope(" in fon)
        assertTrue("wb = beadAt(vec2(c));" in foff && "gb = beadSlope(vec2(c));" in foff, "off: the four-cell slope as always")
    }
}
