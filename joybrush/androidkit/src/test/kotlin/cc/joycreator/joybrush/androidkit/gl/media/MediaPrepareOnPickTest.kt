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
}
