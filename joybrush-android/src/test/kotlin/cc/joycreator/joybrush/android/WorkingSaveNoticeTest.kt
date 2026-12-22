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

    @Test fun aFullPhoneSaysTheNewMarksAreNotSavedAndToKeepTheDrawingOpen() {
        val words = WorkingSaveNotice().failed(full, 0)!!
        assertTrue(words, words.startsWith("Not saved: the phone is out of space."))
        assertTrue(words, words.contains("Keep this drawing open"))
    }

    @Test fun theSameFailureIsNotRepeatedEveryRetry() {
        val notice = WorkingSaveNotice()
        assertNotNull(notice.failed(full, 0))
        for (at in 12_000L..48_000L step 12_000L) assertNull("at $at", notice.failed(full, at))
        assertNotNull("still failing a minute on", notice.failed(full, 60_000))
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
