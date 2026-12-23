package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import cc.joycreator.joybrush.android.chrome.BrushDrawerView
import cc.joycreator.joybrush.android.chrome.ToolStripView
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.tools.TapFillTool
import cc.joycreator.joybrush.core.select.SelectionState
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * `jb_bench linesMove`: does the phone's own graphics stall when a lot of ink moves? On a fresh unsaved drawing a synthetic
 * pen draws one long scribble, loops it with Select, drags it, lets go and undoes it; then the same with 200 lines. For each
 * part: the longest gap between two screen frames, and the longest a job waited for the drawing thread. One JSON line each
 * on tag [BenchRunner.TAG]; `linesMoveShot` lines hold the screen 4 s for a photograph. Never saves.
 */
class LineMoveBench(private val canvas: JbCanvasView, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val g = SelectGestures(canvas)
    private val tool get() = TapFillTool.selectBehind(canvas.tool) as? SelectTool
    private val editableBefore = canvas.editableLines
    private val symmetryBefore = canvas.symmetryGuide
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()
    private var failed = 0
    private var active = true

    /** Frame gaps and the drawing thread's waits between [start] and [stop]. */
    private inner class Meter : Choreographer.FrameCallback {
        private var last = 0L
        private val gaps = ArrayList<Double>()
        @Volatile private var glMax = 0.0
        @Volatile private var waiting = 0L
        private var on = true
        fun start() { Choreographer.getInstance().postFrameCallback(this); ask() }
        private fun ask() {
            if (!on || !active) return
            val sent = System.nanoTime(); waiting = sent
            canvas.queueEvent {
                glMax = maxOf(glMax, (System.nanoTime() - sent) / 1e6); waiting = 0L
                ui.postDelayed({ ask() }, 40)
            }
        }
        override fun doFrame(now: Long) {
            if (!on || !active) return
            if (last != 0L) gaps += (now - last) / 1e6
            last = now
            Choreographer.getInstance().postFrameCallback(this)
        }
        fun stop(): JSONObject {
            on = false
            waiting.let { if (it != 0L) glMax = maxOf(glMax, (System.nanoTime() - it) / 1e6) }
            val s = gaps.sorted()
            fun ms(v: Double) = Math.round(v * 10) / 10.0
            return JSONObject().put("frames", s.size).put("medianMs", ms(s.getOrElse(s.size / 2) { 0.0 }))
                .put("p95Ms", ms(s.getOrElse((s.size * 95) / 100) { 0.0 })).put("worstMs", ms(s.lastOrNull() ?: 0.0))
                .put("over100ms", s.count { it > 100 }).put("drawingThreadWorstMs", ms(glMax))
        }
    }

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false
        ui.removeCallbacksAndMessages(null); g.cancel()
        canvas.editableLines = editableBefore; canvas.symmetryGuide = symmetryBefore
    }

    private fun report(part: String, pass: Boolean, detail: JSONObject) {
        if (!pass) failed++
        Log.i(BenchRunner.TAG, detail.put("linesMove", part).put("pass", pass).toString())
    }
    private fun shot(name: String, next: () -> Unit) {
        Log.i(BenchRunner.TAG, "linesMoveShot $name")
        ui.postDelayed({ if (active) next() }, 4000)
    }
    private fun lines() = tool?.benchActiveLines().orEmpty()
    private fun middles() = lines().associate { l -> l.address to (l.geometry.xs.average() to l.geometry.ys.average()) }
    private fun selected() = (tool?.selection as? SelectionState.Lines)?.ids?.size ?: 0

    fun start() {
        if (tool == null) { report("setup", false, JSONObject().put("why", "no Select tool")); done(); return }
        scribble()
    }

    private fun fresh(next: () -> Unit) = canvas.benchFreshDrawing {
        if (!active) return@benchFreshDrawing
        val brush = g.find<ToolStripView>().singleOrNull()?.let { g.labelled("Brush —", it) }
        fun ready() {
            canvas.editableLines = true; canvas.symmetryGuide = null
            BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }?.let { canvas.preset = it }
            canvas.colorArgb = 0xFF141414.toInt()
            next()
        }
        if (brush == null) { report("setup", false, JSONObject().put("why", "no Brush button")); done(); return@benchFreshDrawing }
        g.tapView(brush, settleMs = 700) { if (g.find<BrushDrawerView>().isNotEmpty()) g.tapView(brush, settleMs = 700) { ready() } else ready() }
    }

    private fun scribble() = fresh {
        // Twelve seconds back and forth down the page, without lifting: about 1,400 points.
        val path = List(1440) { i ->
            val t = i / 1439f
            SelectGestures.P((.5f + .36f * sin(t * 60 * PI).toFloat()) * w, (.20f + .5f * t) * h)
        }
        measured("scribble draw", { true }, { then -> g.stroke(path, 12_000, pen = true, settleMs = 1500, done = then) }) {
            shot("scribble_drawn") { moveAll("scribble", 1) { manyLines() } }
        }
    }

    private fun manyLines() = fresh {
        val meter = Meter(); meter.start()
        fun draw(i: Int) {
            if (!active) return
            if (i == LINES) {
                waitFor(15_000, { lines().size >= LINES }) {
                    report("200 lines draw", lines().size == LINES, meter.stop().put("lines", lines().size))
                    shot("many_drawn") { moveAll("200 lines", LINES) { done() } }
                }
                return
            }
            val x = (.14f + .072f * (i % 10)) * w; val y = (.20f + .025f * (i / 10)) * h
            g.stroke(listOf(SelectGestures.P(x, y), SelectGestures.P(x + .05f * w, y + .012f * h)), 90, pen = true, settleMs = 70) { draw(i + 1) }
        }
        draw(0)
    }

    /** Select, a loop round everything, a two-second drag down, let go, Undo. */
    private fun moveAll(what: String, count: Int, next: () -> Unit) {
        val select = g.labelled("Select —")
        if (select == null) { report("$what select", false, JSONObject().put("why", "no Select button")); next(); return }
        g.tapView(select, settleMs = 800) {
            // Round the four corners of the page's block of ink: a rounder loop cut off the first of the 200 lines (12-23).
            val corners = listOf(.05f to .14f, .95f to .14f, .95f to .80f, .05f to .80f, .05f to .14f)
            val box = corners.zipWithNext().flatMap { (a, b) ->
                List(12) { i -> val t = i / 12f; SelectGestures.P((a.first + (b.first - a.first) * t) * w, (a.second + (b.second - a.second) * t) * h) }
            }
            measured("$what loop", { selected() > 0 }, { then -> g.stroke(box, 1200, pen = true, settleMs = 1500, done = then) }) {
                val picked = selected(); val before = middles()
                shot("${what.replace(' ', '_')}_picked") {
                    val from = SelectGestures.P(.5f * w, .45f * h); val to = SelectGestures.P(.5f * w, .55f * h)
                    measured("$what drag", {
                        val after = middles()
                        picked == count && before.count { (id, b) -> after[id]?.let { abs(it.second - b.second) > 10 } == true } == picked
                    }, { then -> g.stroke(listOf(from, to, from, to), 2000, pen = true, settleMs = 2500, done = then) }, JSONObject().put("picked", picked)) {
                        shot("${what.replace(' ', '_')}_moved") {
                            measured("$what undo", {
                                val after = middles(); before.all { (id, b) -> after[id]?.let { abs(it.second - b.second) < 1 } == true }
                            }, { then -> canvas.undo(); ui.postDelayed(then, 2500) }) { shot("${what.replace(' ', '_')}_back", next) }
                        }
                    }
                }
            }
        }
    }

    private fun measured(part: String, ok: () -> Boolean, act: (() -> Unit) -> Unit, extra: JSONObject = JSONObject(), next: () -> Unit) {
        val meter = Meter(); meter.start()
        act {
            if (!active) return@act
            val m = meter.stop()
            extra.keys().forEach { m.put(it, extra.get(it)) }
            report(part, ok(), m.put("lines", lines().size)); next()
        }
    }

    private fun waitFor(maxMs: Long, cond: () -> Boolean, then: () -> Unit) {
        val began = SystemClock.uptimeMillis()
        fun poll() { if (!active) return; if (cond() || SystemClock.uptimeMillis() - began > maxMs) then() else ui.postDelayed({ poll() }, 200) }
        poll()
    }

    private fun done() {
        Log.i(BenchRunner.TAG, "linesMove TOTAL failed=$failed")
        Log.i(BenchRunner.TAG, "done")
        cleanup(); finished()
    }

    private companion object { const val LINES = 200 }
}
