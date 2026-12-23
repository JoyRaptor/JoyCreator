package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import java.io.Closeable
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertEquals

/** Whatever the writer accepts, the reader has to open again: a saved drawing that will not open is a lost drawing. */
class ArchiveLimitsTest {
    private fun temp() = File.createTempFile("limits", ".joybrush").also { it.delete(); it.deleteOnExit(); File(it.path + ".bak").deleteOnExit() }

    private fun drawing(count: Int, tile: ByteArray): JbContents {
        val names = (0 until count).map { "${it % 100}_${it / 100}" }
        val doc = LineArchiveFixture.linesOnly().doc.copy(version = 11, brushes = emptyList(),
            layers = listOf(Layer(id = "l", name = "Layer 1", kind = LayerKind.PAINT, cels = listOf(Cel(id = "c", tiles = names)))),
            activeLayerId = "l")
        return JbContents(doc = doc, tiles = names.associate { Triple("l", "c", it) to tile }, strokes = emptyMap())
    }

    /** 4,200 painted tiles are past one gigabyte once unpacked: the old reader refused what the old writer had saved. */
    @Test fun aDrawingOverAGigabyteOpensAgain() {
        val file = temp()
        JbArchive.save(file, drawing(4_200, ByteArray(256 * 256 * 4)))
        val back = JbArchive.openDeferringMedia(file)
        try { assertEquals(4_200, back.tiles.size) } finally { (back.tiles as? Closeable)?.close() }
    }

    /** A save over a limit says so in plain words and leaves the file that was there. */
    @Test fun aDrawingTooBigForTheReaderIsNotSavedAndTheLastSaveStays() {
        val tile = ByteArray(256 * 256 * 4)
        val file = temp()
        JbArchive.save(file, drawing(2, tile))
        val good = file.readBytes()
        val entries = ArchiveLimits.entries
        val total = ArchiveLimits.totalBytes
        try {
            for (tooSmall in listOf({ ArchiveLimits.entries = 5 }, { ArchiveLimits.totalBytes = 3L * tile.size })) {
                ArchiveLimits.entries = entries
                ArchiveLimits.totalBytes = total
                tooSmall()
                val plain = assertFailsWith<JbArchiveException> { JbArchive.save(file, drawing(6, tile)) }.message.orEmpty()
                assertTrue(plain.startsWith(ArchivePlain.TOO_BIG), plain)
                assertFailsWith<JbArchiveException> { JbArchive.saveCarrying(file, drawing(6, tile), null) }
                assertContentEquals(good, file.readBytes())
            }
        } finally {
            ArchiveLimits.entries = entries
            ArchiveLimits.totalBytes = total
        }
    }
}
