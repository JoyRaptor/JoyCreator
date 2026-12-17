package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.core.paint.UndoLog
import kotlin.test.*

/**
 * SEL-b: a paint move on tiles editable lines cross is made on the paint items (base and pixel slabs), never on the composed
 * tile, so the lines stay exactly as they are. Textures are plain Ints here; "clearing" one makes a new name.
 */
class PaintItemsMoveTest {
    private val cover = ByteArray(4) { 255.toByte() }
    private var next = 1000
    private val released = ArrayList<Int>()

    private fun plan(
        items: Map<Long, List<PaintItemsMove.Item>>,
        crossed: Set<Long> = items.keys,
        sourceCover: Map<Long, ByteArray> = emptyMap(),
        placedSeq: Long? = null,
        placedKeys: Set<Long> = emptySet(),
        placed: Map<Long, ByteArray> = emptyMap(),
        newSeq: Long = 9,
        clearTo: (Int) -> Int? = { next++ },
    ) = PaintItemsMove.plan("paint", null, { it in crossed }, { items[it].orEmpty() }, sourceCover, placedSeq, placedKeys,
        placed, newSeq, clear = { tex, _ -> clearTo(tex) }, upload = { next++ }, release = { released += it })

    private fun UndoLog.SlabChange<Int>.text() = "$key@$seq:${before?.texture}->${after?.texture}"

    @Test fun theSourceClearsTheBaseAndPaintSlabsButKeepsErasures() {
        val items = mapOf(1L to listOf(
            PaintItemsMove.Item(0, "normal", 10), PaintItemsMove.Item(2, "normal", 12), PaintItemsMove.Item(3, "erase", 13),
            PaintItemsMove.Item(4, "multiply", 14)))
        val out = plan(items, sourceCover = mapOf(1L to cover)).map { it.text() }
        assertEquals(listOf("1@0:10->1000", "1@2:12->1001", "1@4:14->1002"), out)
    }

    @Test fun anItemTheCoverTakesNothingFromIsNotAChangeAndAnEmptiedOneGoes() {
        val items = mapOf(1L to listOf(PaintItemsMove.Item(0, "normal", 10), PaintItemsMove.Item(2, "normal", 12)))
        val out = plan(items, sourceCover = mapOf(1L to cover), clearTo = { if (it == 10) 10 else null })
        assertEquals(listOf("1@2:12->null"), out.map { it.text() })
    }

    @Test fun theLastPlacementGoesAndTheNewOneLandsOnTopAsPlainPaint() {
        val items = mapOf(
            1L to listOf(PaintItemsMove.Item(0, "normal", 10), PaintItemsMove.Item(5, "normal", 15)),
            2L to listOf(PaintItemsMove.Item(5, "normal", 25)))
        val out = plan(items, placedSeq = 5, placedKeys = setOf(1L, 2L), placed = mapOf(2L to byteArrayOf(0, 0, 0, 9)), newSeq = 6)
        assertEquals(listOf("1@5:15->null", "2@5:25->null", "2@6:null->1000"), out.map { it.text() })
        assertEquals("normal", out.last().after?.op)
    }

    @Test fun theLastPlacementIsNeverClearedAsSourcePaint() {
        val items = mapOf(1L to listOf(PaintItemsMove.Item(0, "normal", 10), PaintItemsMove.Item(5, "normal", 15)))
        val out = plan(items, sourceCover = mapOf(1L to cover), placedSeq = 5, placedKeys = setOf(1L), newSeq = 6)
        assertEquals(listOf("1@0:10->1000", "1@5:15->null"), out.map { it.text() })
    }

    @Test fun tilesNoLineCrossesAndEmptyPaintAreLeftToThePixelPath() {
        val items = mapOf(1L to listOf(PaintItemsMove.Item(0, "normal", 10)), 2L to listOf(PaintItemsMove.Item(0, "normal", 20)))
        val out = plan(items, crossed = setOf(1L), sourceCover = mapOf(1L to cover, 2L to cover),
            placed = mapOf(2L to byteArrayOf(1, 1, 1, 1), 1L to ByteArray(4)))
        assertEquals(listOf("1@0:10->1000"), out.map { it.text() })
    }

    @Test fun aFailedPlanReleasesWhatItMade() {
        val items = mapOf(1L to listOf(PaintItemsMove.Item(0, "normal", 10), PaintItemsMove.Item(2, "normal", 12)))
        assertFailsWith<IllegalStateException> {
            plan(items, sourceCover = mapOf(1L to cover), clearTo = { if (it == 12) error("no room") else next++ })
        }
        assertEquals(listOf(1000), released)
    }

    @Test fun clearedTakesOffExactlyWhatALiftTakes() {
        val tile = byteArrayOf(200.toByte(), 100, 50, 255.toByte(), 10, 20, 30, 40)
        val half = byteArrayOf(128.toByte(), 0)
        val left = assertNotNull(PaintItemsMove.cleared(tile, half))
        // v - round(v * 128 / 255) for the first pixel; the second pixel is outside the cover and stays.
        assertContentEquals(byteArrayOf(100, 50, 25, 127, 10, 20, 30, 40), left)
        assertNull(PaintItemsMove.cleared(tile, byteArrayOf(255.toByte(), 255.toByte())))
    }
}
