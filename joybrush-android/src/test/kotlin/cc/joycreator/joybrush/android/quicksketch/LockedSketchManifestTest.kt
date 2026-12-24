package cc.joycreator.joybrush.android.quicksketch

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who may show over the lock screen: the door and the drawing-only JoyBrush, known to Android before they start; nothing else of JoyBrush. */
class LockedSketchManifestTest {
    private val manifest = File("../app/src/main/AndroidManifest.xml").readText()
    private fun entry(name: String): String {
        val at = manifest.indexOf("<activity android:name=\"$name\"")
        assertTrue("$name is not in the manifest", at >= 0)
        return manifest.substring(at, manifest.indexOf('>', at))
    }

    @Test fun theLockedSketchMayShowOverTheLockScreenBeforeItStarts() {
        val e = entry("cc.joycreator.joybrush.android.quicksketch.LockedJoyBrushActivity")
        assertTrue(e, "android:showWhenLocked=\"true\"" in e)
        assertTrue(e, "android:exported=\"false\"" in e)
    }

    @Test fun theFullEditorNeverMay() {
        assertTrue("showWhenLocked" !in entry("cc.joycreator.joybrush.android.JoyBrushActivity"))
    }

    @Test fun bothAreBuiltTheSameWayOtherwise() {
        fun String.config() = Regex("android:configChanges=\"([^\"]*)\"").find(this)?.groupValues?.get(1)
        assertEquals(entry("cc.joycreator.joybrush.android.JoyBrushActivity").config(), entry("cc.joycreator.joybrush.android.quicksketch.LockedJoyBrushActivity").config())
    }
}
