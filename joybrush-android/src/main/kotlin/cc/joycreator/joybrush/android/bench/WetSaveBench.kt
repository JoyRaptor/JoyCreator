package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.bench.StrokeReplay
import cc.joycreator.joybrush.androidkit.gl.media.WetSheet
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import org.json.JSONArray
import org.json.JSONObject

/**
 * SAFE-b / work-loss J6, case `wetSaveProbe`: paint that is still wet when a save is taken must be in the save. Run with
 * the Watercolour LINE brush as the case's brush (`jb_bench_brush`), on throwaway drawings:
 *
 *  A. A wash of the first built-in watercolour on the wet sheet, layer one. A new layer, a watercolour line on it, and
 *     150 ms after the lift (the line's fade still running) the save that leaving the screen makes (the wash set, not kept
 *     wet). The saved file must hold the wash on layer one. It did not: the fade counts as an open stroke, the sheet
 *     refused to print, and the save read the layer without it (on Open another drawing the sheet was then thrown away).
 *  B. Old-engine watercolour (wet sheet off): three quick washes, each saved the instant the pen lifts, as the
 *     stroke-deadline save or a pause right after a lift does. No save may read the paint state while brush input the
 *     water had not taken in yet is still owed to it ([JbCanvasView.benchOwedReads]): such a file reopens with the
 *     stroke's last dabs shown but missing from its paint, and they vanish when the water runs again.
 */
class WetSaveBench(private val canvas: JbCanvasView, private val spec: BenchRunner.Spec, private val line: BrushPreset,
                   private val run: Int, private val next: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val report = JSONObject().put("case", "wetSaveProbe").put("brush", line.id).put("run", run)
    private val problems = JSONArray()
    private val sheetBefore = WetSheet.enabled
    private val linesBefore = canvas.editableLines
    private var finished = false
    private lateinit var water: BrushPreset

    fun start() {
        canvas.benchWatch = true; canvas.benchErrors.clear()
        ui.postDelayed({ if (!finished) { problem("timed out"); finish() } }, 150_000L)
        water = BrushLibrary.builtIn().firstOrNull { it.engine == ENGINE_MEDIA && it.media?.medium == MEDIUM_WET }
            ?: run { problem("no built-in watercolour brush"); finish(); return }
        report.put("wash", water.id)
        WetSheet.enabled = true
        canvas.editableLines = true
        canvas.benchFreshDrawing { later(300) { washThenLine() } }
    }

    // ── A: the wash on the wet sheet, saved as leaving does while a watercolour line on another layer still fades ──

    private fun washThenLine() {
        val washLayer = canvas.activeLayerId
        canvas.preset = water
        draw(0.3f, 0.7f, 0.3f, 0.7f, passes = 3) {
            later(1200) {
                report.put("washOnSheet", canvas.benchSheetHolding)
                if (!canvas.addLayer()) { problem("A: no second layer"); finish(); return@later }
                later(300) {
                    if (canvas.activeLayerId == washLayer) { problem("A: the new layer is not the active one"); finish(); return@later }
                    canvas.preset = line
                    draw(0.2f, 0.8f, 0.45f, 0.55f, passes = 1) {
                        later(150) {
                            canvas.snapshot({ saved ->
                                if (finished) return@snapshot
                                val px = paintedPx(saved, washLayer)
                                report.put("A_washPxInLeavingSave", px)
                                if (px < 2000) problem("A: the save made on leaving holds $px px of the wet wash on its layer (the wash is missing)")
                                later(1500) { oldEngine() }
                            }, { why -> if (!finished) { problem("A: the leaving save failed: $why"); finish() } }, keepWet = false)
                        }
                    }
                }
            }
        }
    }

    // ── B: old-engine water, saved the instant the pen lifts ──

    private fun oldEngine() {
        WetSheet.enabled = false
        canvas.benchFreshDrawing {
            later(300) {
                canvas.preset = water
                report.put("B_owedReadsBefore", canvas.benchOwedReads)
                quickWashes(0)
            }
        }
    }

    private fun quickWashes(n: Int) {
        if (n == 3) {
            later(1500) {
                val owed = canvas.benchOwedReads - report.getInt("B_owedReadsBefore")
                report.put("B_savesReadWhileOwed", owed)
                if (owed > 0) problem("B: $owed of 3 saves read the paint state while brush input was still owed to it")
                finish()
            }
            return
        }
        // Small marks: three big old-engine washes in a row fill a tablet's water room (62 areas) and the engine refuses
        // frames ("a block of water and its ring do not fit"), with or without this fix; that is the paint lane's limit.
        val y = 0.3f + 0.15f * n
        draw(0.4f, 0.6f, y, y + 0.05f, passes = 1) {
            canvas.snapshot({ saved ->
                if (finished) return@snapshot
                report.put("B_save${n}MediaTiles", saved.mediaTiles.size)
                later(400) { quickWashes(n + 1) }
            }, { why -> if (!finished) { problem("B: save $n failed: $why"); finish() } }, keepWet = true)
        }
    }

    private fun paintedPx(c: JbContents, layer: String): Int {
        var px = 0
        for ((k, t) in c.tiles) {
            if (k.first != layer) continue
            var i = 3
            while (i < t.size) { if (t[i].toInt() != 0) px++; i += 4 }
        }
        return px
    }

    private fun draw(x0: Float, x1: Float, y0: Float, y1: Float, passes: Int, then: () -> Unit) {
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
        StrokeReplay.play(canvas, StrokeReplay.zigzag(x0 * w, x1 * w, y0 * h, y1 * h, passes, 600.0), null, onDown = {}, onUp = then)
    }

    private fun later(ms: Long, block: () -> Unit) { ui.postDelayed({ if (!finished) block() }, ms) }
    private fun problem(what: String) { if (problems.length() < 20) problems.put(what) }

    private fun finish() {
        if (finished) return
        finished = true
        WetSheet.enabled = sheetBefore
        canvas.editableLines = linesBefore
        if (canvas.benchErrors.isNotEmpty()) problem("canvas errors: ${canvas.benchErrors.toList()}")
        Log.i(BenchRunner.TAG, report.put("problems", problems).put("pass", problems.length() == 0).toString())
        ui.postDelayed({ next() }, spec.settleMs)
    }
}
