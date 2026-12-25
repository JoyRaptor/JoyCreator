package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.media.PasteSpacing
import cc.joycreator.joybrush.androidkit.input.ShapeDraft
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.FingerModes
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * `jb_bench shape`: the pen held still at the end of a stroke (JB-2.11b), in real time and through the whole window. For ink
 * kept as a line, ink as paint, and one brush of every kind of paint: the stroke becomes its shape; one Undo is the picture the
 * hand drew, a second the page before it; both Redos bring the shape back. Then what must stay as drawn: writing, a slow
 * careful line, Kids, and the setting off. One JSON line each. `jb_bench shapefilm`: the same thing to look at.
 */
class ShapeHoldBench(private val canvas: JbCanvasView, private val film: Boolean, private val same: Boolean = false, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val fingers = canvas.fingerSettings
    private val editable = canvas.editableLines
    private val refused = canvas.onRefused
    private val ended = canvas.onStrokeEnded
    private var penDown = false
    private val raw = canvas.onRawEvent
    private var sent = 0; private var came = 0
    private val heard = ArrayList<String>()
    private var active = true
    private var failed = 0
    private val at = IntArray(2)
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()
    private var dot: View? = null

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false; ui.removeCallbacksAndMessages(null)
        ShapeDraft.on = true; PasteSpacing.fixed = null
        dot?.let { (it.parent as? ViewGroup)?.removeView(it) }
        canvas.fingerSettings = fingers; canvas.editableLines = editable; canvas.onRefused = refused; canvas.onStrokeEnded = ended; canvas.onRawEvent = raw; canvas.symmetryGuide = null
    }
    private fun later(ms: Long, then: () -> Unit) { ui.postDelayed({ if (active) then() }, ms) }

    private class P(val x: Float, val y: Float)
    private fun path(n: Int, f: (Float) -> P) = List(n + 1) { f(it / n.toFloat()) }
    private fun wobble(t: Float) = .006f * w * sin(t * 23f)
    private fun line() = path(40) { P(w * (.25f + .5f * it), h * (.36f + .12f * it) + wobble(it)) }
    private fun circle(cx: Float = .5f, cy: Float = .45f, r: Float = .22f) = path(70) { val a = -1.2 + it * 6.35; P(w * cx + (w * r + wobble(it)) * cos(a).toFloat(), w * r * .96f * sin(a).toFloat() + h * cy) }
    private fun box() = corners(.24f to .32f, .77f to .325f, .765f to .56f, .235f to .555f, .242f to .33f)
    private fun curve() = path(60) { P(w * (.22f + .56f * it), h * .45f + .16f * w * sin(it * 2 * PI).toFloat() + wobble(it)) }
    private fun corners(vararg c: Pair<Float, Float>) = path(80) { t ->
        val k = (t * (c.size - 1)).coerceAtMost(c.size - 1.001f); val i = k.toInt(); val f = k - i
        P(w * (c[i].first + (c[i + 1].first - c[i].first) * f) + wobble(t), h * (c[i].second + (c[i + 1].second - c[i].second) * f) + wobble(t) * .6f) }

    /** [p] at [ms], the pen held trembling for [still], then taken [drag] further in [dragMs] and lifted. */
    private fun draw(p: List<P>, ms: Long, still: Long, drag: List<P> = emptyList(), dragMs: Long = 900, then: () -> Unit) {
        canvas.getLocationInWindow(at)
        val t0 = SystemClock.uptimeMillis() + 60
        val end = p.last()
        val all = ArrayList<Pair<Long, P>>()
        p.forEachIndexed { i, q -> all += (ms * i / p.lastIndex) to q }
        var t = ms
        while (t < ms + still) { t += 40; all += t to P(end.x + 1.2f * sin(t / 70f), end.y + 1.2f * cos(t / 90f)) }
        drag.forEachIndexed { i, q -> all += (t + dragMs * (i + 1) / drag.size) to P(end.x + q.x, end.y + q.y) }
        val up = all.last().first + if (drag.isEmpty()) 10 else 250
        all += up to all.last().second
        all.forEachIndexed { i, (dt, q) -> ui.postAtTime({ if (active) {
            val action = if (i == 0) MotionEvent.ACTION_DOWN else if (i == all.lastIndex) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            val coords = arrayOf(MotionEvent.PointerCoords().apply { x = q.x + at[0]; y = q.y + at[1]; pressure = .35f + .3f * sin(minOf(1f, dt / ms.toFloat()) * PI).toFloat(); size = .02f })
            val e = MotionEvent.obtain(t0, t0 + dt, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
            penDown = i < all.lastIndex; if (i == 0) { sent = 0; came = 0 }; sent++
            try { canvas.rootView.dispatchTouchEvent(e) } finally { e.recycle() }
            if (i == 0 && !canvas.strokeInProgress) heard += "the touch began no stroke; it went to ${taker(coords[0].x, coords[0].y)}, tool ${canvas.tool?.javaClass?.simpleName}"
            dot?.let { it.alpha = if (action == MotionEvent.ACTION_UP) 0f else .8f; it.x = coords[0].x - it.width / 2f; it.y = coords[0].y - it.height / 2f }
            if (i == all.lastIndex) settled(then)
        } }, t0 + dt) }
    }

    /** The ink has gone the whole of its way, however slow the phone. */
    private fun settled(then: () -> Unit) { later(300) { if (canvas.strokeInProgress) settled(then) else later(900, then) } }

    /** Who holds the touch now, down through the window. */
    private fun taker(x: Float, y: Float): String {
        var v: View = canvas.rootView; val path = ArrayList<String>(); var px = x; var py = y
        while (true) {
            path += v.javaClass.simpleName
            val g = v as? ViewGroup ?: break
            px += g.scrollX; py += g.scrollY
            val c = (g.childCount - 1 downTo 0).map { g.getChildAt(it) }.firstOrNull { it.visibility == View.VISIBLE && px >= it.x && px < it.x + it.width && py >= it.y && py < it.y + it.height } ?: break
            px -= c.x; py -= c.y; v = c
        }
        return path.takeLast(4).joinToString(" > ")
    }

    private fun page(then: (BenchPage) -> Unit) = canvas.benchState { s, why -> if (active) {
        if (s == null) heard += "could not read the page: $why"
        later(0) { then(BenchPage(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1)) }
    } }
    private fun undo(then: () -> Unit) { canvas.undo(); later(700, then) }
    private fun redo(then: () -> Unit) { canvas.redo(); later(700, then) }

    private fun fresh(b: BrushPreset, lines: Boolean, then: () -> Unit) = canvas.benchFreshDrawing { later(600) {
        canvas.symmetryGuide = null; canvas.tool = null; canvas.colorArgb = 0xFFB03020.toInt(); canvas.editableLines = lines; canvas.preset = b
        heard.clear(); later(300, then)
    } }

    private fun report(name: String, problems: List<String>, n: JSONObject) {
        if (problems.isNotEmpty()) failed++
        Log.i(BenchRunner.TAG, JSONObject().put("shape", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("numbers", n).toString())
    }

    /** What the page is compared by: how far the furthest pixel is, 0..255. */
    private fun BenchPage.off(o: BenchPage): Int {
        var most = 0
        for (k in tiles.keys + o.tiles.keys) { val a = tiles[k]; val b = o.tiles[k]
            for (i in 0 until Tiles.SIZE * Tiles.SIZE * 4) most = maxOf(most, abs(((a?.get(i) ?: 0).toInt() and 255) - ((b?.get(i) ?: 0).toInt() and 255))) }
        return most
    }

    private fun becomes(name: String, b: BrushPreset, lines: Boolean, p: List<P>, drag: List<P> = emptyList(), guide: Guide.Symmetry? = null, then: () -> Unit) = fresh(b, lines) {
        canvas.symmetryGuide = guide
        val wet = b.media?.medium == MEDIUM_WET
        // Something under it, so what comes back is more than an empty page.
        draw(path(20) { P(w * (.3f + .4f * it), h * .5f) }, 300, 0) { page { before ->
            draw(p, 420, 1500, drag) { page { shape -> undo { page { rough -> undo { page { gone -> redo { page { rough2 -> redo { page { shape2 ->
                val problems = ArrayList<String>()
                if (shape.undo != before.undo + 2) problems += "${shape.undo - before.undo} steps for a stroke and its shape"
                if (rough.undo != before.undo + 1 || gone.undo != before.undo) problems += "undo went to ${rough.undo - before.undo}, then ${gone.undo - before.undo}"
                if (shape.off(rough) < 40) problems += "the shape looks like the hand's stroke"
                if (rough.off(gone) < 40) problems += "the first undo did not bring the hand's stroke back"
                // Water runs by the clock, so a wash is only asked to be in its place again.
                if (!wet) {
                    if (gone.off(before) > 1) problems += "after two undos the page is off by ${gone.off(before)}"
                    if (rough2.off(rough) > 1) problems += "redo of the hand's stroke is off by ${rough2.off(rough)}"
                    if (shape2.off(shape) > 1) problems += "redo of the shape is off by ${shape2.off(shape)}"
                }
                val a = shape.box; val c = shape2.box
                if (a == null || c == null || a.indices.any { abs(a[it] - c[it]) > 30 }) problems += "the shape came back elsewhere"
                if (heard.isNotEmpty()) problems += heard.distinct().take(3).joinToString(" / ")
                report(name, problems, JSONObject().put("steps", shape.undo - before.undo).put("box", a?.toList().toString()).put("roughBox", rough.box?.toList().toString())
                    .put("offGone", gone.off(before)).put("offRough", rough2.off(rough)).put("offShape", shape2.off(shape)))
                then()
            } } } } } } } } } }
        } }
    }

    /**
     * JB-2.11c: the shape that stays, from the very same points: the old way and by way of the quick line, twice in turn, then
     * a shape one pixel wider. The old way twice must be alike and the wider one must not, or nothing was compared.
     */
    private fun same(b: BrushPreset, then: () -> Unit) {
        PasteSpacing.fixed = 1.0
        val got = ArrayList<BenchPage>(); val ms = ArrayList<Long>()
        fun ring(k: Float): List<PenSample> = List(120) { i -> val a = i * 2 * PI / 119
            val (x, y) = canvas.view.screenToDoc(w * .5f + w * k * cos(a).toFloat(), h * .42f + w * k * sin(a).toFloat())
            PenSample(x, y, i * 8.0, pressure = .45f + .15f * sin(a).toFloat()) }
        fun go(i: Int) {
            if (i == 5) {
                val again = got[0].off(got[2]); val now = maxOf(got[0].off(got[1]), got[2].off(got[3])); val other = got[0].off(got[4])
                val problems = ArrayList<String>()
                if (got[1].box == null) problems += "nothing was painted"
                if (again > 1) problems += "the old way twice is off by $again: nothing was compared"
                if (now > again) problems += "what stays is off by $now (the old way twice: $again)"
                if (other < 8) problems += "a wider shape looks the same: nothing was compared"
                if (heard.isNotEmpty()) problems += heard.distinct().take(3).joinToString(" / ")
                PasteSpacing.fixed = null
                report("same shape in ${b.name}", problems, JSONObject().put("newOld", now).put("oldOld", again).put("wider", other).put("newTwice", got[1].off(got[3]))
                    .put("ms", ms.toString()).put("steps", got.map { it.undo }.toString()).put("box", got[0].box?.toList().toString()))
                then(); return
            }
            fresh(b, false) {
                val moves = List(12) { ring(.18f + .01f * it) }
                val t0 = SystemClock.uptimeMillis()
                canvas.benchShape(moves, ring(if (i == 4) .29f + 1f / w else .29f), quick = i == 1 || i == 3, seed = 123_456L) {
                    ms += SystemClock.uptimeMillis() - t0
                    later(900) { page { got += it; go(i + 1) } }
                }
            }
        }
        go(0)
    }

    /** The same drag by hand, with the quick line and without: how many drawings the hand saw ("settled" in the log). */
    private fun pace(b: BrushPreset, drag: List<P>, then: () -> Unit) {
        fun go(i: Int) {
            if (i == 4) { ShapeDraft.on = true; then(); return }
            fresh(b, false) {
                ShapeDraft.on = i == 0 || i == 3
                Log.i(BenchRunner.TAG, "shape pace ${b.name}: ${if (ShapeDraft.on) "new" else "old"}")
                draw(path(20) { P(w * (.3f + .4f * it), h * .5f) }, 300, 0) { draw(circle(), 420, 1500, drag, 2000) { go(i + 1) } }
            }
        }
        go(0)
    }

    private fun stays(name: String, b: BrushPreset, p: List<P>, ms: Long, then: () -> Unit) = fresh(b, true) {
        page { before -> draw(p, ms, 1500) { page { after ->
            report(name, if (after.undo == before.undo + 1) emptyList() else listOf("${after.undo - before.undo} steps for one stroke"), JSONObject().put("steps", after.undo - before.undo))
            then()
        } } }
    }

    fun start() {
        // The paths are made for the page's size: the first one waits until there is one.
        if (canvas.width == 0 || canvas.height == 0) { later(100) { start() }; return }
        canvas.onRefused = { heard += it; refused?.invoke(it) }
        canvas.onRawEvent = { came++; raw?.invoke(it) }
        canvas.onStrokeEnded = {
            if (penDown) heard += "ended under the pen after $came of $sent events had come by " + Throwable().stackTrace.filter { "joycreator" in it.className }.drop(1).take(7).joinToString(" < ") { it.methodName + ":" + it.lineNumber }
            ended?.invoke()
        }
        val all = BrushLibrary.builtIn()
        val ink = all.first { it.id == "joybrush.ink" }
        val drag = path(20) { P(.10f * w * it, .05f * h * it) }
        val steps = ArrayDeque<(() -> Unit) -> Unit>()
        if (same) {
            val fine = path(140) { P(-.12f * w * it, .05f * h * it) }
            val heavy = listOf("media:dry:Proto Pencil", "media:dry:2B", "media:paste:All-round", "media:paste:Palette knife 1", "media:paste:Fan blender")
                .mapNotNull { id -> all.firstOrNull { it.id == id } }
            for (b in heavy) steps += { n -> pace(b, fine, n) }
            all.firstOrNull { it.id == "media:wet:All-round" }?.let { b -> steps += { n -> pace(b, fine, n) } }
            steps += { n -> pace(ink, fine, n) }
            for (b in heavy) steps += { n -> same(b, n) }
        } else if (film) {
            dot = View(canvas.context).also { v ->
                v.background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x5500BCD4); setStroke(3, 0xFF00BCD4.toInt()) }
                v.alpha = 0f
                val d = (26 * canvas.resources.displayMetrics.density).toInt()
                (canvas.rootView as ViewGroup).addView(v, ViewGroup.LayoutParams(d, d))
            }
            val fat = ink.let { it.copy(size = it.size.copy(base = 9f)) }
            val pencil = all.first { it.media != null && it.media?.medium != MEDIUM_WET }
            fun show(b: BrushPreset, p: () -> List<P>, d: () -> List<P> = { emptyList() }, undo: Boolean = false) { steps += { n -> fresh(b, b === fat) {
                draw(p(), 1100, 1500, d(), 1500) { if (undo) undo { later(700) { undo { later(500, n) } } } else later(500, n) } } } }
            show(fat, { circle() }, { path(30) { P(-.10f * w * it, .05f * h * it) } }, undo = true)
            show(fat, { box() }, { path(30) { P(-.09f * w * it, .06f * h * it) } })
            show(fat, { line() }, { path(30) { P(-.05f * w * it, -.22f * h * it) } })
            show(fat, { curve() })
            show(pencil, { circle(r = .26f) }, undo = true)
        } else {
            steps += { n -> becomes("line, kept as a line", ink, true, line(), then = n) }
            steps += { n -> becomes("circle, sized and turned", ink, true, circle(), drag, then = n) }
            steps += { n -> becomes("box, as paint", ink, false, box(), drag, then = n) }
            steps += { n -> becomes("curve, as paint", ink, false, curve(), then = n) }
            steps += { n -> becomes("circle in a mirror", ink, true, circle(cx = .7f, r = .12f), guide = canvas.view.let { v -> val (ax, ay) = v.screenToDoc(w / 2, 0f); val (bx, by) = v.screenToDoc(w / 2, h); Guide.Symmetry(Pt(ax.toDouble(), ay.toDouble()), Pt(bx.toDouble(), by.toDouble())) }, then = n) }
            for (b in all.filter { it.id != ink.id && !it.id.contains("eras") && it.blend != "erase" }.distinctBy { listOf(it.engine, it.media?.medium) }
                .filter { it.engine !in listOf("fill", "smudge", cc.joycreator.joybrush.core.brush.ENGINE_PUSH) })
                steps += { n -> becomes("circle in ${b.name}", b, false, circle(), drag, then = n) }
            steps += { n -> stays("a written o", ink, path(20) { val a = it * 6.4; val r = 4 * canvas.resources.displayMetrics.xdpi / 25.4f; P(.5f * w + r * cos(a).toFloat(), .4f * h + r * sin(a).toFloat()) }, 250, n) }
            steps += { n -> stays("a slow careful line", ink, path(300) { P(w * (.4f + .22f * it), h * .4f) }, 5200, n) }
            steps += { n -> canvas.fingerSettings = FingerModes.SHIPPED.first { it.id == FingerModes.KIDS }.settings; stays("Kids", ink, circle(), 420) { canvas.fingerSettings = fingers; n() } }
            steps += { n -> canvas.fingerSettings = fingers.copy(shapeHoldMs = 0); stays("switched off", ink, circle(), 420) { canvas.fingerSettings = fingers; n() } }
        }
        fun next() {
            if (!active) return
            val run = steps.removeFirstOrNull() ?: run {
                Log.i(BenchRunner.TAG, "${if (film) "film" else "shape"} TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished(); return
            }
            run { later(300) { next() } }
        }
        next()
    }
}
