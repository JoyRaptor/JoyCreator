package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import cc.joycreator.joybrush.android.select.SelectBarView
import cc.joycreator.joybrush.android.select.SelectCountView
import cc.joycreator.joybrush.android.select.SelectRowView
import cc.joycreator.joybrush.android.chrome.ToolStripView
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.stroke.LineAddress
import com.fadcam.ui.faditor.transform.TransformOverlayView
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The Select tool's phone acceptance, unattended (reviews/SELECT_LINES_GAPS_20261023.md §4). Started like every bench:
 *
 *     adb shell am start -n com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench select
 *
 * A fresh unsaved drawing, five ink lines drawn by a synthetic S Pen, then each step does what a person would (pen taps,
 * loops and drags; finger taps on the real strip, row and box) and checks the DRAWING, not the pixels: which lines are
 * selected, where their points went, how many undo steps were written. One JSON line per step on logcat tag
 * [BenchRunner.TAG] (`{"selectBench":…,"pass":…}`); a `selectBenchShot` JSON event asks the host script for a screenshot and the
 * bench holds that state until a matching cache ACK, with a bounded asynchronous timeout. Every event carries the
 * host's unique run ID and sequence. A failed step says why.
 * Never saves. Use ui-scripts/select_bench.sh to bind source/APK/device evidence.
 */
class SelectBench(private val canvas: JbCanvasView, private val runId: String, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val g = SelectGestures(canvas)
    /** Select's tool: the canvas slot holds the whole-line eraser in front of it (11-27), so look behind that. */
    private val tool get() = cc.joycreator.joybrush.androidkit.tools.TapFillTool.selectBehind(canvas.tool) as? SelectTool
    private fun activeLines() = tool?.benchActiveLines().orEmpty()
    private val editableBefore = canvas.editableLines
    /** A symmetry guide left on by an earlier session would draw every bench line five times (Note 9 queue 122, 12-11). */
    private val symmetryBefore = canvas.symmetryGuide
    private val restoreClipboard = cc.joycreator.joybrush.android.select.LineSelectionClipboard.preserveForBench()
    private val steps = ArrayDeque<Pair<String, (() -> Unit) -> Unit>>()
    private var passed = 0
    private var failed = 0
    private var event = 0
    private var active = true
    private var shotGate: SelectBenchShotGate? = null
    /**
     * `--ez jb_no_shots true` (the cloud emulator): skip the screenshot protocol. Each step still runs and reports;
     * the held-state screenshot requests and their ACK wait are left out, so a slow software GPU that cannot present a
     * held state in time no longer ends the run at the first screenshot (11-27: swapList). Real-phone acceptance keeps
     * the shots (the default).
     */
    private val noShots: Boolean = (canvas.context as? android.app.Activity)?.intent?.getBooleanExtra("jb_no_shots", false) == true
    /** A captured predicate belongs to this exact bench session and exposes no mutable bench state. */
    internal val acceptsCopyResult: () -> Boolean = { active }

    /** Lifecycle interruption is not successful terminal evidence. Safe to call again after ordinary completion. */
    fun abort(): Boolean {
        if (!active) return false
        cleanup()
        return true
    }

    private fun cleanup() {
        if (!active) return
        active = false
        ui.removeCallbacksAndMessages(null)
        shotGate?.cancel()
        try { g.cancel() } finally {
            restoreClipboard()
            canvas.editableLines = editableBefore
            canvas.symmetryGuide = symmetryBefore
        }
    }
    /** The five lines' addresses in drawing order, L1..L5. */
    private var ids: List<LineAddress> = emptyList()
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()

    fun start() {
        if (!active) return
        if (!runId.matches(Regex("[0-9a-f]{32}"))) {
            Log.w(TAG, "Select acceptance requires a unique jb_select_run_id"); cleanup(); finished(); return
        }
        if (tool == null) {
            report("setup", false, JSONObject().put("why", "the canvas has no Select tool"))
            done(); return
        }
        step("setup") { next ->
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                // The strip's Brush first, as a person picks it: the tool in the hand is remembered between runs, and Note 9
                // queue 125 started with the Eraser chosen (an earlier run's tap), so every bench line erased nothing.
                val brushButton = g.find<ToolStripView>().singleOrNull()?.let { g.labelled("Brush —", it) }
                fun ready() {
                    if (!active) return
                    canvas.editableLines = true
                    canvas.symmetryGuide = null
                    val ink = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }
                        ?: BrushLibrary.builtIn().firstOrNull { it.id == "ink" }
                    if (ink != null) canvas.preset = ink
                    canvas.colorArgb = 0xFF141414.toInt()
                    report("setup", ink != null && !(tool?.selectToolInHand ?: true) && brushButton != null,
                        JSONObject().put("brushInHand", !(tool?.selectToolInHand ?: true)).put("brushId", ink?.id).put("stripBrush", brushButton != null))
                    next()
                }
                // With the Brush already chosen the tap opens its drawer, which on the Note 9 now covers the whole canvas (queue
                // jblines-evd-mno6: all five strokes went into it). A second tap closes it.
                fun closeDrawer() {
                    val open = g.find<cc.joycreator.joybrush.android.chrome.BrushDrawerView>().isNotEmpty()
                    if (open && brushButton != null) g.tapView(brushButton, settleMs = 600) { ready() } else ready()
                }
                if (brushButton != null) g.tapView(brushButton, settleMs = 600) { closeDrawer() } else ready()
            }
        }
        step("draw") { next ->
            val lines = listOf(
                pts(0.15f, 0.30f, 0.85f, 0.30f), pts(0.15f, 0.40f, 0.85f, 0.40f), pts(0.50f, 0.22f, 0.50f, 0.55f),
                pts(0.20f, 0.65f, 0.45f, 0.75f),
                // L5 is an S: its ends sit on the box's sides, not its corners (where the corner handles hide tip dots).
                listOf(0.55f to 0.66f, 0.62f to 0.62f, 0.70f to 0.78f, 0.80f to 0.74f).map { (x, y) -> SelectGestures.P(x * w, y * h) })
            fun draw(i: Int) {
                if (i == lines.size) {
                    // The committed lines reach the list a little after the last stroke ends: on a slow device (the cloud
                    // emulator) that is well over the old fixed 600 ms, so wait for all five, up to 10 s, then judge.
                    val started = android.os.SystemClock.uptimeMillis()
                    fun settle() {
                        if (!active) return
                        val got = activeLines()
                        if (got.size < 5 && android.os.SystemClock.uptimeMillis() - started < 10_000L) { ui.postDelayed({ settle() }, 250); return }
                        ids = got.map { it.address }
                        undoDepth { d -> report("draw", got.size == 5, JSONObject().put("lines", got.size).put("undoDepth", d)); shot("01_drawn"); hold(next) }
                    }
                    ui.postDelayed({ settle() }, 600); return
                }
                // A stroke that made no line was eaten (Note 9 queue 1183: the first one only closed what the Brush tap
                // opened): drawn once more, so the five lines are always there.
                val before = activeLines().size
                fun stroke(again: Boolean) {
                    g.stroke(lines[i], 420, pen = true, settleMs = 250) {
                        val started = android.os.SystemClock.uptimeMillis()
                        fun check() {
                            if (!active) return
                            if (activeLines().size > before) { draw(i + 1); return }
                            if (android.os.SystemClock.uptimeMillis() - started < 8000L) { ui.postDelayed({ check() }, 150); return }
                            if (again) stroke(false) else draw(i + 1)
                        }
                        check()
                    }
                }
                stroke(true)
            }
            draw(0)
        }
        // CONCEPTS_LINE_PARITY_20261127: the Whole lines eraser, picked as a person picks it (the strip's Eraser, Eraser again
        // for the erasers, the Whole lines row), then one pen stroke down across L1 and L2 (not L3, the upright one): both
        // go at once as ONE undo step, and one Undo brings both back. Each check holds 3 s for a screenshot.
        step("wholeLinesEraser") { next ->
            val strip = g.find<ToolStripView>().singleOrNull()
            val eraser = strip?.let { g.labelled("Eraser —", it) }
            if (eraser == null) { report("wholeLinesEraser", false, JSONObject().put("why", "no strip Eraser")); next(); return@step }
            fun rowOf(): View? = g.find<cc.joycreator.joybrush.android.chrome.BrushDrawerView>().singleOrNull()?.let { d ->
                g.all(d).singleOrNull { it.isShown && it.contentDescription?.toString()?.startsWith("Whole lines. ") == true }
            }
            fun erase() {
                val before = all()
                undoDepth { d0 ->
                    val x = 0.30f * w
                    g.stroke(listOf(SelectGestures.P(x, 0.24f * h), SelectGestures.P(x + 2f, 0.35f * h), SelectGestures.P(x, 0.46f * h)),
                        500, pen = true, settleMs = 900) {
                        val after = all()
                        undoDepth { d1 ->
                            val gone = before - after
                            val ok = gone == setOf(ids[0], ids[1]) && d1 == d0 + 1
                            report("wholeLinesEraser", ok, JSONObject().put("before", before.size).put("after", after.size)
                                .put("goneAreL1L2", gone == setOf(ids[0], ids[1])).put("steps", d1 - d0))
                            ui.postDelayed({
                                canvas.undo()
                                waitFor(600, 4000, { all() == before }) {
                                    undoDepth { d2 ->
                                        report("wholeLinesEraserUndo", all() == before && d2 == d0,
                                            JSONObject().put("lines", all().size).put("backToDepth", d2 == d0))
                                        ui.postDelayed({
                                            // The brush back in the hand for the steps that follow.
                                            val brush = g.labelled("Brush —", strip)
                                            if (brush != null) g.tapView(brush) { next() } else next()
                                        }, 3000)
                                    }
                                }
                            }, 3000)
                        }
                    }
                }
            }
            g.tapView(eraser) {
                val row = rowOf()
                if (row != null) g.tapView(row, settleMs = 700) { erase() }
                else g.tapView(eraser, settleMs = 700) {
                    val r = rowOf()
                    if (r == null) { report("wholeLinesEraser", false, JSONObject().put("why", "no Whole lines row in the erasers")); next() }
                    else g.tapView(r, settleMs = 700) { erase() }
                }
            }
        }
        step("chooseSelect") { next ->
            val b = g.labelled("Select —")
            if (b == null) { report("chooseSelect", false, JSONObject().put("why", "no shown strip button labelled Select")); next(); return@step }
            g.tapView(b) { report("chooseSelect", tool?.selectToolInHand == true, JSONObject()); next() }
        }
        step("tapPick") { next ->
            val (x, y) = screenMid(3)
            g.tap(x, y, pen = true, settleMs = 700) {
                val sel = lines()
                val row = g.find<SelectRowView>().firstOrNull()
                val box = g.find<TransformOverlayView>().firstOrNull()
                report("tapPick", sel == setOf(ids.getOrNull(3)) && clearOfChrome(row), JSONObject().put("selected", sel.size)
                    .put("rowClearOfChrome", clearOfChrome(row))
                    .put("isL4", sel == setOf(ids.getOrNull(3))).put("rowShown", row != null && row.alpha > 0.9f)
                    .put("rowAboveBox", row != null && box != null && rowAbove(row)).put("boxShown", box != null))
                shot("02_tap_pick"); hold(next)
            }
        }
        step("cycle") { next ->
            val (x, y) = screen(0.50f * w, 0.30f * h)
            g.tap(x, y, pen = true) {
                val first = lines()
                g.tap(x, y, pen = true, settleMs = 700) {
                    val second = lines()
                    val pair = setOf(ids.getOrNull(0), ids.getOrNull(2))
                    val count = g.find<SelectCountView>().firstOrNull()
                    report("cycle", first.size == 1 && second.size == 1 && first != second && (first + second) == pair,
                        JSONObject().put("first", first.size).put("second", second.size).put("changed", first != second)
                            .put("countShown", count != null))
                    shot("03_cycle_count"); hold(next)
                }
            }
        }
        // G15 (K11/K12): a thumb resting anywhere while the pen scrubs the count is Add: the OTHER selected lines stay and
        // only the browsed line changes (as with ＋ on). Without a thumb the scrub makes a new selection of one line.
        // Run 126 tested this from a one-line selection, where Add and a plain scrub both swap, so it proved nothing:
        // here line 3 is selected first, then ＋ adds a line of the pair under the count, so the base holds line 3.
        step("restingThumbCount") { next ->
            val t = tool ?: run { report("restingThumbCount", false, JSONObject().put("why", "no tool")); next(); return@step }
            val (lx, ly) = screenMid(3)
            val (px, py) = screen(0.50f * w, 0.30f * h)
            val l3 = ids.getOrNull(3)
            val pair = setOf(ids.getOrNull(0), ids.getOrNull(2))
            g.tap(lx, ly, pen = true, settleMs = 600) {
                t.addArmed = true
                g.tap(px, py, pen = true, settleMs = 700) {
                    t.addArmed = false
                    val count = g.find<SelectCountView>().firstOrNull()
                    val before = lines()
                    if (count == null || before.size != 2 || l3 !in before) {
                        report("restingThumbCount", false, JSONObject().put("why", "no count or not line 3 + one of the pair")
                            .put("selected", before.size).put("countShown", count != null)); next(); return@tap
                    }
                    val (cx, cy) = fromView(count, count.width / 2f, count.height / 2f)
                    val step = 12f * canvas.resources.displayMetrics.density
                    // The thumb rests on bare paper (Note 9 queue 123 rested it on the strip, and its lift picked a tool).
                    // Two lines lie under the count, so ONE step right is the other line of the pair.
                    val rest = SelectGestures.P(0.50f * w, 0.12f * h)
                    g.restAndStroke(rest, listOf(SelectGestures.P(cx, cy), SelectGestures.P(cx + 1.2f * step, cy)), 400, beforeLift = {
                        val after = lines()
                        val browsed = (after - before).singleOrNull()
                        val ok = after.size == 2 && l3 in after && browsed != null && browsed in pair
                        report("restingThumbCount", ok, JSONObject().put("before", before.size).put("after", after.size)
                            .put("line3Kept", l3 in after).put("browsedToOther", browsed != null && browsed in pair))
                        shot("03b_resting_thumb_count")
                    }) { hold(next) }
                }
            }
        }
        step("tapEmptyEnds") { next ->
            val (x, y) = screen(0.50f * w, 0.88f * h)
            g.tap(x, y, pen = true) { report("tapEmptyEnds", tool?.selection == null, JSONObject()); next() }
        }
        step("lasso") { next ->
            val loop = ellipse(0.50f * w, 0.70f * h, 0.36f * w, 0.10f * h)
            g.stroke(loop, 700, pen = true, settleMs = 700) {
                val sel = lines()
                val bar = g.find<SelectBarView>().firstOrNull()
                report("lasso", sel == setOfNotNull(ids.getOrNull(3), ids.getOrNull(4)) && clearOfChrome(bar),
                    JSONObject().put("selected", sel.size).put("barShown", bar != null).put("barClearOfChrome", clearOfChrome(bar)))
                shot("04_lasso_bar"); hold(next)
            }
        }
        step("dragMove") { next ->
            val before = centres()
            val (cx, cy) = screenCentreOfSelection() ?: run { report("dragMove", false, JSONObject().put("why", "no selection")); next(); return@step }
            undoDepth { d0 ->
                g.stroke(listOf(SelectGestures.P(cx, cy), SelectGestures.P(cx, cy + 0.08f * h)), 500, pen = true, settleMs = 700) {
                    val after = centres()
                    val want = docDelta(0f, 0.08f * h)
                    undoDepth { d1 ->
                        val moved = sel(before, after).all { (b, a) -> abs(a.second - b.second - want.second) < 3f && abs(a.first - b.first - want.first) < 3f }
                        report("dragMove", moved && d1 == d0 + 1, JSONObject().put("moved", moved).put("steps", d1 - d0))
                        shot("05_moved"); hold(next)
                    }
                }
            }
        }
        step("undoMove") { next ->
            val before = centres()
            val wasSelected = lines()
            canvas.undo()
            ui.postDelayed({
                val after = centres()
                val back = ids.all { id -> val b = before[id]; val a = after[id]; b != null && a != null } &&
                    wasSelected.all { id -> abs((after[id]?.second ?: 0f) - (before[id]?.second ?: 0f)) > 3f }
                // D20 (gap G5, fixed): undo keeps the selection, so losing it now fails the step (11-27).
                val kept = lines() == wasSelected
                report("undoMove", back && kept, JSONObject().put("linesBack", back).put("selectionKeptD20", kept))
                next()
            }, 700)
        }
        step("rotate") { next ->
            val (x, y) = screenMid(3)
            g.tap(x, y, pen = true, settleMs = 700) {
                val box = g.find<TransformOverlayView>().firstOrNull()
                val knob = FloatArray(2)
                if (box == null || !box.rotateHandlePosition(knob)) { report("rotate", false, JSONObject().put("why", "no box or knob")); next(); return@tap }
                val (kx, ky) = fromView(box, knob[0], knob[1])
                val (cx, cy) = screenCentreOfSelection() ?: (kx to ky)
                val a0 = angle(ids[3])
                val r = hypot(kx - cx, ky - cy)
                val start = atan2(ky - cy, kx - cx)
                val arc = List(13) { i -> val t = start + Math.toRadians(90.0).toFloat() * i / 12f
                    SelectGestures.P(cx + r * kotlin.math.cos(t), cy + r * kotlin.math.sin(t)) }
                undoDepth { d0 ->
                    g.stroke(arc, 700, pen = true, settleMs = 700) {
                        val turned = norm(angle(ids[3]) - a0)
                        undoDepth { d1 ->
                            report("rotate", abs(abs(turned) - 90f) < 8f && d1 == d0 + 1,
                                JSONObject().put("turnedDeg", turned).put("knobBelowBox", ky > cy).put("steps", d1 - d0))
                            shot("06_rotated"); hold(next)
                        }
                    }
                }
            }
        }
        step("pinchAnywhere") { next ->
            val len0 = length(ids[3])
            undoDepth { d0 ->
                // P8 B: two fingers ANYWHERE scale the selection, here well away from the box.
                g.pinch(0.5f * w, 0.20f * h, 0.20f * w, 0.30f * w, 600) {
                    val k = (length(ids[3]) / len0).let { if (it.isFinite()) it else -1f }   // a missing line must fail, not crash
                    undoDepth { d1 ->
                        report("pinchAnywhere", abs(k - 1.5f) < 0.15f && d1 == d0 + 1, JSONObject().put("scale", k).put("steps", d1 - d0))
                        next()
                    }
                }
            }
        }
        // G12 (JB-5.20e D10.7 / K7): Bend on the ring. The net is opened as the ring's Bend slot does (setBendVisible), then
        // the pen drags the net's middle dot across the line: the line's middle follows, its ends stay, ONE undo step.
        step("bendRing") { next ->
            val id = ids.getOrNull(3)
            val (mx, my) = screenMid(3)
            if (id == null) { report("bendRing", false, JSONObject().put("why", "no L4")); next(); return@step }
            g.tap(mx, my, pen = true, settleMs = 600) {
                val box = g.find<TransformOverlayView>().firstOrNull()
                box?.setBendVisible(true)
                val (cx, cy) = screenCentreOfSelection() ?: (mx to my)
                val l0 = line(id)?.geometry
                if (box == null || !box.isBendVisible || l0 == null || lines() != setOf(id)) {
                    report("bendRing", false, JSONObject().put("why", "no box, no net or L4 not alone").put("net", box?.isBendVisible == true)); next(); return@tap
                }
                // across the line: perpendicular to its ends, 6% of the screen height
                val ex = (l0.xs.last() - l0.xs.first()).toFloat(); val ey = (l0.ys.last() - l0.ys.first()).toFloat()
                val len = hypot(ex, ey).coerceAtLeast(1f)
                val off = 0.06f * h
                val tx = cx - ey / len * off; val ty = cy + ex / len * off
                val v = tool!!.viewTransform
                val (dcx, dcy) = v.screenToDoc(cx, cy); val (dtx, dty) = v.screenToDoc(tx, ty)
                val want = hypot(dtx - dcx, dty - dcy)
                val first0 = l0.xs.first() to l0.ys.first(); val last0 = l0.xs.last() to l0.ys.last()
                undoDepth { d0 ->
                    g.stroke(listOf(SelectGestures.P(cx, cy), SelectGestures.P(tx, ty)), 500, pen = true, settleMs = 800) {
                        val l1 = line(id)?.geometry
                        undoDepth { d1 ->
                            box.setBendVisible(false)
                            if (l1 == null) { report("bendRing", false, JSONObject().put("why", "L4 gone")); next(); return@undoDepth }
                            // how far the line now reaches toward the dragged point: the nearest sample to the target
                            val reach = l1.xs.indices.minOf { hypot((l1.xs[it] - dtx).toFloat(), (l1.ys[it] - dty).toFloat()) }
                            val endsStill = hypot((l1.xs.first() - first0.first).toFloat(), (l1.ys.first() - first0.second).toFloat()) < 3f &&
                                hypot((l1.xs.last() - last0.first).toFloat(), (l1.ys.last() - last0.second).toFloat()) < 3f
                            val ok = reach < 0.2f * want && endsStill && d1 == d0 + 1 && l1.xs.size > l0.xs.size
                            report("bendRing", ok, JSONObject().put("dragDoc", want).put("missDoc", reach).put("endsStill", endsStill)
                                .put("steps", d1 - d0).put("samples", l1.xs.size).put("samplesBefore", l0.xs.size))
                            shot("06b_bent"); hold(next)
                        }
                    }
                }
            }
        }
        rowAction("delete", "Delete") { before, after -> after.size == before.size - 1 && ids[3] !in after }
        rowAction("duplicate", "Duplicate") { before, after -> after.size == before.size + 1 && lines().none { it in before } }
        rowAction("flipH", "Flip horizontal") { _, _ -> true }
        step("swapList") { next ->
            // D25: the row's Brush opens the swap list, drawing the selected line's colour on the drawing's paper.
            val (x, y) = screenMid(3)
            g.tap(x, y, pen = true, settleMs = 600) {
                val b = g.labelled("Swap the selected lines")
                if (b == null) { report("swapList", false, JSONObject().put("why", "no Brush button in the row")); next(); return@tap }
                g.tapView(b, settleMs = 1500) {
                    val drawer = g.find<cc.joycreator.joybrush.android.chrome.BrushDrawerView>().firstOrNull()
                    val footer = drawer != null && g.all(drawer).any { (it as? android.widget.TextView)?.text?.startsWith("Only brushes that keep") == true }
                    report("swapList", drawer != null && footer, JSONObject().put("drawerShown", drawer != null).put("footer", footer))
                    shot("09b_swap_list")
                    // The sheet is modal: a tap anywhere outside it closes it and goes no further.
                    hold { g.tap(0.5f * w, 0.12f * h, pen = false, settleMs = 500) { next() } }
                }
            }
        }
        step("copyPaste") { next ->
            val source = ids[3]
            val before = all()
            val recipe = record(source)
            val (x, y) = screenMid(3)
            g.tap(x, y, pen = true, settleMs = 600) {
                undoDepth { d0 ->
                    moreAction("copyPaste", "Copy the selected lines", next) {
                        undoDepth { copiedDepth ->
                            settingsAction("copyPaste", "Paste the copied editable lines", next) {
                                undoDepth { pastedDepth ->
                                    val added = all() - before
                                    val pasted = added.singleOrNull()?.let { record(it) }
                                    // The line it was copied from still stands there, so the copy lies one nudge away: every
                                    // reading by the same step, whole pixels, and the line otherwise as it was.
                                    val dx = pasted?.samples?.firstOrNull()?.let { p -> recipe?.samples?.firstOrNull()?.let { p.x - it.x } } ?: 0f
                                    val dy = pasted?.samples?.firstOrNull()?.let { p -> recipe?.samples?.firstOrNull()?.let { p.y - it.y } } ?: 0f
                                    val nudge = maxOf(1, Math.round(16f * canvas.resources.displayMetrics.density / canvas.view.zoom)).toFloat()
                                    val same = recipe != null && pasted != null && pasted.samples.size == recipe.samples.size &&
                                        pasted.samples.indices.all { i -> val p = pasted.samples[i]; val r = recipe.samples[i]
                                            abs(p.x - r.x - dx) < .01f && abs(p.y - r.y - dy) < .01f && p.copy(x = r.x, y = r.y) == r }
                                    report("copyPaste", recipe != null && pasted != null && added.size == 1 &&
                                        same && abs(dx - nudge) < .01f && abs(dy - nudge) < .01f && pasted.colorArgb == recipe.colorArgb &&
                                        pasted.id != recipe.id && copiedDepth == d0 && pastedDepth == d0 + 1 && lines() == added,
                                        JSONObject().put("added", added.size).put("copySteps", copiedDepth - d0)
                                            .put("pasteSteps", pastedDepth - copiedDepth).put("sameLine", same)
                                            .put("dx", dx.toDouble()).put("dy", dy.toDouble()).put("nudge", nudge.toDouble()))
                                    shot("09_copy_pasted")
                                    hold { if (pastedDepth > d0) canvas.undo(); ui.postDelayed(next, 650) }
                                }
                            }
                        }
                    }
                }
            }
        }
        // 11-27: Cut is ONE step; Undo brings the line back SELECTED (D20); Redo takes it away again.
        step("cutUndoRedo") { next ->
            val source = ids[2]
            val (x, y) = screenMid(2)
            g.tap(x, y, pen = true, settleMs = 600) {
                undoDepth { d0 ->
                    moreAction("cutUndoRedo", "Cut: copy the selected lines", next) {
                        // The copy runs on the GL thread first; give it time before reading the drawing.
                        ui.postDelayed({
                            undoDepth { d1 ->
                                val gone = source !in all()
                                canvas.undo()
                                // Undo and Redo reach the line list a little after the call: a slow device (the cloud emulator)
                                // needs well over the old fixed 700 ms, so wait for the change, up to 8 s, then judge.
                                waitFor(700, 8_000, { source in all() }) {
                                    val back = source in all()
                                    val reselected = lines() == setOf(source)
                                    canvas.redo()
                                    waitFor(700, 8_000, { source !in all() }) {
                                        val goneAgain = source !in all()
                                        report("cutUndoRedo", gone && d1 == d0 + 1 && back && reselected && goneAgain &&
                                            cc.joycreator.joybrush.android.select.LineSelectionClipboard.hasLines,
                                            JSONObject().put("cutSteps", d1 - d0).put("gone", gone).put("undoBack", back)
                                                .put("undoReselects", reselected).put("redoGone", goneAgain))
                                        shot("09b_cut")
                                        canvas.undo()   // put the line back for the steps that follow
                                        ui.postDelayed(next, 650)
                                    }
                                }
                            }
                        }, 900)
                    }
                }
            }
        }
        step("doneEnds") { next ->
            val (x, y) = screenMid(1)
            g.tap(x, y, pen = true, settleMs = 600) {
                val done = g.labelled("Done: let go of the selection")
                if (done == null || lines().isEmpty()) {
                    report("doneEnds", false, JSONObject().put("why", if (done == null) "no Done chip" else "nothing selected")); next(); return@tap
                }
                undoDepth { d0 ->
                    g.tapView(done, settleMs = 600) {
                        undoDepth { d1 ->
                            report("doneEnds", tool?.selection == null && d1 == d0,
                                JSONObject().put("ended", tool?.selection == null).put("steps", d1 - d0))
                            next()
                        }
                    }
                }
            }
        }
        step("group") { next ->
            settingsAction("group", "Select every editable line", next) {
                val selected = lines()
                undoDepth { d0 ->
                    moreAction("group", "Move and select these lines together", next) {
                        undoDepth { d1 ->
                            val groups = selected.map { record(it)?.groupId }
                            report("group", selected.size == 5 && groups.all { it != null } &&
                                groups.distinct().size == 1 && d1 == d0 + 1,
                                JSONObject().put("selected", selected.size).put("steps", d1 - d0))
                            shot("10_grouped")
                            hold { if (d1 > d0) canvas.undo(); ui.postDelayed(next, 650) }
                        }
                    }
                }
            }
        }
        step("lock") { next ->
            val (x, y) = screenMid(3)
            // A clear tap ends the previous multi-selection before choosing L4 alone.
            g.tap(.05f * w, .9f * h, pen = true) {
                g.tap(x, y, pen = true, settleMs = 600) {
                    undoDepth { d0 ->
                        moreAction("lock", "Keep these lines from being selected", next) {
                            undoDepth { d1 ->
                                report("lock", record(ids[3])?.locked == true && d1 == d0 + 1,
                                    JSONObject().put("locked", record(ids[3])?.locked).put("steps", d1 - d0))
                                shot("11_locked")
                                hold { if (d1 > d0) canvas.undo(); ui.postDelayed(next, 650) }
                            }
                        }
                    }
                }
            }
        }
        // 12-25: the More menu's Join, Smooth and Move to layer, each ONE undo step that Undo takes back exactly.
        fun lineEdit(name: String, label: String, picture: String, then: (() -> Unit) -> Unit = { it() }, ok: (before: Int) -> Boolean) = step(name) { next ->
            settingsAction(name, "Select every editable line", next) {
                val home = canvas.activeLayerId
                val before = activeLines().mapNotNull { record(it.address) }
                undoDepth { d0 ->
                    moreAction(name, label, next) {
                        then {
                            waitFor(500, 5000, { ok(before.size) }) {
                                undoDepth { d1 ->
                                    val pass = ok(before.size) && d1 == d0 + 1
                                    val held = lines().size
                                    shot(picture)
                                    hold {
                                        if (d1 > d0) canvas.undo()
                                        waitFor(500, 5000, { canvas.lineSnapshot.planes.values.sumOf { it.size } == before.size }) {
                                            if (canvas.activeLayerId != home) canvas.selectLayer(home)
                                            val back = activeLines().mapNotNull { record(it.address) } == before
                                            report(name, pass && back && held > 0, JSONObject().put("lines", before.size).put("steps", d1 - d0)
                                                .put("stillSelected", held).put("undoExact", back))
                                            ui.postDelayed(next, 400)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        lineEdit("join", "Make these lines one line", "12_joined") { activeLines().size == 1 }
        lineEdit("smooth", "Take the bumps out of these lines", "13_straight", then = { go ->
            val seek = g.find<android.widget.SeekBar>().lastOrNull { it.isShown }
            if (seek == null) go() else g.stroke(run {
                val at = IntArray(2).also(seek::getLocationInWindow); val root = IntArray(2).also(canvas::getLocationInWindow)
                val y = (at[1] - root[1] + seek.height / 2).toFloat(); val x = (at[0] - root[0]).toFloat()
                listOf(SelectGestures.P(x + seek.paddingLeft + 2f, y), SelectGestures.P(x + seek.width / 2f, y), SelectGestures.P(x + seek.width - 2f, y))
            }, 500, pen = false, settleMs = 500) { go() }
        }) { activeLines().all { l -> record(l.address)?.samples?.let { p ->
            val a = p.first(); val b = p.last(); val len = kotlin.math.hypot(b.x - a.x, b.y - a.y)
            len == 0f || p.all { kotlin.math.abs((it.x - a.x) * (b.y - a.y) - (it.y - a.y) * (b.x - a.x)) / len < 0.5f } } == true } }
        step("moveToLayer") { next ->
            val home = canvas.activeLayerId
            if (!canvas.addLayer()) { report("moveToLayer", false, JSONObject().put("why", "no room for a layer")); next(); return@step }
            val there = canvas.activeLayerId
            val name = canvas.layers[there]?.name
            canvas.selectLayer(home)
            settingsAction("moveToLayer", "Select every editable line", next) {
                val before = activeLines().size
                undoDepth { d0 ->
                    moreAction("moveToLayer", "Put these lines on another layer", next) {
                        tapAction("moveToLayer", "Put these lines on $name", next) {
                            waitFor(500, 5000, { canvas.activeLayerId == there && activeLines().size == before }) {
                                undoDepth { d1 ->
                                    val moved = canvas.activeLayerId == there && activeLines().size == before && lines().size == before && d1 == d0 + 1
                                    shot("14_moved_to_layer")
                                    hold {
                                        canvas.undo(); if (canvas.activeLayerId != home) canvas.selectLayer(home)
                                        waitFor(500, 5000, { activeLines().size == before }) {
                                            report("moveToLayer", moved && activeLines().size == before, JSONObject().put("lines", before).put("steps", d1 - d0).put("home", activeLines().size))
                                            canvas.undo()   // the layer made for this
                                            ui.postDelayed(next, 650)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        step("tipDots") { next ->
            val l = activeLines().firstOrNull { it.address == ids.getOrNull(4) }
            val s = tool?.viewTransform
            if (l == null || s == null) { report("tipDots", false, JSONObject().put("why", "no L5")); next(); return@step }
            g.tap(screenMid(4).first, screenMid(4).second, pen = true, settleMs = 500) {
                val (ex, ey) = s.docToScreen(l.geometry.xs.last().toFloat(), l.geometry.ys.last().toFloat())
                g.hover(listOf(SelectGestures.P(ex + 40f, ey + 40f), SelectGestures.P(ex + 4f, ey + 4f)), 300) {
                    val dots = tool?.tipDots().orEmpty().size
                    report("tipDots", dots > 0, JSONObject().put("dots", dots))
                    shot("07_tip_dots"); hold { g.hoverExit(SelectGestures.P(ex, ey)); next() }
                }
            }
        }
        step("nudge") { next ->
            val b = g.labelled("Push or pull")
            if (b == null) { report("nudge", false, JSONObject().put("why", "no Nudge button")); next(); return@step }
            val before = centres()[ids[4]]
            g.tapView(b) {
                val on = tool?.nudging == true
                val (mx, my) = screenMid(4)
                g.stroke(listOf(SelectGestures.P(mx, my + 30f), SelectGestures.P(mx, my - 40f)), 400, pen = true, settleMs = 700) {
                    val after = centres()[ids[4]]
                    val bent = before != null && after != null && abs(after.second - before.second) > 1f
                    report("nudge", on && bent, JSONObject().put("nudging", on).put("bent", bent))
                    shot("08_nudged"); hold(next)
                }
            }
        }
        step("fingerPansWithBrush") { next ->
            // Finger modes (JBF-m2, Draw as shipped): once a pen has been used, one finger beside a brush picks things up; two
            // slide the page. Neither ever leaves paint, and the brush stays in the hand.
            fun fail(why: String) { report("fingerPansWithBrush", false, JSONObject().put("precondition", why)); next() }
            fun panWithBrush() {
                val before = all()
                // The steps before have moved the lines about: one that a loop can go right round, clear of the strip and the edges.
                fun onScreen(id: LineAddress) = line(id)?.geometry?.let { geo ->
                    geo.xs.indices.map { canvas.view.docToScreen(geo.xs[it].toFloat(), geo.ys[it].toFloat()) } }.orEmpty()
                val target = ids.firstOrNull { id -> onScreen(id).let { q -> q.isNotEmpty() &&
                    q.minOf { it.first } > .18f * w && q.maxOf { it.first } < .92f * w && q.minOf { it.second } > .16f * h && q.maxOf { it.second } < .88f * h } }
                    ?: return fail("no line with room round it")
                val pts = onScreen(target)
                val x0 = pts.minOf { it.first } - .04f * w; val x1 = pts.maxOf { it.first } + .04f * w
                val y0 = pts.minOf { it.second } - .04f * h; val y1 = pts.maxOf { it.second } + .04f * h
                val page0 = canvas.view.docToScreen(0f, 0f)
                undoDepth { d0 ->
                    // Square corners: a slanted line's ends stick out of an oval.
                    val round = listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1, x0 to y0 + 4f).map { (x, y) -> SelectGestures.P(x, y) }
                    g.stroke(round, 700, pen = false, settleMs = 700) {
                        val picked = lines()
                        val got = tool?.selection
                        val now = record(target)
                        val page1 = canvas.view.docToScreen(0f, 0f)
                        tool?.end()
                        g.pinch(.55f * w, .45f * h, .25f * w, .25f * w, 400, settleMs = 600, dx = .2f * w) {
                            val page2 = canvas.view.docToScreen(0f, 0f)
                            undoDepth { d1 ->
                                val drew = d1 != d0 || all() != before
                                val slid = page2.first - page1.first
                                report("fingerPansWithBrush", target in picked && page1 == page0 && abs(slid - .2f * w) < .05f * w && !drew &&
                                    tool?.selectToolInHand == false,
                                    JSONObject().put("onePicksUp", target in picked).put("pageStayed", page1 == page0).put("twoSlidePx", slid.toDouble())
                                        .put("drew", drew).put("brushInHand", tool?.selectToolInHand == false)
                                        .put("got", got?.javaClass?.simpleName.toString()).put("took", picked.joinToString()).put("target", target.toString())
                                        .put("locked", now?.locked).put("grouped", now?.groupId != null).put("shape", tool?.shape.toString())
                                        .put("loop", listOf(x0, y0, x1, y1).joinToString { it.toInt().toString() })
                                        .put("line", pts.let { q -> listOf(q.minOf { it.first }, q.minOf { it.second }, q.maxOf { it.first }, q.maxOf { it.second }).joinToString { it.toInt().toString() } })
                                        .put("read", (got as? SelectionState.Pixels)?.let { r -> "${r.linesInLoop} lines, ${r.loop.size} points, x ${r.loop.minOf { it.x }.toInt()}..${r.loop.maxOf { it.x }.toInt()}, y ${r.loop.minOf { it.y }.toInt()}..${r.loop.maxOf { it.y }.toInt()}, ${r.reading}" }.toString()))
                                g.pinch(.75f * w, .45f * h, .25f * w, .25f * w, 400, settleMs = 600, dx = -.2f * w) { next() }
                            }
                        }
                    }
                }
            }
            fun takeBrush() {
                val strip = g.find<ToolStripView>().singleOrNull()
                val brush = strip?.let { g.labelled("Brush —", it) }
                if (brush == null) { fail("no uniquely scoped ToolStrip Brush button"); return }
                g.tapView(brush) {
                    if (tool?.selectToolInHand != false) fail("ToolStrip tap did not take Brush")
                    else panWithBrush()
                }
            }
            fun clearSelection() {
                // Same visible empty-paper point already exercised by tapEmptyEnds; no selected line footprint here.
                g.tap(.50f * w, .88f * h, pen = true, settleMs = 600) {
                    if (tool?.selection != null) fail("empty-paper tap did not clear selection") else takeBrush()
                }
            }
            if (tool?.nudging == true) {
                val bar = g.find<SelectBarView>().singleOrNull()
                val backToBox = bar?.let { g.labelled("Back to moving and resizing the selection", it) }
                if (backToBox == null) { fail("no uniquely scoped Nudge return-to-box control"); return@step }
                g.tapView(backToBox) {
                    if (tool?.nudging != false) fail("Nudge remained active") else clearSelection()
                }
            } else clearSelection()
        }
        // Concepts parity 4a (11-28): L2 cut in its middle through the real host, as the Part of a line eraser does. L3,
        // drawn after L2, crosses L2's right-hand piece: that piece must stay under L3, so every pixel away from the cut is
        // the same; one edit is one undo step; Undo gives back the drawing exactly, Redo the cut exactly.
        step("partCut") { next ->
            fun fail(why: String) { report("partCut", false, JSONObject().put("why", why)); next() }
            val target = ids.getOrNull(1) ?: return@step fail("no L2")
            val rec = record(target) ?: return@step fail("L2 is not in the drawing")
            val brush = canvas.lineSnapshot.brush(rec.brushId) ?: return@step fail("L2's brush is not in the drawing")
            val xs = rec.samples.map { it.x }; val ys = rec.samples.map { it.y }
            val cutX = xs.min() + 0.3f * (xs.max() - xs.min())
            val r = 6.0
            val path = cc.joycreator.joybrush.core.vector.EraserPath(doubleArrayOf(cutX.toDouble(), cutX.toDouble()),
                doubleArrayOf(ys.min() - 40.0, ys.max() + 40.0), r)
            val out = cc.joycreator.joybrush.core.vector.InkErase.run(target.celId ?: target.layerId, listOf(rec), path,
                cc.joycreator.joybrush.core.vector.InkEraseMode.PARTIAL) { brush }
            val pieces = (out as? cc.joycreator.joybrush.core.vector.InkEraseOutcome.Erased)?.records.orEmpty()
            if (pieces.size != 2) return@step fail("the eraser left ${pieces.size} pieces, not 2")
            val notes = ArrayList<String>()
            val host = cc.joycreator.joybrush.android.select.CanvasSelectionHost(cc.joycreator.joybrush.android.select.JbHostCanvas(canvas),
                object : cc.joycreator.joybrush.android.select.HostUi {
                    override fun say(text: String, action: String?, onAction: (() -> Unit)?) { notes += text }
                    override fun penButtonTap(x: Float, y: Float) {}
                    override fun overlaysChanged() {}
                    override fun editRefused(message: String) { notes += message }
                    override fun log(note: String) {}
                })
            // Away from the cut means more than the eraser and the line's own reach from it.
            val band = r + 48.0
            digest(cutX.toDouble(), band) { before ->
                if (before == null) return@digest fail("no picture before the cut")
                undoDepth { d0 ->
                    val linesBefore = activeLines().size
                    if (!host.eraseParts(emptyList(), emptySet(), listOf(cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Cut(target, pieces))))
                        return@undoDepth fail("the host refused the cut: $notes")
                    waitFor(300, 10_000, { activeLines().size == linesBefore + 1 }) {
                        digest(cutX.toDouble(), band) { cut ->
                            undoDepth { d1 ->
                                val l2 = activeLines().filter { it.address.recordId == rec.id || it.address.recordId.startsWith(rec.id + "~") }
                                val l3 = ids.getOrNull(2)?.let { record(it) }
                                val second = l2.mapNotNull { record(it.address) }.firstOrNull { it.id != rec.id }
                                val ordered = second != null && l3 != null && second.seq < l3.seq && second.seq == (record(target)?.seq ?: -1L) + 1L
                                canvas.undo()
                                waitFor(300, 10_000, { activeLines().size == linesBefore }) {
                                    digest(cutX.toDouble(), band) { undone ->
                                        canvas.redo()
                                        waitFor(300, 10_000, { activeLines().size == linesBefore + 1 }) {
                                            digest(cutX.toDouble(), band) { redone ->
                                                // The pieces are redrawn as lines of their own (their dabs start again at the cut, as
                                                // the trim eraser's do), so L2's own tile row may differ slightly along it; said, not
                                                // judged. Every tile off L2's row, away from the cut, must be the very same.
                                                val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
                                                val rows = kotlin.math.floor((ys.min() - band) / size).toInt()..kotlin.math.floor((ys.max() + band) / size).toInt()
                                                fun offRow(k: String) = k.substringAfterLast(", ").substringBefore(')').substringAfter('_').toIntOrNull()?.let { it !in rows } ?: true
                                                val awayEqual = cut != null && before.away.filterKeys(::offRow) == cut.away.filterKeys(::offRow)
                                                val undoExact = undone != null && undone.all == before.all
                                                val redoExact = redone != null && cut != null && redone.all == cut.all
                                                report("partCut", l2.size == 2 && d1 == d0 + 1 && ordered && awayEqual && undoExact && redoExact,
                                                    JSONObject().put("pieces", l2.size).put("undoSteps", d1 - d0).put("underL3", ordered)
                                                        .put("awayFromTheCutUnchanged", awayEqual).put("undoExact", undoExact).put("redoExact", redoExact)
                                                        .put("notes", notes.joinToString(" | "))
                                                        .put("alongL2Row", if (cut != null) awayDiff(before, cut) else JSONObject()))
                                                next()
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
        // DRG-d (JB-5.20e D24): the Slice eraser, picked as a person picks it (the strip's Eraser, Eraser again for the erasers,
        // the Slice row), then one pen stroke down across L1 only: L1 becomes two lines (nothing goes), as ONE undo step, and
        // one Undo makes it one line again, exactly the record it was.
        step("sliceEraser") { next ->
            val strip = g.find<ToolStripView>().singleOrNull()
            val eraser = strip?.let { g.labelled("Eraser —", it) }
            val l1 = ids.getOrNull(0)
            val original = l1?.let { record(it) }
            if (eraser == null || l1 == null || original == null) { report("sliceEraser", false, JSONObject().put("why", "no strip Eraser or no L1")); next(); return@step }
            fun rowOf(): View? = g.find<cc.joycreator.joybrush.android.chrome.BrushDrawerView>().singleOrNull()?.let { d ->
                g.all(d).singleOrNull { it.isShown && it.contentDescription?.toString()?.startsWith("Slice. ") == true }
            }
            fun brushBack() { val brush = g.labelled("Brush —", strip); if (brush != null) g.tapView(brush) { next() } else next() }
            fun slice() {
                val before = all()
                undoDepth { d0 ->
                    val x = 0.70f * w
                    g.stroke(listOf(SelectGestures.P(x, 0.26f * h), SelectGestures.P(x + 2f, 0.30f * h), SelectGestures.P(x, 0.34f * h)),
                        400, pen = true, settleMs = 900) {
                        waitFor(300, 5000, { all().size == before.size + 1 }) {
                            undoDepth { d1 ->
                                val pieces = activeLines().mapNotNull { record(it.address) }.filter { it.id == original.id || it.id.startsWith(original.id + "~") }
                                // The pieces meet at one reading, made at the cut when no reading was near it; every other is as drawn.
                                val a = pieces.firstOrNull { it.id == original.id }?.samples.orEmpty()
                                val b = pieces.firstOrNull { it.id != original.id }?.samples.orEmpty()
                                val kept = a.size > 1 && b.size > 1 && a.last() == b.first() &&
                                    (a + b.drop(1) == original.samples || a.dropLast(1) + b.drop(1) == original.samples)
                                val ok = pieces.size == 2 && kept && d1 == d0 + 1 && (before - all()).isEmpty()
                                report("sliceEraser", ok, JSONObject().put("pieces", pieces.size).put("everySampleKept", kept)
                                    .put("readings", "${original.samples.size} to ${a.size} + ${b.size}").put("meet", a.lastOrNull() == b.firstOrNull())
                                    .put("steps", d1 - d0).put("lines", all().size).put("linesBefore", before.size))
                                canvas.undo()
                                waitFor(600, 4000, { all() == before }) {
                                    report("sliceEraserUndo", all() == before && record(l1) == original,
                                        JSONObject().put("lines", all().size).put("sameRecord", record(l1) == original))
                                    brushBack()
                                }
                            }
                        }
                    }
                }
            }
            g.tapView(eraser) {
                val row = rowOf()
                if (row != null) g.tapView(row, settleMs = 700) { slice() }
                else g.tapView(eraser, settleMs = 700) {
                    val r = rowOf()
                    if (r == null) { report("sliceEraser", false, JSONObject().put("why", "no Slice row in the erasers")); brushBack() }
                    else g.tapView(r, settleMs = 700) { slice() }
                }
            }
        }
        // DRG-d (JB-5.20e K25): Smudge drops what it touches. A short smudge stroke across L1 a quarter of the way along, square to it where it
        // is now (the steps before moved and turned it; emulator run 50185086389 smudged its end): L1 is cut at the smudge's
        // edges, the touched piece becomes paint and both ends stay lines (one line more than before), as ONE undo step; one
        // Undo gives back L1 whole, exactly the record it was.
        step("smudgeTakesLine") { next ->
            val smudge = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.smudge" }
            val ink = canvas.preset
            val l1 = ids.getOrNull(0)
            val original = l1?.let { record(it) }
            if (smudge == null || l1 == null || original == null) { report("smudgeTakesLine", false, JSONObject().put("why", "no Smudge or no L1")); next(); return@step }
            canvas.preset = smudge
            val before = all()
            val baked0 = canvas.linesBakedBySmudge
            val geo = line(l1)?.geometry
            if (geo == null || geo.xs.size < 3) { canvas.preset = ink; report("smudgeTakesLine", false, JSONObject().put("why", "no L1 geometry")); next(); return@step }
            // A quarter of the way along, clear of L3, which crosses L1's middle (emulator run 50187849074 took both).
            val k = geo.xs.size / 4
            val v = tool!!.viewTransform
            val (mx, my) = v.docToScreen(geo.xs[k].toFloat(), geo.ys[k].toFloat())
            val (ax, ay) = v.docToScreen(geo.xs[k - 1].toFloat(), geo.ys[k - 1].toFloat())
            val (bx, by) = v.docToScreen(geo.xs[k + 1].toFloat(), geo.ys[k + 1].toFloat())
            val len = kotlin.math.hypot(bx - ax, by - ay).takeIf { it > 0f } ?: 1f
            val nx = -(by - ay) / len; val ny = (bx - ax) / len
            val reach = 0.04f * h
            undoDepth { d0 ->
                g.stroke(listOf(SelectGestures.P(mx - nx * reach, my - ny * reach), SelectGestures.P(mx + 1f, my + 1f),
                    SelectGestures.P(mx + nx * reach, my + ny * reach)), 500, pen = true, settleMs = 900) {
                    waitFor(300, 8000, { all().size == before.size + 1 }) {
                        undoDepth { d1 ->
                            val pieces = activeLines().mapNotNull { record(it.address) }.filter { it.id == original.id || it.id.startsWith(original.id + "~") }
                            // Two ends kept, the touched middle gone into paint: the ends hold at most the line's samples (each shares
                            // one with the baked piece; on the emulator's sparse samples the baked piece may hold just those two).
                            val ends = pieces.size == 2 && pieces.any { it.id == original.id } &&
                                pieces.sumOf { it.samples.size } <= original.samples.size && all().size == before.size + 1
                            val baked = canvas.linesBakedBySmudge - baked0
                            val ok = ends && baked == 1 && d1 == d0 + 1
                            report("smudgeTakesLine", ok, JSONObject().put("pieces", pieces.size).put("endsBesideTheSmudge", ends)
                                .put("sectionsBaked", baked).put("steps", d1 - d0).put("lines", all().size).put("linesBefore", before.size))
                            shot("20_smudge_takes_line")
                            canvas.undo()
                            waitFor(600, 4000, { all() == before }) {
                                undoDepth { d2 ->
                                    report("smudgeTakesLineUndo", all() == before && record(l1) == original && d2 == d0,
                                        JSONObject().put("lines", all().size).put("sameRecord", record(l1) == original).put("backToDepth", d2 == d0))
                                    canvas.preset = ink
                                    next()
                                }
                            }
                        }
                    }
                }
            }
        }
        step("end") { next ->
            emit(JSONObject().put("selectBench", "summary").put("passed", passed).put("failed", failed))
            canvas.editableLines = editableBefore
            next()
        }
        ui.postDelayed({ run() }, 1500)
    }

    // ── steps ──

    private fun record(id: LineAddress) = canvas.lineSnapshot.planes[
        cc.joycreator.joybrush.androidkit.lines.LinePlane(id.layerId, id.celId)]?.firstOrNull { it.id == id.recordId }

    private fun moreAction(name: String, label: String, failed: () -> Unit, done: () -> Unit) {
        val more = g.labelled("More actions for the selected lines")
        if (more == null) { report(name, false, JSONObject().put("why", "More action unavailable")); failed(); return }
        g.tapView(more) { tapAction(name, label, failed, done) }
    }

    private fun settingsAction(name: String, label: String, failed: () -> Unit, done: () -> Unit) {
        val select = g.labelled("Select —")
        if (select == null || tool?.selectToolInHand != true) {
            report(name, false, JSONObject().put("why", "Select settings unavailable")); failed(); return
        }
        g.tapView(select) { tapAction(name, label, failed, done) }
    }

    private fun tapAction(name: String, label: String, failed: () -> Unit, done: () -> Unit) {
        val action = g.labelled(label)
        if (action == null) { report(name, false, JSONObject().put("why", "No shown action: $label")); failed(); return }
        g.tapView(action, settleMs = 900, done = done)
    }

    private fun step(name: String, body: (() -> Unit) -> Unit) { steps.addLast(name to body) }

    private fun run() {
        if (!active) return
        val (name, body) = steps.removeFirstOrNull() ?: run { done(); return }
        if (ids.size < 5 && name !in setOf("setup", "draw", "end")) {
            report(name, false, JSONObject().put("why", "the five lines were not drawn as editable lines")); ui.post { run() }; return
        }
        try { body { ui.post { run() } } } catch (e: Exception) {
            report(name, false, JSONObject().put("threw", "${e.javaClass.simpleName}: ${e.message}")); ui.post { run() }
        }
    }

    /** Select L4 again if needed, tap the row's button labelled [label], check the line set before → after, then Undo. */
    private fun rowAction(name: String, label: String, ok: (Set<LineAddress>, Set<LineAddress>) -> Boolean) = step(name) { next ->
        val (x, y) = screenMid(3)
        val pick = { then: () -> Unit -> if (lines() == setOf(ids[3])) then() else g.tap(x, y, pen = true, settleMs = 600) { then() } }
        pick picked@{
            val row = g.find<SelectRowView>().firstOrNull()
            val b = row?.let { g.labelled(label, it) }
            if (b == null) { report(name, false, JSONObject().put("why", "no row button '$label'")); next(); return@picked }
            val before = all()
            undoDepth { d0 ->
                g.tapView(b, settleMs = 700) {
                    val after = all()
                    undoDepth { d1 ->
                        report(name, ok(before, after) && d1 == d0 + 1, JSONObject().put("before", before.size).put("after", after.size).put("steps", d1 - d0))
                        canvas.undo()
                        ui.postDelayed({ next() }, 600)
                    }
                }
            }
        }
    }

    private fun report(step: String, pass: Boolean, detail: JSONObject) {
        if (pass) passed++ else failed++
        emit(detail.put("selectBench", step).put("pass", pass))
    }

    private fun emit(row: JSONObject) { if (active) Log.i(TAG, row.put("runId", runId).put("event", event++).toString()) }
    private fun shot(name: String) {
        if (!active || noShots) return
        val gate = shotGate ?: SelectBenchShotGate(canvas.context.cacheDir, runId, ui).also { shotGate = it }
        if (!gate.expect(event)) { screenshotFailed("invalid or stale screenshot expectation"); return }
        // Queue behind current GL metadata work, then two UI vsyncs before advertising the stable held state.
        // Final visual review still verifies that the presented GL surface matches the expected state.
        canvas.benchState(readPixels = false) { _, _ ->
            if (active) canvas.rootView.postOnAnimation {
                if (active) canvas.rootView.postOnAnimation {
                    if (active) emit(JSONObject().put("selectBenchShot", "$name.png").put("shotProtocol", 1))
                }
            }
        }
    }
    private fun done() {
        if (!active) return
        // Emit terminal evidence only after local cleanup succeeds, and before Activity.finish triggers teardown.
        val terminal = JSONObject().put("selectBenchDone", true).put("runId", runId).put("event", event++)
        cleanup()
        Log.i(TAG, terminal.toString())
        finished()
    }
    private fun hold(next: () -> Unit) {
        if (!active) return
        if (noShots) { next(); return }
        val gate = shotGate ?: run { screenshotFailed("no screenshot expectation"); return }
        gate.await(onReady = { if (active) next() }, onTimeout = { screenshotFailed("screenshot ACK timed out or could not be consumed") })
    }

    private fun screenshotFailed(why: String) {
        if (!active) return
        report("screenshotAck", false, JSONObject().put("why", why))
        steps.clear()
        done() // Resolved cleanup, but missing/failed reports make host validation fail.
    }

    /** Wait at least [minMs], then until [cond] holds or [maxMs] has passed in all, then run [then]. */
    /** What the drawing holds ([all]: every tile, look, slab and line, by name) and its pictures with the band [half] doc px
     * either side of x [cutX] blanked ([away]), for partCut. */
    private class Digest(val all: Map<String, Long>, val away: Map<String, Long>, val awayBytes: Map<String, ByteArray>)

    /** Where [a] and [b] differ away from the cut: each picture's name, pixels that differ, the largest channel step. */
    private fun awayDiff(a: Digest, b: Digest): JSONObject {
        val out = JSONObject()
        for (k in (a.away.keys + b.away.keys).toSortedSet()) {
            if (a.away[k] == b.away[k]) continue
            val x = a.awayBytes[k]; val y = b.awayBytes[k]
            if (x == null || y == null) { out.put(k, "only " + (if (x == null) "after" else "before")); continue }
            var n = 0; var most = 0
            for (i in x.indices step 4) {
                var d = 0
                for (j in 0 until 4) d = maxOf(d, kotlin.math.abs((x[i + j].toInt() and 0xFF) - (y[i + j].toInt() and 0xFF)))
                if (d > 0) { n++; most = maxOf(most, d) }
            }
            out.put(k, "$n px, up to $most")
        }
        return out
    }

    private fun digest(cutX: Double, half: Double, then: (Digest?) -> Unit) {
        canvas.snapshot({ c ->
            if (!active) return@snapshot
            fun crc(b: ByteArray) = java.util.zip.CRC32().also { it.update(b) }.value
            val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
            val all = HashMap<String, Long>(); val away = HashMap<String, Long>(); val awayBytes = HashMap<String, ByteArray>()
            fun picture(kind: String, key: Any, name: String, bytes: ByteArray) {
                all[kind + "|" + key] = crc(bytes)
                val tx = name.substringBefore('_').toIntOrNull() ?: return
                val x0 = tx * size
                val copy = bytes.copyOf()
                for (y in 0 until size) for (x in 0 until size) {
                    if (kotlin.math.abs(x0 + x + 0.5 - cutX) <= half) { val i = (y * size + x) * 4; copy[i] = 0; copy[i + 1] = 0; copy[i + 2] = 0; copy[i + 3] = 0 }
                }
                away[kind + "|" + key] = crc(copy); awayBytes[kind + "|" + key] = copy
            }
            for ((k, b) in c.tiles) picture("tile", k, k.third, b)
            for ((k, b) in c.looks) picture("look", k, k.third, b)
            for ((k, b) in c.slabs) all["slab|" + k] = crc(b)
            for ((k, l) in c.strokes) all["lines|" + k] = crc(cc.joycreator.joybrush.core.stroke.StrokeCodec.encodeAll(l))
            then(Digest(all, away, awayBytes))
        }, { then(null) }, keepWet = true)
    }

    private fun waitFor(minMs: Long, maxMs: Long, cond: () -> Boolean, then: () -> Unit) {
        val started = android.os.SystemClock.uptimeMillis()
        fun poll() {
            if (!active) return
            if (cond() || android.os.SystemClock.uptimeMillis() - started >= maxMs) { then(); return }
            ui.postDelayed({ poll() }, 150L)
        }
        ui.postDelayed({ poll() }, minMs)
    }

    private fun undoDepth(then: (Int) -> Unit) = canvas.benchState(readPixels = false) { s, _ -> if (active) then(s?.undoDepth ?: -1) }

    // ── the drawing ──

    private fun lines(): Set<LineAddress> = (tool?.selection as? SelectionState.Lines)?.ids.orEmpty()
    private fun all(): Set<LineAddress> = activeLines().map { it.address }.toSet()
    private fun line(id: LineAddress) = activeLines().firstOrNull { it.address == id }

    /** Each line's mean point, document px. */
    private fun centres(): Map<LineAddress, Pair<Float, Float>> = activeLines().associate { l ->
        l.address to (l.geometry.xs.average().toFloat() to l.geometry.ys.average().toFloat()) }

    private fun sel(before: Map<LineAddress, Pair<Float, Float>>, after: Map<LineAddress, Pair<Float, Float>>) =
        lines().mapNotNull { id -> before[id]?.let { b -> after[id]?.let { a -> b to a } } }

    private fun angle(id: LineAddress): Float {
        val g = line(id)?.geometry ?: return 0f
        return Math.toDegrees(atan2(g.ys.last() - g.ys.first(), g.xs.last() - g.xs.first())).toFloat()
    }

    private fun length(id: LineAddress): Float {
        val g = line(id)?.geometry ?: return 0f
        return hypot(g.xs.last() - g.xs.first(), g.ys.last() - g.ys.first()).toFloat()
    }

    private fun norm(d: Float): Float { var a = d; while (a > 180f) a -= 360f; while (a < -180f) a += 360f; return a }

    // ── screen ↔ document ──

    private fun pts(x0: Float, y0: Float, x1: Float, y1: Float) =
        listOf(SelectGestures.P(x0 * w, y0 * h), SelectGestures.P((x0 + x1) / 2 * w, (y0 + y1) / 2 * h + 2f), SelectGestures.P(x1 * w, y1 * h))

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) =
        List(41) { i -> val t = 2 * Math.PI * i / 40; SelectGestures.P(cx + rx * kotlin.math.cos(t).toFloat(), cy + ry * kotlin.math.sin(t).toFloat()) }

    private fun screen(x: Float, y: Float) = x to y

    /** The middle sample of line [i] (L1 = 0), canvas px. */
    private fun screenMid(i: Int): Pair<Float, Float> {
        val g = ids.getOrNull(i)?.let { line(it) }?.geometry ?: return (0.5f * w) to (0.5f * h)
        val k = g.xs.size / 2
        return tool!!.viewTransform.docToScreen(g.xs[k].toFloat(), g.ys[k].toFloat())
    }

    private fun screenCentreOfSelection(): Pair<Float, Float>? {
        val q = tool?.boxDoc ?: return null
        val v = tool!!.viewTransform
        val (x, y) = v.docToScreen((q[0] + q[2] + q[4] + q[6]) / 4f, (q[1] + q[3] + q[5] + q[7]) / 4f)
        return x to y
    }

    private fun docDelta(dx: Float, dy: Float): Pair<Float, Float> {
        val v = tool!!.viewTransform
        val (ax, ay) = v.screenToDoc(0f, 0f); val (bx, by) = v.screenToDoc(dx, dy)
        return (bx - ax) to (by - ay)
    }

    /** A point in [v]'s px, in the canvas's px. */
    private fun fromView(v: View, x: Float, y: Float): Pair<Float, Float> {
        val a = IntArray(2); v.getLocationInWindow(a); val c = IntArray(2); canvas.getLocationInWindow(c)
        return (x + a[0] - c[0]) to (y + a[1] - c[1])
    }

    /** The row or bar covers none of Joy Brush's own controls (strip, top bar, layer column, round button). */
    private fun clearOfChrome(v: View?): Boolean {
        if (v == null) return false
        val root = canvas.rootView as? android.view.ViewGroup ?: return true
        val mine = g.all(v).toSet() + g.find<SelectRowView>() + g.find<SelectBarView>() + g.find<SelectCountView>() +
            g.find<TransformOverlayView>() + canvas
        val a = IntArray(2).also { v.getLocationInWindow(it) }; val o = IntArray(2).also { root.getLocationInWindow(it) }
        val r = android.graphics.RectF((a[0] - o[0]).toFloat(), (a[1] - o[1]).toFloat(), (a[0] - o[0] + v.width).toFloat(), (a[1] - o[1] + v.height).toFloat())
        val chrome = cc.joycreator.joybrush.android.select.SelectPlacement.chromeRects(root, mine, 12f * canvas.resources.displayMetrics.density)
        return chrome.none { android.graphics.RectF.intersects(it, r) }
    }

    /** K1: the actions row sits ABOVE the selection. */
    private fun rowAbove(row: View): Boolean {
        val (_, cy) = screenCentreOfSelection() ?: return false
        val (_, ry) = fromView(row, 0f, row.height.toFloat())
        return ry <= cy
    }

    companion object {
        const val TAG = BenchRunner.TAG
    }
}
