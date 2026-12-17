package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardPicturesTest {
    @Test fun aCopiedPictureFileIsFound() =
        assertEquals(1, ClipboardPictures.firstPicture(listOf(false, true), listOf(null, "image/png"), listOf("text/plain", "image/png")))

    @Test fun copiedWordsAreLeftAlone() =
        assertEquals(-1, ClipboardPictures.firstPicture(listOf(false), listOf(null), listOf("text/plain")))

    @Test fun aLinkToSomethingElseIsNotAPicture() =
        assertEquals(-1, ClipboardPictures.firstPicture(listOf(true), listOf("application/pdf"), listOf("application/pdf")))

    @Test fun aLinkOfUnknownTypeCountsWhenTheClipSaysItIsAPicture() {
        assertEquals(0, ClipboardPictures.firstPicture(listOf(true), listOf(null), listOf("image/jpeg")))
        assertEquals(-1, ClipboardPictures.firstPicture(listOf(true), listOf(null), listOf("text/uri-list")))
    }
}
