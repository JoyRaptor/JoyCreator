package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.layers.FlattenPlan
import cc.joycreator.joybrush.androidkit.layers.MergeDownPlan
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Debug proof on a disposable engine: merging and flattening leave the picture as it was, for every blend mode, and lines
 * keep their place and look under a blend mode, a mask and a clip. The picture is the display's own ([GlPaintEngine.draw]),
 * before and after, on a coloured paper with another layer underneath. Call on a GL thread with its context current; no
 * drawing of the person's is opened or changed.
 */
internal object MergeLookProbe {
    private const val W = 512
    private const val H = 256
    /** Rounding: each layer is kept in 8 bits, so a few 1/255 are not a difference anyone can see. */
    private const val TOLERANCE = 4
    private const val MAX_TIES = 8
    private const val PAPER = 0xFFE0B070.toInt()
    private val ink = BrushPreset(id = "merge-probe-ink", name = "Probe Ink", size = Param(26f), opacity = Param(1f), flow = Param(1f), smoothing = 0f)

    fun run(): JSONObject {
        val rows = JSONArray()
        val report = JSONObject().put("probe", "mergeLook").put("rows", rows)
        val engine = GlPaintEngine()
        var failed = 0; var ran = 0
        val names = IntArray(2)
        fun picture(): ByteArray {
            // The screen's own way up: document y runs down, clip y runs up.
            val m = floatArrayOf(2f / W, 0f, 0f, 0f, -2f / H, 0f, -1f, 1f, 1f)
            engine.draw(W, H, m, PAPER, names[1])
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, names[1])
            val buf = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, W, H, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "the picture could not be read back" }
            return ByteArray(W * H * 4).also { buf.rewind(); buf.get(it) }
        }
        // Darker and Lighter Color show whichever colour is darker or lighter as a whole. Where the two are equally
        // bright the last bit of rounding picks, so a few such pixels may show the other one; nothing else may.
        var ties = false
        fun light(x: ByteArray, p: Int) = 0.3 * (x[p].toInt() and 255) + 0.59 * (x[p + 1].toInt() and 255) + 0.11 * (x[p + 2].toInt() and 255)
        fun same(a: ByteArray, b: ByteArray, what: String) {
            if (a.contentEquals(b)) return
            var worst = 0; var at = 0; var off = 0; var tied = 0
            for (i in a.indices step 4) {
                var d = 0
                for (c in 0..3) d = maxOf(d, abs((a[i + c].toInt() and 255) - (b[i + c].toInt() and 255)))
                if (ties && d > TOLERANCE && a[i + 3] == b[i + 3] && abs(light(a, i) - light(b, i)) < 1.0 && ++tied <= MAX_TIES) continue
                if (d > TOLERANCE) off++
                if (d > worst) { worst = d; at = i / 4 }
            }
            check(worst <= TOLERANCE) {
                val p = at * 4
                fun px(x: ByteArray) = (0..3).joinToString(",") { (x[p + it].toInt() and 255).toString() }
                "$what: $off px differ, worst $worst at (${at % W},${H - 1 - at / W}): ${px(a)} became ${px(b)}"
            }
        }
        fun row(name: String, block: () -> Unit) {
            ran++
            val r = JSONObject().put("name", name)
            try { block(); r.put("passed", true) } catch (e: Throwable) {
                failed++; r.put("passed", false).put("error", e.message ?: e.toString())
                while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* the next row starts clean */ }
            }
            rows.put(r); android.util.Log.i("JoyBrushPerf", "mergeLook $r")
        }
        /** Three layers: something underneath, L with every see-through strength, U over all of it and past L's edge. */
        fun load(change: (LayerStack) -> LayerStack): LayerStack {
            engine.resetDocument()
            val ids = listOf("under", "lower", "upper")
            ids.forEach { engine.addLayer(it); engine.setLayerName(it, it) }
            engine.setBoardDocument(JbDocument(id = "merge-look", name = "Merge look",
                boards = listOf(Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, W, H))),
                layers = ids.map { Layer(it, it, LayerKind.PAINT, sharedCelId = "$it-cel", cels = listOf(Cel("$it-cel"))) },
                activeLayerId = "upper", activeBoardId = "page"))
            for (t in 0..1) { engine.writeTile("under", Tiles.key(t, 0), under); engine.writeTile("upper", Tiles.key(t, 0), upper) }
            engine.writeTile("lower", Tiles.key(0, 0), lower)
            val plain = engine.stack("upper")
            val next = change(plain)
            if (next != plain) engine.pushStackStep(plain, next)
            return engine.stack("upper")
        }
        fun merge(stack: LayerStack) {
            val plan = MergeDownPlan.decide(engine.mergeSide(stack["upper"]!!), engine.mergeSide(stack["lower"]!!))
            check(plan is MergeDownPlan.Result.Merge) { "refused: $plan" }
            engine.mergeDownStep("upper", "lower", plan.way, plan.sheetOp, plan.flattenLower, stack, stack.delete("upper")!!.copy(activeId = "lower"))
        }
        /** [act] is one step that leaves the picture alone, and so do its undo and redo. */
        fun unchanged(act: () -> Unit) {
            val before = picture(); val depth = engine.undo.undoDepth
            act()
            check(engine.undo.undoDepth == depth + 1) { "not one undo step" }
            same(before, picture(), "after")
            check(engine.undoStep()); same(before, picture(), "undo")
            check(engine.redoStep()); same(before, picture(), "redo")
        }
        fun line(layer: String, id: String, y: Float) = AddressedStroke(LineAddress(layer, "$layer-cel", id),
            StrokeRecord(id = id, brushId = ink.id, seed = 7L, smoothing = 0f, screenPerDoc = 1f, colorArgb = 0xFF2040C0.toInt(),
                samples = List(12) { PenSample(20f + it * 36f, y + (it % 3) * 6f, it * 10.0, 0.8f, 0f, 0f) }))
        fun addLine(layer: String, id: String, y: Float) = engine.editLines(LineEdit.Add(listOf(line(layer, id, y)), mapOf(ink.id to ink)))
        try {
            engine.init()
            GLES30.glGenTextures(1, names, 0); GLES30.glGenFramebuffers(1, names, 1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, names[0])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, W, H)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, names[1])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, names[0], 0)
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "no picture to draw into" }
            for (mode in BlendMode.entries) {
                ties = mode == BlendMode.DARKER_COLOR || mode == BlendMode.LIGHTER_COLOR
                fun blended(s: LayerStack) = s.withBlend("upper", mode)
                if (mode != BlendMode.ERASE_BELOW) {   // a hole through the paper: no merged layer can show it, so the app asks
                    row("merge $mode") { val s = load(::blended); unchanged { merge(s) } }
                    row("merge clipped 60% $mode") { val s = load { blended(it).withClip("upper", true).withOpacity("upper", .6f) }; unchanged { merge(s) } }
                    row("merge masked $mode") {
                        val s = load { blended(it).withMask("upper", true) }
                        engine.writeTile(maskStoreId("upper"), Tiles.key(0, 0), across)
                        unchanged { merge(s) }
                    }
                    row("merge onto lines $mode") { val s = load(::blended); addLine("lower", "l1", 60f); addLine("lower", "l2", 170f); unchanged { merge(s) } }
                    row("merge lines onto paint $mode") { val s = load(::blended); addLine("upper", "u1", 120f); unchanged { merge(s) } }
                    row("flatten $mode") {
                        val s = load { blended(it).withOpacity("lower", .7f) }
                        val plan = FlattenPlan.decide(s, false) { FlattenPlan.Facts() }
                        check(plan is FlattenPlan.Result.Flatten) { "refused: $plan" }
                        unchanged { engine.flattenStep(plan.targetId, plan.merged, plan.discarded, s, plan.after) }
                    }
                }
                else row("the hole is asked about") {
                    load(::blended)
                    check(engine.mergeWouldChange("upper", "lower") != null) { "merging a hole said nothing" }
                    check(engine.flattenWouldChange(listOf("under", "lower", "upper")) != null) { "flattening a hole said nothing" }
                    load { it.withBlend("upper", BlendMode.MULTIPLY) }
                    check(engine.mergeWouldChange("upper", "lower") == null) { "a merge that keeps the picture asked" }
                }
                // Lines under and in a layer with this mode, a mask and a clip: moved there == drawn there, and undo brings it back.
                for (dress in listOf("plain", "masked", "clipped")) for (where in listOf("lower", "upper")) row("line moved in $where, $dress $mode") {
                    fun dressed(y: Float) {
                        load { s ->
                            blended(s).let {
                                when (dress) { "masked" -> it.withMask("upper", true).withMask("lower", true); "clipped" -> it.withClip("upper", true); else -> it }
                            }
                        }
                        if (dress == "masked") for (id in listOf("upper", "lower"))
                            engine.writeTile(maskStoreId(id), Tiles.key(0, 0), slanted)
                        addLine(where, "m", y)
                    }
                    dressed(170f); val want = picture()
                    dressed(60f); val before = picture()
                    val now = engine.nativeLines.record(LinePlane(where, "$where-cel"), "m")!!
                    val there = line(where, "m", 170f)
                    engine.editLines(LineEdit.Replace(listOf(there.copy(record = there.record.copy(seq = now.seq)))))
                    same(want, picture(), "moved")
                    check(engine.undoStep()); same(before, picture(), "undo")
                    check(engine.redoStep()); same(want, picture(), "redo")
                }
            }
        } catch (e: Throwable) {
            failed++; report.put("error", e.toString())
        } finally {
            GLES30.glDeleteFramebuffers(1, names, 1); GLES30.glDeleteTextures(1, names, 0)
            try { engine.release() } catch (e: Throwable) { failed++; report.put("cleanupError", e.toString()) }
        }
        return report.put("ran", ran).put("failed", failed).put("passed", failed == 0 && ran > 0)
    }

    private val under by lazy { tile { x, y -> if (y in 40..90 || y in 150..200) intArrayOf(40, 120 + x / 4, 170, if (y < 100) 255 else 140) else null } }
    private val upper by lazy { tile { x, y -> intArrayOf(210, 60 + y / 2, 90 + (x and 127), if ((y / 32) % 2 == 0) 255 else 110) } }
    private val lower by lazy { tile { x, y -> if (x < 32) null else intArrayOf(90 + y / 2, 180, 60, minOf(255, (x - 32) * 255 / 160)) } }
    private val across by lazy { tile { x, _ -> intArrayOf(x, x, x, 255) } }
    private val slanted by lazy { tile { x, down -> val v = (x + down) / 2; intArrayOf(v, v, v, 255) } }

    /** One premultiplied tile from straight RGBA per pixel; null is see-through. */
    private fun tile(at: (Int, Int) -> IntArray?): ByteArray {
        val out = ByteArray(Tiles.SIZE * Tiles.SIZE * 4)
        for (y in 0 until Tiles.SIZE) for (x in 0 until Tiles.SIZE) {
            val c = at(x, y) ?: continue; val i = (y * Tiles.SIZE + x) * 4; val a = c[3].coerceIn(0, 255)
            for (n in 0..2) out[i + n] = ((c[n].coerceIn(0, 255) * a + 127) / 255).toByte()
            out[i + 3] = a.toByte()
        }
        return out
    }
}
