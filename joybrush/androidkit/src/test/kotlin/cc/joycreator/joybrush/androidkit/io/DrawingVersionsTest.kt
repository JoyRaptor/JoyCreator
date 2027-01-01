package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DrawingVersionsTest {
    private val folder = Files.createTempDirectory("versions").toFile()
    private val drawing = File(folder, "current.joybrush")
    private val minute = 60_000L

    /** A whole saved file (a zip with its end), the same length whatever the content. */
    private fun whole(content: Int): ByteArray = java.io.ByteArrayOutputStream().also { out ->
        java.util.zip.ZipOutputStream(out).use { zip ->
            zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
            zip.putNextEntry(java.util.zip.ZipEntry("document.json").apply { time = 0 })
            zip.write(ByteArray(100) { content.toByte() })
        }
    }.toByteArray()
    private fun saved(at: Long, content: Int) = drawing.apply { writeBytes(whole(content)); setLastModified(at) }
    private fun kept() = DrawingHistory.list(DrawingVersions.directory(drawing))

    @Test fun aVersionIsKeptEveryTenMinutesOfWorkAndTheOldestGo() {
        val start = 1_700_000_000_000L
        DrawingVersions.keep(saved(start, 0))
        assertNull(DrawingVersions.keep(saved(start + 5 * minute, 1)), "too soon after the last one")
        for (i in 1..12) DrawingVersions.keep(saved(start + i * 11 * minute, i + 1))
        assertEquals(DrawingVersions.KEEP, kept().size)
        assertEquals(start + 12 * 11 * minute, DrawingVersions.timeOf(kept().first()))
        assertContentEquals(whole(13), kept().first().readBytes())
    }

    @Test fun theSameWorkIsNotKeptTwiceAndAnEmptyOrMissingFileNever() {
        val at = 1_700_000_000_000L
        DrawingVersions.keep(saved(at, 1), gapMs = 0)
        assertNull(DrawingVersions.keep(drawing, gapMs = 0))
        drawing.writeBytes(ByteArray(0))
        assertNull(DrawingVersions.keep(drawing, gapMs = 0))
        drawing.delete()
        assertNull(DrawingVersions.keep(drawing, gapMs = 0))
        assertEquals(1, kept().size)
    }

    /** A cut-off file kept as a version would push out a good one and then not open. */
    @Test fun aCutOffDrawingTakesNoPlaceAmongTheVersions() {
        val start = 1_700_000_000_000L
        for (i in 1..DrawingVersions.KEEP) DrawingVersions.keep(saved(start + i * 11 * minute, i))
        val good = kept().map { it.name }
        drawing.writeBytes(whole(99).copyOf(60))
        drawing.setLastModified(start + 1000 * minute)
        assertNull(DrawingVersions.keep(drawing, gapMs = 0))
        assertEquals(good, kept().map { it.name })
    }

    @Test fun aVersionKeepsTheDrawingsPictureAsItWas() {
        val picture = File(folder, "thumbs/current.joybrush.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(7)) }
        val version = DrawingVersions.keep(saved(1_700_000_000_000L, 1), gapMs = 0)!!
        picture.writeBytes(byteArrayOf(8))
        assertContentEquals(byteArrayOf(7), DrawingVersions.thumbnail(version))
    }

    /** What lies on the path now is [content], moved there as a sync does. */
    private fun movedOnto(at: Long, content: Int) {
        val part = File(folder, "part").apply { writeBytes(whole(content)); setLastModified(at) }
        Files.move(part.toPath(), drawing.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
    private fun saves(content: Int) {
        val from = File(folder, "ours").apply { writeBytes(whole(content)) }
        JbArchive.copySaved(from, drawing)
    }

    /** Same second, same size: only which file it is tells them apart (a PC with Windows cannot say that, so there it is skipped). */
    @Test fun anotherDevicesDrawingInOurPlaceIsKeptWhenWeSaveOverIt() {
        val at = 1_700_000_000_000L
        val ours = DrawingRecovery.mark(saved(at, 1))
        movedOnto(at, 2)
        org.junit.Assume.assumeTrue("Windows does not say which file it is", DrawingRecovery.identity(drawing) != null)
        saves(3)
        DrawingVersions.keepOthers(drawing, ours)
        assertContentEquals(whole(3), drawing.readBytes())
        assertContentEquals(whole(2), kept().single().readBytes())
    }

    @Test fun oneOfAnotherDateIsKeptToo() {
        val ours = DrawingRecovery.mark(saved(1_700_000_000_000L, 1))
        movedOnto(1_700_000_009_000L, 2)
        saves(3)
        DrawingVersions.keepOthers(drawing, ours)
        assertContentEquals(whole(2), kept().single().readBytes())
    }

    @Test fun ourOwnEarlierSaveIsNotKeptAtEverySave() {
        var ours = DrawingRecovery.mark(saved(1_700_000_000_000L, 1))
        for (i in 2..4) {
            saves(i)
            assertNull(DrawingVersions.keepOthers(drawing, ours))
            ours = DrawingRecovery.mark(drawing)
        }
        assertNull(DrawingVersions.keepOthers(drawing, null), "nothing was known, nothing is claimed")
        assertContentEquals(whole(3), File(drawing.path + ".bak").readBytes())
    }

    @Test fun eachDrawingHasItsOwn() {
        DrawingVersions.keep(saved(1_700_000_000_000L, 1), gapMs = 0)
        val other = File(folder, "drawing-2.joybrush").apply { writeBytes(byteArrayOf(1)) }
        assertEquals(0, DrawingHistory.list(DrawingVersions.directory(other)).size)
    }

    /** The drawing's file gone, or it and its backup both damaged: the newest version opens, never a blank page. */
    @Test fun aLostOrDamagedDrawingOpensItsNewestVersion() {
        val whole = JbArchive.open(File(folder, "x").also { JbArchive.save(it, LineArchiveFixture.linesOnly()) })
        JbArchive.save(drawing, whole)
        DrawingVersions.keep(drawing, gapMs = 0)
        for (lose in listOf<() -> Unit>({ drawing.delete() }, {
            drawing.writeText("torn"); File(drawing.path + ".bak").writeText("torn too")
        })) {
            File(drawing.path + ".bak").delete()
            lose()
            val opened = DrawingHistory.readWorking(drawing) { JbArchive.open(it) }
            assertEquals(whole.doc, opened?.contents?.doc)
            assertEquals(true, opened?.recoveredBackup)
        }
    }
}
