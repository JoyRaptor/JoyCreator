package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.DocOps
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PLAIN-ERRORS (12-05): a failed open or save starts with a sentence a person understands; the archive's own report is
 * kept behind it, word for word, for the log. The stream reader inside is unchanged.
 */
class ArchivePlainTest {
    private fun temp(): File = Files.createTempDirectory("jb-plain").toFile()

    private fun drawing(): JbContents {
        var id = 0
        return JbContents(DocOps.newDocument("doc", "Art", 64, 64) { "id${id++}" }, emptyMap(), emptyMap())
    }

    @Test fun aMissingFileSaysSoPlainly() {
        val missing = File(temp(), "gone.joybrush")
        for (open in listOf<(File) -> Any>({ JbArchive.open(it) }, { JbArchive.openDeferringMedia(it) })) {
            val m = assertFailsWith<JbArchiveException> { open(missing) }.message.orEmpty()
            assertTrue(m.startsWith(ArchivePlain.MISSING), m)
            assertTrue("there is no file at" in m, "the report is kept behind it: $m")
        }
    }

    @Test fun aDamagedFileSaysSoPlainlyOnceAndKeepsTheReport() {
        val f = File(temp(), "bad.joybrush").apply { writeBytes(ByteArray(300) { (it * 7).toByte() }) }
        val plain = assertFailsWith<JbArchiveException> { JbArchive.open(f) }.message.orEmpty()
        val deferred = assertFailsWith<JbArchiveException> { JbArchive.openDeferringMedia(f) }.message.orEmpty()
        assertTrue(plain.startsWith(ArchivePlain.DAMAGED), plain)
        assertEquals(plain, deferred, "both doors say the same words")
        assertEquals(plain.indexOf(ArchivePlain.DAMAGED), plain.lastIndexOf(ArchivePlain.DAMAGED), "led once: $plain")
    }

    @Test fun theStreamReaderInsideIsUnchanged() {
        val m = assertFailsWith<JbArchiveException> { JbArchive.read(ByteArrayInputStream(ByteArray(10))) }.message.orEmpty()
        assertFalse(ArchivePlain.isLed(m), "only the file's door leads: $m")
    }

    @Test fun aFullPhoneIsSaidPlainlyAndTheOlderFileStays() {
        val f = File(temp(), "a.joybrush")
        JbArchive.save(f, drawing())
        val before = f.readBytes()
        try {
            JbArchive.beforeCommit = { throw java.io.IOException("write failed: ENOSPC (No space left on device)") }
            val m = assertFailsWith<JbArchiveException> { JbArchive.save(f, drawing()) }.message.orEmpty()
            assertTrue(m.startsWith(ArchivePlain.NO_SPACE), m)
            assertTrue("No space left on device" in m, "the report is kept behind it: $m")
        } finally { JbArchive.beforeCommit = null }
        assertTrue(before.contentEquals(f.readBytes()), "the file the person had is the file they have")
    }

    @Test fun aFileThatCannotBeReplacedIsSaidPlainly() {
        val dir = temp()
        val f = File(dir, "a.joybrush")
        JbArchive.save(f, drawing())
        // The older backup is a folder with something in it: it cannot be removed, so the save stops before any move.
        File(dir, "a.joybrush.bak").apply { mkdirs(); File(this, "x").writeText("x") }
        val m = assertFailsWith<JbArchiveException> { JbArchive.save(f, drawing()) }.message.orEmpty()
        assertTrue(m.startsWith(ArchivePlain.BUSY), m)
    }

    @Test fun anyOtherStorageFailureIsSaidPlainly() {
        val f = File(temp(), "a.joybrush")
        try {
            JbArchive.beforeCommit = { throw java.io.IOException("EIO") }
            val m = assertFailsWith<JbArchiveException> { JbArchive.save(f, drawing()) }.message.orEmpty()
            assertTrue(m.startsWith(ArchivePlain.NOT_WRITTEN), m)
        } finally { JbArchive.beforeCommit = null }
    }
}
