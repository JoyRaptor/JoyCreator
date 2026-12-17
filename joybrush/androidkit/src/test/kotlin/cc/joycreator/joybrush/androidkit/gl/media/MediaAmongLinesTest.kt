package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.media.MediaGround
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * K26 (tasks/POINTS.md), the owner's "painting on the same layer with anything": pencil and oil on a layer of editable lines
 * no longer turn the lines into paint first. Each stroke's paint is kept among the lines as a pixel slab when the pen lifts,
 * in the order drawn, as dried watercolour already was (GlPaintEngine.overlaySlabs). The rendering is the phone's (a GL pass);
 * here, on the host: which tiles get which slab, the shader's arithmetic against its CPU twin, and the wiring.
 */
class MediaAmongLinesTest {
    private fun src(rel: String) = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
        .map { File(it, rel) }.first { it.exists() }.readText()

    @Test fun only_crossed_tiles_get_a_slab() {
        val plan = MediaLineSlabs.plan(listOf(1L, 2L, 3L), paintBornNow = setOf(1L, 2L, 3L), crossed = { it != 2L }) { 9L }
        assertEquals(mapOf(1L to null, 3L to null), plan, "tile 2 no item crosses: its pixels are the plane's own")
    }

    @Test fun paint_born_in_the_stroke_gets_a_new_slab_never_the_one_under_it() {
        // The pixel slab under it is someone else's paint (a pen stroke): merging into it would lose that on the next carry-over.
        val plan = MediaLineSlabs.plan(listOf(5L), paintBornNow = setOf(5L), crossed = { true }) { 4L }
        assertEquals(mapOf(5L to null), plan)
    }

    @Test fun paint_carried_over_replaces_its_own_slab_on_top() {
        val plan = MediaLineSlabs.plan(listOf(5L, 6L), paintBornNow = emptySet(), crossed = { true }) { if (it == 5L) 12L else null }
        assertEquals(mapOf(5L to 12L, 6L to null), plan, "a top item that is not a plain slab gets a new slab over it")
    }

    @Test fun the_unmix_shader_is_its_cpu_twin() {
        val frag = ShaderLibrary().source("jb_media_unmix.frag")
        assertTrue("const float SLACK = 0.5 / 255.0;" in frag)
        assertEquals(0.5 / 255.0, MediaGround.UNMIX_SLACK)
        // The same three bounds as MediaGround.unmix, and the colour clamped to the coverage (premultiplied).
        assertTrue("(l.a - g.a) / (1.0 - g.a)" in frag)
        assertTrue("1.0 - (l[i] + SLACK) / g[i]" in frag)
        assertTrue("(l[i] - SLACK - g[i]) / (1.0 - g[i])" in frag)
        assertTrue("clamp(l.rgb - g.rgb * (1.0 - a), vec3(0.0), vec3(a))" in frag)
    }

    @Test fun the_stroke_end_keeps_the_paint_among_the_lines() {
        val engine = src("cc/joycreator/joybrush/androidkit/gl/GlPaintEngine.kt")
        val end = engine.substringAfter("fun endMediaStroke(): Int {").substringBefore("var mediaSlabsMade")
        assertTrue("mediaLineSlabs(changes)" in end)
        assertTrue("applyItemChanges(slabs, emptyList(), forward = true)" in end)
        assertTrue("undo.push(UndoLog.Step(changes, slabs = slabs))" in end, "the slabs go in the stroke's own step (one press, one step)")
        val guard = engine.substringAfter("fun writableMediaTiles(").substringBefore("val stroke = mediaStroke")
        assertTrue("if (!linesTakeMedia)" in guard, "the old guard stays only for recorded artwork")
    }

    @Test fun pencil_and_plain_oil_start_without_a_freeze() {
        val view = src("cc/joycreator/joybrush/androidkit/JbCanvasView.kt")
        val among = view.substringAfter("val mediaAmongLines = ").substringBefore("if (p?.engine == ENGINE_MEDIA")
        assertTrue("engine.linesTakeMedia" in among)
        assertTrue("prepareNeedsWater(it) } == false" in among, "a stroke that leaves water (thinned oil) still freezes first")
        assertTrue("!mediaAmongLines && lineSnapshot.holdsItemsOnLayer(activeLayer)" in view)
        assertTrue("if (mediaAmongLines && p?.engine == ENGINE_MEDIA" in view)
    }

    @Test fun a_stroke_reloads_tiles_a_line_edit_changed_behind_the_window() {
        val canvas = src("cc/joycreator/joybrush/androidkit/gl/media/MediaCanvas.kt")
        val begin = canvas.substringAfter("else w.place(layerId, plane, x, y)").substringBefore("paint.beginMediaStroke()")
        assertTrue("w.reloadChangedLooks()" in begin, "before the stroke reads its grounds")
        // Every look the atlas writes is noted as its own, or the check would reload for nothing.
        val atlas = src("cc/joycreator/joybrush/androidkit/gl/media/MediaAtlas.kt")
        assertEquals(1, Regex("""writableMediaTiles\([^)]*listOf\(MEDIA_LOOK\)""").findAll(atlas).count(), "only lookTargets writes looks")
        assertTrue("seenLook[key] = look ?: NO_LOOK_SEEN" in atlas)
        val window = src("cc/joycreator/joybrush/androidkit/gl/media/MediaWindow.kt")
        assertTrue("getValue(MEDIA_LOOK).also { seenLook.putAll(it) }" in window)
        assertTrue("seenLook[key] = look ?: 0" in window)
    }

    // Note 9 12-17: deleting a line under opaque oil left a pale gap where it had been (the slab had only the least coverage).
    @Test fun opaque_paint_over_a_line_keeps_its_own_coverage() {
        val frag = ShaderLibrary().source("jb_media_unmix.frag")
        assertTrue("u_onPaper" in frag && "u_hasPaper" in frag && "HIDE_GROUND_A = 254.5 / 255.0" in frag && "HIDE_CONTRAST = 0.1" in frag)
        val render = ShaderLibrary().source("media/jb_media_render.frag")
        assertTrue("if (u_look > 2.5) ground = vec4(0.0);" in render)
        assertTrue("if (lookOnPaper) ru.f1(\"u_look\", 3f)" in src("cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt"))
        val atlas = src("cc/joycreator/joybrush/androidkit/gl/media/MediaAtlas.kt")
        assertTrue("fun paintOnPaper(" in atlas && "media.lookOnPaper = true" in atlas)
        assertTrue("paint.mediaPaintOnPaper = " in src("cc/joycreator/joybrush/androidkit/gl/media/MediaCanvas.kt"))
        val slabs = src("cc/joycreator/joybrush/androidkit/gl/GlPaintEngine.kt").substringAfter("private fun mediaLineSlabs(").substringBefore("private var unmixProg")
        assertTrue("mediaPaintOnPaper?.invoke(" in slabs && "onPaper.values.forEach(::recycleLayerTex)" in slabs)
    }
}
