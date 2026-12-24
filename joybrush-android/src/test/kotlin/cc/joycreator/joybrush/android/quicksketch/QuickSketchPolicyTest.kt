package cc.joycreator.joybrush.android.quicksketch

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSketchPolicyTest {
    @Test fun aliasFollowsTheSetting() {
        assertTrue(QuickSketchPolicy.aliasShouldBeEnabled(true))
        assertFalse(QuickSketchPolicy.aliasShouldBeEnabled(false))
    }

    @Test fun lockedAllowsOnlyDrawing() {
        for (a in QuickSketchPolicy.Action.values()) {
            val drawing = a in listOf(QuickSketchPolicy.Action.DRAW, QuickSketchPolicy.Action.UNDO,
                QuickSketchPolicy.Action.ZOOM, QuickSketchPolicy.Action.CHANGE_BRUSH)
            assertEquals("$a locked", drawing, QuickSketchPolicy.isAllowed(a, locked = true))
            assertTrue("$a unlocked", QuickSketchPolicy.isAllowed(a, locked = false))
        }
        assertFalse(QuickSketchPolicy.isAllowed(QuickSketchPolicy.Action.LIBRARY, true))
        assertFalse(QuickSketchPolicy.isAllowed(QuickSketchPolicy.Action.EXPORT, true))
        assertFalse(QuickSketchPolicy.isAllowed(QuickSketchPolicy.Action.SHARE, true))
        assertFalse(QuickSketchPolicy.isAllowed(QuickSketchPolicy.Action.STUDIO, true))
    }

    @Test fun otherScreensRefusedOnlyWhileLocked() {
        assertFalse(QuickSketchPolicy.mayStartAnotherScreen(true))
        assertTrue(QuickSketchPolicy.mayStartAnotherScreen(false))
    }

    @Test fun lockedFinishesOnStopButNotOnRotation() {
        assertTrue(QuickSketchPolicy.shouldFinishOnStop(locked = true, changingConfiguration = false))
        assertFalse(QuickSketchPolicy.shouldFinishOnStop(locked = true, changingConfiguration = true))
        assertFalse(QuickSketchPolicy.shouldFinishOnStop(locked = false, changingConfiguration = false))
    }

    @Test fun lockedModeIsTheKeyguardState() {
        assertTrue(QuickSketchPolicy.lockedMode(true))
        assertFalse(QuickSketchPolicy.lockedMode(false))
    }

    @Test fun answersOnlyTheNoteIntent() {
        assertTrue(QuickSketchPolicy.isNoteRequest("android.intent.action.CREATE_NOTE"))
        assertFalse(QuickSketchPolicy.isNoteRequest("android.intent.action.MAIN"))
        assertFalse(QuickSketchPolicy.isNoteRequest(null))
    }

    @Test fun nameHasDateAndTimeAndNoColon() {
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-09 14:05:30 UTC
        val t = 1_796_825_130_000L
        val name = QuickSketchName.of(t, utc)
        assertEquals("Quick sketch 2026-12-09 14-05", name)
        assertFalse(name.contains(':'))
    }

    @Test fun nameKeepsTheLocalClock() {
        val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
        assertEquals("Quick sketch 2026-12-09 23-05", QuickSketchName.of(1_796_825_130_000L, tokyo))
    }

    @Test fun anOlderPhoneIsNotPromisedTheLockScreen() {
        assertEquals("Quick sketch shortcut", QuickSketchPolicy.rowTitle(33))
        assertTrue("Android 14" in QuickSketchPolicy.rowAbout(33, false) && "Hold Joy Creator's icon" in QuickSketchPolicy.rowAbout(33, false))
        assertEquals("Quick sketch from the lock screen", QuickSketchPolicy.rowTitle(34))
        assertTrue("Notes app" in QuickSketchPolicy.rowAbout(34, true) && QuickSketchPolicy.rowAbout(34, true).endsWith("turn off"))
    }
}
