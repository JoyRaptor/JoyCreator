package cc.joycreator.joybrush.android.board

import cc.joycreator.joybrush.androidkit.io.JbArchiveException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** EXPORT-FORMATS audit 11-24: an export that did not arrive whole is never left looking like a good file. */
class ExportWriteTest {

    private val picture = ByteArray(1000) { it.toByte() }

    /** A place that holds bytes and has room for only [room] of them, as a phone filling up. */
    private class Place(var bytes: ByteArray?, var room: Int) {
        fun open(): OutputStream {
            bytes = ByteArray(0)
            return object : OutputStream() {
                override fun write(b: Int) {
                    if (bytes!!.size >= room) throw IOException("No space left on device")
                    bytes = bytes!! + b.toByte()
                }
            }
        }
        fun remove(): Boolean { bytes = null; return true }
        fun before() = ExportWrite.Before({ bytes?.inputStream() }, java.io.File.createTempFile("spare", ".bin"))
    }

    @Test
    fun savingOverAFileOnAPhoneThatFillsUpLeavesTheOldFileAsItWas() {
        val old = ByteArray(300) { 7 }
        val place = Place(old, room = 400)
        try {
            ExportWrite.write(picture, place::open, { place.bytes?.size?.toLong() }, place::remove, place.before())
            fail("a write that died must not report success")
        } catch (e: JbArchiveException) {
            assertTrue(e.message!!, e.message!!.contains("still as it was"))
        }
        assertArrayEquals(old, place.bytes)
    }

    @Test
    fun savingOverAFileThatWorksReplacesItAndKeepsNoSpare() {
        val place = Place(ByteArray(300) { 7 }, room = 5000)
        val before = place.before()
        ExportWrite.write(picture, place::open, { place.bytes?.size?.toLong() }, place::remove, before)
        assertArrayEquals(picture, place.bytes)
        assertTrue(!before.spare.exists())
    }

    @Test
    fun whenTheOldFileCannotBeKeptAsideItIsNotTouched() {
        val old = ByteArray(300) { 7 }
        val place = Place(old, room = 5000)
        val nowhere = java.io.File(java.io.File.createTempFile("not-a-folder", ""), "spare")
        try {
            ExportWrite.write(picture, place::open, { place.bytes?.size?.toLong() }, place::remove,
                ExportWrite.Before({ place.bytes?.inputStream() }, nowhere))
            fail("nothing may be written over a file that could not be kept")
        } catch (e: JbArchiveException) {
            assertTrue(e.message!!, e.message!!.contains("has not been touched"))
        }
        assertArrayEquals(old, place.bytes)
    }

    @Test
    fun anOldFileThatCannotBeReadIsNotTouchedWhetherOrNotItsSizeIsKnown() {
        for (size in listOf<Long?>(300L, null)) {
            val old = ByteArray(300) { 7 }
            val place = Place(old, room = 5000)
            try {
                ExportWrite.write(picture, place::open, { size }, place::remove,
                    ExportWrite.Before({ throw java.io.FileNotFoundException("Permission denied") }, java.io.File.createTempFile("spare", ".bin")))
                fail("nothing may be written over a file that could not be read (size $size)")
            } catch (e: JbArchiveException) {
                assertTrue(e.message!!, e.message!!.contains("has not been touched"))
            }
            assertArrayEquals(old, place.bytes)
        }
    }

    @Test
    fun whereNoFileIsYetThereIsNothingToKeepAndTheNewOneIsWritten() {
        val place = Place(null, room = 5000)
        val spare = java.io.File(java.io.File.createTempFile("spares", "").parentFile, "never made ${System.nanoTime()}")
        ExportWrite.write(picture, place::open, { place.bytes?.size?.toLong() }, place::remove,
            ExportWrite.Before({ throw java.io.FileNotFoundException("no such file") }, spare, nothing = { true }))
        assertArrayEquals(picture, place.bytes)
        assertTrue(!spare.exists())
    }

    @Test
    fun aWholeWriteIsLeftAlone() {
        val place = ByteArrayOutputStream()
        var removed = false
        ExportWrite.write(picture, { place }, { place.size().toLong() }, { removed = true; true })
        assertArrayEquals(picture, place.toByteArray())
        assertTrue("nothing removed after a good write", !removed)
    }

    @Test
    fun aWriteThatDiesPartWayIsRemovedAndSaidSo() {
        var removed = false
        val dying = object : OutputStream() {
            var n = 0
            override fun write(b: Int) { if (++n > 400) throw IOException("No space left on device") }
        }
        try {
            ExportWrite.write(picture, { dying }, { 400L }, { removed = true; true })
            fail("a write that died must not report success")
        } catch (e: JbArchiveException) {
            assertTrue(removed)
            assertTrue(e.message!!, e.message!!.contains("did not arrive whole") && e.message!!.contains("removed"))
            assertTrue(e.message!!, e.message!!.contains("No space left on device"))
        }
    }

    @Test
    fun aShortFileFoundAfterTheWriteIsRemovedAndSaidSo() {
        var removed = false
        try {
            ExportWrite.write(picture, { ByteArrayOutputStream() }, { 512L }, { removed = true; true })
            fail("a short file must not report success")
        } catch (e: JbArchiveException) {
            assertTrue(removed)
            assertTrue(e.message!!, e.message!!.contains("512 of 1000 bytes"))
        }
    }

    @Test
    fun whenTheFolderCannotRemoveItThePersonIsToldToDeleteIt() {
        try {
            ExportWrite.write(picture, { ByteArrayOutputStream() }, { 10L }, { false })
            fail()
        } catch (e: JbArchiveException) {
            assertTrue(e.message!!, e.message!!.contains("could not be removed; delete it and export again"))
        }
    }

    @Test
    fun aFolderThatCannotSayItsSizeIsTrustedAfterAGoodWrite() {
        val place = ByteArrayOutputStream()
        ExportWrite.write(picture, { place }, { null }, { fail("nothing to remove"); true })
        assertEquals(1000, place.size())
    }

    @Test
    fun aPlaceThatCannotBeOpenedIsRefusedInWords() {
        try {
            ExportWrite.write(picture, { null }, { null }, { true })
            fail()
        } catch (e: JbArchiveException) {
            assertEquals("the export destination could not be opened", e.message)
        }
    }

    // Note 9, 12-05: the save screen makes the file before the picture is made. A refused export (a blank
    // drawing has nothing to export) left an empty 0-byte file in Downloads under the chosen name.
    @Test
    fun aRefusedExportRemovesTheEmptyFileTheSaveScreenMade() {
        var removed = false
        try {
            ExportWrite.prepare({ throw JbArchiveException("nothing is drawn yet, so there is nothing to export") },
                { removed = true; true })
            fail("the refusal must still reach the person")
        } catch (e: JbArchiveException) {
            assertEquals("the refusal's own words, unchanged", "nothing is drawn yet, so there is nothing to export", e.message)
        }
        assertTrue("the empty file the save screen made is removed", removed)
    }

    @Test
    fun aRefusalStillReachesThePersonWhenTheFileCannotBeRemoved() {
        try {
            ExportWrite.prepare({ throw JbArchiveException("nothing to export") }, { throw SecurityException("no") })
            fail()
        } catch (e: JbArchiveException) {
            assertEquals("nothing to export", e.message)
        }
    }

    @Test
    fun aPictureThatIsMadeIsHandedOnAndNothingRemoved() {
        val made = ExportWrite.prepare({ picture }, { fail("nothing to remove"); true })
        assertArrayEquals(picture, made)
    }
}
