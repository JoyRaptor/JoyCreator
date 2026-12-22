package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.brush.*
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.*

/** The editable lines of a drawing written as one SVG (JBX-19): what is in the file, what is left out and said so. */
class SvgDrawingExportTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", size = Param(6f))
    private fun stroke(id: String, seq: Long, x: Float, argb: Int = 0xFF112233.toInt(), brush: String = ink.id) =
        StrokeRecord(id, brush, 1, 0f, 1f,
            listOf(PenSample(x, 20f, 0.0, 1f), PenSample(x + 30f, 25f, 16.0, 1f), PenSample(x + 60f, 20f, 32.0, 1f)),
            colorArgb = argb, seq = seq)

    private fun layer(id: String, visible: Boolean = true, opacity: Float = 1f, tiles: List<String> = emptyList()) =
        Layer(id, id, LayerKind.PAINT, visible = visible, opacity = opacity,
            cels = listOf(Cel("c$id", tiles = tiles, strokesFile = "layers/$id/c$id/strokes.jbs")))

    private fun contents(layers: List<Layer>, strokes: Map<String, List<StrokeRecord>>, extra: Map<String, BrushPreset> = emptyMap()) =
        JbContents(JbDocument(id = "d", name = "D",
            boards = listOf(Board("b", "Canvas", BoardKind.CANVAS, RectPx(0, 0, 200, 100))), layers = layers,
            brushes = listOf(ink.id)),
            emptyMap(), strokes.mapKeys { (l, _) -> l to "c$l" }, brushes = mapOf(ink.id to ink) + extra)

    @Test fun oneBoardWritesOnePathPerLineInLayerOrder() {
        val c = contents(listOf(layer("low"), layer("high")),
            mapOf("low" to listOf(stroke("a", 1, 10f)), "high" to listOf(stroke("b", 1, 80f, 0xFFFF0000.toInt()))))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(2, Regex("<path").findAll(r.svg).count())
        assertTrue(r.svg.contains("viewBox=\"0 0 200 100\""))
        assertTrue(r.svg.indexOf("#112233", ignoreCase = true) < r.svg.indexOf("#ff0000", ignoreCase = true), "upper layer is painted later")
        assertTrue(r.warnings.isEmpty(), r.warnings.toString())
    }

    @Test fun aBoardNotAtTheOriginIsShiftedSoItsTopLeftIsZero() {
        val c = contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 110f))))
        val whole = SvgDrawingExport.encode(c, RectPx(100, 0, 100, 100), null).svg
        val atOrigin = SvgDrawingExport.encode(contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f)))), RectPx(0, 0, 100, 100), null).svg
        assertEquals(atOrigin, whole)
    }

    @Test fun hiddenAndInvisibleLayersAreLeftOutAndNamed() {
        val c = contents(listOf(layer("shown"), layer("gone", visible = false), layer("faint", opacity = 0f)),
            mapOf("shown" to listOf(stroke("a", 1, 10f)), "gone" to listOf(stroke("b", 1, 40f)), "faint" to listOf(stroke("c", 1, 70f))))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(1, Regex("<path").findAll(r.svg).count())
        assertTrue(r.warnings.any { "gone" in it && "hidden" in it }, r.warnings.toString())
        assertTrue(r.warnings.any { "faint" in it }, r.warnings.toString())
    }

    @Test fun layerOpacityScalesTheFill() {
        val half = SvgDrawingExport.encode(contents(listOf(layer("l", opacity = 0.5f)), mapOf("l" to listOf(stroke("a", 1, 10f)))), RectPx(0, 0, 200, 100), null).svg
        val full = SvgDrawingExport.encode(contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f)))), RectPx(0, 0, 200, 100), null).svg
        assertNotEquals(half, full)
        assertTrue(half.contains("0.5"), half)
    }

    @Test fun paintPixelsAreSaidToBeMissing() {
        val c = contents(listOf(layer("l", tiles = listOf("0_0"))), mapOf("l" to listOf(stroke("a", 1, 10f))))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertTrue(r.warnings.any { "paint" in it.lowercase() && "l" in it }, r.warnings.toString())
    }

    @Test fun anEraserLineIsSkippedAndNamed() {
        val eraser = BrushPreset(id = "rub", name = "Rub", size = Param(6f), blend = "erase")
        val c = contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f), stroke("e", 2, 20f, brush = "rub"))), mapOf("rub" to eraser))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(1, Regex("<path").findAll(r.svg).count())
        assertTrue(r.warnings.any { "erase" in it.lowercase() }, r.warnings.toString())
    }

    @Test fun aDrawingWithNoLinesIsRefusedInWords() {
        val c = contents(listOf(layer("l", tiles = listOf("0_0"))), emptyMap())
        val e = assertFailsWith<JbArchiveException> { SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null) }
        assertTrue("line" in e.message!!.lowercase(), e.message)
    }

    // Edge hunt 12-22: the export menu hands over the drawing "as shown", whose lines are already pixels, so every drawing
    // with lines was refused as having none.
    @Test fun theExportMenusSvgHoldsTheLines() {
        val r = SvgDrawingExport.encodeDrawing(contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f)))), "b", null)
        assertEquals(1, Regex("<path").findAll(r.svg).count())
        assertTrue(r.warnings.isEmpty(), r.warnings.toString())
    }
}
