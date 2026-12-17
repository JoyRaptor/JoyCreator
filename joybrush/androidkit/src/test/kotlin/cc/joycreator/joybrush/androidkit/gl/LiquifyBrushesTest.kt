package cc.joycreator.joybrush.androidkit.gl

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.lines.LineAdmission
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.ENGINE_PUSH
import cc.joycreator.joybrush.core.brush.Liquify
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EVD-h: the liquify brushes ship (Push, Pinch, Bloat beside Smudge), the canvas hands them to the engine's warp, and they
 * are refused in words where the warp can't work (lines, a tiled board, symmetry, a GPU with no half-float targets). The
 * warp itself is the GPU's (LiquifyPass; its CPU twin is core Liquify.Field, LiquifyTest); the phone bench shows it.
 */
class LiquifyBrushesTest {
    private val liquify = BrushLibrary.builtIn().filter { it.engine == ENGINE_PUSH }

    @Test fun push_pinch_and_bloat_ship_and_validate() {
        assertEquals(listOf(Liquify.PUSH, Liquify.PINCH, Liquify.BLOAT), liquify.map { it.push.mode })
        for (p in liquify) assertEquals(emptyList(), BrushValidate.validate(p), p.id)
    }

    @Test fun an_unknown_mode_is_refused_by_the_format() {
        val bad = liquify.first().let { it.copy(push = it.push.copy(mode = "twirl")) }
        assertTrue(BrushValidate.validate(bad).any { it.startsWith("push.mode") })
    }

    @Test fun refused_in_words_where_the_warp_cannot_work() {
        assertNull(Liquify.refusal(canWarp = true, tiledBoard = false, symmetry = false))
        assertNotNull(Liquify.refusal(canWarp = false, tiledBoard = false, symmetry = false))
        assertNotNull(Liquify.refusal(canWarp = true, tiledBoard = true, symmetry = false))
        assertNotNull(Liquify.refusal(canWarp = true, tiledBoard = false, symmetry = true))
        assertTrue(LineAdmission.slabRefusal(liquify.first(), tiledBoard = false)!!.contains("Freeze"))
    }

    @Test fun the_canvas_hands_liquify_to_the_engine_and_the_commit_replaces() {
        fun src(rel: String) = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
            .map { File(it, rel) }.first { it.exists() }.readText()
        val view = src("cc/joycreator/joybrush/androidkit/JbCanvasView.kt")
        assertTrue("watercolorSeed, liquify = liquify)" in view)
        // Note 9 queue jbpaint-liquify (12-17): ink strokes are editable lines, and liquify was refused on them in every run.
        // As R51 for realistic brushes, the lines are turned into paint first (own undo step), then warped.
        assertTrue("engine.freezeLayerStep(id) } catch (e: Exception) { noteBenchError(\"freeze for liquify\"" in view)
        val engine = src("cc/joycreator/joybrush/androidkit/gl/GlPaintEngine.kt")
        assertTrue("liquify?.let { addLiquifyDabs(it, dabs); return }" in engine)
        assertTrue("if (liquify != null) 4 else" in engine)
        val shader = sequenceOf("../shaders", "joybrush/shaders").map { File(it, "jb_commit.frag") }.first { it.exists() }.readText()
        assertTrue("u_smudge == 4" in shader)
    }

    // Note 9 queue jbpaint-liquify (12-17): ArrayList.removeLast() is JDK 21; Android before 15 has no such method and every
    // liquify stroke crashed at its end (NoSuchMethodError in LiquifyPass.endStroke). The pool must not call it.
    @Test fun the_warp_pool_calls_nothing_android_lacks() {
        val pass = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
            .map { File(it, "cc/joycreator/joybrush/androidkit/gl/LiquifyPass.kt") }.first { it.exists() }.readText()
        assertTrue(".removeLast()" !in pass && ".removeFirst()" !in pass)
    }
}
