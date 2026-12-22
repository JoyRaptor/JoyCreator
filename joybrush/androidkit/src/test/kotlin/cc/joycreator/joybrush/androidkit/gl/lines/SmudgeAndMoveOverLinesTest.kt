package cc.joycreator.joybrush.androidkit.gl.lines

import android.opengl.GLES30
import android.os.Build
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.GlProgram
import cc.joycreator.joybrush.androidkit.gl.SmudgeParams
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.select.PaintMoveItems
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.TipShape
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DRG-d and the K26 follow-up, through the real engine on the host GPU stand-in (nothing is drawn; items, steps and
 * texture owners are real):
 * - Smudge drops what it touches (JB-5.20e K25): a smudge across the middle of an editable line cuts it there, the touched
 *   piece becomes paint (a slab) and the two ends stay lines, all in the smudge's ONE undo step. It used to leave the whole
 *   line a line under the smear, so moving the line later left the smeared copy behind.
 * - Select's paint move over tiles a line crosses lets go of the pencil/oil state kept there, as the plain move does.
 */
class SmudgeAndMoveOverLinesTest {
    private val layer = "layer-1"
    private val ink = BrushPreset(id = "ink", name = "Ink", engine = "stamp", size = Param(12f),
        tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.05f, accumulate = "wash")

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

    private fun native(e: GlPaintEngine) = GlPaintEngine::class.java.getDeclaredField("nativeLines")
        .also { it.isAccessible = true }.get(e) as NativeLines

    private fun stubProgram(): GlProgram {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null)
        val p = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, GlProgram::class.java) as GlProgram
        GlProgram::class.java.getDeclaredField("uniforms").also { it.isAccessible = true }.set(p, HashMap<String, Int>())
        return p
    }

    private fun engine(): GlPaintEngine = GlPaintEngine().also { e ->
        e.initWith { }
        e.addLayer(layer)
        for (name in listOf("dabProg", "commitProg", "recordedComposeProg", "tileProg", "smudgeProg", "tuftProg", "compositeProg"))
            GlPaintEngine::class.java.getDeclaredField(name).also { it.isAccessible = true }.set(e, stubProgram())
        native(e).addBrushes(mapOf(ink.id to ink))
    }

    /** 101 samples 3 px apart along y = 300, x = 100..400. */
    private fun line(id: String = "h") = StrokeRecord(id, ink.id, 7L, 0f, 1f,
        (0..100).map { PenSample(100f + it * 3f, 300f, it * 8.0, 1f) }, colorArgb = 0xFF2040E0.toInt(), seq = 1L)

    private fun place(e: GlPaintEngine, plane: LinePlane, r: StrokeRecord) = native(e).put(plane, r.id, r, native(e).estimate(r, ink))

    /** A smudge drawn straight down across the line at x = 250, radius 10 (reaching x = 234..266 with the line's 6). */
    private fun smudgeAcross(e: GlPaintEngine) {
        e.beginStroke(layer, 0xFF000000.toInt(), 1f, Accumulate.BUILD_UP, StrokeBlend.NORMAL, TipShape(hardness = 0.5f),
            smudge = SmudgeParams(pickup = 0.08f, load = 0f))
        e.addDabs((0..50).map { Dab(250f, 250f + it * 2f, 10f) })
        e.endStroke()
    }

    @Test fun aSmudgeAcrossALineTurnsTheTouchedPieceIntoPaintAndKeepsTheEndsAsLines() {
        val e = engine()
        val plane = LinePlane(layer, null)
        val h = line()
        place(e, plane, h)
        smudgeAcross(e)
        val lines = native(e).lines(plane).sortedBy { it.seq }
        assertEquals(listOf("h", "h~3"), lines.map { it.id }, "the touched middle (h~2) is paint now; the ends stay lines")
        assertTrue(lines[0].samples.last().x < 240f, "the left end stops at the smudge's edge: ${lines[0].samples.last().x}")
        assertTrue(lines[1].samples.first().x > 260f, "the right end starts at its other edge: ${lines[1].samples.first().x}")
        assertEquals(100f, lines[0].samples.first().x); assertEquals(400f, lines[1].samples.last().x)
        assertTrue(native(e).slabSeqs(plane).size >= 2, "the touched piece's slab and the smudge's own")
        assertEquals(1, e.undo.undoDepth, "one press, one step: the smudge, the cut and the bake together")
        assertTrue(e.undoStep())
        assertEquals(listOf(h), native(e).lines(plane), "undo brings the whole line back")
        assertTrue(native(e).slabSeqs(plane).isEmpty())
        assertTrue(e.redoStep())
        assertEquals(listOf("h", "h~3"), native(e).lines(plane).sortedBy { it.seq }.map { it.id })
    }

    @Test fun aSmudgeThatMissesTheLinesLeavesThemAlone() {
        val e = engine()
        val plane = LinePlane(layer, null)
        val far = line("far").let { r -> r.copy(samples = r.samples.map { it.copy(y = 900f) }) }
        place(e, plane, far)
        smudgeAcross(e)
        assertEquals(listOf(far), native(e).lines(plane))
        assertEquals(1, e.undo.undoDepth)
    }

    @Test fun aLockedLineIsNotCut() {
        val e = engine()
        val plane = LinePlane(layer, null)
        val locked = line().copy(locked = true)
        place(e, plane, locked)
        smudgeAcross(e)
        assertEquals(listOf(locked), native(e).lines(plane))
    }

    @Test fun movingPaintOverATileALineCrossesLetsGoOfThePencilAndOilStateThere() {
        val e = engine()
        val plane = LinePlane(layer, null)
        place(e, plane, line())
        val key = Tiles.key(1, 1)   // x 256..511, y 256..511: the line crosses it
        assertTrue(native(e).isCrossed(plane, key) || key in native(e).footprint(plane, "h"))
        // Pencil/oil state on that tile, as a stroke there would have left it.
        @Suppress("UNCHECKED_CAST")
        val layerObj = (GlPaintEngine::class.java.getDeclaredField("localLayers").also { it.isAccessible = true }.get(e) as Map<String, Any>).getValue(layer)
        @Suppress("UNCHECKED_CAST")
        val floats = layerObj.javaClass.getDeclaredField("floats").also { it.isAccessible = true }.get(layerObj) as HashMap<String, HashMap<Long, Int>>
        val name = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        floats["p0"] = hashMapOf(key to name)
        @Suppress("UNCHECKED_CAST")
        (GlPaintEngine::class.java.getDeclaredField("floatNames").also { it.isAccessible = true }.get(e) as HashSet<Int>).add(name)
        assertNotNull(e.mediaTile(layer, "p0", key))
        val paint = ByteArray(256 * 256 * 4) { if (it % 4 == 3) 0xFF.toByte() else 0x40 }
        val written = e.writePaintMove(layer, emptyMap(), PaintMoveItems(Any(), null, emptyMap(), mapOf(key to paint)))
        assertTrue(written > 0, "the moved paint landed among the lines")
        assertNull(e.mediaTile(layer, "p0", key), "the old pencil/oil state there is let go, as the plain move does")
        assertEquals(1, e.undo.undoDepth, "in the move's own step")
        assertTrue(e.undoStep())
        assertEquals(name, e.mediaTile(layer, "p0", key), "undo puts it back")
    }

    /** Stands in for the wet sheet: what is still wet goes into the layer when something is about to write it. */
    private fun wetWash(e: GlPaintEngine) {
        var wet = true
        e.beforeLayerWrite = {
            if (wet) { wet = false; e.writeTile(layer, 7L, ByteArray(cc.joycreator.joybrush.core.paint.Tiles.SIZE * cc.joycreator.joybrush.core.paint.Tiles.SIZE * 4) { 90 }) }
        }
    }

    @Test fun clearLayerTakesAWashThatIsStillWet() {
        val e = engine(); wetWash(e)
        e.clearLayer(layer)
        e.beforeLayerWrite?.invoke(layer)
        assertTrue(e.tileKeys(layer).isEmpty(), "the wash was printed into the layer that was just cleared")
    }

    @Test fun clearLayerTakesAWetWashOnALayerWithLinesToo() {
        val e = engine(); place(e, cc.joycreator.joybrush.androidkit.lines.LinePlane(layer, null), line()); wetWash(e)
        e.clearLayer(layer)
        e.beforeLayerWrite?.invoke(layer)                               // the next thing written there prints what is still wet
        assertTrue(e.tileKeys(layer).isEmpty(), "the wash came back into the cleared layer")
    }
}
