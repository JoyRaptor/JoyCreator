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

    private fun saved(at: Long, content: Int) = drawing.apply { writeBytes(ByteArray(100) { content.toByte() }); setLastModified(at) }
    private fun kept() = DrawingHistory.list(DrawingVersions.directory(drawing))

    @Test fun aVersionIsKeptEveryTenMinutesOfWorkAndTheOldestGo() {
        val start = 1_700_000_000_000L
        DrawingVersions.keep(saved(start, 0))
        assertNull(DrawingVersions.keep(saved(start + 5 * minute, 1)), "too soon after the last one")
        for (i in 1..12) DrawingVersions.keep(saved(start + i * 11 * minute, i + 1))
        assertEquals(DrawingVersions.KEEP, kept().size)
        assertEquals(start + 12 * 11 * minute, DrawingVersions.timeOf(kept().first()))
        assertContentEquals(ByteArray(100) { 13 }, kept().first().readBytes())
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

    @Test fun aVersionKeepsTheDrawingsPictureAsItWas() {
        val picture = File(folder, "thumbs/current.joybrush.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(7)) }
        val version = DrawingVersions.keep(saved(1_700_000_000_000L, 1), gapMs = 0)!!
        picture.writeBytes(byteArrayOf(8))
        assertContentEquals(byteArrayOf(7), DrawingVersions.thumbnail(version))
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
