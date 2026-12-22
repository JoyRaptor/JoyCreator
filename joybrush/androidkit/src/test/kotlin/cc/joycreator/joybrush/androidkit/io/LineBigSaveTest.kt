package cc.joycreator.joybrush.androidkit.io

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * 40 painted layers on the Note 9 (12-22): the save made on leaving ran out of memory. A drawing with editable lines read
 * every tile it had set aside on disk back into memory, and then held every saved look until the file was written.
 */
class LineBigSaveTest {
    private class Counting<K>(private val of: Map<K, ByteArray>) : AbstractMap<K, ByteArray>(), TileStream<K> {
        var gets = 0
        var takes = 0
        override val entries: Set<Map.Entry<K, ByteArray>> get() { gets += of.size; return of.entries }
        override val size: Int get() = of.size
        override val keys: Set<K> get() = of.keys
        override fun containsKey(key: K): Boolean = key in of
        override fun get(key: K): ByteArray? { gets++; return of[key] }
        override fun sizeOf(key: K): Int? = of[key]?.size
        override fun take(key: K): ByteArray { takes++; return of.getValue(key) }
    }

    private val at = Triple("l", "c", "0_0")

    @Test fun filingTilesAsLooksReadsNoneOfThem() {
        val full = LineArchiveFixture.linesOnly()
        val tiles = Counting(mapOf(at to LineArchiveFixture.tile(5)))
        val plain = full.copy(doc = full.doc.copy(brushes = emptyList(), layers = full.doc.layers.map { l ->
            l.copy(cels = l.cels.map { it.copy(looks = emptyList(), strokesFile = null) }) }),
            tiles = tiles, looks = emptyMap(), strokes = emptyMap(), brushes = emptyMap())
        val planes = listOf(PlaneItems("l", "c", full.strokes.getValue("l" to "c"), setOf("0_0"), emptyMap(), emptyMap()))
        val saved = LineSaveMapping.apply(plain, planes, full.brushes)
        assertEquals(0, tiles.gets + tiles.takes, "tiles read while the save was being put together")
        assertContentEquals(LineArchiveFixture.tile(5), saved.looks.getValue(at))
        assertEquals(null, saved.tiles[at])
    }

    @Test fun looksAreTakenOneAtATimeAsTheyAreWritten() {
        val full = LineArchiveFixture.linesOnly()
        val looks = Counting(full.looks)
        val bytes = ByteArrayOutputStream().also { JbArchive.write(it, full.copy(looks = looks)) }.toByteArray()
        assertEquals(0, looks.gets, "looks held before the file is written")
        assertEquals(1, looks.takes)
        assertContentEquals(LineArchiveFixture.encoded(full), bytes)
    }
}
