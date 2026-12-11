package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.bench.StrokeReplay
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.StrokeCodec
import org.json.JSONArray
import org.json.JSONObject

/**
 * WC-COMPLETE / L9, case `wcReopenProbe`: the Watercolour line through a REAL save and reopen in the drawing screen, and its
 * fade at the lift interrupted. On the bench's drawing (with `--es jb_bench_board animation` the lines cross an animation
 * board's first frame and the shared canvas around it):
 *
 *  1. two editable watercolour lines, each waited for until its fade has run and it is a line;
 *  2. the drawing written to a file with the app's own archive, read back, opened on the canvas: every plane's picture
 *     (layer, shared canvas, frame) must be the same to the pixel, and the line records the same bytes;
 *  3. the first edit after the reopen (line one made 2.1 times wider), Undo gives the reopened picture exactly, Redo the edit;
 *  4. fade matrix: a third line undone 150 ms after the lift (mid-fade) gives the picture before it exactly and the fade
 *     stops; Redo gives a picture that stays put; a fourth line saved 150 ms after its lift (mid-fade), and that file
 *     reopened, equals the fourth line finished on the screen.
 *
 * Break test (`jb_wc_break_reopen`, debug only): the file is read back with its line records dropped, as a broken reopen would;
 * the probe must report FAIL. The process killed is checked by `wc-b-queue.ps1` (host half: `KillUnsavedLineTest`). Not covered:
 * a real S Pen, graphics lost (the 11-16 gate).
 */
class WatercolourReopenBench(private val canvas: JbCanvasView, private val spec: BenchRunner.Spec, private val line: BrushPreset,
                             private val run: Int, private val next: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val report = JSONObject().put("case", "wcReopenProbe").put("brush", line.id).put("run", run).put("board", spec.board ?: "none")
    private val problems = JSONArray()
    private val linesBefore = canvas.editableLines
    private val file = java.io.File(canvas.context.cacheDir, "bench-wc-reopen.joybrush")
    private var finished = false

    fun start() {
        canvas.benchWatch = true; canvas.benchErrors.clear()
        ui.postDelayed({ if (!finished) { problem("timed out"); finish() } }, 150_000L)
        if (spec.clear && spec.board == null) canvas.clearCanvas()
        canvas.preset = line
        canvas.editableLines = true
        stroke(0.40f, 1) { stroke(0.55f, 2) { fence("drawn") { drawn -> capture { saved -> reopen(saved, "reopen") { opened ->
            compare("reopen", drawn, opened, mustEqual = true)
            report.put("linesSaved", saved.strokes.values.sumOf { it.size })
            firstEdit(saved, opened)
        } } } } }
    }

    private fun firstEdit(saved: JbContents, opened: JbCanvasView.BenchState) {
        capture { now ->
            if (strokeBytes(now) != strokeBytes(saved)) problem("reopen: the line records on the canvas differ from the saved ones")
            val (plane, record) = canvas.lineSnapshot.planes.entries.firstNotNullOfOrNull { (p, l) -> l.firstOrNull()?.let { p to it } }
                ?: run { problem("no line after the reopen"); finish(); return@capture }
            canvas.submitLineEdit(LineEdit.Replace(listOf(AddressedStroke(plane.address(record.id), record.copy(widthScale = 2.1f))), emptyMap(), emptyMap())) { r ->
                if (!r.ok) { problem("first edit refused: ${r.message}"); finish(); return@submitLineEdit }
                later(600) { fence("edited") { edited ->
                    report.put("firstEditPx", px(opened, edited))
                    if (px(opened, edited) == 0) problem("the first edit after the reopen changed nothing")
                    canvas.undo()
                    later(800) { fence("undoEdit") { u -> compare("undoFirstEdit", opened, u, true)
                        canvas.redo()
                        later(800) { fence("redoEdit") { rd -> compare("redoFirstEdit", edited, rd, true); fadeUndo(edited) } }
                    } }
                } }
            }
        }
    }

    /** A third line undone mid-fade: the picture before it, exactly, and nothing left animating. */
    private fun fadeUndo(before: JbCanvasView.BenchState) {
        draw(0.70f) {
            later(150) {
                canvas.undo()
                later(1500) { fence("undoMidFade") { u ->
                    compare("undoMidFade", before, u, true)
                    if (!u.idle) problem("undoMidFade: still busy 1.5 s later")
                    canvas.redo()
                    later(1500) { fence("redoAfterMidFade") { r1 -> later(1000) { fence("redoSettled") { r2 ->
                        compare("redoStaysPut", r1, r2, true)
                        report.put("redoAfterMidFadePx", px(before, r1))
                        if (px(before, r1) == 0) problem("redo after the mid-fade undo brought nothing back")
                        fadeSave()
                    } } } }
                } }
            }
        }
    }

    /** A fourth line saved mid-fade: the reopened file equals the line finished on the screen. */
    private fun fadeSave() {
        draw(0.25f) {
            later(150) {
                capture { midFade ->
                    later(1800) { fence("finishedOnScreen") { finishedLive ->
                        reopen(midFade, "midFadeSave") { opened -> compare("midFadeSaveEqualsFinished", finishedLive, opened, true); finish() }
                    } }
                }
            }
        }
    }

    private fun stroke(y: Float, lines: Int, then: () -> Unit) = draw(y) { awaitLines(lines, 0, then) }

    private fun draw(y: Float, then: () -> Unit) {
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
        StrokeReplay.play(canvas, StrokeReplay.zigzag(0.2f * w, 0.8f * w, (y - 0.05f) * h, (y + 0.05f) * h, 2, 600.0), null,
            onDown = { canvas.editableLines = true }, onUp = then)
    }

    /** A watercolour line is a line once its fade at the lift has run. */
    private fun awaitLines(count: Int, tries: Int, then: () -> Unit) {
        later(500) {
            val have = canvas.lineSnapshot.planes.values.sumOf { it.size }
            if (have < count && tries < 20) { awaitLines(count, tries + 1, then); return@later }
            if (have < count) { problem("only $have of $count lines kept as lines: ${canvas.lastLineRefusal}"); finish(); return@later }
            later(400, then)
        }
    }

    private fun capture(then: (JbContents) -> Unit) =
        canvas.snapshot({ c -> if (!finished) then(c) }, { why -> problem("snapshot failed: $why"); finish() })

    /** Written with the app's archive, read back from the file, opened on the canvas, then read. */
    private fun reopen(contents: JbContents, what: String, then: (JbCanvasView.BenchState) -> Unit) {
        Thread({
            try {
                val t0 = android.os.SystemClock.elapsedRealtime()
                JbArchive.save(file, contents)
                val read = JbArchive.open(file)
                // The deliberate fault of the break test: the reopen loses the line records.
                val back = if (spec.wcBreakReopen) read.copy(strokes = read.strokes.mapValues { emptyList() }) else read
                val ms = android.os.SystemClock.elapsedRealtime() - t0
                ui.post {
                    if (finished) return@post
                    report.put("${what}FileKb", file.length() shr 10).put("${what}SaveOpenMs", ms)
                    if (strokeBytes(back) != strokeBytes(contents)) problem("$what: the file's line records differ from what was saved")
                    try { canvas.load(back, { why -> problem("$what: open refused: $why"); finish() }) { later(800) { fence(what, then) } } }
                    catch (e: Exception) { problem("$what: open refused: ${e.message}"); finish() }
                }
            } catch (e: Throwable) { ui.post { problem("$what: ${e.javaClass.simpleName}: ${e.message}"); finish() } }
        }, "bench-wc-reopen").start()
    }

    private fun strokeBytes(c: JbContents): Map<String, List<Byte>> =
        c.strokes.entries.associate { (k, v) -> "${k.first}/${k.second}" to StrokeCodec.encodeAll(v).toList() }

    private fun px(a: JbCanvasView.BenchState, b: JbCanvasView.BenchState): Int =
        (a.planes.keys + b.planes.keys).sumOf { MatrixDiff.count(a.planes[it].orEmpty(), b.planes[it].orEmpty()).px }

    private fun compare(name: String, want: JbCanvasView.BenchState, got: JbCanvasView.BenchState, mustEqual: Boolean) {
        val off = px(want, got)
        report.put("${name}OffPx", off).put("${name}Planes", JSONArray(got.planes.keys.toList()))
        if (mustEqual && off != 0) problem("$name: $off px differ")
    }

    private fun fence(what: String, then: (JbCanvasView.BenchState) -> Unit) {
        canvas.benchState { st, why ->
            if (finished) return@benchState
            if (st == null) { problem("$what: the canvas could not be read: $why"); finish() }
            else try { then(st) } catch (e: Exception) { problem("$what: $e"); finish() }
        }
    }

    private fun later(ms: Long, block: () -> Unit) { ui.postDelayed({ if (!finished) block() }, ms) }
    private fun problem(what: String) { if (problems.length() < 20) problems.put(what) }

    private fun finish() {
        if (finished) return
        finished = true
        canvas.editableLines = linesBefore
        file.delete(); java.io.File(file.path + ".bak").delete()
        if (canvas.benchErrors.isNotEmpty()) problem("canvas errors: ${canvas.benchErrors.toList()}")
        Log.i(BenchRunner.TAG, report.put("problems", problems).put("pass", problems.length() == 0).toString())
        ui.postDelayed({ next() }, spec.settleMs)
    }
}
