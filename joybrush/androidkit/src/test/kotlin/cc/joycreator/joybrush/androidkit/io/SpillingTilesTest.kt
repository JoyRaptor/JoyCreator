package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.RectPx
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ATL-j: a save that read a very big drawing whole used to hold every tile in the heap while the archive was written, and ran
 * out of memory on the Note 9 (about 900 picture and 200 paint tiles). [SpillingTiles] keeps a budget in memory and the rest
 * in a file, and the archive writer takes one tile at a time.
 */
class SpillingTilesTest {
    private fun tile(seed: Int) = ByteArray(TILE_BYTES) { ((it * 31 + seed * 17 + (it shr 8)) and 0xFF).toByte() }
    private fun spillDir() = File(System.getProperty("java.io.tmpdir"), "spilltest-${System.nanoTime()}").also { it.mkdirs(); it.deleteOnExit() }
    private fun leftovers(dir: File) = dir.listFiles { f -> f.name.startsWith("jbspill") }?.size ?: 0

    @Test fun tilesPastTheBudgetGoToAFileAndComeBackExactlyOneAtATime() {
        val dir = spillDir()
        val budget = 4L * TILE_BYTES
        val keep = SpillingTiles<String>(dir, budget)
        val all = (0 until 40).associate { "t$it" to tile(it) }
        for ((k, v) in all) keep[k] = v
        assertEquals(40, keep.size)
        assertTrue(keep.mostInMemory <= budget, "held ${keep.mostInMemory} bytes against a budget of $budget")
        assertEquals(36, keep.spilled)
        assertEquals(1, leftovers(dir))
        for ((k, v) in all) {
            assertEquals(TILE_BYTES, keep.sizeOf(k))
            assertContentEquals(v, keep.take(k), k)
        }
        assertEquals(all.keys.toList(), keep.keys.toList(), "the order the tiles came in is kept")
        // Walking the map still works and gives the same bytes (anything that was written to read every tile).
        for ((k, v) in keep) assertContentEquals(all.getValue(k), v)
        keep.finished()
        assertEquals(0, leftovers(dir), "the spill file goes when the save ends")
    }

    @Test fun aDrawingUnderTheBudgetNeverTouchesTheDisk() {
        val dir = spillDir()
        val keep = SpillingTiles<String>(dir, 64L shl 20)
        for (i in 0 until 10) keep["t$i"] = tile(i)
        assertEquals(0, keep.spilled)
        assertEquals(0, leftovers(dir))
    }

    @Test fun noDirectoryMeansNothingSpills() {
        val keep = SpillingTiles<String>(null, 1L)
        for (i in 0 until 5) keep["t$i"] = tile(i)
        assertEquals(0, keep.spilled)
        assertEquals(5L * TILE_BYTES, keep.mostInMemory)
    }

    @Test fun aSpilledSaveWritesTheSameDrawingAPlainSaveWrites() {
        val dir = spillDir()
        val names = (0 until 24).map { "${it}_0" }
        val doc = JbDocument(
            id = "doc-spill", name = "Spill",
            boards = listOf(Board(id = "b", name = "Board", kind = BoardKind.CANVAS, rect = RectPx(0, 0, 256 * 24, 256))),
            layers = listOf(Layer(id = "p", name = "Layer 1", kind = LayerKind.PAINT, cels = listOf(Cel(id = "c", tiles = names)))),
            activeLayerId = "p", activeBoardId = "b",
        )
        val plain = names.associate { Triple("p", "c", it) to tile(it.hashCode() and 0xFF) }
        val spilled = SpillingTiles<Triple<String, String, String>>(dir, 3L * TILE_BYTES)
        for ((k, v) in plain) spilled[k] = v
        assertTrue(spilled.spilled > 15, "most of the picture is in the file, not the heap")
        val a = File.createTempFile("spillA", ".joybrush").also { it.delete(); it.deleteOnExit() }
        val b = File.createTempFile("spillB", ".joybrush").also { it.delete(); it.deleteOnExit() }
        JbArchive.save(a, JbContents(doc, plain, emptyMap(), null, emptyMap()))
        JbArchive.saveCarrying(b, SparseContents(JbContents(doc, spilled, emptyMap(), null, emptyMap()), streamed = true), null)
        val got = JbArchive.open(b)
        assertEquals(plain.keys, got.tiles.keys)
        for ((k, v) in plain) assertContentEquals(v, got.tiles.getValue(k), "$k")
        assertEquals(JbArchive.open(a).doc, got.doc)
        assertEquals(0, leftovers(dir), "the writer's end removed the spill file")
        assertFalse(spilled.mostInMemory > 3L * TILE_BYTES)
    }
}
