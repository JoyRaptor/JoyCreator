package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.brush.scaled
import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.PasteBrushes
import cc.joycreator.joybrush.core.media.PasteFootprint
import cc.joycreator.joybrush.core.media.PasteStep
import cc.joycreator.joybrush.core.media.PasteStroke
import java.io.File
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MED-c (12-23): a blade's steps painted many at a time ([PasteBatch], jb_paste_blade.comp). Its picture must be the passes',
 * so: every cell a blade can change is looked at, once; the runs keep the steps' order and hold all they read; and the rules
 * of the trade are one text both ways include.
 */
class PasteBatchTest {
    private val ppm = 20.0

    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")
    }

    /** The engine's box for a step (MediaLayerEngine.layerRect of PasteFootprint.docBounds, padded 2, free placement). */
    private fun box(st: PasteStep, b: cc.joycreator.joybrush.core.media.PasteBrush, ox: Double, oy: Double, scale: Double): FloatArray {
        val r = PasteFootprint.docBounds(st, b, scale, ppm); val pad = 2.0 * scale
        return floatArrayOf(floor((r[0] - ox) * scale - pad).toFloat(), floor((r[1] - oy) * scale - pad).toFloat(),
            ceil((r[2] - ox) * scale + pad).toFloat(), ceil((r[3] - oy) * scale + pad).toFloat())
    }

    private fun strokeSteps(name: String, turn: Double, seed: Int): List<PasteStep> {
        val b = PasteBrushes.ALL.getValue(name); val s = PasteStroke(b, ppm, 1.0); val rnd = Random(seed)
        for (i in 0 until 24) {
            val t = i / 24.0
            s.add(MediaSample(-300 + 400 * t, 200 + 90 * sin(5 * t), 0.2 + 0.7 * rnd.nextDouble(), 0.1 + 0.8 * t, turn + t, i * 8.0))
        }
        return s.take()
    }

    @Test fun everyCellABladeCanChangeIsLookedAtOnce() {
        var steps = 0; var emptied = 0L; var boxed = 0L
        for (name in listOf("Scraper", "Palette knife 2", "Palette knife 3")) for (turn in listOf(0.0, 0.4, PI / 4, 1.2, 2.0, 2.9, 4.0, 5.5))
            for (scale in listOf(1.0, 1.7)) for ((n, st) in strokeSteps(name, turn, 3).withIndex()) {
                if (n % 23 != 0) continue
                val b = PasteBrushes.ALL.getValue(name); val ox = -40.0; val oy = 12.5
                val r = box(st, b, ox, oy, scale)
                val p = FloatArray(2 * PasteBatch.STEP_FLOATS)
                val count = PasteBatch.pack(st, b, r, 0.3, ppm, ox.toFloat(), oy.toFloat(), scale.toFloat(), p, PasteBatch.STEP_FLOATS)
                val seen = HashMap<Pair<Int, Int>, Int>()
                for (i in 0 until count) PasteBatch.cell(p, PasteBatch.STEP_FLOATS, i)?.let { seen.merge(it, 1, Int::plus) }
                assertTrue(seen.values.all { it == 1 }, "$name turned $turn: a cell looked at twice would trade twice")
                val o = assertNotNull(PasteFootprint.orientedBox(st, b, scale, ppm))
                for (y in r[1].toInt() until r[3].toInt()) for (x in r[0].toInt() until r[2].toInt()) {
                    val dx = (ox + (x + 0.5) / scale - st.x) / ppm; val dy = (oy + (y + 0.5) / scale - st.y) / ppm
                    val u = dx * o.uX + dy * o.uY; val v = dx * o.vX + dy * o.vY
                    if (u > o.uMin && u < o.uMax && v > o.vMin && v < o.vMax)
                        assertTrue((x to y) in seen, "$name turned $turn at scale $scale: cell ($x, $y) under the blade is missed")
                }
                steps++; emptied += count; boxed += ((r[2] - r[0]) * (r[3] - r[1])).toLong()
            }
        assertTrue(steps > 100, "only $steps steps checked")
        assertTrue(emptied < 0.8 * boxed, "the walk leaves out most of a turned edge's empty box ($emptied of $boxed)")
    }

    /** Measured on the Note 9 (queues 1356, 1359): runs win up to 110 px at least and lose at 440. */
    @Test fun aVeryBigBladeKeepsThePasses() {
        for (name in listOf("Scraper", "Palette knife 2", "Palette knife 3")) for ((px, runs) in listOf(24.0 to true, 110.0 to true, 440.0 to false)) {
            val m = cc.joycreator.joybrush.androidkit.BrushLibrary.builtIn().first { it.id == "media:paste:$name" }.media!!
            val b = m.scaled(px / ppm / m.paste!!.bladeLenMm).paste!!
            val s = PasteStroke(b, ppm, 1.0); val p = FloatArray(PasteBatch.STEP_FLOATS)
            for (i in 0 until 60) { val t = i / 60.0; s.add(MediaSample(100 + 900 * t, 200 + 60 * t, 0.6, 0.7, 2.2, i * 8.0)) }
            val steps = s.take()
            val cells = steps.sumOf { PasteBatch.pack(it, b, box(it, b, 0.0, 0.0, 1.0), 0.3, ppm, 0f, 0f, 1f, p, 0).toLong() }
            assertEquals(runs, PasteBatch.quicker(cells, steps.size), "$name at $px px: ${cells / steps.size} cells a step")
        }
    }

    @Test fun runsKeepTheOrderAndHoldAllTheyRead() {
        val rnd = Random(5)
        repeat(50) {
            var x = 0f; var y = 0f
            val boxes = List(300) { x += rnd.nextInt(-3, 9); y += rnd.nextInt(-5, 6); floatArrayOf(x, y, x + 60 + rnd.nextInt(200), y + 20 + rnd.nextInt(200)) }
            val runs = assertNotNull(PasteBatch.runs(boxes, 12))
            assertEquals(0, runs.first().from); assertEquals(boxes.size, runs.last().to)
            for ((a, b) in runs.zipWithNext()) assertEquals(a.to, b.from, "no step is left out or run twice")
            for (r in runs) {
                assertTrue(r.to - r.from in 1..PasteBatch.MAX_STEPS)
                assertTrue(r.area <= PasteBatch.RUN_AREA || r.to - r.from == 1)
                for (i in r.from until r.to) {
                    val b = boxes[i]
                    assertTrue(b[0] >= r.box[0] && b[1] >= r.box[1] && b[2] <= r.box[2] && b[3] <= r.box[3])
                    assertTrue(b[0] - 12 >= r.work[0] && b[1] - 12 >= r.work[1] && b[2] + 12 <= r.work[0] + r.work[2] && b[3] + 12 <= r.work[1] + r.work[3])
                }
            }
        }
        assertEquals(emptyList(), PasteBatch.runs(emptyList(), 12))
        assertNull(PasteBatch.runs(listOf(floatArrayOf(0f, 0f, 2000f, 2000f)), 12), "a step too big for the work area is the passes'")
    }

    @Test fun bothWaysShareOneTextOfTheBladesRules() {
        val m = "joybrush/shaders/media/"
        for (f in listOf("jb_paste_dab.frag", "jb_paste_brush.frag", "jb_paste_blade.comp"))
            assertTrue("#include \"media/jb_paste_blade.glsl\"" in src(m + f), "$f has rules of its own")
        // What a step sets must come from the steps' list in the compute build: a uniform left behind would keep the first step's.
        val comp = src(m + "jb_paste_blade.comp"); val rules = src(m + "jb_paste_blade.glsl") + src(m + "jb_paste.glsl").substringAfter("// ---- rigid blade ----")
        val plain = src(m + "jb_paste.glsl").substringAfter("#ifdef JB_PASTE_STEPS").substringBefore("#endif")
        for (u in listOf("u_center", "u_bladeDir", "u_travel", "u_bladeLen", "u_bladeHalfW", "u_bladeH0", "u_bladeTan", "u_bladePressMm", "u_bladeLay", "u_bladeDrag", "u_slideMm", "u_pressure")) {
            assertTrue(u in rules, "$u is not used by the blade"); assertTrue(" $u;" in plain, "$u is still a uniform for the many-steps build")
            assertTrue(Regex("\\b$u = ").containsMatchIn(comp), "$u is never loaded from the step")
        }
    }

    @Test fun theBladesProgramsAreBuiltBeforeTheFirstStroke() {
        val k = "joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaCanvas.kt"
        val step = src(k).substringAfter("fun prewarmStep(): Boolean {").substringBefore("sheet = it")
        assertTrue("e.compileNext() || e.compilePasteSteps()" in step, "an engine compiled ahead leaves the blades' programs to the first stroke")
        assertTrue("engine?.compilePasteSteps()" in step, "an engine made before its turn came leaves them too")
        assertTrue(MediaLayerEngine.STEPS_AT_ONCE_SHIPPED && MediaLayerEngine.HAIR_AT_ONCE_SHIPPED && MediaLayerEngine.BLADE_WIDE_SHIPPED)
        // A stroke that comes first: a blade builds them a little a frame (as passes it is far slower, queue 1374); a hair brush paints
        // as passes to its end and builds them when the pen lifts (their first use held a frame for 0.2 s, queue 1391).
        val engine = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/media/MediaLayerEngine.kt")
        for ((f, ask) in listOf("pasteStepsAtOnce" to "readyForStroke()", "hairStepsAtOnce" to "ready")) {
            val body = engine.substringAfter("private fun $f(").substringBefore("\n    }\n")
            assertTrue("takeIf { it.$ask }" in body && ".usable" !in body, "$f does not ask for its programs that way")
        }
        assertTrue("st.brush?.let(e::strokeLifted)" in src(k).substringAfter("    fun end() {").substringBefore("    fun cancel()"), "a hair brush's programs are never built if the idle moments miss them")
    }
}
