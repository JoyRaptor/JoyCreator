package cc.joycreator.joybrush.android.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A 1080 px phone (emulator, 12-24): a new 4:3 board's name and side buttons lay under the tool strip. */
class BoardPresetRectClearTest {
    @Test fun aNewBoardStandsClearOfTheStrip() {
        val r = BoardPresetRect.fit(0f, 0f, 1080f, 2160f, 4, 3, clearLeft = 313f, clearRight = 1080f)
        assertTrue("$r", r.x >= 313 && r.x + r.w <= 1080)
        assertEquals(756, r.w)
    }

    @Test fun itShrinksWhereTheFreePartIsNarrower() {
        val r = BoardPresetRect.fit(0f, 0f, 1080f, 2160f, 4, 3, clearLeft = 400f, clearRight = 1000f)
        assertTrue("$r", r.x >= 400 && r.x + r.w <= 1000)
    }

    @Test fun aWideScreenKeepsItInTheMiddle() {
        val r = BoardPresetRect.fit(0f, 0f, 2000f, 1200f, 4, 3, clearLeft = 300f, clearRight = 1980f)
        assertEquals(1000, r.x + r.w / 2)
    }

    @Test fun aChosenSizeMovesButKeepsItsSize() {
        val r = BoardPresetRect.centred(0f, 0f, 1080f, 2160f, 512, 512, 313f, 1080f)
        assertEquals(512, r.w); assertTrue("$r", r.x >= 313)
    }
}
