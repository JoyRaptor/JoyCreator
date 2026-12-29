package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.os.Build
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Roadmap L1, the third review's T5 (tasks/joybrush/reviews/CODEX_REVIEW_WAVE3_20261101.md): a new tile whose storage the
 * driver refused with GL_OUT_OF_MEMORY was returned as usable paint. Fixed from the source (GlPaintEngine.refuseFailedStorage)
 * and never injected until now: the host GPU stand-in ([GLES30.outOfMemoryAt]) refuses the n-th allocation with the error
 * waiting in glGetError, as a driver that checks at once does. Each fresh target is refused with the engine's one
 * graphics-memory refusal, naming the GL error (so it is this check, not the later framebuffer one, that caught it); the
 * failed name is deleted, not pooled; the previous paint and history stand.
 */
class TileAllocationErrorTest {
    private val layer = "layer-1"

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

    /** A GlProgram with no GL program behind it (as LineEditTextureOwnershipTest): nothing is drawn. */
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
    }

    private fun GlPaintEngine.begin() = beginStroke(layer, 0xFFE0402A.toInt(), 1f, Accumulate.WASH, StrokeBlend.NORMAL, TipShape())
    private fun dabIn(tx: Int) = listOf(Dab(tx * 256f + 100f, 100f, 6f))

    private fun assertRefusedForTheGlError(x: GraphicsMemoryException) {
        assertTrue(x.message!!.startsWith("The phone has no graphics memory"), x.message)
        assertTrue("GL error 1285" in x.message!!, "not refused at allocation (the GL error went unread): ${x.message}")
    }

    /** Nothing the engine keeps is the refused allocation, or any texture without memory. */
    private fun assertNothingFailedKept(e: GlPaintEngine) {
        val live = GLES30.liveTextures()
        assertTrue(live.all(GLES30::hasStorage), "the engine kept a texture whose storage failed: ${live.filterNot(GLES30::hasStorage)}")
        assertEquals(e.heldTextureNames(), live.size, "a texture is alive that the engine no longer accounts for")
    }

    @Test fun aStrokeTileWhoseStorageFailsRefusesTheStroke() {
        val e = engine()
        e.begin()
        e.addDabs(dabIn(0))
        GLES30.outOfMemoryAt = 1   // the stroke tile the next dab needs
        assertRefusedForTheGlError(assertFailsWith<GraphicsMemoryException> { e.addDabs(dabIn(1)) })
        e.cancelStroke()
        assertFalse(e.undo.canUndo, "a refused stroke left an undo step")
        assertEquals(0, e.tileCount(layer), "a refused stroke reached the layer")
        assertNothingFailedKept(e)
    }

    @Test fun aLayerTileWhoseStorageFailsAtTheCommitLeavesThePreviousPaintAndHistory() {
        val e = engine()
        e.begin(); e.addDabs(dabIn(0)); assertEquals(1, e.endStroke())
        assertEquals(1, e.tileCount(layer))
        e.begin(); e.addDabs(dabIn(1))
        GLES30.outOfMemoryAt = 1   // the new layer tile the commit makes for tile 1
        e.benchFailLayerTileIn = 1 // L6: and the commit's one retry finds none either
        assertRefusedForTheGlError(assertFailsWith<GraphicsMemoryException> { e.endStroke() })
        e.cancelStroke()
        assertEquals(1, e.tileCount(layer), "the refused commit changed the layer")
        assertTrue(e.undoStep(), "the first stroke's step is still there")
        assertFalse(e.undo.canUndo, "the refused commit left a step")
        assertTrue(e.redoStep())
        assertNothingFailedKept(e)
        // And the next stroke there commits with memory behind it.
        e.begin(); e.addDabs(dabIn(1)); assertEquals(1, e.endStroke())
        assertEquals(2, e.tileCount(layer))
        assertNothingFailedKept(e)
    }

    // L6: one refused layer tile at the commit: the spares go back to the driver and the commit runs once more.
    @Test fun aLayerTileRefusedOnceAtTheCommitIsRetriedAndTheStrokeLands() {
        val e = engine()
        e.begin(); e.addDabs(dabIn(0)); assertEquals(1, e.endStroke())
        e.begin(); e.addDabs(dabIn(1))
        GLES30.outOfMemoryAt = 1
        assertEquals(1, e.endStroke(), "the retried commit lands the stroke")
        assertEquals(2, e.tileCount(layer))
        assertTrue(e.undoStep()); assertEquals(1, e.tileCount(layer), "one step, as any stroke")
        assertTrue(e.redoStep())
        assertNothingFailedKept(e)
    }

    @Test fun aMediaStoreTileWhoseStorageFailsIsNeverPublished() {
        val e = engine()
        val before = GLES30.liveTextures()
        GLES30.outOfMemoryAt = 1
        assertRefusedForTheGlError(assertFailsWith<GraphicsMemoryException> { e.writableMediaTiles(layer, listOf(3L), listOf("p0")) })
        assertNull(e.mediaTile(layer, "p0", 3L), "the failed float tile became the layer's store")
        assertEquals(before, GLES30.liveTextures(), "the failed float tile's name was kept")
        assertFalse(e.undo.canUndo)
        val made = e.writableMediaTiles(layer, listOf(3L), listOf("p0")).getValue("p0").getValue(3L)
        assertTrue(GLES30.hasStorage(made))
    }

    /** A drawing being opened: storage promised, and found missing when the pixels arrive. Unread, the tile opened as a hole. */
    @Test fun anOpenedTileWhosePixelsFoundNoMemoryIsRefusedAndGoesOnTheSecondTime() {
        val e = engine()
        val rgba = ByteArray(256 * 256 * 4) { 7 }
        e.writeTile(layer, 1L, rgba)
        GLES30.outOfMemoryAtUpload = 1
        assertFailsWith<GraphicsMemoryException> { e.writeTile(layer, 2L, rgba) }
        e.freeSpareTextures()
        e.writeTile(layer, 2L, rgba)
        assertEquals(2, e.tileCount(layer))
        assertNothingFailedKept(e)
    }
}
