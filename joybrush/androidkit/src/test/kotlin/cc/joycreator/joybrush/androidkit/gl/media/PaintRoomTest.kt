package cc.joycreator.joybrush.androidkit.gl.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The paint hunt on the small phone (2026-12-24): a stroke refused while the app sat on memory it had finished with. */
class PaintRoomTest {
    private val mb = 1024L * 1024

    @Test fun aStrokeIsNotRefusedOverWhatTheAppHasFinishedWith() {
        var free = 100 * mb; var cleared = 0
        assertTrue(PaintRoom.find({ free >= 400 * mb }, { 351 * mb }) { cleared++; free += 347 * mb }, "cleared, there is room")
        assertEquals(1, cleared)
    }

    @Test fun aPhoneThatIsReallyFullStillRefusesAfterOneTry() {
        var cleared = 0; var asked = 0
        assertFalse(PaintRoom.find({ asked++; false }, { 351 * mb }) { cleared++ })
        assertEquals(1 to 2, cleared to asked)
    }

    @Test fun roomEnoughOrLittleToClearCostsNoPause() {
        var cleared = 0
        assertTrue(PaintRoom.find({ true }, { 351 * mb }) { cleared++ })
        assertFalse(PaintRoom.find({ false }, { 20 * mb }) { cleared++ })
        assertEquals(0, cleared)
    }
}
