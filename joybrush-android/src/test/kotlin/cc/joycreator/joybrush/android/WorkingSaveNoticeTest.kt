package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.io.ArchivePlain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A full phone on the emulator walk (12-22): the same long sentence every 12 s, and nothing said about the new marks. */
class WorkingSaveNoticeTest {
    private val full = "${ArchivePlain.NO_SPACE} could not save current.joybrush: write failed: ENOSPC"

    @Test fun aSlowSaveWithNothingUnsavedOwesNothing() {
        val notice = WorkingSaveNotice()
        assertTrue(notice.nothingOwed(WorkingSaveNotice.TOO_SLOW, 0, true))
        assertTrue(!notice.nothingOwed(WorkingSaveNotice.TOO_SLOW, 1, true))
        assertTrue(!notice.nothingOwed(WorkingSaveNotice.TOO_SLOW, 0, false))
        assertTrue(!notice.nothingOwed(full, 0, true))
    }

    @Test fun aDrawingNearTheLargestIsSaidOnceAndTooBigSaysWhatToDo() {
        val notice = WorkingSaveNotice()
        assertTrue(notice.saved(nearlyFull = true)!!.contains("merge or delete some layers"))
        assertEquals(null, notice.saved(nearlyFull = true))
        assertEquals(null, notice.saved())
        val said = notice.failed(cc.joycreator.joybrush.androidkit.io.ArchivePlain.TOO_BIG + " 70000 parts", 0L)!!
        assertEquals("Not saved: " + cc.joycreator.joybrush.androidkit.io.ArchivePlain.TOO_BIG, said)
        assertTrue(notice.remedy.contains("merge or delete"))
    }

    @Test fun aFullPhoneSaysTheNewMarksAreNotSavedAndToKeepTheDrawingOpen() {
        val words = WorkingSaveNotice().failed(full, 0)!!
        assertTrue(words, words.startsWith("Not saved: the phone is out of space."))
        assertTrue(words, words.contains("Keep this drawing open"))
    }

    /** JBF-5: a slow phone said "The autosave did not work: the drawing did not answer in time" to someone on their first drawing. */
    @Test fun aSlowOrUnknownFailureSaysTheDrawingIsHereAndThatItTriesAgain() {
        val slow = WorkingSaveNotice().failed("the drawing did not answer in time", 0)!!
        assertEquals("Saving is taking longer than usual. Your drawing is still here: keep it open, and it tries again by itself.", slow)
        val odd = WorkingSaveNotice().failed("java.io.IOException: rename failed /data/x.tmp", 0)!!
        assertEquals("Your latest marks aren't saved yet. Your drawing is still here: keep it open, and it tries again by itself.", odd)
        // the watchdog's own words are what the notice looks for
        val screen = java.io.File("src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        assertTrue(screen.contains("answer(WorkingSaveNotice.TOO_SLOW)"))
    }

    /** The file is from a newer app: waiting or making room never helps, only a copy does. */
    @Test fun overANewerFileItOffersACopyAndPromisesNothing() {
        val notice = WorkingSaveNotice()
        val said = notice.failed(ArchivePlain.NEWER, 0)!!
        assertTrue(said, said.startsWith("A newer Joy Creator saved this drawing") && said.contains("Save a copy"))
        assertTrue(said, !said.contains("tries again") && !notice.remedy.contains("free some room"))
        assertTrue(notice.newer && notice.unsaved)
        notice.failed(full, 1_000)
        assertTrue("another failure since", !notice.newer && notice.remedy.contains("free some room"))
        notice.failed(ArchivePlain.NEWER, 2_000)
        notice.saved()
        assertTrue(!notice.newer && !notice.unsaved)
    }

    @Test fun theSameFailureIsNotRepeatedEveryRetry() {
        val notice = WorkingSaveNotice()
        assertNotNull(notice.failed(full, 0))
        for (at in 12_000L..48_000L step 12_000L) assertNull("at $at", notice.failed(full, at))
        assertNotNull("still failing a minute on", notice.failed(full, 60_000))
    }

    @Test fun afterAFailureTheDrawingIsUnsavedUntilASaveLands() {
        val notice = WorkingSaveNotice()
        assertTrue(!notice.unsaved)
        notice.failed(full, 0)
        notice.failed(full, 12_000)
        assertTrue(notice.unsaved)
        notice.saved()
        assertTrue(!notice.unsaved)
    }

    /** Home and Back end the screen, and with it the marks a full phone could not save (FULL-1). */
    @Test fun homeAndBackAskBeforeLeavingUnsavedMarksBehind() {
        val screen = java.io.File("src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        assertTrue("Home goes straight out", screen.contains("\"Home — your drawing is kept\").apply { setOnClickListener { leave() } }"))
        assertTrue("Back is not held", screen.contains("popovers.isOpen || workingSaveNotice.unsaved"))
    }

    /** The save made on the way out can be the first to fail: it is made while the drawing can still be kept. */
    @Test fun leavingSavesFirstAndAsksWhenThatSaveFails() {
        val screen = java.io.File("src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        val leave = screen.substringAfter("private fun leave()").substringBefore("\n    /**")
        assertTrue("leave() goes before the newest marks are saved", leave.contains("owesASave()") && leave.contains("leaveWhenSaved = true"))
        assertTrue("Back goes before the newest marks are saved", screen.contains("workingSaveNotice.unsaved || owesASave()"))
    }

    @Test fun savingAgainIsSaidOnceAfterAFailureAndNeverOtherwise() {
        val notice = WorkingSaveNotice()
        assertNull(notice.saved())
        notice.failed(full, 0)
        assertEquals("Your drawing is saved again.", notice.saved())
        assertNull(notice.saved())
        assertNotNull("a new failure speaks at once", notice.failed(full, 1_000))
    }
}
