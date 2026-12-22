package cc.joycreator.joybrush.androidkit.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STY-b (2026-12-22), owner rule 11-22: on the phone cyan and magenta come from the shared palette, never a room's own hex.
 * The JoyBrush board chrome and the selection overlay typed them; they now read the palette (JbColors / JbAccents).
 */
class JbAccentsFromPaletteTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText()
    }
    private val accent = Regex("(?i)0x(ff|bf|14)?(22d3ee|f43f8e|fbbf24|ff008c|35f6bf|97fe8b|cc27ff|5c43fd|4397fd)\\b")

    @Test fun theBoardChromeReadsThePalette() {
        val b = src("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardChromeView.kt")
        assertFalse(accent.containsMatchIn(b), "an accent or board colour typed in BoardChromeView: ${accent.find(b)?.value}")
        assertTrue("Chrome.Colour.CYAN -> pal.stateSelected" in b && "Chrome.Colour.PINK -> pal.stateLive" in b)
    }

    @Test fun theSelectionReadsThePalette() {
        val s = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/select/SelectOverlayView.kt")
        assertFalse(accent.containsMatchIn(s), "the selection's cyan typed in SelectOverlayView: ${accent.find(s)?.value}")
        assertTrue("JbAccents.armed(context)" in s)
        val k = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/ui/JbAccents.kt")
        assertTrue("\"s_armed\"" in k && "\"s_live\"" in k, "read from the app's palette by name")
    }

    @Test fun alphaIsReplacedNotMixed() {
        assertTrue(JbAccents.withAlpha(0xFF123456.toInt(), 0x14) == 0x14123456)
    }
}
