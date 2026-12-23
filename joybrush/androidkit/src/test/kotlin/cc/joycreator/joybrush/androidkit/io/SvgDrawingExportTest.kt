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

    @Test fun aPictureInTheFileIsSaid() {
        val c = contents(listOf(paintLayer("Wash")), emptyMap()).painted("Wash" to tile(0xFF112233.toInt(), 5..9))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertTrue(r.warnings.any { "\"Wash\"" in it && "picture" in it }, r.warnings.toString())
    }

    @Test fun anEraserLineIsSkippedAndNamed() {
        val eraser = BrushPreset(id = "rub", name = "Rub", size = Param(6f), blend = "erase")
        val c = contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f), stroke("e", 2, 20f, brush = "rub"))), mapOf("rub" to eraser))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(1, Regex("<path").findAll(r.svg).count())
        assertTrue(r.warnings.any { "erase" in it.lowercase() }, r.warnings.toString())
    }

    @Test fun aBlankDrawingIsRefusedInWords() {
        val c = contents(listOf(paintLayer("l")), emptyMap()).painted("l" to ByteArray(TILE_SIZE * TILE_SIZE * 4))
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

    // Edge hunt 12-23: what's exported matches the page.

    /** A 256 px tile painted [argb] (opaque) over x and y in [box]. */
    private fun tile(argb: Int, box: IntRange): ByteArray = ByteArray(TILE_SIZE * TILE_SIZE * 4).also { t ->
        for (y in box) for (x in box) { val i = (y * TILE_SIZE + x) * 4
            t[i] = (argb shr 16).toByte(); t[i + 1] = (argb shr 8).toByte(); t[i + 2] = argb.toByte(); t[i + 3] = -1 }
    }
    private fun JbContents.painted(vararg tiles: Pair<String, ByteArray>) =
        copy(tiles = tiles.associate { (l, t) -> Triple(l, "c$l", "0_0") to t })
    private fun paintLayer(id: String) = Layer(id, id, LayerKind.PAINT, cels = listOf(Cel("c$id", tiles = listOf("0_0"))))
    private fun count(what: String, svg: String) = Regex(what).findAll(svg).count()

    /** Words are paint: they were left out of the file. */
    @Test fun wordsAreInTheFileAsAPicture() {
        val c = contents(listOf(paintLayer("words"), layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f)))).painted("words" to tile(0xFF2040C0.toInt(), 20..60))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(1, count("<image", r.svg), r.warnings.toString())
        assertEquals(1, count("<path", r.svg))
        assertTrue(r.svg.indexOf("<image") < r.svg.indexOf("<path"), "the words are under the line, as on the page")
    }

    /** ... and a page of only words could not be exported at all. */
    @Test fun aDrawingOfOnlyWordsExports() {
        val c = contents(listOf(paintLayer("words")), emptyMap()).painted("words" to tile(0xFF2040C0.toInt(), 20..60))
        assertEquals(1, count("<image", SvgDrawingExport.encodeDrawing(c, "b", null).svg))
    }

    /** A half see-through layer is see-through as one: where its lines cross there is no darker spot. */
    @Test fun aLayersOpacityIsTheWholeLayers() {
        val c = contents(listOf(layer("l", opacity = 0.5f)), mapOf("l" to listOf(stroke("a", 1, 10f), stroke("b", 2, 20f))))
        val svg = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null).svg
        assertEquals(1, count("<g [^>]*opacity=\"0\\.5\"", svg), svg)
        assertEquals(0, count("fill-opacity=\"0", svg), svg)
    }

    /** A line an SVG can't hold (an eraser's) takes its layer in as a picture instead of going missing. */
    @Test fun aLayerWithAnErasedLineIsAPicture() {
        val eraser = BrushPreset(id = "rub", name = "Rub", size = Param(6f), blend = "erase")
        val l = layer("l").let { l -> l.copy(cels = l.cels.map { it.copy(looks = listOf("0_0")) }) }
        val c = contents(listOf(l), mapOf("l" to listOf(stroke("a", 1, 10f), stroke("e", 2, 20f, brush = "rub"))), mapOf("rub" to eraser))
            .copy(looks = mapOf(Triple("l", "cl", "0_0") to tile(0xFF112233.toInt(), 10..40)))
        val r = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null)
        assertEquals(1, count("<image", r.svg), r.warnings.toString())
        assertEquals(0, count("<path", r.svg), "drawn once, not twice")
    }

    /** "Include the paper" puts it under the drawing, as in the PNG; the choice was not even asked for. */
    @Test fun thePaperIsUnderTheDrawingWhenAskedFor() {
        val c = contents(listOf(layer("l")), mapOf("l" to listOf(stroke("a", 1, 10f))))
        val with = SvgDrawingExport.encodeDrawing(c, "b", null, includePaper = true).svg
        assertTrue(count("<(path|image) id=\"paper\"", with) == 1 && with.indexOf("\"paper\"") < with.indexOf("\"a\""), with.take(600))
        assertFalse("\"paper\"" in SvgDrawingExport.encodeDrawing(c, "b", null).svg)
    }

    /** A blend SVG has no word for: the page up to there is one picture; what is above stays lines. */
    @Test fun aBlendSvgDoesNotKnowIsAPictureOfThePageSoFar() {
        val c = contents(listOf(paintLayer("low"), paintLayer("mid").copy(blend = BlendMode.VIVID_LIGHT), layer("top")), mapOf("top" to listOf(stroke("a", 1, 10f))))
            .painted("low" to tile(0xFF804020.toInt(), 5..60), "mid" to tile(0xFF2080C0.toInt(), 30..90))
        val svg = SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null).svg
        assertEquals(1, count("<image", svg)); assertEquals(1, count("<path", svg))
        assertTrue("x=\"5\" y=\"5\" width=\"86\" height=\"86\"" in svg, svg.take(500))
    }

    /** A line whose saved look is grainy or faint is not one even fill. */
    @Test fun aTexturedLineIsAPicture() {
        val l = layer("l").let { l -> l.copy(cels = l.cels.map { it.copy(looks = listOf("0_0")) }) }
        fun svg(look: ByteArray) = SvgDrawingExport.encode(contents(listOf(l), mapOf("l" to listOf(stroke("a", 1, 10f))))
            .copy(looks = mapOf(Triple("l", "cl", "0_0") to look)), RectPx(0, 0, 200, 100), null).svg
        assertEquals(1, count("<path", svg(tile(0xFF112233.toInt(), 0..99))))
        val worn = tile(0xFF112233.toInt(), 0..99).also { t -> for (i in 0 until t.size / 4) if (i % 3 == 0) for (k in 0..3) t[i * 4 + k] = 0 }
        assertEquals(1, count("<image", svg(worn)))
    }

    /** A blend an SVG has too is kept; it was written as Normal. */
    @Test fun aLayersBlendIsKept() {
        val c = contents(listOf(layer("low"), layer("high").copy(blend = BlendMode.MULTIPLY)),
            mapOf("low" to listOf(stroke("a", 1, 10f)), "high" to listOf(stroke("b", 1, 20f))))
        assertEquals(1, count("mix-blend-mode:multiply", SvgDrawingExport.encode(c, RectPx(0, 0, 200, 100), null).svg))
    }
}
