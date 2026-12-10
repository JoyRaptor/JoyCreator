package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.symmetry.SymmetryFill
import cc.joycreator.joybrush.androidkit.tools.FillPenRaster
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_FILL
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DRG-c: a fill pen line is redrawn from its record as exactly the pixels the pen's pixel fill paints, and a recolour
 * redraws it as the pixel fill would have painted in the new colour.
 */
class FillLineTest {
    private val argb = 0xFF2050C0.toInt()

    /** A wobbly loop crossing four tiles (centre on a tile corner), soft edges everywhere: a real antialiased shape. */
    private val loop: List<PenSample> = (0 until 90).map { i ->
        val t = 2.0 * PI * i / 90
        val r = 70.0 + 9.0 * sin(5 * t)
        PenSample((256 + r * cos(t)).toFloat(), (256 + r * sin(t)).toFloat(), i * 8.0, pressure = 0.6f)
    }

    private fun brush(opacity: Float = 0.7f, blend: String = "normal") =
        BrushPreset(id = "fill-frozen", name = "Fill pen", engine = ENGINE_FILL, size = Param(8f),
            opacity = Param(opacity), blend = blend)

    private fun record(samples: List<PenSample> = loop, smoothing: Float = 0.4f, zoom: Float = 1.5f, colour: Int = argb) =
        StrokeRecord("ln-fill", "fill-frozen", 7L, smoothing, zoom, samples, colour)

    /** Today's pixel fill on an empty layer: the canvas's own call, with the canvas's own arguments. */
    private fun pixelFill(samples: List<PenSample>, smoothing: Float, zoom: Float, colour: Int, opacity: Float,
                          mode: MaskPaintMode): Map<Long, ByteArray?> =
        FillPenRaster.plan(FillPenRaster.prepare(samples, smoothing, zoom), colour, opacity, mode, null) { null }

    private fun assertSamePixels(expected: Map<Long, ByteArray?>, actual: Map<Long, ByteArray>) {
        assertTrue(expected.isNotEmpty())
        assertEquals(expected.keys, actual.keys)
        for ((key, bytes) in expected) assertContentEquals(assertNotNull(bytes), actual[key], "tile $key")
    }

    @Test fun aFillLinesRedrawIsThePixelFillOnTheSameSamples() {
        val redraw = FillLine.sources(record(), brush())
        assertSamePixels(pixelFill(loop, 0.4f, 1.5f, argb, 0.7f, MaskPaintMode.FILL), redraw)
        assertEquals(4, redraw.size, "the loop crosses four tiles")
    }

    @Test fun aPaintBehindFillLineOnEmptyPaperIsThePixelFillToo() {
        // Behind over nothing is plain fill; the line's operator ("behind") does the rest over paint.
        assertSamePixels(pixelFill(loop, 0.4f, 1.5f, argb, 0.7f, MaskPaintMode.BEHIND),
            FillLine.sources(record(), brush(blend = "behind")))
        assertEquals(MaskPaintMode.BEHIND, FillLine.mode("behind"))
        assertEquals(MaskPaintMode.ERASE, FillLine.mode("erase"))
        assertEquals(MaskPaintMode.FILL, FillLine.mode("normal"))
    }

    @Test fun aRecolourRedrawsAsThePixelFillInTheNewColour() {
        val red = 0xFFE02020.toInt()
        val recoloured = cc.joycreator.joybrush.core.stroke.StrokeEdit.recolor(record(), red)
        assertSamePixels(pixelFill(loop, 0.4f, 1.5f, red, 0.7f, MaskPaintMode.FILL), FillLine.sources(recoloured, brush()))
        // And it is the same redraw however often it is asked.
        val again = FillLine.sources(recoloured, brush())
        for ((k, v) in FillLine.sources(recoloured, brush())) assertContentEquals(v, again[k])
    }

    @Test fun onlyTheAskedTilesComeBackAndTheyAreUnchanged() {
        val whole = FillLine.sources(record(), brush())
        val one = whole.keys.first()
        val part = FillLine.sources(record(), brush(), setOf(one, Tiles.key(40, 40)))
        assertEquals(setOf(one), part.keys)
        assertContentEquals(whole[one], part[one])
    }

    @Test fun theFootprintCoversEveryTileTheShapePaints() {
        val r = record()
        val painted = FillLine.sources(r, brush()).keys
        val footprint = NativeLines.cpuFootprint(r, brush())
        assertTrue(footprint.containsAll(painted), "footprint $footprint misses some of $painted")
        assertTrue(footprint.size <= 9, "a box round the shape, not a page: $footprint")
        assertTrue(NativeLines.cpuFootprint(r, null).isEmpty())
    }

    @Test fun symmetryCopiesAreOneRecordEachWithTheCopysOwnSamples() {
        val guide = Guide.Symmetry(Pt(600.0, 0.0), Pt(600.0, 1000.0), count = 2)
        val copies = SymmetryFill.copies(loop, guide)
        var n = 0
        val records = FillLine.records(record().copy(stabilizer = null), copies) { "ln-copy-${++n}" }
        assertEquals(listOf("ln-fill", "ln-copy-1"), records.map { it.id })
        assertEquals(copies, records.map { it.samples })
        // The copies redraw, one over the other, as the joined pixel fill (they do not overlap here).
        val joined = FillPenRaster.plan(SymmetryFill.prepare(loop, 0.4f, 1.5f, guide), argb, 0.7f, MaskPaintMode.FILL, null) { null }
        val drawn = records.map { FillLine.sources(it, brush()) }
        assertFalse(FillLine.overlap(copies.map { FillPenRaster.prepare(it, 0.4f, 1.5f) }))
        assertEquals(joined.keys, drawn.flatMap { it.keys }.toSet())
        for (d in drawn) for ((k, v) in d) assertContentEquals(joined[k], v, "tile $k")
    }

    @Test fun copiesThatOverlapAreSeen() {
        val guide = Guide.Symmetry(Pt(256.0, 0.0), Pt(256.0, 1000.0), count = 2)   // the mirror line runs through the loop
        val shapes = SymmetryFill.copies(loop, guide).map { FillPenRaster.prepare(it, 0.4f, 1.5f) }
        assertTrue(FillLine.overlap(shapes))
    }

    @Test fun onlyFillingErasingAndBehindFillsAreLines() {
        assertNull(FillLine.refusal(listOf(record()), brush()))
        assertNull(FillLine.refusal(listOf(record()), brush(blend = "erase")))
        assertNull(FillLine.refusal(listOf(record()), brush(blend = "behind")))
        assertNotNull(FillLine.refusal(listOf(record()), brush(blend = "multiply")))
    }
}
