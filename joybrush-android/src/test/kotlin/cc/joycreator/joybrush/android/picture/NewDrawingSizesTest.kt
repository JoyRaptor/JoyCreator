package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewDrawingSizesTest {
    @Test fun theScreenStaysTheFirstChoiceAndAPhotoTheSecond() {
        assertEquals(NewDrawingSizes.SCREEN, NewDrawingSizes.choices[0].id)
        assertEquals(NewDrawingSizes.PHOTO, NewDrawingSizes.choices[1].id)
    }

    /** Note 9 12-17: a 4000 x 3000 photo page refused "Export as JPEG" (more than one picture can hold). */
    private fun exportsWhole(w: Int, h: Int) = w.toLong() * h <= cc.joycreator.joybrush.core.render.MAX_REGION_PX

    @Test fun everyFixedPageExportsWholeAndA4IsPrintSized() {
        for (c in NewDrawingSizes.choices.drop(2)) {
            assertTrue(c.toString(), c.w in 1..NewDrawingSizes.MAX_SIDE && c.h in 1..NewDrawingSizes.MAX_SIDE)
            assertTrue("$c is more than one exported picture holds", exportsWhole(c.w, c.h))
        }
        val a4 = NewDrawingSizes.choices.single { it.id == "a4" }
        assertEquals(297.0 / 210.0, a4.h.toDouble() / a4.w, 0.002)
        assertTrue("A4 should be print-sized (at least 290 dpi)", a4.w >= 2395)
    }

    @Test fun aPhotoKeepsItsOwnSizeUpToTheLimit() {
        assertEquals(3000 to 2000, NewDrawingSizes.photoPage(3000, 2000))
        assertEquals(4096 to 2048, NewDrawingSizes.photoPage(4096, 2048))
    }

    @Test fun aTwelveMegapixelPhotoBecomesAPageThatExportsWhole() {
        val (w, h) = NewDrawingSizes.photoPage(4000, 3000)
        assertTrue("$w x $h", exportsWhole(w, h))
        assertEquals(4.0 / 3.0, w.toDouble() / h, 0.002)
        assertTrue("$w x $h is smaller than it needs to be", w.toLong() * h > 8_300_000)
    }

    @Test fun aLargerPhotoIsMadeSmallerKeepingItsShape() {
        for ((pw, ph) in listOf(4032 * 2 to 3024 * 2, 4500 to 8000, 9000 to 1000, 4096 to 4096)) {
            val (w, h) = NewDrawingSizes.photoPage(pw, ph)
            assertTrue("$pw x $ph -> $w x $h", w <= NewDrawingSizes.MAX_SIDE && h <= NewDrawingSizes.MAX_SIDE && exportsWhole(w, h))
            assertEquals("$pw x $ph -> $w x $h", pw.toDouble() / ph, w.toDouble() / h, 0.01)
        }
        assertEquals(4096 to 455, NewDrawingSizes.photoPage(9000, 1000))
    }
}
