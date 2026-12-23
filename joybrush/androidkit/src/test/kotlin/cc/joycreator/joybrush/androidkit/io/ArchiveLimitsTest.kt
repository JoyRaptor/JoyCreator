package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile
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

    private fun open(file: File): JbContents =
        JbArchive.openDeferringMedia(file).also { (it.tiles as? Closeable)?.close() }

    /** Past both old bounds (20,000 parts, 1 GiB unpacked): the old writer saved this and the old reader refused it. */
    @Test fun aDrawingOverTheOldLimitsOpens() {
        val file = temp()
        JbArchive.save(file, drawing(20_100, ByteArray(256 * 256 * 4)))
        assertEquals(20_100, open(file).tiles.size)
        file.delete()
    }

    /**
     * Reader and writer must count alike. For each bound, set exactly to what a file holds: it saves and opens. One less:
     * the save is refused in plain words, the last save stays, and that file is refused on opening too.
     */
    @Test fun theWriterAndTheReaderShareEveryBound() {
        val lines = LineArchiveFixture.linesOnly().copy(thumbnailPng = ByteArray(100) { 1 })
        val probe = temp().also { JbArchive.save(it, lines) }
        val parts = ZipFile(probe).use { zip -> zip.entries().toList().associate { it.name to it.size.toInt() } }
        fun largest(end: String) = parts.filterKeys { it.endsWith(end) }.values.max()
        class Bound(val name: String, val holds: Long, val get: () -> Long, val set: (Long) -> Unit)
        val bounds = listOf(
            Bound("parts", parts.size.toLong(), { ArchiveLimits.entries.toLong() }, { ArchiveLimits.entries = it.toInt() }),
            Bound("unpacked bytes", parts.values.sumOf { it.toLong() }, { ArchiveLimits.totalBytes }, { ArchiveLimits.totalBytes = it }),
            Bound("document", largest("document.json").toLong(), { ArchiveLimits.document.toLong() }, { ArchiveLimits.document = it.toInt() }),
            Bound("thumbnail", 100L, { ArchiveLimits.thumbnail.toLong() }, { ArchiveLimits.thumbnail = it.toInt() }),
            Bound("strokes", largest("strokes.jbs").toLong(), { ArchiveLimits.strokes.toLong() }, { ArchiveLimits.strokes = it.toInt() }),
            Bound("brush", parts.filterKeys { it.startsWith("brushes/") && it.endsWith(".json") }.values.max().toLong(),
                { ArchiveLimits.brush.toLong() }, { ArchiveLimits.brush = it.toInt() }),
        )
        for (bound in bounds) {
            val usual = bound.get()
            val file = temp()
            try {
                bound.set(bound.holds)
                JbArchive.save(file, lines)
                JbArchive.open(file)
                val good = file.readBytes()
                bound.set(bound.holds - 1)
                for (save in listOf<() -> Unit>({ JbArchive.save(file, lines) }, { JbArchive.saveCarrying(file, lines, null) })) {
                    val said = assertFailsWith<JbArchiveException>(bound.name) { save() }.message.orEmpty()
                    assertTrue(said.startsWith(ArchivePlain.TOO_BIG), "${bound.name}: $said")
                }
                assertContentEquals(good, file.readBytes(), bound.name)
                assertFailsWith<JbArchiveException>("the reader does not ask about ${bound.name}") { JbArchive.open(file) }
            } finally {
                bound.set(usual)
            }
        }
    }
}
