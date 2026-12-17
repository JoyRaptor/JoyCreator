package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.*

/** DOOR-4: a Studio frame becomes a new drawing: the frame on the bottom layer, an empty layer on top to paint on. */
class PictureDrawingTest {
    private var next = 0
    private val ids = { "id${next++}" }

    /** A picture [w] x [h], premultiplied RGBA, every pixel opaque and telling its own place. */
    private fun picture(w: Int, h: Int, clearLeftColumns: Int = 0): ByteArray {
        val out = ByteArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val i = (y * w + x) * 4
            if (x < clearLeftColumns) continue
            out[i] = (x and 0xFF).toByte(); out[i + 1] = (y and 0xFF).toByte(); out[i + 2] = 7; out[i + 3] = 0xFF.toByte()
        }
        return out
    }

    @Test fun theFrameIsTheBottomLayerAndAnEmptyLayerIsOnTopAndActive() {
        val c = PictureDrawing.contents("doc", "Frame from Holiday", picture(300, 200), 300, 200, ids)
        assertEquals(listOf("Studio frame", "Layer 1"), c.doc.layers.map { it.name })
        assertTrue(c.doc.layers.all { it.kind == LayerKind.PAINT })
        assertEquals(c.doc.layers[1].id, c.doc.activeLayerId, "you paint on the empty layer, not on the frame")
        assertTrue(c.doc.layers[1].cels.single().tiles.isEmpty())
        assertEquals(300, c.doc.boards.single().rect.w); assertEquals(200, c.doc.boards.single().rect.h)
        assertEquals("Frame from Holiday", c.doc.name)
        assertEquals(emptyList(), DocOps.validate(c.doc))
    }

    @Test fun everyPixelLandsInItsTileAtItsPlace() {
        val w = TILE_SIZE + 44; val h = TILE_SIZE + 10
        val c = PictureDrawing.contents("doc", "F", picture(w, h), w, h, ids)
        val frame = c.doc.layers[0]; val cel = frame.cels.single()
        assertEquals(setOf("0_0", "1_0", "0_1", "1_1"), cel.tiles.toSet())
        for ((x, y) in listOf(0 to 0, TILE_SIZE - 1 to 3, TILE_SIZE + 5 to 2, 9 to TILE_SIZE + 9, w - 1 to h - 1)) {
            val tile = c.tiles.getValue(Triple(frame.id, cel.id, DocOps.key(x / TILE_SIZE, y / TILE_SIZE)))
            assertEquals(TILE_BYTES, tile.size)
            val i = ((y % TILE_SIZE) * TILE_SIZE + (x % TILE_SIZE)) * 4
            assertEquals(listOf(x and 0xFF, y and 0xFF, 7, 255), (0..3).map { tile[i + it].toInt() and 0xFF }, "pixel $x,$y")
        }
        // Outside the picture, a tile is clear.
        val corner = c.tiles.getValue(Triple(frame.id, cel.id, "1_1"))
        val past = ((TILE_SIZE - 1) * TILE_SIZE + (TILE_SIZE - 1)) * 4
        assertEquals(0, corner[past + 3].toInt())
    }

    @Test fun aWhollyClearTileIsNotStored() {
        val w = TILE_SIZE * 2; val h = 8
        val c = PictureDrawing.contents("doc", "F", picture(w, h, clearLeftColumns = TILE_SIZE), w, h, ids)
        assertEquals(listOf("1_0"), c.doc.layers[0].cels.single().tiles)
        assertEquals(1, c.tiles.size)
    }

    @Test fun itSavesAndOpensAsADrawing() {
        val c = PictureDrawing.contents("doc", "F", picture(70, 40), 70, 40, ids)
        val bytes = ByteArrayOutputStream().also { JbArchive.write(it, c) }.toByteArray()
        val back = JbArchive.read(ByteArrayInputStream(bytes))
        assertEquals(c.doc.layers.map { it.name }, back.doc.layers.map { it.name })
        val key = c.tiles.keys.single()
        assertContentEquals(c.tiles.getValue(key), back.tiles.getValue(key))
    }

    /** EVD-p: read a tile row at a time, the drawing is the same, and each strip is asked for once, top to bottom. */
    @Test fun readingThePictureInStripsMakesTheSameDrawing() {
        val w = 300; val h = 2 * TILE_SIZE + 9
        val rgba = picture(w, h)
        next = 0; val whole = PictureDrawing.contents("doc", "F", rgba, w, h, ids)
        next = 0
        val asked = ArrayList<Pair<Int, Int>>()
        val strips = PictureDrawing.contents("doc", "F", w, h, ids) { y0, rows, into ->
            asked += y0 to rows; System.arraycopy(rgba, y0 * w * 4, into, 0, rows * w * 4)
        }
        assertEquals(listOf(0 to TILE_SIZE, TILE_SIZE to TILE_SIZE, 2 * TILE_SIZE to 9), asked)
        assertEquals(whole.doc, strips.doc)
        assertEquals(whole.tiles.keys, strips.tiles.keys)
        for (k in whole.tiles.keys) assertContentEquals(whole.tiles.getValue(k), strips.tiles.getValue(k), "$k")
    }

    @Test fun aWrongSizedPictureIsRefused() {
        assertFailsWith<IllegalArgumentException> { PictureDrawing.contents("doc", "F", ByteArray(10), 4, 4, ids) }
        assertFailsWith<IllegalArgumentException> { PictureDrawing.contents("doc", "F", ByteArray(0), 0, 4, ids) }
    }
}
