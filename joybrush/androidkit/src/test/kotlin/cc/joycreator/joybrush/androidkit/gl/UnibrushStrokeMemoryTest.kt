package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.core.brush.ColorDab
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.TipShape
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

    @BeforeTest fun freshGpu() = GLES30.reset()

    private fun engine() = GlPaintEngine().also { it.initWith { }; it.addLayer(layer) }

    private fun GlPaintEngine.begin() =
        beginStroke(layer, 0xFFE0402A.toInt(), 1f, Accumulate.WASH, StrokeBlend.NORMAL, TipShape())

    /**
     * [GlPaintEngine.addDabs] without its Systrace wrapper (gl/media/MediaTrace reads android.os.Build, which the host does
     * not have; a stand-in for it would also let MediaWindowPinTest's deliberate host failure succeed). Same body, same throw.
     */
    private fun GlPaintEngine.paint(dabs: List<Dab>) {
        val inner = GlPaintEngine::class.java.getDeclaredMethod("addDabsInner", List::class.java).apply { isAccessible = true }
        try { inner.invoke(this, dabs) } catch (x: java.lang.reflect.InvocationTargetException) { throw x.targetException }
    }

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
        e.paint(dabIn(0))
        GLES30.refuseStorageAt = 1   // the stroke tile the next dab needs
        val refused = assertFailsWith<GraphicsMemoryException> { e.paint(dabIn(1)) }
        assertTrue(refused.message!!.startsWith("The phone has no graphics memory"), refused.message)
        assertDroppedWhole(e)
    }

    @Test fun aUnibrushColourTileWithNoMemoryBehindItRefusesTheStrokeInThePhonesWords() {
        val e = engine()
        e.begin()
        GLES30.refuseStorageAt = 2   // the stroke tile is made first, then its colour tile: the colour tile has none
        val refused = assertFailsWith<GraphicsMemoryException> { e.paint(dabIn(0, red)) }
        assertTrue(refused.message!!.startsWith("The phone has no graphics memory"), refused.message)
        assertDroppedWhole(e)
    }

    @Test fun theNextStrokeAfterARefusalPaintsWithTexturesThatHaveMemory() {
        val e = engine()
        e.begin()
        e.paint(dabIn(0, red))
        GLES30.refuseStorageAt = 1
        assertFailsWith<GraphicsMemoryException> { e.paint(dabIn(1, red)) }
        assertDroppedWhole(e)
        e.begin()
        e.paint(dabIn(0, red) + dabIn(1, red) + dabIn(2, red))
        assertTrue(e.strokeInProgress)
        assertTrue(GLES30.liveTextures().all(GLES30::hasStorage))
        assertEquals(e.heldTextureNames(), GLES30.liveTextures().size)
    }

    @Test fun aContextLossMidUnibrushStrokeLetsGoOfItWithoutTouchingTheReplacementsNames() {
        val e = engine()
        e.begin()
        e.paint(dabIn(0, red) + dabIn(1, red))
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
        e.paint(dabIn(0, red))
        assertTrue(e.strokeInProgress)
    }
}
