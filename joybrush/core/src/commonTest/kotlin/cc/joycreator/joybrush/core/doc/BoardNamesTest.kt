package cc.joycreator.joybrush.core.doc

import kotlin.test.Test
import kotlin.test.assertEquals

class BoardNamesTest {
    @Test
    fun aNewBoardTakesTheNextFreeName() {
        assertEquals("Image", BoardNames.free("Image", listOf("Board 1")))
        assertEquals("Image 2", BoardNames.free("Image", listOf("image ")))
        assertEquals("Image 3", BoardNames.free("Image", listOf("Image", "Image 2")))
        assertEquals("Image", BoardNames.free("Image", listOf("Image 2")))
    }

    @Test
    fun sameNamedBoardsAreNumberedInAList() {
        assertEquals(listOf("Image", "Image 2", "Image 3"),
            BoardNames.distinct(listOf("a" to "Image", "b" to "Image", "c" to "Image")).values.toList())
        assertEquals(listOf("Image", "Image 3", "Image 2"),
            BoardNames.distinct(listOf("a" to "Image", "b" to "Image", "c" to "Image 2")).values.toList())
        assertEquals(listOf("Happy", "Wink", " "), BoardNames.distinct(listOf("a" to "Happy", "b" to "Wink", "c" to " ")).values.toList())
    }
}
