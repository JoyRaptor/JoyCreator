package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import org.json.JSONObject

/**
 * `jb_bench paintReorder`: layers put in another order while someone paints. On a fresh unsaved drawing with two layers, for
 * an ink line, a plain painted stroke and a wash that is still wet: a move asked for with the pen down is refused in words
 * and the stroke ends whole; a move in the same moment the pen lifts goes through, and the paint is on the layer it was
 * painted on; one Undo puts the order back with the paint kept, the next takes the paint away. One JSON line each on tag
 * [BenchRunner.TAG]. Never saves.
 */
class PaintReorderBench(private val canvas: JbCanvasView, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val g = SelectGestures(canvas)
    private val editableBefore = canvas.editableLines
    private val symmetryBefore = canvas.symmetryGuide
    private val refusedBefore = canvas.onRefused
    private val said = ArrayList<String>()
    private var failed = 0
    private var active = true

    private class Case(val name: String, val brush: String, val editable: Boolean)

    fun start() {
        canvas.onRefused = { said.add(it) }
        canvas.symmetryGuide = null
        val cases = ArrayDeque(listOf(Case("ink line", "joybrush.ink", true), Case("painted ink", "joybrush.ink", false), Case("wet wash", "joybrush.watercolour", false)))
        fun next() {
            if (!active) return
            val c = cases.removeFirstOrNull()
            if (c == null) { done(); return }
            try { run(c) { ui.postDelayed({ next() }, 500) } } catch (e: Exception) { report(c.name, listOf(e.toString())); next() }
        }
        next()
    }

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false
        ui.removeCallbacksAndMessages(null); g.cancel()
        canvas.onRefused = refusedBefore; canvas.editableLines = editableBefore; canvas.symmetryGuide = symmetryBefore
    }

    private fun report(name: String, problems: List<String>) {
        if (problems.isNotEmpty()) failed++
        Log.i(BenchRunner.TAG, JSONObject().put("paintReorder", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).toString())
    }

    private fun order() = canvas.layers.layers.map { it.id }
    private fun later(ms: Long, then: () -> Unit) { ui.postDelayed({ if (active) then() }, ms) }
    /** How many pixels hold paint on [layer], a wet wash counted as a save would hold it. */
    private fun painted(layer: String, then: (Int) -> Unit) {
        canvas.selectLayer(layer)
        later(300) {
            canvas.benchState { s, why ->
                if (!active) return@benchState
                val tiles = s?.planes?.get("visible") ?: run { report("reading", listOf("$why")); emptyMap<Long, ByteArray>() }
                then(tiles.values.sumOf { t -> var n = 0; for (i in 3 until t.size step 4) if (t[i].toInt() != 0) n++; n })
            }
        }
    }

    private fun run(c: Case, next: () -> Unit) = canvas.benchFreshDrawing {
        if (!active) return@benchFreshDrawing
        val problems = ArrayList<String>()
        canvas.addLayer()
        canvas.editableLines = c.editable
        val brush = BrushLibrary.builtIn().firstOrNull { it.id == c.brush }
        if (brush == null) { report(c.name, listOf("no brush ${c.brush}")); next(); return@benchFreshDrawing }
        canvas.preset = brush
        canvas.colorArgb = 0xFF2040C0.toInt()
        val home = order(); val (bottom, top) = home
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
        fun path(y: Float) = listOf(SelectGestures.P(.2f * w, y * h), SelectGestures.P(.8f * w, (y + .05f) * h))
        later(1200) {
            said.clear()
            // 1. With the pen down.
            ui.postDelayed({
                if (!active) return@postDelayed
                canvas.moveLayer(top, 0)
                if (order() != home) problems += "the order changed under a moving pen"
                if (said.none { it == "Lift the pen first." }) problems += "nothing was said with the pen down: $said"
            }, 700)
            g.stroke(path(.3f), 1500, pen = true, settleMs = 0) {
                // 2. The same moment the pen lifts.
                canvas.moveLayer(top, 0)
                if (order() != home.reversed()) problems += "the move at the lift did not happen: ${order()}, $said"
                later(1500) {
                    painted(top) { onTop ->
                        if (onTop < 2000) problems += "the stroke is not whole on its layer ($onTop px)"
                        painted(bottom) { onBottom ->
                            if (onBottom != 0) problems += "paint landed on the other layer ($onBottom px)"
                            canvas.selectLayer(top)
                            later(300) {
                                canvas.undo()
                                later(1500) {
                                    if (order() != home) problems += "one Undo did not put the order back: ${order()}"
                                    painted(top) { kept ->
                                        // A wet wash runs on a little between two looks at it.
                                        if (kept < onTop * 9 / 10) problems += "that Undo took paint too ($onTop to $kept px)"
                                        canvas.undo()
                                        later(1500) {
                                            painted(top) { left ->
                                                if (left != 0) problems += "the second Undo left $left px of the stroke"
                                                if (order() != home) problems += "the second Undo changed the order"
                                                report(c.name, problems); next()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun done() {
        Log.i(BenchRunner.TAG, "paintReorder TOTAL failed=$failed")
        Log.i(BenchRunner.TAG, "done")
        cleanup(); finished()
    }
}
