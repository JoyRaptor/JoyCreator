package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.os.Build
import cc.joycreator.joybrush.core.brush.ColorDab
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.TipShape
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * JBX-41 / roadmap L6: a Unibrush stroke when the phone runs out of graphics memory for a texture it needs, or loses its
 * graphics context, mid-stroke. Runs the real engine's stroke bookkeeping on the host GPU stand-in (test
 * `android.opengl.GLES30`), which can give a new texture no memory behind it ([GLES30.refuseStorageAt]): the driver
 * promises storage when the texture is made and the framebuffer says incomplete at first use, with no GL error.
 *
 * The rule: the stroke is refused as the engine's one graphics-memory refusal ([GraphicsMemoryException], whose words the
 * canvas shows plainly), the canvas drops it (no undo step, the layer untouched), and nothing the engine keeps afterwards is
 * a texture without memory. A stroke tile with no memory drew nothing, and a refused attach left the tile before it on
 * the framebuffer, so its clear and its dabs landed on another tile of the stroke: half a stroke, painted in the wrong
 * place, committed as if whole.
 */
class UnibrushStrokeMemoryTest {
    private val layer = "layer-1"
    private val red = ColorDab(1f, 0f, 0f)

    // The stroke path's Systrace wrapper asks for no system trace below SDK 29 (test android.os.Build; see there).
    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

    private fun engine() = GlPaintEngine().also { e ->
        e.initWith { }
        e.addLayer(layer)
        for (name in listOf("dabProg", "commitProg", "recordedComposeProg", "tileProg", "smudgeProg", "tuftProg", "compositeProg"))
            GlPaintEngine::class.java.getDeclaredField(name).also { it.isAccessible = true }.set(e, stubProgram())
    }

    private fun stubProgram(): GlProgram {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null)
        val p = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, GlProgram::class.java) as GlProgram
        GlProgram::class.java.getDeclaredField("uniforms").also { it.isAccessible = true }.set(p, HashMap<String, Int>())
        return p
    }

    private fun GlPaintEngine.begin() =
        beginStroke(layer, 0xFFE0402A.toInt(), 1f, Accumulate.WASH, StrokeBlend.NORMAL, TipShape())

    /** One dab well inside tile [tx], 0 (tiles are 256 px), with Unibrush's per-dab colour when [colour] is given. */
    private fun dabIn(tx: Int, colour: ColorDab? = null) = listOf(Dab(tx * 256f + 100f, 100f, 6f, color = colour))

    /** What the canvas does with a refused stroke (JbCanvasView.boardStrokeWork): drop it. Then nothing is half kept. */
    private fun assertDroppedWhole(e: GlPaintEngine) {
        e.cancelStroke()
        assertFalse(e.strokeInProgress, "the refused stroke is still in hand")
        assertFalse(e.undo.canUndo, "a refused stroke left an undo step")
        assertEquals(0, e.tileCount(layer), "a refused stroke reached the layer")
        val live = GLES30.liveTextures()
        assertTrue(live.all(GLES30::hasStorage), "the engine kept a texture with no memory behind it: $live")
        assertEquals(e.heldTextureNames(), live.size, "a texture is alive that the engine no longer accounts for")
    }

    @Test fun aStrokeTileWithNoMemoryBehindItRefusesTheStroke() {
        val e = engine()
        e.begin()
        e.addDabs(dabIn(0))
        GLES30.refuseStorageAt = 1   // the stroke tile the next dab needs
        val refused = assertFailsWith<GraphicsMemoryException> { e.addDabs(dabIn(1)) }
        assertTrue(refused.message!!.startsWith("The phone has no graphics memory"), refused.message)
        assertDroppedWhole(e)
    }

    @Test fun aUnibrushColourTileWithNoMemoryBehindItRefusesTheStrokeInThePhonesWords() {
        val e = engine()
        e.begin()
        GLES30.refuseStorageAt = 2   // the stroke tile is made first, then its colour tile: the colour tile has none
        val refused = assertFailsWith<GraphicsMemoryException> { e.addDabs(dabIn(0, red)) }
        assertTrue(refused.message!!.startsWith("The phone has no graphics memory"), refused.message)
        assertDroppedWhole(e)
    }

    /** L6-c: how many textures the pen's lift makes for a stroke over [tiles] tiles, [frames] frames after it began. */
    private fun madeAtTheLift(e: GlPaintEngine, tiles: Int, frames: Int): Int {
        e.begin()
        e.addDabs((0 until tiles).flatMap { dabIn(it) })
        repeat(frames) { e.makeTileAhead() }
        val before = GLES30.liveTextures()
        assertEquals(tiles, e.endStroke())
        return (GLES30.liveTextures() - before).size
    }

    @Test fun theLiftsTilesAreMadeAFrameAtATimeWhileTheStrokeIsPainted() {
        assertEquals(5, madeAtTheLift(engine().also { it.tilesAhead = false }, 5, 9), "the old way makes them all at the lift")
        GLES30.reset()
        val e = engine()
        assertEquals(0, madeAtTheLift(e, 5, 9))
        assertEquals(5, e.tileCount(layer))
        assertEquals(e.heldTextureNames(), GLES30.liveTextures().size)
        GLES30.reset()
        assertEquals(2, madeAtTheLift(engine(), 5, 3), "a quick stroke has only some of them ready")
    }

    @Test fun noMemoryForATileAheadIsNoRefusalOfTheStroke() {
        val e = engine()
        e.begin(); e.addDabs(dabIn(0) + dabIn(1))
        GLES30.refuseStorageAt = 1
        e.makeTileAhead(); e.makeTileAhead()
        assertTrue(e.strokeInProgress)
        assertTrue(GLES30.liveTextures().all(GLES30::hasStorage), "a texture without memory was kept for the lift")
        assertEquals(2, e.endStroke())
        assertTrue(e.undo.canUndo)
    }

    @Test fun nothingIsMadeAheadWithoutAStroke() {
        val e = engine(); val before = GLES30.liveTextures().size
        repeat(5) { e.makeTileAhead() }
        assertEquals(before, GLES30.liveTextures().size)
    }

    @Test fun theNextStrokeAfterARefusalPaintsWithTexturesThatHaveMemory() {
        val e = engine()
        e.begin()
        e.addDabs(dabIn(0, red))
        GLES30.refuseStorageAt = 1
        assertFailsWith<GraphicsMemoryException> { e.addDabs(dabIn(1, red)) }
        assertDroppedWhole(e)
        e.begin()
        e.addDabs(dabIn(0, red) + dabIn(1, red) + dabIn(2, red))
        assertTrue(e.strokeInProgress)
        assertTrue(GLES30.liveTextures().all(GLES30::hasStorage))
        assertEquals(e.heldTextureNames(), GLES30.liveTextures().size)
    }

    @Test fun aContextLossMidUnibrushStrokeLetsGoOfItWithoutTouchingTheReplacementsNames() {
        val e = engine()
        e.begin()
        e.addDabs(dabIn(0, red) + dabIn(1, red))
        val before = GLES30.liveTextures()
        assertTrue(before.size >= 4, "the stroke holds its stroke tiles and its colour tiles")
        // The new context: its names may be the old numbers, so the old stroke's must be abandoned, never deleted.
        e.initWith { }
        assertEquals(before, GLES30.liveTextures(), "a dead context's name was deleted in the replacement context")
        assertFalse(e.strokeInProgress, "the stroke survived the context that held it")
        assertEquals(0, e.heldTextureNames())
        assertFalse(e.undo.canUndo)
        assertTrue(e.lostContent, "the loss is reported so the canvas reopens the saved drawing")
        // And a stroke on the new context starts clean.
        e.addLayer(layer)
        e.begin()
        e.addDabs(dabIn(0, red))
        assertTrue(e.strokeInProgress)
    }
}
