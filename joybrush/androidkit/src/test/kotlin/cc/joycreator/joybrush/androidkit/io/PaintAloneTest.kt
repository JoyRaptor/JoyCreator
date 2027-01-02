package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.Layer
import kotlin.test.*

/** STU-w-paintframe: what goes back to Studio is the paint without the frame it was painted over. */
class PaintAloneTest {
    private var next = 0
    private val ids = { "id${next++}" }
    private val w = 20
    private val h = 10

    /** A blue frame, locked, and its name. */
    private fun framed(): Pair<JbContents, PaintAlone.Frame> {
        val blue = ByteArray(w * h * 4) { i -> if (i % 4 >= 2) 0xFF.toByte() else 0 }
        return PaintAlone.lockFrame(PictureDrawing.contents("doc", "Frame", blue, w, h, ids))
    }

    /** One red point at 3,2 on the layer above the frame. */
    private fun JbContents.painted(change: (Layer) -> Layer = { it }): JbContents {
        val top = doc.layers[1]
        val cel = top.cels.single()
        val tile = ByteArray(TILE_BYTES)
        val i = (2 * cc.joycreator.joybrush.core.doc.TILE_SIZE + 3) * 4
        tile[i] = 0xFF.toByte(); tile[i + 3] = 0xFF.toByte()
        val layer = change(top.copy(cels = listOf(cel.copy(tiles = listOf("0_0")))))
        return copy(doc = doc.copy(layers = listOf(doc.layers[0], layer)), tiles = tiles + (Triple(top.id, cel.id, "0_0") to tile))
    }

    private fun pixel(c: JbContents, x: Int, y: Int): List<Int> {
        var out = emptyList<Int>()
        CanvasPng.renderStrips(c, null, false) { _, y0, _, rgba -> if (y in y0 until y0 + rgba.size / (w * 4)) out = (0..3).map { rgba[((y - y0) * w + x) * 4 + it].toInt() and 0xFF } }
        return out
    }

    private val red = listOf(255, 0, 0, 255)
    private val blue = listOf(0, 0, 255, 255)
    private val clear = listOf(0, 0, 0, 0)

    @Test fun theFrameIsLockedAndThePaintLayerIsNot() {
        val (c, frame) = framed()
        assertEquals(listOf(true, false), c.doc.layers.map { it.locked })
        assertEquals(c.doc.layers[0].id, frame.layerId)
    }

    @Test fun onlyThePaintIsLeftAtItsPlace() {
        val (c, frame) = framed()
        val painted = c.painted()
        assertEquals(blue, pixel(painted, 9, 9), "the whole drawing, as an ordinary export has it, keeps the frame")
        val alone = assertNotNull(PaintAlone.of(painted, frame))
        assertEquals(red, pixel(alone, 3, 2))
        assertEquals(clear, pixel(alone, 9, 9), "the film is seen there")
        assertFalse(PaintAlone.isEmpty(alone))
        assertEquals(painted.doc.boards, alone.doc.boards, "the same page, so it lies where it was painted")
    }

    @Test fun nothingPaintedIsNothing() {
        val (c, frame) = framed()
        assertTrue(PaintAlone.isEmpty(assertNotNull(PaintAlone.of(c, frame))))
        assertTrue(PaintAlone.isEmpty(assertNotNull(PaintAlone.of(c.painted { it.copy(visible = false) }, frame))), "hidden paint is not seen")
    }

    @Test fun paintClippedToTheFrameStays() {
        val (c, frame) = framed()
        assertEquals(red, pixel(assertNotNull(PaintAlone.of(c.painted { it.copy(clip = true) }, frame)), 3, 2))
    }

    @Test fun aFrameThatWasPaintedOnOrTakenAwayIsThePersonsPicture() {
        val (c, frame) = framed()
        val painted = c.painted()
        val at = painted.tiles.keys.first { it.first == frame.layerId }
        val rubbed = painted.copy(tiles = painted.tiles + (at to painted.tiles.getValue(at).copyOf().also { it[2] = 0; it[3] = 0 }))
        assertNull(PaintAlone.of(rubbed, frame), "rubbed out in one point")
        assertNull(PaintAlone.of(painted.copy(doc = painted.doc.copy(layers = painted.doc.layers.drop(1))), frame), "deleted or merged")
        val unlocked = painted.copy(doc = painted.doc.copy(layers = painted.doc.layers.map { it.copy(locked = false, opacity = 0.5f) }))
        assertNotNull(PaintAlone.of(unlocked, frame), "only unlocked or faded, it is still the frame")
    }
}
