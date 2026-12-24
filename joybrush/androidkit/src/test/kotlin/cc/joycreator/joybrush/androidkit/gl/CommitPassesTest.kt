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
 * L6-c: at pen-up every tile of the stroke was cleared, filled with a copy of the tile before it and then painted over whole
 * from that same tile. The copy was never seen; it cost the lift's frame two more passes a tile (Note 9: 40 to 60 ms).
 */
class CommitPassesTest {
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

    private fun stroke(e: GlPaintEngine): Int {
        e.beginStroke(layer, 0xFF2040E0.toInt(), 1f, Accumulate.BUILD_UP, StrokeBlend.NORMAL, TipShape(hardness = 0.8f))
        e.addDabs((0..80).map { Dab(100f + it * 10f, 120f, 8f) })
        GLES30.blits.clear()
        return e.endStroke()
    }

    @Test fun aTilePaintedOverWholeIsNotCopiedFirst() {
        val e = engine()
        stroke(e)
        assertTrue(stroke(e) >= 3, "the second stroke lies on the first one's tiles")
        assertEquals(0, GLES30.blits.size, "tiles copied only to be painted over")
        assertEquals(2, e.undo.undoDepth)
    }

    @Test fun aTileThatCannotBeReadStillGoesThroughTheCopyThatSaysSo() {
        // Names let go below the lost tile's: the driver hands out the lowest free one, so the lost name stays lost.
        val low = IntArray(50); GLES30.glGenTextures(low.size, low, 0)
        val e = engine()
        stroke(e)
        val key = e.tileKeys(layer).first()
        GLES30.glDeleteTextures(1, intArrayOf(requireNotNull(e.mediaTile(layer, MEDIA_LOOK, key))), 0)
        GLES30.glDeleteTextures(low.size, low, 0)
        stroke(e)
        assertEquals(1, GLES30.blits.size, "the lost tile alone is copied, where the driver refuses it in words")
    }
}
