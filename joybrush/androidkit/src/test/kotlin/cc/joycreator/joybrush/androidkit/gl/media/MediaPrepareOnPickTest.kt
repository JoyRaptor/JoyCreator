package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EVD-l (tasks/POINTS.md): the first pencil stroke after a brush change hitched on the Note 9 (queue 1196: worst frame
 * 256 ms, 229 ms of it queued work) because that stroke made the whole media atlas. The atlas is now made when a pencil or
 * oil brush is picked (MediaCanvas.prepare). The timing itself is the phone's (bench extra jb_bench_media_prepare=false is
 * the control); here, on the host: which brushes make what, and that the pick reaches it.
 */
class MediaPrepareOnPickTest {
    private val media = BrushLibrary.builtIn().filter { it.media != null }

    @Test fun pencils_make_the_atlas_without_water() {
        val dry = media.filter { it.media!!.medium == MEDIUM_DRY }
        assertTrue(dry.isNotEmpty())
        for (p in dry) assertEquals(false, MediaCanvas.prepareNeedsWater(p.media!!), p.id)
    }

    @Test fun watercolour_makes_nothing_here_the_wet_sheet_warms_itself() {
        val wet = media.filter { it.media!!.medium == MEDIUM_WET }
        assertTrue(wet.isNotEmpty())
        for (p in wet) assertNull(MediaCanvas.prepareNeedsWater(p.media!!), p.id)
    }

    @Test fun oil_makes_water_only_when_its_stroke_would() {
        val paste = media.filter { it.media!!.medium == MEDIUM_PASTE }
        assertTrue(paste.isNotEmpty())
        for (p in paste) {
            val s = p.media!!
            val thinned = s.thinner > 0 && s.paste?.let { it.shape < 2 && !it.clean } == true
            assertEquals(thinned, MediaCanvas.prepareNeedsWater(s), p.id)
        }
    }

    @Test fun picking_a_media_brush_asks_for_the_atlas() {
        val view = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
            .map { File(it, "cc/joycreator/joybrush/androidkit/JbCanvasView.kt") }.first { it.exists() }.readText()
        val setter = view.substringAfter("@Volatile var preset: BrushPreset? = null").substringBefore("refreshSafeZone()")
        assertTrue("ENGINE_MEDIA) requestMediaPrepare()" in setter, "the preset setter must ask for the media atlas")
        assertTrue("mediaCanvas.prepare(p)" in view)
    }

    // EVD-l2: after the pick the view's tiles are loaded ahead, a few a frame, and the atlas leaves room for the first frame.
    @Test fun after_the_pick_the_views_tiles_load_ahead() {
        fun src(rel: String) = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
            .map { File(it, rel) }.first { it.exists() }.readText()
        val view = src("cc/joycreator/joybrush/androidkit/JbCanvasView.kt")
        assertTrue("post { pumpMediaWarm(p, 0) }" in view.substringAfter("mediaCanvas.prepare(p)").substringBefore("private fun pumpMediaWarm"))
        assertTrue("mediaCanvas.warm(layer, rect" in view)
        // Note 9 queue jbpaint-evdl2: on a layer of lines the first touch's freeze reloads every resident tile, so nothing is
        // loaded ahead there.
        val pump = view.substringAfter("private fun pumpMediaWarm").substringBefore("onGl {")
        assertTrue("lineSnapshot.holdsItemsOnLayer(layer)) return" in pump)
        val atlas = src("cc/joycreator/joybrush/androidkit/gl/media/MediaAtlas.kt")
        val warm = atlas.substringAfter("fun warm(layer: String").substringBefore("/** The atlas has no edge")
        assertTrue("capacity - WARM_FREE" in warm && "unpinAll()" in warm, "a warm-up holds nothing and evicts nothing")
        assertTrue(MediaCanvas.WARM_PER_FRAME in 1..8)
    }

    private fun kit(rel: String) = sequenceOf("src/main/kotlin", "joybrush/androidkit/src/main/kotlin")
        .map { File(it, "cc/joycreator/joybrush/androidkit/$rel") }.first { it.exists() }.readText()

    // EVD-l3 (Note 9 queue 1363): the first realistic stroke after a layer change moved the whole atlas in its own frame.
    @Test fun picking_a_layer_moves_the_atlas_between_strokes() {
        val view = kit("JbCanvasView.kt")
        assertTrue("layerPicked()" in view.substringAfter("fun selectLayer(id: String)").substringBefore("fun addLayer"), "picking a layer asks for its paint room")
        val warm = kit("gl/media/MediaCanvas.kt").substringAfter("fun warm(layerId: String").substringBefore("// ---- inside")
        val move = warm.substringAfter("a.elsewhere(layerId, plane)", "").substringBefore("a.warm(")
        assertTrue("e.wetActive" in move && "mediaStrokeInProgress" in move, "never under running water or a stroke")
        assertTrue(move.indexOf("payOwedStores") in 0 until move.indexOf("a.release()"), "what the last stroke owes its layer is written before the atlas leaves it")
    }

    // Queue 1363: a wash still wet on another layer made the pencil's frames 33 -> 108 ms.
    @Test fun a_wash_gives_way_to_another_brush() {
        val frame = kit("gl/media/MediaCanvas.kt").substringAfter("private fun sheetFrame(").substringBefore("s.frame(batch")
        assertTrue("WetSheetMath.besideWaitMs(s.resting, sheetGapMs)" in frame, "the water runs in every frame of the pencil")
        assertTrue("st == null" in frame.substringAfter("sheetYields &&").substringBefore("return true"), "the sheet's own stroke is never held back")
    }
}
