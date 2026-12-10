package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject

/**
 * FILL on the phone (POINTS row FILL: "tap-fill / bucket wired; fill pen seen filled on a phone"). A fresh drawing, an Ink
 * ring drawn with the pen as pixels; the strip's Paint bucket; a tap inside the ring fills it (ONE undo step, the outside
 * stays empty), one Undo takes the fill away. Then the Fill pen draws a closed loop elsewhere: the inside fills (ONE step).
 * Each step reads the visible pixels and the undo depth and logs one `{"fillBench":…,"pass":…}` line; the summary line
 * closes the run. Ends with the filled loop on screen for a screenshot. Never saves.
 *
 * Synthetic stylus events through [SelectGestures], so no real pressure or tilt (a real hand stays the owner's check).
 */
class FillBench(private val canvas: JbCanvasView, private val runId: String, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val g = SelectGestures(canvas)
    private val editableBefore = canvas.editableLines
    private val presetBefore = canvas.preset
    // A symmetry guide left from the last drawing would copy the loop across the page; this bench measures ONE shape.
    private val symmetryBefore = canvas.symmetryGuide
    // The words the canvas refuses with, kept for the step's report (the runner's own logger still hears them).
    private val refusedBefore = canvas.onRefused
    private var lastRefusal: String? = null
    private val steps = ArrayDeque<Pair<String, (() -> Unit) -> Unit>>()
    private var passed = 0
    private var failed = 0
    private var event = 0
    private var active = true
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }

    private fun cleanup() {
        if (!active) return
        active = false
        ui.removeCallbacksAndMessages(null)
        try { g.cancel() } finally {
            canvas.editableLines = editableBefore; presetBefore?.let { canvas.preset = it }
            canvas.symmetryGuide = symmetryBefore; canvas.onRefused = refusedBefore
        }
    }

    // The ring (bucket) and the loop (fill pen), as fractions of the canvas.
    private val ring = 0.50f to 0.32f
    private val loop = 0.50f to 0.62f

    fun start() {
        if (!active) return
        step("setup") { next ->
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                val ink = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }
                if (ink != null) canvas.preset = ink
                canvas.editableLines = false
                canvas.colorArgb = 0xFF2050C0.toInt()
                canvas.onRefused = { m -> lastRefusal = m; refusedBefore?.invoke(m) }
                val guide = canvas.symmetryGuide
                canvas.symmetryGuide = null
                report("setup", ink != null && !canvas.editableLines, JSONObject().put("brushId", ink?.id)
                    .put("zoom", canvas.view.zoom.toDouble()).put("viewW", w.toInt()).put("viewH", h.toInt())
                    .put("symmetryWasOn", guide?.let { "${it.count} copies" } ?: "off"))
                next()
            }
        }
        step("drawRing") { next ->
            g.stroke(circle(ring, 0.16f, 0.07f), 900, pen = true, settleMs = 900) {
                waitFor(600, 3000, { false }) {
                    alpha(ring.first + 0.16f, ring.second) { edge ->
                        alpha(ring.first, ring.second) { inside ->
                            report("drawRing", edge > 0 && inside == 0, JSONObject().put("alphaOnRing", edge).put("alphaInside", inside))
                            next()
                        }
                    }
                }
            }
        }
        step("chooseBucket") { next ->
            val b = g.labelled("Paint bucket")
            if (b == null) { report("chooseBucket", false, JSONObject().put("why", "no strip button labelled Paint bucket")); next(); return@step }
            g.tapView(b) { next() }
        }
        step("tapFill") { next ->
            undoDepth { d0 ->
                g.tap(ring.first * w, ring.second * h, pen = true, settleMs = 900) {
                    waitFor(600, 6000, { false }) {
                        undoDepth { d1 ->
                            alpha(ring.first, ring.second) { inside ->
                                alpha(ring.first + 0.30f, ring.second) { outside ->
                                    colour(ring.first, ring.second) { argb ->
                                        val ok = d1 == d0 + 1 && inside == 255 && outside == 0
                                        report("tapFill", ok, JSONObject().put("steps", d1 - d0).put("alphaInside", inside)
                                            .put("alphaOutside", outside).put("colourInside", String.format("#%08X", argb)))
                                        next()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        step("undoFill") { next ->
            val undo = g.labelled("Undo")
            if (undo == null) { report("undoFill", false, JSONObject().put("why", "no Undo button")); next(); return@step }
            undoDepth { d0 ->
                g.tapView(undo, settleMs = 900) {
                    waitFor(400, 4000, { false }) {
                        undoDepth { d1 ->
                            alpha(ring.first, ring.second) { inside ->
                                alpha(ring.first + 0.16f, ring.second) { edge ->
                                    report("undoFill", d1 == d0 - 1 && inside == 0 && edge > 0,
                                        JSONObject().put("steps", d0 - d1).put("alphaInside", inside).put("ringKept", edge))
                                    next()
                                }
                            }
                        }
                    }
                }
            }
        }
        step("putBucketDown") { next ->
            val b = g.labelled("Paint bucket")
            if (b == null) { next(); return@step }
            g.tapView(b) { next() }
        }
        step("fillPen") { next ->
            val pen = BrushLibrary.builtIn().firstOrNull { it.id == "fill" }
            if (pen == null) { report("fillPen", false, JSONObject().put("why", "no Fill pen in the library")); next(); return@step }
            canvas.preset = pen
            canvas.colorArgb = 0xFFC8501E.toInt()
            lastRefusal = null
            undoDepth { d0 ->
                g.stroke(circle(loop, 0.14f, 0.06f), 900, pen = true, settleMs = 900) {
                    waitFor(600, 5000, { false }) {
                        undoDepth { d1 ->
                            alpha(loop.first, loop.second) { inside ->
                                alpha(loop.first + 0.30f, loop.second) { outside ->
                                    report("fillPen", d1 == d0 + 1 && inside > 0 && outside == 0,
                                        JSONObject().put("brushId", pen.id).put("steps", d1 - d0).put("alphaInside", inside).put("alphaOutside", outside)
                                            .put("zoom", canvas.view.zoom.toDouble()).put("refused", lastRefusal ?: "no"))
                                    next()
                                }
                            }
                        }
                    }
                }
            }
        }
        step("end") { next ->
            emit(JSONObject().put("fillBench", "summary").put("passed", passed).put("failed", failed))
            // Leave the filled loop on screen a moment for the queue's screenshot.
            ui.postDelayed({ next() }, 4000)
        }
        ui.postDelayed({ run() }, 1500)
    }

    private fun circle(c: Pair<Float, Float>, rx: Float, ry: Float) = List(61) { i ->
        val t = 2 * Math.PI * i / 60
        SelectGestures.P(c.first * w + rx * w * kotlin.math.cos(t).toFloat(), c.second * h + ry * h * kotlin.math.sin(t).toFloat())
    }

    // ── reading ──

    private fun alpha(fx: Float, fy: Float, then: (Int) -> Unit) = pixel(fx, fy) { (it ushr 24) and 0xFF }.let { read -> read(then) }

    private fun colour(fx: Float, fy: Float, then: (Int) -> Unit) = pixel(fx, fy) { it }.let { read -> read(then) }

    /** The visible picture's premultiplied pixel (as ARGB) under canvas fraction ([fx], [fy]), mapped by [map]. */
    private fun pixel(fx: Float, fy: Float, map: (Int) -> Int): ((Int) -> Unit) -> Unit = { then ->
        val (dx, dy) = canvas.view.screenToDoc(fx * w, fy * h)
        val ix = kotlin.math.floor(dx).toInt(); val iy = kotlin.math.floor(dy).toInt()
        canvas.benchState(readPixels = true) { s, _ ->
            if (active) {
                val size = Tiles.SIZE
                val tile = s?.planes?.get("visible")?.get(Tiles.key(Math.floorDiv(ix, size), Math.floorDiv(iy, size)))
                val i = (Math.floorMod(iy, size) * size + Math.floorMod(ix, size)) * 4
                val argb = if (tile == null) 0 else ((tile[i + 3].toInt() and 0xFF) shl 24) or ((tile[i].toInt() and 0xFF) shl 16) or
                    ((tile[i + 1].toInt() and 0xFF) shl 8) or (tile[i + 2].toInt() and 0xFF)
                then(map(argb))
            }
        }
    }

    private fun undoDepth(then: (Int) -> Unit) = canvas.benchState(readPixels = false) { s, _ -> if (active) then(s?.undoDepth ?: -1) }

    private fun waitFor(minMs: Long, maxMs: Long, cond: () -> Boolean, then: () -> Unit) {
        val started = android.os.SystemClock.uptimeMillis()
        fun poll() {
            if (!active) return
            if (cond() || android.os.SystemClock.uptimeMillis() - started >= maxMs) { then(); return }
            ui.postDelayed({ poll() }, 150L)
        }
        ui.postDelayed({ poll() }, minMs)
    }

    private fun step(name: String, body: (() -> Unit) -> Unit) { steps.addLast(name to body) }

    private fun run() {
        if (!active) return
        val (name, body) = steps.removeFirstOrNull() ?: run { done(); return }
        try { body { ui.post { run() } } } catch (e: Exception) {
            report(name, false, JSONObject().put("threw", "${e.javaClass.simpleName}: ${e.message}")); ui.post { run() }
        }
    }

    private fun report(step: String, pass: Boolean, detail: JSONObject) {
        if (pass) passed++ else failed++
        emit(detail.put("fillBench", step).put("pass", pass))
    }

    private fun emit(row: JSONObject) { if (active) Log.i(TAG, row.put("runId", runId).put("event", event++).toString()) }

    private fun done() {
        if (!active) return
        val terminal = JSONObject().put("fillBenchDone", true).put("runId", runId).put("event", event++)
        cleanup()
        Log.i(TAG, terminal.toString())
        finished()
    }

    companion object {
        const val TAG = BenchRunner.TAG
    }
}
