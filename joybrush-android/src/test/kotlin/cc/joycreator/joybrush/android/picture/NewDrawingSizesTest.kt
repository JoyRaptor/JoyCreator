package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewDrawingSizesTest {
    @Test fun theScreenStaysTheFirstChoiceAndAPhotoTheSecond() {
        assertEquals(NewDrawingSizes.SCREEN, NewDrawingSizes.choices[0].id)
        assertEquals(NewDrawingSizes.PHOTO, NewDrawingSizes.choices[1].id)
    }

    @Test fun everyFixedPageFitsTheLimitAndA4IsPrintSized() {
        for (c in NewDrawingSizes.choices.drop(2)) assertTrue(c.toString(), c.w in 1..NewDrawingSizes.MAX_SIDE && c.h in 1..NewDrawingSizes.MAX_SIDE)
        val a4 = NewDrawingSizes.choices.single { it.id == "a4" }
        assertEquals(2480 to 3508, a4.w to a4.h)
    }

    @Test fun aPhotoKeepsItsOwnSizeUpToTheLimit() {
        assertEquals(3000 to 2000, NewDrawingSizes.photoPage(3000, 2000))
        assertEquals(4096 to 4096, NewDrawingSizes.photoPage(4096, 4096))
    }

    @Test fun aLargerPhotoIsMadeSmallerKeepingItsShape() {
        assertEquals(4096 to 3072, NewDrawingSizes.photoPage(4032 * 2, 3024 * 2))
        assertEquals(2304 to 4096, NewDrawingSizes.photoPage(4500, 8000))
    }
}
