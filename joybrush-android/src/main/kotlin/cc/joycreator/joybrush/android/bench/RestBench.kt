package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.input.FingerModes
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * `jb_bench rest`: a full page of handwriting ([LINES] x [WORDS] x [LETTERS] letters) with a hand resting on the glass, sent
 * through the whole window, in Draw, Present and Kids, right- and left-handed. The palm lands before, during or after the pen,
 * goes down the page with it, rolls, puts a knuckle down; now and then the pen lifts for a moment inside a word. The page must
 * be the one the same pen writes with no hand there, letter for letter and pixel for pixel, and must not move by itself. Then
 * a line of writing with one brush of every kind, erasers among them. One JSON line each. Never saves over anything.
 */
class RestBench(private val canvas: JbCanvasView, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val editableBefore = canvas.editableLines
    private val fingersBefore = canvas.fingerSettings
    private var active = true
    private var failed = 0
    private val heard = ArrayList<String>()
    private val w get() = canvas.width.toFloat()
    private val h get() = canvas.height.toFloat()
    private val at = IntArray(2)

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false; ui.removeCallbacksAndMessages(null)
        canvas.onRefused = refusedBefore; canvas.editableLines = editableBefore; canvas.fingerSettings = fingersBefore
    }
    private fun later(ms: Long = 400, then: () -> Unit) { ui.postDelayed({ if (active) then() }, ms) }

    /** The glass: the pen is pointer 0, the hand's contacts 1 to 3. Every event goes in at the window. */
    private var clock = 0L
    private var downAt = 0L
    private val on = java.util.TreeMap<Int, Pair<Float, Float>>()
    private fun say(action: Int, id: Int) {
        val ids = on.keys.toList()
        val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply {
            this.id = ids[i]; toolType = if (ids[i] == 0) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(ids.size) { i -> MotionEvent.PointerCoords().apply {
            val p = on.getValue(ids[i]); x = p.first + at[0]; y = p.second + at[1]; pressure = if (ids[i] == 0) .5f else 1f; size = .05f } }
        if (action == MotionEvent.ACTION_DOWN) downAt = clock
        val which = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT else 0
        val source = if (0 in on) InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_TOUCHSCREEN
        val e = MotionEvent.obtain(downAt, clock, action or which, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
        try { canvas.rootView.dispatchTouchEvent(e) } finally { e.recycle() }
        if (id == 0) clock += 4   // the hand's events take no time from the pen: it writes at the same pace with one and without
    }
    private fun down(id: Int, x: Float, y: Float) {
        on[id] = x.coerceIn(2f, w - 2) to y.coerceIn(2f, h - 2)
        say(if (on.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, id)
    }
    private fun move(id: Int, x: Float, y: Float) { on[id] = x.coerceIn(2f, w - 2) to y.coerceIn(2f, h - 2); say(MotionEvent.ACTION_MOVE, id) }
    private fun up(id: Int) { if (id !in on) return; say(if (on.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, id); on.remove(id) }

    /** [lines] lines of writing. [side]: 1 a right hand, -1 a left one, 0 none. */
    private fun write(lines: Int, side: Int, then: () -> Unit) {
        val r = Random(5)
        canvas.getLocationInWindow(at)
        val x0 = .2f * w; val y0 = .18f * h
        val dw = .62f * w / WORDS; val dl = dw * .8f / LETTERS; val dy = .55f * h / LINES
        fun line(i: Int) {
            if (i == lines) { later(700, then); return }
            clock = maxOf(clock + 900, SystemClock.uptimeMillis())
            val y = y0 + i * dy
            val lands = r.nextInt(3)
            fun palm(x: Float) { if (side == 0) return; down(1, x + side * .16f * w, y + .10f * h); if (i % 2 == 0) down(2, x + side * .22f * w, y + .15f * h) }
            if (lands == 0) { palm(x0); if (side != 0) for (k in 1..8) move(1, on.getValue(1).first + 1, on.getValue(1).second + 5) }
            for (word in 0 until WORDS) for (letter in 0 until LETTERS) {
                val x = x0 + word * dw + letter * dl
                val wobble = r.nextFloat(); val knuckle = r.nextInt(12) == 0
                down(0, x, y)
                for (k in 1..5) {
                    move(0, x + dl * .5f * sin(k * 1.2f + wobble), y - dy * .3f * (1 - cos(k * 1.2f)))
                    if (side != 0 && k == 2) {
                        if (lands == 1 && word == 0 && letter == 0) palm(x)
                        if (1 in on) move(1, x + side * .16f * w, y + .10f * h + 3 * wobble)
                        if (knuckle && 3 !in on) down(3, x + side * .12f * w, y + .13f * h)
                    }
                }
                up(0)
                if (lands == 2 && word == 0 && letter == 0) { clock += 90; palm(x) }
                if (side != 0) { if (1 in on) move(1, on.getValue(1).first + 2, on.getValue(1).second + 1); if (wobble < .3f) up(3) }
                clock += if (letter == LETTERS - 1) 350L else 60L
            }
            for (id in 3 downTo 1) up(id)
            canvas.queueEvent { ui.post { if (active) line(i + 1) } }
        }
        line(0)
    }

    private fun page(then: (BenchPage?) -> Unit) = canvas.benchState { s, why -> if (active) {
        if (s == null) heard += "could not read the page: $why"
        later(0) { then(s?.let { BenchPage(it.planes["visible"].orEmpty(), it.undoDepth) }) }
    } }

    private fun fresh(brush: BrushPreset, under: Boolean, then: () -> Unit) = canvas.benchFreshDrawing { later(700) {
        canvas.symmetryGuide = null; canvas.tool = null; canvas.colorArgb = 0xFFB03020.toInt()
        canvas.editableLines = brush.id == INK
        fun ready() { canvas.preset = brush; heard.clear(); later(300, then) }
        if (!under) ready() else {
            // Something to rub out: broad strokes under the writing.
            canvas.preset = BrushLibrary.builtIn().first { it.id == INK }.let { it.copy(size = it.size.copy(base = 60f)) }
            write(1, 0) { ready() }
        }
    } }

    private fun report(name: String, problems: List<String>, numbers: JSONObject) {
        if (problems.isNotEmpty()) failed++
        Log.i(BenchRunner.TAG, JSONObject().put("rest", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("numbers", numbers).toString())
        Log.i(BenchRunner.TAG, "restShot ${name.replace(Regex("[^A-Za-z]+"), "_").lowercase()}")
    }

    fun start() {
        canvas.onRefused = { heard += it; refusedBefore?.invoke(it) }
        val steps = ArrayDeque<(() -> Unit) -> Unit>()
        val brushes = BrushLibrary.builtIn()
        // The app's own ink, at the size the tool strip shows: a palm called off the strip's brush button gives that size back.
        val ink = canvas.preset?.takeIf { it.id == INK } ?: brushes.first { it.id == INK }
        var alone: BenchPage? = null
        steps += { n -> written("no hand", ink, LINES, 0, null) { alone = it; n() } }
        for (m in FingerModes.SHIPPED) for (side in listOf(1, -1)) steps += { n ->
            canvas.fingerSettings = m.settings
            written("${m.name}, ${if (side > 0) "right" else "left"} hand", ink, LINES, side, alone) { canvas.fingerSettings = fingersBefore; n() }
        }
        for (b in brushes.filter { it.id != INK }.distinctBy { listOf(it.engine, it.media?.medium, it.id.contains("eras")) }) steps += { n ->
            // Twice with no hand first: a brush with chance or water in it is not the same twice, and no more is asked of it.
            written("${b.name}, no hand", b, 1, 0, null) { one -> written("${b.name}, no hand again", b, 1, 0, null) { two ->
                written(b.name, b, 1, 1, one, if (one != null && two != null) two.worst(one) else 0) { n() } } }
        }
        fun next() {
            if (!active) return
            val run = steps.removeFirstOrNull() ?: run {
                Log.i(BenchRunner.TAG, "rest TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished(); return
            }
            run { later(2500) { next() } }
        }
        next()
    }

    private fun written(name: String, brush: BrushPreset, lines: Int, side: Int, same: BenchPage?, chance: Int = 0, then: (BenchPage?) -> Unit) {
        val erases = brush.id.contains("eras") || brush.name.contains("eras", true) || brush.engine == cc.joycreator.joybrush.core.brush.ENGINE_PUSH
        fresh(brush, erases) {
            page { before ->
                val was = listOf(canvas.view.panX, canvas.view.panY, canvas.view.zoom, canvas.view.rotation)
                write(lines, side) { page { p ->
                    // One line, or one step to undo, for each letter: a mark a palm began and that was called off is neither.
                    val marks = if (brush.id == INK) canvas.lineSnapshot.planes.values.flatten().size else (p?.undo ?: 0) - (before?.undo ?: 0)
                    val letters = lines * WORDS * LETTERS
                    val now = listOf(canvas.view.panX, canvas.view.panY, canvas.view.zoom, canvas.view.rotation)
                    val problems = ArrayList<String>()
                    if (marks != letters) problems += "$marks marks for $letters letters"
                    if (now != was) problems += "the page went from $was to $now"
                    if (p?.box == null || before == null) problems += "nothing is written"
                    if (heard.isNotEmpty()) problems += heard.distinct().take(3).joinToString(" / ")
                    val numbers = JSONObject().put("marks", marks).put("letters", letters).put("box", p?.box?.toList().toString())
                    if (p != null && same != null) {
                        val off = p.worst(same); numbers.put("off", off).put("chance", chance)
                        // Real paint flows by the clock, so there it is the place that must agree, not the pixel.
                        if (brush.media == null && off > maxOf(1, chance + chance / 2)) problems += "not the page written with no hand there: off by $off of 255"
                        val a = p.box; val b = same.box
                        if (a != null && b != null && a.indices.any { abs(a[it] - b[it]) > 30 }) problems += "paint where the pen never was: ${a.toList()} for ${b.toList()}"
                    }
                    report(name, problems, numbers)
                    then(p)
                } }
            }
        }
    }

    private fun BenchPage.worst(o: BenchPage): Int {
        var most = 0
        for (k in tiles.keys + o.tiles.keys) { val a = tiles[k]; val b = o.tiles[k]
            for (i in 0 until Tiles.SIZE * Tiles.SIZE * 4) most = maxOf(most, abs(((a?.get(i) ?: 0).toInt() and 255) - ((b?.get(i) ?: 0).toInt() and 255))) }
        return most
    }

    private companion object { const val LINES = 24; const val WORDS = 6; const val LETTERS = 5; const val INK = "joybrush.ink" }
}
