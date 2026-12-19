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
import kotlin.test.assertTrue

/**
 * L6 (roadmap): a stroke whose commit found no graphics memory for a new layer tile was dropped whole at the lift, though
 * the pools held spare textures the driver could have had back. The commit is all-or-nothing (a throw puts every new tile
 * back and leaves the stroke as it was), so the engine gives the spares back and commits once more. Through the real
 * engine on the host GPU stand-in; [GlPaintEngine.benchFailLayerTileIn] makes the first layer tile fail as a short driver does.
 */
class CommitRetryTest {
    private val layer = "layer-1"

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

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

    private fun stroke(e: GlPaintEngine) {
        e.beginStroke(layer, 0xFF2040E0.toInt(), 1f, Accumulate.BUILD_UP, StrokeBlend.NORMAL, TipShape(hardness = 0.8f))
        e.addDabs((0..40).map { Dab(100f + it * 5f, 120f, 8f) })
    }

    @Test fun aCommitShortOfGraphicsMemoryGivesTheSparesBackAndCommitsOnceMore() {
        val e = engine()
        stroke(e)
        e.benchFailLayerTileIn = 0
        val tiles = e.endStroke()
        assertTrue(tiles > 0, "the stroke is in its layer")
        assertEquals(1, e.undo.undoDepth, "one step, as any stroke")
        assertTrue(e.undoStep())
        assertEquals(0, e.undo.undoDepth)
    }

    @Test fun theNextStrokeAfterARetriedCommitIsOrdinary() {
        val e = engine()
        stroke(e)
        e.benchFailLayerTileIn = 0
        e.endStroke()
        stroke(e)
        assertTrue(e.endStroke() > 0)
        assertEquals(2, e.undo.undoDepth)
    }

    // The phone bench's switch (DuplicateFailureBench): only the commit's tile fails, once, and the retry lands the stroke.
    @Test fun theBenchsCommitFaultIsTakenByTheRetry() {
        val e = engine()
        stroke(e)
        e.benchFailCommitTile = true
        assertTrue(e.endStroke() > 0)
        assertEquals(false, e.benchFailCommitTile, "the fault fired")
        assertEquals(1, e.undo.undoDepth)
    }
}
