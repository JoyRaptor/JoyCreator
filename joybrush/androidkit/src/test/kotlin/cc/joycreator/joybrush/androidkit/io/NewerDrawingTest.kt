package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.DocOps
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.*

/**
 * JB-newerfile: a drawing saved by a newer app is not replaced by its old backup. It used to be: the backup (or an earlier
 * version) was opened as "recovered", and the next saves went over the newer drawing. It is refused in plain words instead,
 * and every file stays as it lies.
 */
class NewerDrawingTest {
    private val words = "This drawing was saved by a newer Joy Creator. Update the app to open it. Your drawing is safe."

    private fun contents(name: String): JbContents {
        var id = 0
        return JbContents(DocOps.newDocument("doc", name, 2, 2) { "id${id++}" }, emptyMap(), emptyMap())
    }

    private fun old(file: File, name: String = "Old"): File { file.parentFile.mkdirs(); JbArchive.save(file, contents(name)); return file }

    /** [file] as an app of the year after next writes it: a later version number, and, when [strange], a kind of layer nobody knows yet. */
    private fun newer(file: File, strange: Boolean = false): File {
        val from = old(File(file.parentFile, "made-${file.name}"), "New")
        ZipFile(from).use { zip ->
            ZipOutputStream(file.outputStream()).use { out ->
                for (e in zip.entries()) {
                    var bytes = zip.getInputStream(e).readBytes()
                    if (e.name == "document.json") {
                        var text = bytes.toString(Charsets.UTF_8).replaceFirst(Regex("\"version\": \\d+"), "\"version\": 999")
                        if (strange) text = text.replace("\"PAINT\"", "\"FOG\"")
                        bytes = text.toByteArray()
                    }
                    val put = ZipEntry(e.name)
                    if (e.method == ZipEntry.STORED) { put.method = ZipEntry.STORED; put.size = e.size; put.compressedSize = e.size; put.crc = e.crc }
                    out.putNextEntry(put); out.write(bytes); out.closeEntry()
                }
            }
        }
        from.delete()
        return file
    }

    private fun inDirectory(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("joybrush-newer-").toFile()
        try { test(dir) } finally { dir.walkBottomUp().forEach { it.delete() } }
    }

    /** Opening [file] is refused in [words], and nothing in [dir] has changed. */
    private fun refused(dir: File, file: File) {
        val before = dir.walkTopDown().filter { it.isFile }.associateWith { it.readBytes() }
        val opened = try { DrawingHistory.readWorking(file) } catch (e: JbArchiveException) {
            assertTrue(e.message.orEmpty().startsWith(words), e.message)
            null
        }
        assertNull(opened?.contents?.doc?.name, "a drawing was opened in its place")
        val after = dir.walkTopDown().filter { it.isFile }.associateWith { it.readBytes() }
        assertEquals(before.keys, after.keys)
        for ((f, bytes) in before) assertContentEquals(bytes, after.getValue(f), f.name)
    }

    @Test fun byItself() = inDirectory { dir -> refused(dir, newer(File(dir, "hen.joybrush"))) }

    @Test fun notItsBackup() = inDirectory { dir ->
        old(File(dir, "hen.joybrush.bak"))
        refused(dir, newer(File(dir, "hen.joybrush")))
    }

    @Test fun notAnEarlierVersion() = inDirectory { dir ->
        val file = newer(File(dir, "hen.joybrush"))
        old(File(DrawingVersions.directory(file), "1792000000000-a.joybrush"))
        refused(dir, file)
    }

    @Test fun alsoWhenItHoldsWhatThisAppCannotRead() = inDirectory { dir ->
        old(File(dir, "hen.joybrush.bak"))
        refused(dir, newer(File(dir, "hen.joybrush"), strange = true))
    }

    /** The app was killed between the two moves of a save: the newest save is the `.tmp`, and it is the newer app's. */
    @Test fun alsoWhenItsSaveWasCutShortBeforeTheMove() = inDirectory { dir ->
        old(File(dir, "hen.joybrush.bak"))
        newer(File(dir, "hen.joybrush.tmp"))
        refused(dir, File(dir, "hen.joybrush"))
    }

    /** The drawing's own file is damaged: what lies behind it is the newer app's, and older ones behind that do not stand in for it. */
    @Test fun alsoWhenOnlyTheBackupIsNewer() = inDirectory { dir ->
        val file = File(dir, "hen.joybrush").apply { writeText("broken") }
        newer(File(dir, "hen.joybrush.bak"))
        old(File(DrawingVersions.directory(file), "1792000000000-a.joybrush"))
        refused(dir, file)
    }

    @Test fun everyOtherWayToOpenSaysTheSame() = inDirectory { dir ->
        val file = newer(File(dir, "hen.joybrush"))
        val ways = listOf<() -> Any>({ JbArchive.open(file) }, { JbArchive.openDeferringMedia(file) },
            { StagedDrawing.stage(File(dir, "stage"), ByteArrayInputStream(file.readBytes())).use { it.read() } })
        for (way in ways) {
            val said = assertFailsWith<JbArchiveException> { way() }.message.orEmpty()
            assertTrue(said.startsWith(words), said)
        }
    }

    /** What was there before: a damaged drawing of this app's own time is still opened from its backup. */
    @Test fun aDamagedOneStillComesFromItsBackup() = inDirectory { dir ->
        val file = File(dir, "hen.joybrush").apply { writeText("broken") }
        old(File(dir, "hen.joybrush.bak"), "Backup")
        val read = assertNotNull(DrawingHistory.readWorking(file))
        assertTrue(read.recoveredBackup)
        assertEquals("Backup", read.contents.doc.name)
    }
}
