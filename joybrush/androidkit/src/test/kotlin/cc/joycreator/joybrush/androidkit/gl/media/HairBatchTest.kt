package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.MediaSpline
import cc.joycreator.joybrush.core.media.PasteBrushes
import cc.joycreator.joybrush.core.media.PasteFootprint
import cc.joycreator.joybrush.core.media.PasteStep
import cc.joycreator.joybrush.core.media.PasteStroke
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MED-f (12-23): a hair brush's steps in compute ([HairBatch], jb_paste_hair.comp). Its picture is the device probe's to prove. */
class HairBatchTest {
    private fun src(rel: String) = sequenceOf(".", "..", "../..").map { File(it, rel) }.first { it.exists() }.readText().replace("\r\n", "\n")
    private val m = "joybrush/shaders/media/"

    @Test fun bothWaysShareOneTextOfTheHairsRules() {
        for ((f, rules) in listOf("jb_paste_dab.frag" to "jb_paste_hair.glsl", "jb_paste_brush.frag" to "jb_paste_hair_cells.glsl",
                "jb_paste_hair.comp" to "jb_paste_hair.glsl", "jb_paste_hair.comp" to "jb_paste_hair_cells.glsl"))
            assertTrue("#include \"media/$rules\"" in src(m + f), "$f has rules of its own")
        for (f in listOf("jb_paste_hair.glsl", "jb_paste_hair_cells.glsl")) for (read in listOf("jb_fetch(", "jb_bilinearL(", "texelFetch("))
            assertTrue(read !in src(m + f), "$f reads the canvas its own way ($read)")
    }

    /** Whatever the passes are handed from the step must come from the step in the compute build too: a uniform left behind would keep the first step's. */
    @Test fun everythingAStepSetsComesFromTheList() {
        val k = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaUniforms.kt")
        val paste = k.substringAfter("fun paste(").substringBefore("/** jb_paste_brush.frag")
        val calls = Regex("u\\.f[124]\\(\"(u_\\w+)\",([^;\\n]*)").findAll(paste).filter { "st." in it.groupValues[2] }.map { it.groupValues[1] }.toSet()
        // A blade's own, which the hair's rules never read.
        val hairs = calls.filter { !it.startsWith("u_blade") && it != "u_travel" }
        assertTrue(hairs.size >= 14, "found only $hairs")
        val plain = src(m + "jb_paste.glsl").substringAfter("#ifdef JB_PASTE_HAIR_STEPS").substringBefore("#endif")
        val comp = src(m + "jb_paste_hair.comp")
        for (u in hairs) {
            assertTrue(" $u;" in plain, "$u is still a uniform for the compute build")
            assertTrue(Regex("\\b$u = ").containsMatchIn(comp), "$u is never loaded from the step")
        }
        for (u in listOf("u_heapN", "u_heapAhead", "u_heapSide", "u_heapSideBack")) assertTrue(Regex("\\b$u = ").containsMatchIn(comp), "$u is never loaded")
    }

    @Test fun aStepIsPackedWhereTheShaderReadsIt() {
        val b = PasteBrushes.ALL.getValue("Impasto flat")
        val st = PasteStep(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 11.0, fingers = 13.0, thick = 12.0, lift = 14.0, land = 15.0, lean = 16.0, curve = 17.0, heapSteps = 18)
        val out = FloatArray(HairBatch.STEP_FLOATS * 2)
        HairBatch.pack(st, b, floatArrayOf(-30f, 40f, -10f, 75f), intArrayOf(19, 20, 21, 22, 23, 24), out, HairBatch.STEP_FLOATS)
        assertEquals((1..24).map { it.toFloat() } + listOf(-30f, 40f, 20f, 35f), out.drop(HairBatch.STEP_FLOATS))
    }

    /** A real stroke: every cell a step reads lies in its run's work area. */
    @Test fun aRunHoldsWhatItsStepsRead() {
        for (name in listOf("Oil round", "Impasto flat", "Palette knife 1")) {
            val b = PasteBrushes.ALL.getValue(name); val stroke = PasteStroke(b, 20.0, 1.0)
            val s = MediaSpline(sink = stroke::add)
            for (i in 0 until 60) s.add(MediaSample(i * 9.0, 300 + 80 * kotlin.math.sin(i / 7.0), 0.6, 0.5, 0.4, i * 8.0))
            val steps = stroke.take(); assertTrue(steps.size > 20)
            val boxes = steps.map { st -> PasteFootprint.docBounds(st, b, 1.0, 20.0).let { floatArrayOf(kotlin.math.floor(it[0]).toFloat(), kotlin.math.floor(it[1]).toFloat(), kotlin.math.ceil(it[2]).toFloat(), kotlin.math.ceil(it[3]).toFloat()) } }
            val push = intArrayOf(40, -10, 3, 9, -44, 12)
            val reach = steps.maxOf { HairBatch.reach(it, push, 1f, 20.0, 12) }
            assertTrue(reach >= abs(push[4]) + abs(push[2]) + 1, "a heap step reads past the work area")
            val runs = PasteBatch.runs(boxes, reach)!!
            assertEquals(steps.size, runs.sumOf { it.to - it.from })
            for (r in runs) for (i in r.from until r.to) assertTrue(boxes[i][0] - reach >= r.work[0] && boxes[i][3] + reach <= r.work[1] + r.work[3])
        }
        val flat = PasteStep(0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.5, 0.2)
        assertEquals(12, HairBatch.reach(flat, HairBatch.NO_HEAP, 1f, 20.0, 12)); assertEquals(28, HairBatch.reach(flat, HairBatch.NO_HEAP, 3f, 20.0, 12))
    }

    /** The Note 9's own numbers: 160 px is quicker in compute, 440 px was not. */
    @Test fun aVeryBigBrushKeepsThePasses() {
        fun boxes(widthPx: Double): List<FloatArray> {
            val b = PasteBrushes.ALL.getValue("Impasto flat").let { val k = widthPx / 20 / it.widthMm; it.copy(widthMm = it.widthMm * k, lenMm = it.lenMm * k) }
            val stroke = PasteStroke(b, 20.0, 1.0); val s = MediaSpline(sink = stroke::add)
            for (i in 0 until 60) s.add(MediaSample(i * 14.0, 300 + 200 * kotlin.math.sin(i / 7.0), 0.6, 0.5, 0.4, i * 8.0))
            return stroke.take().map { st -> PasteFootprint.docBounds(st, b, 1.0, 20.0).map { it.toFloat() }.toFloatArray() }
        }
        assertTrue(HairBatch.quicker(boxes(24.0)) && HairBatch.quicker(boxes(160.0)))
        assertTrue(!HairBatch.quicker(boxes(440.0)))
    }
}
