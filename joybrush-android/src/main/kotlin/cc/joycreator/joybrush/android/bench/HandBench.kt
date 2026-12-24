package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * `jb_bench hand`: lines as a real, unsteady hand draws them, on the phone's own graphics: dots, ticks, a very slow and a very
 * fast line, pressing harder halfway, off the page and back, a touch the phone takes away, a palm beside the pen, a pen lifted
 * by accident, two lines joined and a shape closed. Each line must be kept, be where the pen was, and be the same pixels when
 * it is drawn again from its recording (recoloured there and back). `jb_bench manyLines` then puts [MANY] lines on one page
 * and recolours, rebrushes, moves, undoes, saves and erases them. One JSON line each on [BenchRunner.TAG]; `handShot` lines
 * hold the screen for a photograph. Never saves over anything.
 */
class HandBench(private val canvas: JbCanvasView, private val screen: WordsBench.Screen, private val many: Boolean, private val finished: () -> Unit) {
    private class S(val x: Float, val y: Float, val t: Long, val p: Float = .5f)

    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val editableBefore = canvas.editableLines
    private val tool: SelectTool get() = screen.select!!.tool
    private var active = true
    private var failed = 0
    private var problems = ArrayList<String>()
    private val heard = ArrayList<String>()
    private var numbers = JSONObject()
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()
    private val c get() = .5f * w
    private val m get() = .45f * h
    private val tag = if (many) "manyLines" else "hand"

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() { active = false; ui.removeCallbacksAndMessages(null); canvas.onRefused = refusedBefore; canvas.editableLines = editableBefore }

    fun start() {
        if (screen.select == null) { Log.i(BenchRunner.TAG, "$tag TOTAL failed=no Select tool"); cleanup(); finished(); return }
        canvas.onRefused = { heard += it; refusedBefore?.invoke(it) }
        val steps = ArrayDeque<Pair<String, (() -> Unit) -> Unit>>()
        if (many) steps += "many lines" to ::manyLines
        else {
            steps += "dot" to { n -> one(listOf(S(c, m, 0), S(c, m, 60)), n) }
            steps += "light dot" to { n -> one(listOf(S(c, m, 0, .02f), S(c, m, 40, .02f)), n) }
            steps += "tick" to { n -> one(listOf(S(c, m, 0), S(c + 1.5f, m + 1, 8), S(c + 3, m + 2, 16)), n) }
            steps += "very slow" to { n -> one(List(420) { i -> S(.35f * w + i * .3f * w / 420, m + 2.5f * sin(i * 1.9f) + sin(i * .37f), i * 12L) }, n) }
            steps += "very fast" to { n -> one(listOf(S(.12f * w, .3f * h, 0), S(.5f * w, .5f * h, 8), S(.88f * w, .35f * h, 16), S(.88f * w, .35f * h, 20)), n) }
            steps += "pressing harder halfway" to { n -> one(List(80) { i -> S(.2f * w + i * .6f * w / 80, m, i * 8L, if (i < 40) .12f else .95f) }, n) { page ->
                val r = page.rows(); check(r.last > r.first * 1.3f) { "no thicker for pressing: $r" } } }
            steps += "off the page and back" to { n -> one(List(120) { i -> S(.3f * w - .5f * w * sin(i * PI.toFloat() / 119), .3f * h + i * .3f * h / 119, i * 8L) }, n) }
            steps += "taken by the phone" to { n -> one(List(60) { i -> S(.2f * w + i * .01f * w, m, i * 8L) }, n, end = MotionEvent.ACTION_CANCEL) }
            steps += "a palm beside the pen" to { n -> one(List(90) { i -> S(.2f * w + i * .006f * w, .3f * h, i * 8L) }, n, palmAt = 40) }
            steps += "lifted by accident" to { n -> two(List(50) { i -> S(.2f * w + i * .006f * w, m, i * 8L) }, List(50) { i -> S(.5f * w + i * .006f * w, m, i * 8L) }, n) }
            steps += "two lines joined" to { n -> two(List(50) { i -> S(.3f * w, .3f * h + i * .004f * h, i * 8L) }, List(50) { i -> S(.3f * w + i * .006f * w, .496f * h, i * 8L) }, n) }
            steps += "a shape closed" to { n -> one(List(121) { i -> S(c + .25f * w * cos(i * 2 * PI / 120).toFloat(), m + .25f * w * sin(i * 2 * PI / 120).toFloat(), i * 9L) }, n) }
        }
        if (!many) steps += "hurried editing" to ::hurried
        fun next() {
            if (!active) return
            val (name, run) = steps.removeFirstOrNull() ?: run {
                Log.i(BenchRunner.TAG, "$tag TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished(); return
            }
            problems = ArrayList(); heard.clear(); numbers = JSONObject()
            var over = false
            finishStep = {
                if (!over) {
                    over = true
                    if (problems.isNotEmpty()) failed++
                    Log.i(BenchRunner.TAG, JSONObject().put(tag, name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("numbers", numbers).toString())
                    Log.i(BenchRunner.TAG, "handShot ${name.replace(' ', '_')}")
                    later(5000) { next() }
                }
            }
            fresh { run { finishStep() } }
        }
        next()
    }

    private var finishStep: () -> Unit = {}
    private fun check(ok: Boolean, words: () -> String) { if (!ok) problems.add(words()) }
    private fun later(ms: Long = 400, then: () -> Unit) {
        ui.postDelayed({ if (active) try { then() } catch (e: Exception) { Log.w(BenchRunner.TAG, e); problems.add(e.toString()); finishStep() } }, ms)
    }
    private fun once(ready: () -> Boolean, left: Int, then: () -> Unit) { later(200) { if (ready() || left == 0) then() else once(ready, left - 1, then) } }
    private fun page(then: (BenchPage) -> Unit) = canvas.benchState { s, why -> if (active) {
        if (s == null) problems.add("could not read the page: $why")
        later(0) { then(BenchPage(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1)) }
    } }
    private fun lines() = tool.benchActiveLines()
    private fun records() = canvas.lineSnapshot.planes.values.flatten()

    private fun fresh(then: () -> Unit) = once({ canvas.pageWidth > 100 && canvas.pageHeight > 100 }, 100) { canvas.benchFreshDrawing { later(700) {
        tool.end(); canvas.symmetryGuide = null
        canvas.preset = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }.let { it.copy(size = it.size.copy(base = if (many) 6f else 24f)) }
        canvas.colorArgb = RED; canvas.editableLines = true
        then()
    } } }

    /** The pen on the canvas with its own times and pressures. [palmAt]: a finger lands beside it at that point and stays 20 more. */
    private fun send(path: List<S>, end: Int = MotionEvent.ACTION_UP, palmAt: Int = -1, base: Long = SystemClock.uptimeMillis()) {
        val held = canvas.tool; canvas.tool = null
        fun event(s: S, action: Int, palm: Boolean) {
            val n = if (palm) 2 else 1
            val props = Array(n) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = if (i == 0) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER } }
            val at = Array(n) { i -> MotionEvent.PointerCoords().apply {
                x = if (i == 0) s.x else .7f * w; y = if (i == 0) s.y else .7f * h; pressure = if (i == 0) s.p else 1f; size = .05f } }
            val e = MotionEvent.obtain(base, base + s.t, action, n, props, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { canvas.dispatchTouchEvent(e) } finally { e.recycle() }
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        try {
            path.forEachIndexed { i, s ->
                if (palmAt >= 0 && i == palmAt) event(s, MotionEvent.ACTION_POINTER_DOWN or second, true)
                if (palmAt >= 0 && i == palmAt + 20) event(s, MotionEvent.ACTION_POINTER_UP or second, true)
                event(s, if (i == 0) MotionEvent.ACTION_DOWN else if (i == path.lastIndex) end else MotionEvent.ACTION_MOVE, palmAt >= 0 && i in palmAt until palmAt + 20)
            }
        } finally { canvas.tool = held }
    }

    private fun one(path: List<S>, next: () -> Unit, end: Int = MotionEvent.ACTION_UP, palmAt: Int = -1, more: (BenchPage) -> Unit = {}) {
        send(path, end, palmAt)
        page { p -> later {
            check(lines().size == 1) { "${lines().size} lines from one stroke: $heard" }
            check(p.undo == 1) { "one stroke is ${p.undo} steps" }
            follows(p, listOf(path)); more(p)
            again(p, next)
        } }
    }

    private fun two(a: List<S>, b: List<S>, next: () -> Unit) {
        send(a); send(b, base = SystemClock.uptimeMillis() + 500)
        page { p -> later {
            check(lines().size == 2) { "${lines().size} lines from two strokes: $heard" }
            check(p.undo == 2) { "two strokes are ${p.undo} steps" }
            follows(p, listOf(a, b))
            again(p, next)
        } }
    }

    /** Ink wherever the pen was on the page, and none where it was not. */
    private fun follows(p: BenchPage, paths: List<List<S>>) {
        val box = p.box ?: run { problems.add("nothing is painted"); return }
        numbers.put("box", box.toList().toString())
        val scale = canvas.view.zoom
        val walked = ArrayList<Pair<Float, Float>>()
        for (path in paths) for (i in path.indices) {
            val a = path[maxOf(0, i - 1)]; val b = path[i]; val n = maxOf(1, (hypot(b.x - a.x, b.y - a.y) / 4).toInt())
            for (k in 0..n) walked += canvas.view.screenToDoc(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n)
        }
        // A light hand's line is thin, and a very fast one is rounded at its corners by the smoothing: near is near enough.
        val near = 14f / scale + if (paths.any { it.size < 6 }) 60f else 0f
        val missing = walked.count { (x, y) -> x >= 0 && y >= 0 && x < canvas.pageWidth && y < canvas.pageHeight && !p.inkNear(x, y, near) }
        check(missing == 0) { "no ink at $missing of ${walked.size} places the pen was" }
        val x0 = walked.minOf { it.first } - 20; val x1 = walked.maxOf { it.first } + 20; val y0 = walked.minOf { it.second } - 20; val y1 = walked.maxOf { it.second } + 20
        check(box[0] >= x0 && box[1] >= y0 && box[2] <= x1 && box[3] <= y1) { "ink where the pen never was: ${box.toList()} for $x0 $y0 $x1 $y1" }
    }

    /** Recoloured and back, every line is drawn from its recording: the page must be what the hand drew, and Undo must be too. */
    private fun again(was: BenchPage, next: () -> Unit) {
        check(tool.selectAllLines()) { "the lines could not be selected" }
        later {
            tool.recolour(BLUE)
            page { blue ->
                check(!blue.same(was) && blue.box != null) { "the colour did not change" }
                tool.recolour(RED)
                page { back ->
                    val off = back.worst(was); numbers.put("redrawnOff", off)
                    check(off <= 1) { "redrawn from its recording the line is another line (off by $off of 255)" }
                    canvas.undo(); canvas.undo()
                    page { undone ->
                        check(undone.same(was)) { "two Undos did not bring the drawn line back" }
                        check(undone.undo == was.undo) { "two colours took ${undone.undo - was.undo} more steps than two Undos" }
                        later { tool.end(); next() }
                    }
                }
            }
        }
    }

    // ── selecting and editing in a hurry (12-24) ──

    /** The box carried by [to] (document px), as a drag of it does: one step. */
    private fun box(what: String, to: (Float, Float) -> Pair<Float, Float>, let: Boolean = true) {
        val q = tool.boxDoc?.copyOf() ?: run { problems.add("$what: no box"); return }
        for (i in 0 until 4) { val (x, y) = to(q[i * 2], q[i * 2 + 1]); q[i * 2] = x; q[i * 2 + 1] = y }
        tool.beginBox()
        check(tool.boxTo(q) && (!let || tool.commitBox())) { "$what refused: $heard" }
    }
    private fun middle(): Pair<Float, Float> = tool.boxDoc!!.let { q -> (q[0] + q[4]) / 2 to (q[1] + q[5]) / 2 }
    private fun scale(by: Float) { val (cx, cy) = middle(); box("x$by", { x, y -> cx + (x - cx) * by to cy + (y - cy) * by }) }
    private fun quarter() { val (cx, cy) = middle(); box("a quarter turn", { x, y -> cx - (y - cy) to cy + (x - cx) }) }

    /** The whole drawing as Export and Send to Studio make it. */
    private fun picture(then: (ByteArray?) -> Unit) = canvas.snapshotPicture({ snap -> Thread {
        val png = try {
            val shown = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(snap)
            cc.joycreator.joybrush.androidkit.io.CanvasPng.encodeRegion(shown, cc.joycreator.joybrush.androidkit.io.ExportPicture.wholeDrawing(shown), false)
        } catch (e: Exception) { Log.w(BenchRunner.TAG, e); null }
        ui.post { if (active) later(0) { then(png) } }
    }.start() }, { why -> ui.post { if (active) { problems.add("picture: $why"); later(0) { then(null) } } } })

    /** 120 lines tiny and back, turned right round, flipped there and back, grouped in groups, copied, sent, and all undone. */
    private fun hurried(next: () -> Unit) {
        val count = 120
        for (i in 0 until count) {
            val x = (.2f + .05f * (i % 12)) * w; val y = (.3f + .03f * (i / 12)) * h
            send(listOf(S(x, y, 0), S(x + .01f * w, y + 8, 8, .7f), S(x + .025f * w, y - 6, 16, .9f), S(x + .035f * w, y + 2, 24, .4f), S(x + .035f * w, y + 2, 28)))
        }
        once({ lines().size >= count }, 100) { page { was -> later {
            check(lines().size == count) { "${lines().size} of $count lines: ${heard.take(3)}" }
            picture { before -> later {
                check(before != null) { "no picture" }
                check(tool.selectAllLines()) { "nothing selected" }
                page { drawn -> later {   // drawn again from the recordings: what the edits below are judged by
                    val names = lines().map { it.address }
                    tool.recolour(BLUE); tool.recolour(RED)
                    page { redrawn -> later {
                        scale(.01f); scale(100f)
                        page { back -> later {
                            val off = back.worst(redrawn); numbers.put("tiny and back off", off)
                            check(off <= 6) { "tiny and back is another drawing (off by $off of 255)" }
                            repeat(4) { quarter() }; tool.flip(true); tool.flip(true); tool.flip(false); tool.flip(false)
                            page { turned -> later {
                                val round = turned.worst(redrawn); numbers.put("round and flipped off", round)
                                check(round <= 6) { "turned right round it is another drawing (off by $round of 255)" }
                                tool.selectAddresses(names.take(20)); check(tool.groupSelection("one")) { "no group: $heard" }
                                tool.selectAddresses(names.take(60)); check(tool.groupSelection("two")) { "no outer group: $heard" }
                                check(tool.groupSelection(null)) { "no ungroup: $heard" }
                                var n = 0
                                check(tool.duplicate { "hurried-${n++}" }) { "no copy: $heard" }
                                val held = (tool.selection as? cc.joycreator.joybrush.core.select.SelectionState.Lines)?.ids.orEmpty()
                                check(held.size == 60 && held.none { it in names }) { "${held.size} copies in the hand" }
                                once({ records().size >= count + 60 }, 150) {   // the engine is still working through them
                                    val inner = records().count { it.groupId == "one" }
                                    check(inner == 20) { "$inner lines in the inner group after Ungroup" }
                                    check(tool.deleteSelection()) { "the copies stayed: $heard" }
                                    page { gone -> later {
                                        check(gone.worst(turned) <= 1) { "the copies left something behind" }
                                        // 2 colours, 2 sizes, 4 turns, 4 flips, 3 groupings, the copy, its delete.
                                        val steps = gone.undo - was.undo; numbers.put("steps", steps)
                                        check(steps == 17) { "$steps steps for 17 changes" }
                                        repeat(steps) { canvas.undo() }
                                        page { undone -> later {
                                            check(undone.same(was) && records().all { it.widthScale == 1f && it.groupId == null }) { "Undo through all of it did not bring the drawing back" }
                                            // Sent to Studio with everything in the hand and the box half dragged: the drawing, not the drag.
                                            tool.selectAllLines()
                                            val (cx, cy) = middle()
                                            box("a drag", { x, y -> cx + (x - cx) * .5f to cy + (y - cy) * .5f }, let = false)
                                            picture { sent -> later {
                                                check(sent != null && before != null && sent.contentEquals(before)) { "the picture sent is not the drawing" }
                                                tool.cancelBox(); tool.end(); next()
                                            } }
                                        } }
                                    } }
                                }
                            } }
                        } }
                    } }
                    check(drawn.same(was)) { "selecting changed the page" }
                } }
            } }
        } } }
    }

    // ── thousands on one page ──

    /** The longest the screen stood still, and the longest a job waited for the drawing thread. */
    private inner class Meter : Choreographer.FrameCallback {
        private val began = System.nanoTime()
        private var last = 0L
        private var worst = 0L
        private var on = true
        init { Choreographer.getInstance().postFrameCallback(this) }
        override fun doFrame(now: Long) { if (!on || !active) return; if (last != 0L) worst = maxOf(worst, now - last); last = now; Choreographer.getInstance().postFrameCallback(this) }
        fun stop(name: String, allowedMs: Long) {
            on = false
            // a frame still to come counts: the screen has stood still since the last one
            if (last != 0L) worst = maxOf(worst, System.nanoTime() - last)
            numbers.put("$name ms", (System.nanoTime() - began) / 1_000_000).put("$name still ms", worst / 1_000_000)
            Log.i(BenchRunner.TAG, "manyLines $name took ${(System.nanoTime() - began) / 1_000_000} ms, the screen still for ${worst / 1_000_000} ms; $heard")
            check(worst / 1_000_000 < allowedMs) { "$name froze the screen ${worst / 1_000_000} ms" }
        }
    }

    private fun manyLines(next: () -> Unit) {
        val across = 50
        val t0 = SystemClock.uptimeMillis(); var firstHundred = 0L; var mark = 0L; var worst = 0L
        fun draw(from: Int, then: () -> Unit) {
            val began = System.nanoTime()
            for (i in from until minOf(from + 5, MANY)) {
                val x = (.06f + .0175f * (i % across)) * w; val y = (.12f + .0072f * (i / across)) * h
                send(listOf(S(x, y, 0), S(x + .006f * w, y + 6 * sin(i.toFloat()), 8), S(x + .012f * w, y + 2, 16), S(x + .012f * w, y + 2, 20)))
            }
            worst = maxOf(worst, System.nanoTime() - began)
            canvas.queueEvent { ui.post { if (active) {
                if (from + 5 == 100) firstHundred = SystemClock.uptimeMillis() - t0
                if (from + 5 == MANY - 100) mark = SystemClock.uptimeMillis()
                if (from + 5 < MANY) draw(from + 5, then) else then()
            } } }
        }
        draw(0) { once({ lines().size >= MANY }, 300) {
            numbers.put("drawn ms", SystemClock.uptimeMillis() - t0).put("first 100 ms", firstHundred).put("last 100 ms", SystemClock.uptimeMillis() - mark).put("worst five strokes ms", worst / 1_000_000)
            check(lines().size == MANY) { "${lines().size} of $MANY lines: ${heard.take(3)}" }
            page { was ->
                step("select all", { tool.selectAllLines() }, 1500) { _ ->
                step("recolour", { tool.recolour(BLUE) }, 1500) { blue ->
                    val turned = canvas.lineSnapshot.planes.values.flatten().count { it.colorArgb == BLUE }; check(turned == MANY) { "only $turned changed colour" }
                    check(!blue.same(was) && blue.box?.toList() == was.box?.toList()) { "recoloured page: ${blue.box?.toList()} for ${was.box?.toList()}" }
                    step("undo", { canvas.undo() }, 1500) { back ->
                        check(back.same(was)) { "one Undo did not bring the page back" }
                        step("rebrush", { rebrushAll() }, 1500) { fat ->
                            check(!fat.same(was)) { "the brush did not change: $heard" }
                            step("undo rebrush", { canvas.undo() }, 1500) { again ->
                                check(again.same(was)) { "one Undo did not bring the page back after the brush" }
                                save { step("delete", { tool.selectAllLines(); tool.deleteSelection() }, 1500) { gone ->
                                    check(gone.box == null && lines().isEmpty()) { "${lines().size} lines left, ink ${gone.box?.toList()}" }
                                    step("undo delete", { canvas.undo() }, 1500) { all ->
                                        check(all.same(was) && lines().size == MANY) { "after Undo ${lines().size} lines" }
                                        next()
                                    }
                                } }
                            }
                        }
                    }
                } }
            }
        } }
    }

    private fun step(name: String, act: () -> Unit, allowedMs: Long, then: (BenchPage) -> Unit) {
        val m = Meter()
        later(100) { act(); page { p -> later(100) { m.stop(name, allowedMs); later { then(p) } } } }
    }

    private fun rebrushAll() {
        val fatter = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }.copy(size = Param(9f), opacity = Param(.6f))
        check(screen.select!!.rebrushForBench(fatter)) { "the brush could not be changed: $heard" }
    }

    private fun save(then: () -> Unit) {
        val m = Meter()
        later(100) { canvas.snapshot({ c -> ui.post { if (active) { m.stop("save", 1500); check(c.doc.layers.isNotEmpty()) { "nothing to save" }; later { then() } } } },
            { why -> ui.post { if (active) { problems.add("save: $why"); m.stop("save", 1500); then() } } }) }
    }

    private fun BenchPage.inkNear(x: Float, y: Float, r: Float): Boolean {
        val n = r.toInt()
        for (dy in -n..n step 2) for (dx in -n..n step 2) if (alpha(x.toInt() + dx, y.toInt() + dy) > 0) return true
        return false
    }
    private fun BenchPage.alpha(x: Int, y: Int): Int {
        val s = Tiles.SIZE
        return (tiles[Tiles.key(Math.floorDiv(x, s), Math.floorDiv(y, s))] ?: return 0)[(Math.floorMod(y, s) * s + Math.floorMod(x, s)) * 4 + 3].toInt() and 255
    }
    /** How tall the ink is a quarter and three quarters of the way across. */
    private fun BenchPage.rows(): Ends {
        val b = box ?: return Ends(0, 0)
        fun tall(x: Int) = (b[1]..b[3]).count { alpha(x, it) > 40 }
        return Ends(tall(b[0] + (b[2] - b[0]) / 4), tall(b[0] + (b[2] - b[0]) * 3 / 4))
    }
    private data class Ends(val first: Int, val last: Int)
    private fun BenchPage.worst(o: BenchPage): Int {
        var most = 0
        for (k in tiles.keys + o.tiles.keys) { val a = tiles[k]; val b = o.tiles[k]
            for (i in 0 until Tiles.SIZE * Tiles.SIZE * 4) most = maxOf(most, abs(((a?.get(i) ?: 0).toInt() and 255) - ((b?.get(i) ?: 0).toInt() and 255))) }
        return most
    }

    private companion object { const val MANY = 5000; const val RED = 0xFFB03020.toInt(); const val BLUE = 0xFF2050C0.toInt() }
}
