package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewDrawingSizesTest {
    @Test fun theScreenStaysTheFirstChoiceAndAPhotoTheSecond() {
        assertEquals(NewDrawingSizes.SCREEN, NewDrawingSizes.choices[0].id)
        assertEquals(NewDrawingSizes.PHOTO, NewDrawingSizes.choices[1].id)
    }

    /** Every page must export whole (Note 9 12-17: a page past one render refused "Export as JPEG"; EVD-p bands). */
    private fun exportsWhole(w: Int, h: Int) = w.toLong() * h <= 16_777_216L

    @Test fun everyFixedPageExportsWholeAndA4IsPrintSized() {
        for (c in NewDrawingSizes.choices.drop(2)) {
            assertTrue(c.toString(), c.w in 1..NewDrawingSizes.MAX_SIDE && c.h in 1..NewDrawingSizes.MAX_SIDE)
            assertTrue("$c is more than one exported picture holds", exportsWhole(c.w, c.h))
        }
        val a4 = NewDrawingSizes.choices.single { it.id == "a4" }
        assertEquals(297.0 / 210.0, a4.h.toDouble() / a4.w, 0.002)
        assertEquals("EVD-p: A4 is a full 300 dpi again", 2480 to 3508, a4.w to a4.h)
    }

    @Test fun aPhotoKeepsItsOwnSizeUpToTheLimit() {
        assertEquals(3000 to 2000, NewDrawingSizes.photoPage(3000, 2000))
        assertEquals(4096 to 2048, NewDrawingSizes.photoPage(4096, 2048))
    }

    /** EVD-p: a photo page keeps the photo's real size (was 3344 x 2508, 70% of its pixels). */
    @Test fun aTwelveMegapixelPhotoKeepsItsOwnSize() {
        assertEquals(4000 to 3000, NewDrawingSizes.photoPage(4000, 3000))
        assertEquals(4032 to 3024, NewDrawingSizes.photoPage(4032, 3024))
        assertTrue(exportsWhole(4032, 3024))
    }

    @Test fun aLargerPhotoIsMadeSmallerKeepingItsShape() {
        for ((pw, ph) in listOf(4032 * 2 to 3024 * 2, 4500 to 8000, 9000 to 1000, 4096 to 4096)) {
            val (w, h) = NewDrawingSizes.photoPage(pw, ph)
            assertTrue("$pw x $ph -> $w x $h", w <= NewDrawingSizes.MAX_SIDE && h <= NewDrawingSizes.MAX_SIDE && exportsWhole(w, h))
            assertEquals("$pw x $ph -> $w x $h", pw.toDouble() / ph, w.toDouble() / h, 0.01)
        }
        assertEquals(4096 to 455, NewDrawingSizes.photoPage(9000, 1000))
        assertEquals("a 108 MP photo", 4096 to 3072, NewDrawingSizes.photoPage(12000, 9000))
    }
}
