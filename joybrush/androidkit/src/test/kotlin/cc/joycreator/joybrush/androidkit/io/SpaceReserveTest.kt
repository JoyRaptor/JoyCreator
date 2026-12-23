package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpaceReserveTest {
    private val folder = Files.createTempDirectory("reserve").toFile()
    private val drawing = File(folder, "current.joybrush").apply { writeBytes(ByteArray(4 shl 20)) }
    @AfterTest fun tidy() { folder.deleteRecursively() }

    @Test fun keepsRoomForOneMoreSaveAndGivesItBackOnce() {
        SpaceReserve.keep(drawing, usable = 10L shl 30)
        assertEquals((5L shl 20) + (64L shl 20), SpaceReserve.file(drawing).length())
        assertTrue(SpaceReserve.release(drawing))
        assertFalse(SpaceReserve.release(drawing))
    }

    @Test fun takesNothingFromAPhoneThatIsNearlyFull() {
        SpaceReserve.keep(drawing, usable = 100L shl 20)
        assertFalse(SpaceReserve.file(drawing).exists())
    }
}
