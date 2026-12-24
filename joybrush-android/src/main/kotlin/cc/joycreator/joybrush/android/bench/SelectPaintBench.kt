package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionState
import org.json.JSONObject

/**
 * Select G9 on the phone (owner report 12-04: "I drew, selected, and could not move or copy"). Paint, not lines: a fresh
 * drawing, a blob drawn with Ink set to make PIXELS (editable lines off), then the Select tool on the strip, a pen lasso
 * round it, and every paint action a person reaches: drag (ONE step, the paint leaves its place and arrives), the row's
 * Duplicate, Flip, More > Copy then Paste paint, Delete, and Undo (the paint comes back, the selection ends). Then the
 * same drag with a realistic pencil when the library has one. Each step reads the layer's pixels and the undo depth, and
 * logs one `{"selectPaintBench":…,"pass":…}` line under [TAG]; the summary line closes the run. Never saves.
 *
 * Synthetic stylus events through [SelectGestures], so no real pressure or tilt (the real pen stays the owner's check).
 */
class SelectPaintBench(private val canvas: JbCanvasView, private val runId: String, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val g = SelectGestures(canvas)
    private val tool get() = cc.joycreator.joybrush.androidkit.tools.TapFillTool.selectBehind(canvas.tool) as? SelectTool
    private val editableBefore = canvas.editableLines
    private val presetBefore = canvas.preset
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
            refusedBefore?.let { canvas.onRefused = it }
        }
    }

    // Where the blob is drawn and where the drag takes it (fractions of the canvas).
    private val blob = 0.35f to 0.40f
    private val dragDy = 0.15f

    fun start() {
        if (!active) return
        step("setup") { next ->
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                val ink = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }
                if (ink != null) canvas.preset = ink
                canvas.editableLines = false
                canvas.colorArgb = 0xFF2050C0.toInt()
                report("setup", ink != null && !canvas.editableLines, JSONObject().put("brushId", ink?.id).put("makesLines", canvas.editableLines))
                next()
            }
        }
        step("drawPaint") { next -> drawBlob(blob.first, blob.second) { alpha -> report("drawPaint", alpha > 0, JSONObject().put("alphaAtBlob", alpha)); next() } }
        step("chooseSelect") { next ->
            val b = g.labelled("Select —")
            if (b == null) { report("chooseSelect", false, JSONObject().put("why", "no strip button labelled Select")); next(); return@step }
            g.tapView(b) { report("chooseSelect", tool?.selectToolInHand == true, JSONObject()); next() }
        }
        step("lassoPaint") { next -> lassoBlob(blob.first, blob.second) { ok, d -> report("lassoPaint", ok, d); next() } }
        step("dragPaint") { next -> dragAndCheck("dragPaint", blob.first, blob.second, next) }
        step("duplicatePaint") { next ->
            // The paint is where the drag's box took it (paintAt); the copy goes where the box goes now.
            val at = paintAt ?: (blob.first * w to (blob.second + dragDy) * h)
            val c0 = screenCentreOfSelection()
            undoDepth { d0 ->
                val dup = g.labelled("Duplicate")
                if (dup == null) { report("duplicatePaint", false, JSONObject().put("why", "no Duplicate on the row")); next(); return@undoDepth }
                g.tapView(dup, settleMs = 900) {
                    waitFor(400, 4000, { false }) {
                        undoDepth { d1 ->
                            alphaPx(at.first, at.second) { original ->
                                val c1 = screenCentreOfSelection()
                                val o = 16f * canvas.resources.displayMetrics.density
                                val (ox, oy) = if (c0 != null && c1 != null) (c1.first - c0.first) to (c1.second - c0.second) else o to o
                                alphaPx(at.first + ox, at.second + oy) { copy ->
                                    val ok = d1 == d0 + 1 && original > 0 && copy > 0 && tool?.selection is SelectionState.Pixels
                                    report("duplicatePaint", ok, JSONObject().put("steps", d1 - d0).put("originalStays", original).put("copyAlpha", copy)
                                        .put("selectionIsPaint", tool?.selection is SelectionState.Pixels))
                                    next()
                                }
                            }
                        }
                    }
                }
            }
        }
        step("flipPaint") { next ->
            undoDepth { d0 ->
                val flip = g.labelled("Flip horizontal")
                if (flip == null) { report("flipPaint", false, JSONObject().put("why", "no Flip on the row")); next(); return@undoDepth }
                g.tapView(flip, settleMs = 900) {
                    waitFor(400, 4000, { false }) { undoDepth { d1 -> report("flipPaint", d1 == d0 + 1, JSONObject().put("steps", d1 - d0)); next() } }
                }
            }
        }
        step("copyPastePaint") { next ->
            undoDepth { d0 ->
                canvas.benchState(readPixels = true) { s, _ -> beforePaste = s?.planes?.get("visible") }
                more("Copy") { copied ->
                    if (!copied) { report("copyPastePaint", false, JSONObject().put("why", "no Copy under More")); next(); return@more }
                    waitFor(500, 3000, { cc.joycreator.joybrush.android.select.PaintClipboard.hasPaint }) {
                        undoDepth { dCopy ->
                            more("Paste paint") { pasted ->
                                waitFor(600, 4000, { false }) {
                                    undoDepth { d1 ->
                                        val ok = pasted && dCopy == d0 && d1 == d0 + 1 && tool?.selection is SelectionState.Pixels
                                        report("copyPastePaint", ok, JSONObject().put("clipboard", cc.joycreator.joybrush.android.select.PaintClipboard.hasPaint)
                                            .put("copySteps", dCopy - d0).put("pasteSteps", d1 - dCopy))
                                        next()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // What was just pasted lies over the paint it was copied from: Delete takes the pasted paint and leaves every pixel of
        // the rest, and Undo gives the same paint back.
        step("deletePaint") { next ->
            val centre = selectionCentreFraction()
            canvas.benchState(readPixels = true) { s, _ -> beforeDelete = s?.planes?.get("visible") }
            undoDepth { d0 ->
                val del = g.labelled("Delete")
                if (del == null || centre == null) { report("deletePaint", false, JSONObject().put("why", "no Delete or no selection")); next(); return@undoDepth }
                g.tapView(del, settleMs = 900) {
                    waitFor(400, 4000, { false }) {
                        undoDepth { d1 ->
                            canvas.benchState(readPixels = true) { s, _ ->
                                val after = s?.planes?.get("visible")
                                val gone = differ(beforeDelete, after); val left = differ(beforePaste, after)
                                report("deletePaint", d1 == d0 + 1 && gone > 0 && left == 0 && tool?.selection == null,
                                    JSONObject().put("steps", d1 - d0).put("pixelsTaken", gone).put("pixelsUnlikeBeforeThePaste", left).put("ended", tool?.selection == null))
                                deleted = centre
                                next()
                            }
                        }
                    }
                }
            }
        }
        step("undoBringsPaintBack") { next ->
            val at = deleted
            canvas.undo()
            waitFor(700, 4000, { false }) {
                if (at == null) { report("undoBringsPaintBack", false, JSONObject().put("why", "delete did not run")); next(); return@waitFor }
                canvas.benchState(readPixels = true) { s, _ ->
                    val off = differ(beforeDelete, s?.planes?.get("visible"))
                    report("undoBringsPaintBack", off == 0 && tool?.selection == null, JSONObject().put("pixelsUnlikeBeforeDelete", off)); next()
                }
            }
        }
        // Realistic pencil (media engine): moved paint keeps its look and is dry from then on.
        step("pencilDrag") { next ->
            val pencil = BrushLibrary.builtIn().firstOrNull { it.engine == "media" && it.blend != "erase" && it.name.contains("pencil", true) }
                ?: BrushLibrary.builtIn().firstOrNull { it.engine == "media" && it.blend != "erase" }
            if (pencil == null) { report("pencilDrag", true, JSONObject().put("skipped", "no realistic brush in this library")); next(); return@step }
            // A brush stroke with the brush in hand: take a brush slot first by the strip's Brush button, then the pencil.
            tool?.end()
            val strip = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
            val brushButton = strip?.let { g.labelled("Brush —", it) }
            val afterBrush = {
                canvas.preset = pencil
                drawBlob(0.70f, 0.40f) { a0 ->
                    val sel = g.labelled("Select —")
                    if (sel == null) { report("pencilDrag", false, JSONObject().put("why", "no Select button")); next() }
                    else g.tapView(sel) {
                        lassoBlob(0.70f, 0.40f) { ok, d ->
                            if (!ok) { report("pencilDrag", false, d.put("pencil", pencil.id).put("alphaDrawn", a0)); next() }
                            else dragAndCheck("pencilDrag", 0.70f, 0.40f, next, JSONObject().put("pencil", pencil.id))
                        }
                    }
                }
            }
            if (brushButton != null) g.tapView(brushButton) { afterBrush() } else afterBrush()
        }
        // SEL-h: Box select (Select settings "A drag selects with: Box") picks the same paint up, and it moves as ONE step.
        step("boxPaint") { next ->
            val at = paintAt
            val t = tool
            if (at == null || t == null) { report("boxPaint", false, JSONObject().put("why", "no paint left to box")); next(); return@step }
            t.end()
            val before = t.shape
            t.shape = cc.joycreator.joybrush.core.select.SelectShape.BOX
            val done = { t.shape = before; next() }
            val corner = SelectGestures.P(at.first - 0.14f * w, at.second - 0.07f * h)
            val far = SelectGestures.P(at.first + 0.14f * w, at.second + 0.07f * h)
            g.stroke(listOf(corner, far), 600, pen = true, settleMs = 900) {
                waitFor(300, 4000, { tool?.canTransform == true }) {
                    val s = tool?.selection
                    if (s !is SelectionState.Pixels || tool?.canTransform != true) {
                        report("boxPaint", false, JSONObject().put("selection", s?.javaClass?.simpleName ?: "none")); done()
                    } else dragAndCheck("boxPaint", at.first / w, at.second / h, done, JSONObject().put("shape", "box"))
                }
            }
        }
        // SEL-c (H4): a box round a blob, then a brush in the hand. A stroke landing inside the selection paints only inside
        // it; one landing outside paints as usual; realistic paint landing inside is refused in words; and the selection is
        // still there and still moves its paint (it picked the paint up again after each stroke).
        step("clipPaint") { next ->
            val t = tool
            val ink = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }
            if (t == null || ink == null) { report("clipPaint", false, JSONObject().put("why", "no Select tool or no Ink")); next(); return@step }
            t.end()
            refusedBefore = canvas.onRefused
            val heard = refusedBefore
            canvas.onRefused = { why -> clipRefusals += why; heard?.invoke(why) }
            // A brush in the hand first (Select is still there after the box step: its strokes would select, not paint).
            val strip0 = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
            val brush0 = strip0?.let { g.labelled("Brush —", it) }
            val selectBack = g.labelled("Select —")
            if (brush0 == null || selectBack == null) { report("clipPaint", false, JSONObject().put("why", "no Brush or Select button")); next(); return@step }
            g.tapView(brush0) {
            canvas.preset = ink; canvas.editableLines = false
            drawBlob(0.30f, 0.75f) { a0 -> g.tapView(selectBack) {
                val before = t.shape
                t.shape = cc.joycreator.joybrush.core.select.SelectShape.BOX
                g.stroke(listOf(SelectGestures.P(0.20f * w, 0.70f * h), SelectGestures.P(0.40f * w, 0.80f * h)), 600, pen = true, settleMs = 900) {
                    t.shape = before
                    waitFor(300, 4000, { tool?.canTransform == true }) {
                        diag("afterBox")
                        if (tool?.selection !is SelectionState.Pixels) {
                            report("clipPaint", false, JSONObject().put("why", "no paint selection").put("alphaBlob", a0)); next(); return@waitFor
                        }
                        val strip = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
                        val brushButton = strip?.let { g.labelled("Brush —", it) }
                        val painting = {
                            canvas.preset = ink; canvas.editableLines = false
                            // Inside to outside along y = 0.76: the part past x = 0.40 must stay empty.
                            g.stroke(listOf(SelectGestures.P(0.25f * w, 0.76f * h), SelectGestures.P(0.42f * w, 0.76f * h),
                                SelectGestures.P(0.60f * w, 0.76f * h)), 500, pen = true, settleMs = 900) {
                                waitFor(500, 3000, { false }) {
                                    alpha(0.38f, 0.76f) { inside -> alpha(0.52f, 0.76f) { outside ->
                                    diag("afterInsideStroke")
                                    // Outside to inside along y = 0.79 (inside the box's bottom edge): a free stroke paints both.
                                    g.stroke(listOf(SelectGestures.P(0.60f * w, 0.79f * h), SelectGestures.P(0.32f * w, 0.79f * h)), 500, pen = true, settleMs = 900) {
                                        waitFor(500, 3000, { false }) {
                                            alpha(0.52f, 0.79f) { freeOut -> alpha(0.33f, 0.79f) { freeIn ->
                                            diag("afterFreeStroke")
                                            val stays = tool?.selection is SelectionState.Pixels && tool?.canTransform == true
                                            val pencil = BrushLibrary.builtIn().firstOrNull { it.engine == "media" && it.blend != "erase" }
                                            val finish = { refusedOk: Boolean, pencilAlpha: Int ->
                                                canvas.preset = ink
                                                val ok = inside > 0 && outside == 0 && freeOut > 0 && freeIn > 0 && stays && refusedOk
                                                val d = JSONObject().put("alphaInside", inside).put("alphaPastTheEdge", outside)
                                                    .put("freeStrokeOutside", freeOut).put("freeStrokeInside", freeIn)
                                                    .put("selectionStays", stays).put("pencil", pencil?.id).put("pencilPaintedInside", pencilAlpha == 1)
                                                val sel = g.labelled("Select —")
                                                if (!ok || sel == null) { report("clipPaint", false, d.put("selectButton", sel != null)); next() }
                                                // Select back in the hand (with a brush, a pen in the box paints, D12); the selection still
                                                // moves the paint inside it as one step (no "The drawing changed").
                                                else g.tapView(sel) {
                                                    // Diagnostics (runs 114/115 moved nothing): what is there just before the drag, and
                                                    // whether the blob drawn BEFORE the selection travels with it.
                                                    waitFor(600, 600, { false }) {
                                                        diag("afterSelectTap")
                                                        alpha(0.38f, 0.76f) { strokeNow -> alpha(0.30f, 0.75f) { blobNow ->
                                                            emit(JSONObject().put("selectPaintBench", "clipPaintBeforeDrag").put("pass", true)
                                                                .put("strokeAlpha", strokeNow).put("blobAlpha", blobNow)
                                                                .put("canMove", tool?.canTransform == true).put("selection", tool?.selection?.javaClass?.simpleName)
                                                                .put("refusals", org.json.JSONArray(clipRefusals)))
                                                            waitFor(2500, 2500, { false }) {
                                                                dragAndCheck("clipPaint", 0.38f, 0.76f, {
                                                                    val at = paintAt
                                                                    if (at == null) next() else alphaPx(at.first - 0.08f * w, at.second - 0.01f * h) { blobThere ->
                                                                        alpha(0.30f, 0.75f) { blobLeft ->
                                                                            emit(JSONObject().put("selectPaintBench", "clipPaintBlob").put("pass", blobThere > 0 && blobLeft == 0)
                                                                                .put("blobWhereItWent", blobThere).put("blobWhereItWas", blobLeft)
                                                                                .put("refusals", org.json.JSONArray(clipRefusals)))
                                                                            waitFor(2500, 2500, { false }) { next() }
                                                                        }
                                                                    }
                                                                }, d)
                                                            }
                                                        } }
                                                    }
                                                }
                                            }
                                            if (pencil == null) finish(true, -1) else {
                                                canvas.preset = pencil
                                                // In the box's body, well away from its edges (run 117: a pen 22 px inside the left edge
                                                // took the edge handle and resized the selection, so the pencil never reached the canvas).
                                                // SEL-i: the pencil paints inside the box now: one step, no words, and the box as it was.
                                                val box0 = tool?.boxDoc?.copyOf()
                                                val heardBefore = clipRefusals.size
                                                undoDepth { d0 ->
                                                    g.stroke(listOf(SelectGestures.P(0.26f * w, 0.75f * h), SelectGestures.P(0.28f * w, 0.75f * h)), 400, pen = true, settleMs = 900) {
                                                        waitFor(500, 3000, { false }) { undoDepth { d1 ->
                                                            val said = clipRefusals.drop(heardBefore).any { it == cc.joycreator.joybrush.androidkit.select.PaintClipRule.MEDIA_REFUSAL }
                                                            val sameBox = box0 != null && tool?.boxDoc?.contentEquals(box0) == true
                                                            android.util.Log.i(BenchRunner.TAG, "clipPaint pencil: steps ${d1 - d0}, refused $said, same box $sameBox, now ${tool?.boxDoc?.toList()}")
                                                            finish(!said && d1 == d0 + 1 && sameBox, if (!said && d1 == d0 + 1) 1 else 0)
                                                        } }
                                                    }
                                                }
                                            }
                                            } }
                                        }
                                    }
                                    } }
                                }
                            }
                        }
                        if (brushButton != null) g.tapView(brushButton) { painting() } else painting()
                    }
                }
            } }
            }
        }
        // SEL-d (G7) "Dim the rest while selecting": with the paint selection from clipPaint still up, the screen outside it
        // fades toward the paper and the paint inside does not; ending the selection takes the fade away. Judged from two
        // screenshots by the queue script (the screen, not the layer: the dim is display only), at the points logged here.
        step("dimRest") { next ->
            val inside = paintAt
            val t = tool
            if (inside == null || t == null || t.selection !is SelectionState.Pixels) {
                report("dimRest", false, JSONObject().put("why", "no paint selection left from clipPaint")); next(); return@step
            }
            val outside = 0.52f * w to 0.79f * h    // the free stroke's part outside the box: never moved
            val paper = 0.85f * w to 0.30f * h      // bare paper, outside the selection
            // The canvas's own pixels on screen (no buttons over them): the darkest near each painted point, and the paper.
            fun look(then: (Double, Double, Double) -> Unit) {
                val pts = ArrayList<Float>()
                for (p in listOf(outside, inside)) for (dy in -4..4 step 2) for (dx in -4..4 step 2) { pts += p.first + dx; pts += p.second + dy }
                pts += paper.first; pts += paper.second
                canvas.sampleScreen(pts.toFloatArray()) { c ->
                    if (!active) return@sampleScreen
                    fun lum(argb: Int) = 0.299 * ((argb shr 16) and 0xFF) + 0.587 * ((argb shr 8) and 0xFF) + 0.114 * (argb and 0xFF)
                    then(c.take(25).minOf(::lum), c.drop(25).take(25).minOf(::lum), lum(c.last()))
                }
            }
            waitFor(1500, 1500, { false }) { look { outOn, inOn, paperOn ->
                emit(JSONObject().put("selectPaintBench", "dimPoints").put("pass", true).put("phase", "dimOn"))
                waitFor(1500, 1500, { false }) {
                    t.end()
                    waitFor(1500, 1500, { false }) { look { outOff, inOff, paperOff ->
                        emit(JSONObject().put("selectPaintBench", "dimPoints").put("pass", true).put("phase", "dimOff"))
                        val r = { v: Double -> Math.round(v * 10) / 10.0 }
                        // dimmed: the paint outside is much lighter; the paint inside and the paper are as they are
                        val ok = outOn - outOff >= 40 && kotlin.math.abs(inOn - inOff) <= 20 && kotlin.math.abs(paperOn - paperOff) <= 15
                        report("dimRest", ok, JSONObject().put("outsidePaintOn", r(outOn)).put("outsidePaintOff", r(outOff))
                            .put("insidePaintOn", r(inOn)).put("insidePaintOff", r(inOff))
                            .put("paperOn", r(paperOn)).put("paperOff", r(paperOff)).put("luminance", "0 black, 255 white"))
                        waitFor(1500, 1500, { false }) { next() }
                    } }
                }
            } }
        }
        // SEL-b: paint that an editable line crosses moves and the line stays. A blob of paint, then an editable Ink line
        // drawn across it; the lasso takes the paint (and goes over the line); the drag is ONE step: the paint leaves and
        // arrives, the line is still where it was over the old place, no copy of the line arrives with the paint, the line
        // is still a line, and Undo puts the paint back under it.
        step("paintUnderLine") { next ->
            val bx = 0.80f; val by = 0.22f; val ly = 0.19f
            val ink = BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }
            if (ink == null) { report("paintUnderLine", false, JSONObject().put("why", "no Ink")); next(); return@step }
            tool?.end()
            val strip = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
            val brushButton = strip?.let { g.labelled("Brush —", it) }
            val afterBrush = {
                canvas.preset = ink
                canvas.editableLines = false
                drawBlob(bx, by) { painted ->
                    canvas.editableLines = true
                    // Longer than the lasso (which reaches 0.12 w either side), so the loop only touches the line and
                    // picks the paint; a loop round a whole line picks the line (Run 1183 drew it 0.10 w each side).
                    g.stroke(listOf(SelectGestures.P((bx - 0.18f) * w, ly * h), SelectGestures.P(bx * w, ly * h + 1f),
                        SelectGestures.P((bx + 0.17f) * w, ly * h)), 500, pen = true, settleMs = 900) {
                        canvas.editableLines = false
                        val sel = g.labelled("Select —")
                        // Every refusal in words during this step is reported (1190: the lasso ended with no selection).
                        val heard = ArrayList<String>()
                        val prior = canvas.onRefused
                        canvas.onRefused = { why -> heard += why; prior?.invoke(why) }
                        if (sel == null) { report("paintUnderLine", false, JSONObject().put("why", "no Select button")); next() }
                        else g.tapView(sel) {
                            val linesBefore = tool?.benchActiveLines()?.size ?: -1
                            alpha(bx, ly) { lineBefore ->
                                lassoBlob(bx, by) { ok, d ->
                                    if (!ok) { report("paintUnderLine", false, d.put("painted", painted).put("lineAlpha", lineBefore)
                                        .put("refusals", org.json.JSONArray(heard))); next(); return@lassoBlob }
                                    val c = screenCentreOfSelection() ?: run { report("paintUnderLine", false, d.put("why", "no box")); next(); return@lassoBlob }
                                    undoDepth { d0 -> g.stroke(listOf(SelectGestures.P(c.first, c.second), SelectGestures.P(c.first, c.second + dragDy * h)),
                                        600, pen = true, settleMs = 900) { waitFor(500, 5000, { false }) { undoDepth { d1 ->
                                        val c1 = screenCentreOfSelection() ?: (c.first to c.second + dragDy * h)
                                        val moved = c1.second - c.second
                                        val to = bx * w + c1.first - c.first to by * h + moved
                                        alpha(bx, by) { left -> alphaPx(to.first, to.second) { arrived -> alpha(bx, ly) { lineAfter ->
                                            alphaPx((bx - 0.07f) * w, ly * h + moved) { ghost ->
                                                val linesAfter = tool?.benchActiveLines()?.size ?: -1
                                                tool?.end()
                                                canvas.undo()
                                                waitFor(700, 4000, { false }) { alpha(bx, by) { back -> alpha(bx, ly) { lineKept ->
                                                    val pass = d1 == d0 + 1 && left == 0 && arrived > 0 && lineBefore > 0 && lineAfter > 0 &&
                                                        ghost == 0 && linesAfter == linesBefore && linesBefore > 0 && back > 0 && lineKept > 0
                                                    report("paintUnderLine", pass, JSONObject().put("steps", d1 - d0).put("alphaWhereItWas", left)
                                                        .put("alphaWhereItWent", arrived).put("lineAlphaBefore", lineBefore).put("lineAlphaAfter", lineAfter)
                                                        .put("lineCopyWithPaint", ghost).put("linesBefore", linesBefore).put("linesAfter", linesAfter)
                                                        .put("undoPaintBack", back).put("undoLineKept", lineKept)
                                                        .put("refusals", org.json.JSONArray(heard)))
                                                    next()
                                                } } }
                                            }
                                        } } }
                                    } } } }
                                }
                            }
                        }
                    }
                }
            }
            if (brushButton != null) g.tapView(brushButton) { afterBrush() } else afterBrush()
        }
        // EVD-g: Bend on a paint selection: the middle dot dragged down warps the paint there as ONE step; undo puts it back.
        step("bendPaint") { next ->
            val bx = 0.50f; val by = 0.45f; val bend = 0.05f
            tool?.end()
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                val strip = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
                val brushButton = strip?.let { g.labelled("Brush —", it) }
                val afterBrush = {
                    // after the strip's Brush tap, which brings back the brush's own lines setting (1200: the blob became lines)
                    BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }?.let { canvas.preset = it }
                    canvas.editableLines = false
                    drawBlob(bx, by) { painted ->
                        val sel = g.labelled("Select —")
                        val heard = ArrayList<String>()
                        val prior = canvas.onRefused
                        canvas.onRefused = { why -> heard += why; prior?.invoke(why) }
                        if (sel == null) { report("bendPaint", false, JSONObject().put("why", "no Select button")); next() }
                        else g.tapView(sel) {
                            lassoBlob(bx, by) { ok, d ->
                                val box = g.find<com.fadcam.ui.faditor.transform.TransformOverlayView>().firstOrNull()
                                val c = screenCentreOfSelection()
                                if (!ok || box == null || c == null || tool?.canBend != true) {
                                    report("bendPaint", false, d.put("painted", painted).put("box", box != null).put("canBend", tool?.canBend == true)
                                        .put("refusals", org.json.JSONArray(heard))); next(); return@lassoBlob
                                }
                                box.setBendVisible(true)
                                columnAlphas(c.first, c.second) { colBefore -> undoDepth { d0 ->
                                    // the net's middle dot sits at the box centre
                                    g.stroke(listOf(SelectGestures.P(c.first, c.second), SelectGestures.P(c.first, c.second + bend * h)),
                                        600, pen = true, settleMs = 900) { waitFor(500, 5000, { false }) { undoDepth { d1 ->
                                        box.setBendVisible(false)
                                        columnAlphas(c.first, c.second) { colAfter ->
                                            val bentStill = tool?.selection is SelectionState.Pixels && tool?.canTransform == true
                                            val boxAfter = tool?.boxDoc?.let { q -> org.json.JSONArray(q.map { Math.round(it) }) }
                                            tool?.end()
                                            canvas.undo()
                                            waitFor(700, 4000, { false }) { columnAlphas(c.first, c.second) { colBack ->
                                                // the blob is thin stripes, and touch slop shortens the dot's travel a little: judge the
                                                // paint down the whole column (its centre moves most of the way), not one pixel
                                                val drag = bend * h
                                                val shift = centreOf(colAfter) - centreOf(colBefore)
                                                val undone = colBack.indices.count { kotlin.math.abs(colBack[it] - colBefore[it]) > 8 }
                                                val pass = d1 == d0 + 1 && sumOf(colBefore) > 0 && shift > 0.4f * drag && shift < 1.2f * drag &&
                                                    undone == 0 && heard.isEmpty() && bentStill
                                                report("bendPaint", pass, JSONObject().put("steps", d1 - d0).put("paintCentreShiftPx", Math.round(shift))
                                                    .put("dotDragPx", Math.round(drag)).put("selectionKept", bentStill).put("rowsNotUndone", undone)
                                                    .put("paintRowsBefore", runs(colBefore)).put("paintRowsAfter", runs(colAfter))
                                                    .put("boxDocAfter", boxAfter).put("refusals", org.json.JSONArray(heard)))
                                                next()
                                            } }
                                        }
                                    } } }
                                } }
                            }
                        }
                    }
                }
                if (brushButton != null) g.tapView(brushButton) { afterBrush() } else afterBrush()
            }
        }
        // EVD-c: Adjust colour on a paint selection: More > Adjust colour, a finger drag on Hue: the paint's colour turns as
        // ONE step (its alpha kept); undo brings the old colour back. GOTO-b: the same through Temperature: the blue paint
        // turns warmer (more red, less blue) as ONE step, and undo brings it back.
        adjustStep("recolourPaint", "Hue") { before, after -> (0 until 3).sumOf { kotlin.math.abs(after[it] - before[it]) } > 60 }
        adjustStep("warmPaint", "Temperature") { before, after -> (after[0] - after[2]) - (before[0] - before[2]) > 15 }   // warmer: red gains on blue
        // EVD-n: three pictures brought in at once (as the picker gives them): the last is selected WITH its box.
        // EVD-m: then a pen loop round the FIRST picture (another layer): that layer comes into the hand, its paint moves.
        step("collage") { next ->
            val bring = bringIn
            if (bring == null) { report("collageBox", false, JSONObject().put("why", "no bring-in hook")); next(); return@step }
            tool?.end()
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                val heard = ArrayList<String>()
                val prior = canvas.onRefused
                canvas.onRefused = { why -> heard += why; prior?.invoke(why) }
                val colours = listOf(0xFFE0402A.toInt(), 0xFF2A8AE0.toInt(), 0xFF3AB060.toInt())
                bring(colours.map { c -> android.graphics.Bitmap.createBitmap(800, 600, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) } })
                waitFor(1500, 6000, { tool?.canTransform == true }) {
                    val names = canvas.layers.layers.map { it.name }
                    val boxUp = tool?.selection is SelectionState.Pixels && tool?.canTransform == true && tool?.boxDoc != null
                    val lastId = canvas.layers.layers.lastOrNull { it.name == "bench 3" }?.id
                    report("collageBox", boxUp && canvas.layers.activeId == lastId && heard.isEmpty(), JSONObject()
                        .put("boxUp", boxUp).put("active", canvas.layers.activeId).put("lastLayer", lastId)
                        .put("layers", org.json.JSONArray(names)).put("refusals", org.json.JSONArray(heard)))
                    // EVD-m: the first picture, on its own layer under the hand's
                    val firstId = canvas.layers.layers.firstOrNull { it.name == "bench 1" }?.id
                    val cells = cc.joycreator.joybrush.android.picture.PicturePlacement.cells(3, benchPictureArea())
                    val c0 = cells[0]
                    tool?.end()
                    val (sx0, sy0) = tool!!.viewTransform.docToScreen(c0.x + c0.w * 0.25f, c0.y + c0.h * 0.25f)
                    val (sx1, sy1) = tool!!.viewTransform.docToScreen(c0.x + c0.w * 0.75f, c0.y + c0.h * 0.75f)
                    val loop = rectLoop(sx0, sy0, sx1, sy1)
                    heard.clear()
                    undoDepth { d0 ->
                        g.stroke(loop, 700, pen = true, settleMs = 1200) {
                            waitFor(300, 4000, { tool?.canTransform == true }) {
                                val picked = canvas.layers.activeId
                                val selected = tool?.selection is SelectionState.Pixels && tool?.canTransform == true
                                val cy = (sy0 + sy1) / 2f; val cx = (sx0 + sx1) / 2f
                                alphaPx(cx, cy) { before ->
                                    g.stroke(listOf(SelectGestures.P(cx, cy), SelectGestures.P(cx, cy + 0.04f * h)), 600, pen = true, settleMs = 900) {
                                        waitFor(500, 4000, { false }) { undoDepth { d1 ->
                                            canvas.onRefused = prior
                                            val pass = selected && picked == firstId && d1 == d0 + 1 && before > 200 && heard.isEmpty()
                                            report("otherLayerLoop", pass, JSONObject().put("picked", picked).put("firstLayer", firstId)
                                                .put("selected", selected).put("steps", d1 - d0).put("alphaInLoop", before)
                                                .put("refusals", org.json.JSONArray(heard)))
                                            next()
                                        } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // EVD-o: a 4000 x 3000 photo page (EVD-p's new cap: 192 tiles, above the old 140) with one photo brought in filling it, put down, then a
        // pen loop round the whole photo: it lifts (the old limit was 64 tiles), moves as ONE step and bends as ONE step,
        // with no refusal and no out-of-memory. The heap is logged before and after.
        step("photoMoveBend") { next ->
            val bring = bringIn
            if (bring == null) { report("photoMoveBend", false, JSONObject().put("why", "no bring-in hook")); next(); return@step }
            tool?.end()
            canvas.benchFreshDrawing(4000, 3000) {
                if (!active) return@benchFreshDrawing
                val heard = ArrayList<String>()
                val prior = canvas.onRefused
                canvas.onRefused = { why -> heard += why; prior?.invoke(why) }
                val heap0 = heapMb()
                val photo = android.graphics.Bitmap.createBitmap(4000, 3000, android.graphics.Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(photo).drawPaint(android.graphics.Paint().apply {
                    shader = android.graphics.LinearGradient(0f, 0f, 4000f, 3000f, 0xFFFF6020.toInt(), 0xFF2040FF.toInt(), android.graphics.Shader.TileMode.CLAMP)
                })
                bring(listOf(photo))
                photo.recycle()
                waitFor(1500, 8000, { tool?.canTransform == true }) {
                    val placed = tool?.canTransform == true
                    tool?.end()
                    val pw = canvas.pageWidth.toFloat(); val ph = canvas.pageHeight.toFloat()
                    // The page's corners sit at the screen's side edges (where the rail and the system's back strip are), so the
                    // loop keeps 8% in from each side: still most of the page, about 180 of its 192 tiles.
                    val (dx0, dy0) = tool!!.viewTransform.docToScreen(40f, 40f)
                    val (dx1, dy1) = tool!!.viewTransform.docToScreen(pw - 40f, ph - 40f)
                    val sx0 = maxOf(dx0, 0.08f * w); val sx1 = minOf(dx1, 0.92f * w)
                    val sy0 = maxOf(dy0, 0.12f * h); val sy1 = minOf(dy1, 0.85f * h)
                    waitFor(600, 600, { false }) {
                        g.stroke(rectLoop(sx0, sy0, sx1, sy1), 900, pen = true, settleMs = 1500) {
                            waitFor(500, 10000, { tool?.canTransform == true || heard.isNotEmpty() }) {
                                val lifted = tool?.selection is SelectionState.Pixels && tool?.canTransform == true
                                val heapLifted = heapMb()
                                val c = screenCentreOfSelection()
                                if (!lifted || c == null) {
                                    canvas.onRefused = prior
                                    report("photoMoveBend", false, JSONObject().put("placed", placed).put("lifted", lifted)
                                        .put("refusals", org.json.JSONArray(heard)).put("heapMb", org.json.JSONArray(listOf(heap0, heapLifted)))
                                        .put("selection", tool?.selection?.javaClass?.simpleName ?: "none")
                                        .put("loopPx", org.json.JSONArray(listOf(sx0.toInt(), sy0.toInt(), sx1.toInt(), sy1.toInt()))))
                                    next(); return@waitFor
                                }
                                undoDepth { d0 ->
                                    g.stroke(listOf(SelectGestures.P(c.first, c.second), SelectGestures.P(c.first, c.second + 0.03f * h)), 600, pen = true, settleMs = 1500) {
                                        waitFor(800, 10000, { false }) { undoDepth { d1 ->
                                            val box = g.find<com.fadcam.ui.faditor.transform.TransformOverlayView>().firstOrNull()
                                            val c2 = screenCentreOfSelection()
                                            if (box == null || c2 == null) {
                                                canvas.onRefused = prior
                                                report("photoMoveBend", false, JSONObject().put("moved", d1 - d0).put("why", "no box after the move")
                                                    .put("refusals", org.json.JSONArray(heard))); next(); return@undoDepth
                                            }
                                            box.setBendVisible(true)
                                            g.stroke(listOf(SelectGestures.P(c2.first, c2.second), SelectGestures.P(c2.first, c2.second + 0.03f * h)), 600, pen = true, settleMs = 2000) {
                                                waitFor(1000, 15000, { false }) { undoDepth { d2 ->
                                                    box.setBendVisible(false)
                                                    val heap2 = heapMb()
                                                    canvas.onRefused = prior
                                                    val pass = placed && d1 == d0 + 1 && d2 == d1 + 1 && heard.isEmpty() && tool?.canTransform == true
                                                    report("photoMoveBend", pass, JSONObject().put("placed", placed).put("lifted", true)
                                                        .put("moveSteps", d1 - d0).put("bendSteps", d2 - d1).put("refusals", org.json.JSONArray(heard))
                                                        .put("page", "${canvas.pageWidth}x${canvas.pageHeight}")
                                                        .put("heapMb", org.json.JSONArray(listOf(heap0, heapLifted, heap2))).put("heapMaxMb", Runtime.getRuntime().maxMemory() shr 20))
                                                    next()
                                                } }
                                            }
                                        } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        step("end") { next ->
            emit(JSONObject().put("selectPaintBench", "summary").put("passed", passed).put("failed", failed))
            next()
        }
        ui.postDelayed({ run() }, 1500)
    }

    private var deleted: Pair<Float, Float>? = null
    /** Words the canvas refused with during the clipPaint step. */
    private val clipRefusals = ArrayList<String>()
    private var refusedBefore: ((String) -> Unit)? = null
    /** Screen px of the blob's middle after the last drag (the box can move a little less than the pen: touch slop). */
    private var paintAt: Pair<Float, Float>? = null

    // ── gestures ──

    /** A filled blob: five short strokes side by side round ([fx], [fy]); [then] gets the alpha at its middle. */
    private fun drawBlob(fx: Float, fy: Float, then: (Int) -> Unit) {
        val strokes = (-2..2).map { i ->
            val y = (fy + i * 0.008f) * h
            listOf(SelectGestures.P((fx - 0.06f) * w, y), SelectGestures.P(fx * w, y + 1f), SelectGestures.P((fx + 0.06f) * w, y))
        }
        fun draw(i: Int) {
            if (!active) return
            if (i == strokes.size) { waitFor(800, 3000, { false }) { alpha(fx, fy, then) }; return }
            g.stroke(strokes[i], 300, pen = true, settleMs = 200) { draw(i + 1) }
        }
        draw(0)
    }

    /** A pen lasso round the blob at ([fx], [fy]): the selection must be paint, with a box that can move. */
    private fun lassoBlob(fx: Float, fy: Float, then: (Boolean, JSONObject) -> Unit) {
        val loop = List(41) { i ->
            val t = 2 * Math.PI * i / 40
            SelectGestures.P(fx * w + 0.12f * w * kotlin.math.cos(t).toFloat(), fy * h + 0.06f * h * kotlin.math.sin(t).toFloat())
        }
        g.stroke(loop, 700, pen = true, settleMs = 900) {
            waitFor(300, 4000, { tool?.canTransform == true }) {
                val s = tool?.selection
                then(s is SelectionState.Pixels && tool?.canTransform == true,
                    JSONObject().put("selection", s?.javaClass?.simpleName ?: "none").put("canMove", tool?.canTransform == true))
            }
        }
    }

    /** Drag the selection down by [dragDy] with the pen: ONE step, the paint leaves ([fx], [fy]) and arrives below. */
    private fun dragAndCheck(name: String, fx: Float, fy: Float, next: () -> Unit, extra: JSONObject = JSONObject()) {
        val c = screenCentreOfSelection() ?: run { report(name, false, extra.put("why", "no selection box")); next(); return }
        undoDepth { d0 ->
            g.stroke(listOf(SelectGestures.P(c.first, c.second), SelectGestures.P(c.first, c.second + dragDy * h)), 600, pen = true, settleMs = 900) {
                waitFor(500, 5000, { false }) {
                    undoDepth { d1 ->
                        // Where the paint went = where the box went (measured, not the pen's travel).
                        val c1 = screenCentreOfSelection() ?: (c.first to c.second + dragDy * h)
                        val to = (fx * w + c1.first - c.first) to (fy * h + c1.second - c.second)
                        paintAt = to
                        alpha(fx, fy) { left ->
                            alphaPx(to.first, to.second) { arrived ->
                                val ok = d1 == d0 + 1 && left == 0 && arrived > 0
                                report(name, ok, extra.put("steps", d1 - d0).put("alphaWhereItWas", left).put("alphaWhereItWent", arrived)
                                    .put("boxMovedPx", Math.round(c1.second - c.second)).put("penMovedPx", Math.round(dragDy * h)))
                                next()
                            }
                        }
                    }
                }
            }
        }
    }

    /** [name]: More > Adjust colour, a finger drag on the [slider] slider of a blue blob; [changed] judges the colour. */
    private fun adjustStep(name: String, slider: String, changed: (IntArray, IntArray) -> Boolean) {
        step(name) { next ->
            val bx = 0.50f; val by = 0.45f
            tool?.end()
            canvas.benchFreshDrawing {
                if (!active) return@benchFreshDrawing
                val strip = g.find<cc.joycreator.joybrush.android.chrome.ToolStripView>().singleOrNull()
                val brushButton = strip?.let { g.labelled("Brush —", it) }
                val afterBrush = {
                    // after the strip's Brush tap, which brings back the brush's own lines setting (1200: the blob became lines)
                    BrushLibrary.builtIn().firstOrNull { it.id == "joybrush.ink" }?.let { canvas.preset = it }
                    canvas.editableLines = false
                    canvas.colorArgb = 0xFF2050C0.toInt()
                    drawBlob(bx, by) { painted -> rgbaPx(bx * w, by * h) { before ->
                        val sel = g.labelled("Select —")
                        if (sel == null) { report(name, false, JSONObject().put("why", "no Select button")); next() }
                        else g.tapView(sel) { lassoBlob(bx, by) { ok, d ->
                            if (!ok) { report(name, false, d.put("painted", painted)); next(); return@lassoBlob }
                            more("Adjust colour:") { opened ->
                                // the slider itself: its text label above it carries the same description
                                val hue = g.all().firstOrNull { it is android.widget.SeekBar && it.isShown && it.contentDescription?.toString()?.startsWith(slider) == true } as? android.widget.SeekBar
                                if (!opened || hue == null) { report(name, false, JSONObject().put("why", "no Adjust colour in More").put("opened", opened)); next(); return@more }
                                val c = IntArray(2); canvas.getLocationInWindow(c)
                                val v = IntArray(2); hue.getLocationInWindow(v)
                                val y = v[1] - c[1] + hue.height / 2f
                                val x0 = v[0] - c[0] + hue.width / 2f; val x1 = v[0] - c[0] + hue.width * 0.80f
                                undoDepth { d0 -> g.stroke(listOf(SelectGestures.P(x0, y), SelectGestures.P(x1, y)), 500, pen = false, settleMs = 900) {
                                    waitFor(500, 5000, { false }) { undoDepth { d1 -> rgbaPx(bx * w, by * h) { after ->
                                        g.tap(0.5f * w, 0.95f * h, pen = false, settleMs = 400) {   // close the popover
                                            tool?.end()
                                            canvas.undo()
                                            waitFor(700, 4000, { false }) { rgbaPx(bx * w, by * h) { back ->
                                                val restored = (0 until 4).sumOf { kotlin.math.abs(back[it] - before[it]) }
                                                val pass = d1 == d0 + 1 && before[3] > 200 && kotlin.math.abs(after[3] - before[3]) <= 2 && changed(before, after) && restored <= 6
                                                report(name, pass, JSONObject().put("steps", d1 - d0).put("before", org.json.JSONArray(before.toList()))
                                                    .put("after", org.json.JSONArray(after.toList())).put("undone", org.json.JSONArray(back.toList())))
                                                next()
                                            } }
                                        }
                                    } } }
                                } }
                            }
                        } }
                    } }
                }
                if (brushButton != null) g.tapView(brushButton) { afterBrush() } else afterBrush()
            }
        }
    }

    private fun more(label: String, done: (Boolean) -> Unit) {
        val more = g.labelled("More actions for the selected paint") ?: run { done(false); return }
        g.tapView(more) {
            val item = g.labelled(when (label) {
                "Copy" -> "Copy the selected paint for pasting on any layer or drawing, or into another app"
                "Paste paint" -> "Paste the copied paint onto this layer"
                else -> label
            })
            if (item == null) { done(false); return@tapView }
            g.tapView(item, settleMs = 900) { done(true) }
        }
    }

    // ── reading ──

    private fun alpha(fx: Float, fy: Float, then: (Int) -> Unit) = alphaPx(fx * w, fy * h, then)

    /** bendPaint: the active layer's alpha down the screen column [x], one value per screen px from [cy] - 40 to [cy] + 200. */
    private fun columnAlphas(x: Float, cy: Float, then: (IntArray) -> Unit) {
        canvas.benchState(readPixels = true) { st, _ ->
            if (!active) return@benchState
            val size = Tiles.SIZE
            val tiles = st?.planes?.get("visible")
            then(IntArray(COLUMN_ROWS) { i ->
                val (dx, dy) = canvas.view.screenToDoc(x, cy + i - 40)
                val ix = kotlin.math.floor(dx).toInt(); val iy = kotlin.math.floor(dy).toInt()
                val tile = tiles?.get(Tiles.key(Math.floorDiv(ix, size), Math.floorDiv(iy, size)))
                tile?.let { it[(Math.floorMod(iy, size) * size + Math.floorMod(ix, size)) * 4 + 3].toInt() and 0xFF } ?: 0
            })
        }
    }

    private fun sumOf(col: IntArray): Long = col.fold(0L) { acc, a -> acc + a }

    /** The alpha-weighted mean row of [col], in screen px. */
    private fun centreOf(col: IntArray): Float {
        val total = sumOf(col); if (total == 0L) return 0f
        return col.indices.fold(0.0) { acc, i -> acc + i.toDouble() * col[i] }.toFloat() / total
    }

    /** [col]'s painted runs as "from..to" screen px offsets from the centre row. */
    private fun runs(col: IntArray): org.json.JSONArray {
        val out = org.json.JSONArray(); var start = -1
        for (k in 0..col.size) {
            val on = k < col.size && col[k] > 0
            if (on && start < 0) start = k
            if (!on && start >= 0) { out.put("${start - 40}..${k - 1 - 40}"); start = -1 }
        }
        return out
    }

    /** The active layer's premultiplied RGBA under canvas px ([x], [y]). */
    private fun rgbaPx(x: Float, y: Float, then: (IntArray) -> Unit) {
        val (dx, dy) = canvas.view.screenToDoc(x, y)
        val ix = kotlin.math.floor(dx).toInt(); val iy = kotlin.math.floor(dy).toInt()
        canvas.benchState(readPixels = true) { s, _ ->
            if (!active) return@benchState
            val size = Tiles.SIZE
            val tile = s?.planes?.get("visible")?.get(Tiles.key(Math.floorDiv(ix, size), Math.floorDiv(iy, size)))
            val at = (Math.floorMod(iy, size) * size + Math.floorMod(ix, size)) * 4
            then(IntArray(4) { c -> tile?.let { it[at + c].toInt() and 0xFF } ?: 0 })
        }
    }

    /** The active layer's alpha (0..255) under canvas px ([x], [y]). */
    private fun alphaPx(x: Float, y: Float, then: (Int) -> Unit) {
        val v = canvas.view
        val (dx, dy) = v.screenToDoc(x, y)
        val ix = kotlin.math.floor(dx).toInt(); val iy = kotlin.math.floor(dy).toInt()
        canvas.benchState(readPixels = true) { s, _ ->
            if (!active) return@benchState
            val size = Tiles.SIZE
            val tile = s?.planes?.get("visible")?.get(Tiles.key(Math.floorDiv(ix, size), Math.floorDiv(iy, size)))
            then(tile?.let { it[(Math.floorMod(iy, size) * size + Math.floorMod(ix, size)) * 4 + 3].toInt() and 0xFF } ?: 0)
        }
    }

    /** clipPaint diagnostics: the box, the selection's loop, the canvas clip (doc px) and the canvas on screen. */
    private fun diag(phase: String) {
        val t = tool
        val loc = IntArray(2).also { canvas.getLocationOnScreen(it) }
        val box = t?.boxDoc?.let { q -> org.json.JSONArray(q.map { Math.round(it) }) }
        val loop = (t?.selection as? SelectionState.Pixels)?.loop
        val loopB = loop?.let { l -> org.json.JSONArray(listOf(l.minOf { it.x }, l.minOf { it.y }, l.maxOf { it.x }, l.maxOf { it.y }).map { Math.round(it) }) }
        val clip = canvas.paintClip?.bounds()?.let { b -> org.json.JSONArray(listOf(b.x, b.y, b.w, b.h)) }
        val (dx0, dy0) = canvas.view.screenToDoc(0.38f * w, 0.76f * h)
        emit(JSONObject().put("selectPaintBench", "clipDiag").put("pass", true).put("phase", phase)
            .put("canvasPx", org.json.JSONArray(listOf(loc[0], loc[1], canvas.width, canvas.height)))
            .put("boxDoc", box).put("loopDoc", loopB).put("clipDoc", clip)
            .put("probeDoc", org.json.JSONArray(listOf(Math.round(dx0), Math.round(dy0))))
            .put("inHand", if (t?.selectToolInHand == true) "select" else "brush"))
    }

    private fun screenCentreOfSelection(): Pair<Float, Float>? {
        val q = tool?.boxDoc ?: return null
        return tool!!.viewTransform.docToScreen((q[0] + q[2] + q[4] + q[6]) / 4f, (q[1] + q[3] + q[5] + q[7]) / 4f)
    }

    private fun selectionCentreFraction(): Pair<Float, Float>? = screenCentreOfSelection()?.let { (x, y) -> x / w to y / h }

    private var beforePaste: Map<Long, ByteArray>? = null
    private var beforeDelete: Map<Long, ByteArray>? = null

    /** How many pixels two readings of a layer differ in; a tile that is not there is an empty one. -1 with no reading. */
    private fun differ(a: Map<Long, ByteArray>?, b: Map<Long, ByteArray>?): Int {
        if (a == null || b == null) return -1
        var n = 0
        for (k in a.keys + b.keys) {
            val p = a[k]; val q = b[k]
            for (i in 0 until (p ?: q)!!.size step 4) if ((0..3).any { (p?.get(i + it) ?: 0) != (q?.get(i + it) ?: 0) }) n++
        }
        return n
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
        emit(detail.put("selectPaintBench", step).put("pass", pass))
    }

    private fun emit(row: JSONObject) { if (active) Log.i(TAG, row.put("runId", runId).put("event", event++).toString()) }

    private fun done() {
        if (!active) return
        val terminal = JSONObject().put("selectPaintBenchDone", true).put("runId", runId).put("event", event++)
        cleanup()
        Log.i(TAG, terminal.toString())
        finished()
    }

    /** The part of the page on screen, as the activity's picture import reckons it (document px). */
    private fun benchPictureArea(): cc.joycreator.joybrush.core.doc.RectPx =
        cc.joycreator.joybrush.android.picture.PicturePlacement.visibleArea(
            listOf(0f to 0f, w to 0f, w to h, 0f to h).map { (x, y) -> canvas.view.screenToDoc(x, y) }, canvas.pageWidth, canvas.pageHeight)

    /** A pen loop round the screen rectangle ([x0], [y0]) to ([x1], [y1]), closed. */
    private fun rectLoop(x0: Float, y0: Float, x1: Float, y1: Float): List<SelectGestures.P> {
        val corners = listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1, x0 to y0)
        val out = ArrayList<SelectGestures.P>()
        for (i in 0 until 4) {
            val (ax, ay) = corners[i]; val (bx, by) = corners[i + 1]
            for (k in 0 until 10) { val t = k / 10f; out += SelectGestures.P(ax + (bx - ax) * t, ay + (by - ay) * t) }
        }
        out += SelectGestures.P(x0, y0)
        return out
    }

    private fun heapMb(): Long { val rt = Runtime.getRuntime(); return (rt.totalMemory() - rt.freeMemory()) shr 20 }

    companion object {
        const val TAG = BenchRunner.TAG
        /** EVD-m/n/o: the screen brings these pictures in as the picker's photos are (set by the activity for a bench run). */
        @JvmStatic var bringIn: ((List<android.graphics.Bitmap>) -> Unit)? = null
    }
}

/** bendPaint: screen px read down the column (40 above the box centre, 200 below). */
private const val COLUMN_ROWS = 240
