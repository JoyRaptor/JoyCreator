package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.chrome.KnifeFlip
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.input.PenSlot
import cc.joycreator.joybrush.core.input.PenTrick
import cc.joycreator.joybrush.core.input.PenTricksSettings
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * `jb_bench penbuttons` (W1-P030, W1-P031): what the pen's side button and remote button do when Android sends their events.
 * The hovering pen's events go through the whole window as Android's do. Keys are sent the same way, and then for real:
 * the log says `penkey <code>` or `penlong <code>` and the script outside presses it (`adb shell input keyevent`).
 * One JSON line each. The person's brush settings and recent colours are put back at the end.
 */
class PenButtonBench(private val canvas: JbCanvasView, private val screen: Screen, private val finished: () -> Unit) {

    /** What only the drawing screen can say or do. Main thread. */
    interface Screen {
        var slots: PenTricksSettings
        /** Remembers the saved brush settings and colours; the answer puts them back. */
        fun keep(): () -> Unit
        fun brushes(): List<BrushPreset>
        fun take(b: BrushPreset)
        fun recentColours(newestFirst: List<Int>)
        fun selectBoard(id: String)
        val playing: Boolean
        val onion: Boolean
    }

    private class Stopped : RuntimeException()

    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var active = true
    private var putBack: (() -> Unit)? = null
    private var failed = 0
    private var hovering = false

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() { active = false; putBack?.invoke(); putBack = null }

    fun start() {
        putBack = screen.keep()
        thread(name = "pen-button-bench") {
            try { run() } catch (_: Stopped) { return@thread } catch (e: Throwable) { check("the bench itself", listOf("stopped: $e")) }
            ui.post { if (active) { Log.i(BenchRunner.TAG, "penbuttons TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished() } }
        }
    }

    // ── small steps, one after another on this bench's own thread ──

    private fun <T> main(f: () -> T): T {
        if (!active) throw Stopped()
        val task = FutureTask(f)
        ui.post(task)
        return task.get(40, TimeUnit.SECONDS)
    }
    private fun rest(ms: Long) { Thread.sleep(ms); if (!active) throw Stopped() }

    private fun page(pixels: Boolean = false): BenchPage {
        var got: BenchPage? = null
        val ready = CountDownLatch(1)
        main { canvas.benchState(readPixels = pixels) { s, _ -> got = BenchPage(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1); ready.countDown() } }
        ready.await(40, TimeUnit.SECONDS)
        if (!active) throw Stopped()
        return got ?: error("the page could not be read")
    }
    private fun steps() = page().undo

    private fun fresh(b: BrushPreset, slots: Map<PenSlot, PenTrick> = emptyMap()) {
        val ready = CountDownLatch(1)
        main { canvas.benchFreshDrawing { ready.countDown() } }
        ready.await(40, TimeUnit.SECONDS)
        rest(500)
        main { canvas.tool = null; screen.slots = PenTricksSettings(PenTricksSettings.DEFAULTS + slots); screen.take(b) }
        rest(400)
    }

    private fun knob(): Float? = main { canvas.preset?.let { p -> KnifeFlip.nextPosition(p)?.let { 1f - it } } }

    private fun pen(action: Int, x: Float, y: Float, button: Boolean, down: Long, at: Long, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
        val spot = IntArray(2); canvas.getLocationInWindow(spot)
        val touch = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x + spot[0]; this.y = y + spot[1]; pressure = if (touch) .5f else 0f; size = .02f })
        val e = MotionEvent.obtain(down, at, action, 1, props, coords, 0, if (button) MotionEvent.BUTTON_STYLUS_PRIMARY else 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { if (touch) canvas.rootView.dispatchTouchEvent(e) else canvas.rootView.dispatchGenericMotionEvent(e) } finally { e.recycle() }
    }
    private fun hover(action: Int, button: Boolean, at: Long? = null) {
        val now = at ?: SystemClock.uptimeMillis()
        pen(action, canvas.width * .55f, canvas.height * .6f, button, now, now)
        hovering = action != MotionEvent.ACTION_HOVER_EXIT
    }
    private fun near() { if (!hovering) { main { hover(MotionEvent.ACTION_HOVER_ENTER, false) }; rest(40) } }
    private fun away() { if (hovering) main { hover(MotionEvent.ACTION_HOVER_EXIT, false) } }

    /**
     * The side button pressed [times] times for [ms] over the page, as Android tells it: the press, the hover while it is
     * down, the release. Every event says when it happened, so a slow phone's screen changes nothing.
     */
    private fun side(ms: Long, times: Int = 1) {
        near(); rest((ms + 80) * times)
        main {
            var t = SystemClock.uptimeMillis() - (ms + 80) * times
            repeat(times) {
                hover(MotionEvent.ACTION_BUTTON_PRESS, true, t)
                for (g in 0 until ms step 20) hover(MotionEvent.ACTION_HOVER_MOVE, true, t + g)
                hover(MotionEvent.ACTION_BUTTON_RELEASE, false, t + ms); hover(MotionEvent.ACTION_HOVER_MOVE, false, t + ms + 5)
                t += ms + 80
            }
        }
    }

    /** A short stroke; [button] says for which of its 30 moves the button is down, [between] runs half way. Times are the same every time. */
    private fun stroke(y: Float, button: (Int) -> Boolean = { false }, between: () -> Unit = {}) {
        away()
        val t0 = SystemClock.uptimeMillis()
        for (i in 0..31) {
            main { pen(if (i == 0) MotionEvent.ACTION_DOWN else if (i == 31) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE,
                canvas.width * (.3f + .012f * minOf(i, 30)), canvas.height * y, button(i), t0, t0 + i * 9L) }
            if (i == 15) between()
        }
        rest(700)
    }

    private fun key(code: Int, ms: Long): Boolean {
        val t0 = SystemClock.uptimeMillis()
        val took = main { canvas.rootView.dispatchKeyEvent(KeyEvent(t0, t0, KeyEvent.ACTION_DOWN, code, 0)) }
        rest(ms)
        main { canvas.rootView.dispatchKeyEvent(KeyEvent(t0, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0)) }
        return took
    }

    private fun check(name: String, problems: List<String>, vararg numbers: Pair<String, Any?>) {
        if (problems.isNotEmpty()) failed++
        val n = JSONObject(); for ((k, v) in numbers) n.put(k, v.toString())
        Log.i(BenchRunner.TAG, JSONObject().put("penbutton", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("numbers", n).toString())
    }
    private fun wrong(vararg cases: Pair<Boolean, String>) = cases.filter { it.first }.map { it.second }

    private fun BenchPage.off(o: BenchPage): Int {
        var most = 0
        for (k in tiles.keys + o.tiles.keys) { val a = tiles[k]; val b = o.tiles[k]
            for (i in 0 until Tiles.SIZE * Tiles.SIZE * 4) most = maxOf(most, abs(((a?.get(i) ?: 0).toInt() and 255) - ((b?.get(i) ?: 0).toInt() and 255))) }
        return most
    }

    private fun animation(): String {
        main { canvas.editBoards { d ->
            val s = (minOf(480, (minOf(canvas.pageWidth, canvas.pageHeight) * 0.8).toInt()) / 8) * 8; var n = 0
            BoardDocumentOps.createAnimation(d, "Bench animation", RectPx((canvas.pageWidth - s) / 2, (canvas.pageHeight - s) / 2, s, s)) { "bench-board-${++n}" }
        } }
        var id: String? = null
        val ready = CountDownLatch(1)
        main { canvas.benchState(readPixels = false) { st, _ -> id = st?.doc?.boards?.lastOrNull { it.kind == BoardKind.ANIMATION }?.id; ready.countDown() } }
        ready.await(40, TimeUnit.SECONDS)
        rest(500)
        val made = id ?: error("no animation board")
        main { screen.selectBoard(made) }
        rest(300)
        return made
    }

    private fun run() {
        while (main { canvas.width == 0 || canvas.height == 0 }) rest(100)
        val ink = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }
        val knife = main { screen.brushes().first { KnifeFlip.nextPosition(it) != null } }
        val red = 0xFFB03020.toInt(); val blue = 0xFF2040C0.toInt()

        // ── the side button (P030) ──
        fresh(knife)
        val k0 = knob(); side(120); rest(200); val k1 = knob(); side(120); rest(200); val k2 = knob()
        check("side button flips the knife and back", wrong((k0 == null) to "no knife in hand", (k1 == k0) to "one press changed nothing", (k2 != k0) to "a second press did not go back"),
            "brush" to knife.name, "before" to k0, "once" to k1, "twice" to k2)
        side(1000); rest(500); val held = knob()
        check("side button held is not a press", wrong((held != k2) to "holding flipped the knife"), "before" to k2, "after" to held)
        near(); main { hover(MotionEvent.ACTION_BUTTON_PRESS, true); hover(MotionEvent.ACTION_HOVER_EXIT, true) }; rest(300); near(); rest(300); val gone = knob()
        side(120); rest(200); val after = knob()
        check("the pen leaves with the button down", wrong((gone != k2) to "that flipped the knife", (after == k2) to "the next press did nothing"), "before" to k2, "gone" to gone, "after" to after)
        away()

        fresh(ink)
        val d0 = steps(); side(120); rest(500); val d1 = steps()
        check("side button with a brush that is no knife", wrong((d0 != d1) to "the page's steps changed", (main { canvas.preset?.id } != ink.id) to "the brush changed"), "steps" to d1 - d0)
        away()

        fresh(knife, mapOf(PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR))
        main { screen.recentColours(listOf(red, blue)); canvas.colorArgb = red }
        val s0 = knob(); side(60, times = 2); rest(700)
        val c1 = main { canvas.colorArgb }; val s1 = knob()
        side(60); val early = knob(); rest(700); val s2 = knob(); val c2 = main { canvas.colorArgb }
        check("two quick presses swap the colour, one still flips", wrong((c1 != blue) to "the colour did not swap", (s1 != s0) to "two presses flipped the knife",
            (early != s0) to "one press did not wait for a second", (s2 == s0) to "one press did not flip", (c2 != c1) to "one press changed the colour"),
            "colour" to c1?.let { Integer.toHexString(it) }, "knife" to "$s0 $s1 $early $s2")
        away()

        fresh(ink, mapOf(PenSlot.SIDE_PRESS to PenTrick.UNDO))
        stroke(.4f); val plain = page(true)
        main { canvas.undo() }; rest(500)
        stroke(.4f, button = { it in 10..16 }); rest(500); val pressed = page(true)
        check("the button pressed in the middle of a stroke", wrong((pressed.undo != plain.undo) to "${pressed.undo - plain.undo} steps different", (plain.off(pressed) > 1) to "the stroke is off by ${plain.off(pressed)}"),
            "off" to plain.off(pressed), "steps" to pressed.undo)

        fresh(knife)
        val h0 = knob(); val b0 = steps(); stroke(.45f, button = { true }); rest(500); val h1 = knob(); val b1 = steps()
        check("drawing with the button held down selects", wrong((h1 != h0) to "it also flipped the knife", (b1 != b0) to "it painted"), "steps" to b1 - b0, "tool" to main { canvas.tool?.javaClass?.simpleName })

        // ── the remote button (P031), sent through the window ──
        val keys = listOf(KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY)
        for (code in keys) {
            fresh(ink); stroke(.4f); val a = steps(); val took = key(code, 80); rest(600); val b = steps()
            check("remote press undoes, key $code", wrong(!took to "the screen did not take the key", (b != a - 1) to "${a - b} strokes undone"), "undone" to a - b)
        }
        fresh(ink); stroke(.4f); val r0 = steps()
        stroke(.5f, between = { key(KeyEvent.KEYCODE_HEADSETHOOK, 60) }); rest(600); val r1 = steps()
        check("remote press in the middle of a stroke", wrong((r1 != r0 + 1) to "${r1 - r0} steps instead of 1"), "steps" to r1 - r0)

        fresh(ink, mapOf(PenSlot.REMOTE_HOLD to PenTrick.PLAY_PAUSE, PenSlot.REMOTE_DOUBLE to PenTrick.ONION))
        animation()
        val u0 = steps()
        key(KeyEvent.KEYCODE_HEADSETHOOK, 800); rest(500); val playing = main { screen.playing }
        key(KeyEvent.KEYCODE_HEADSETHOOK, 800); rest(500); val stopped = !main { screen.playing }
        key(KeyEvent.KEYCODE_HEADSETHOOK, 60); rest(80); key(KeyEvent.KEYCODE_HEADSETHOOK, 60); rest(700); val onion = main { screen.onion }
        val u1 = steps()
        check("remote held plays and stops, two presses show onion skin", wrong(!playing to "holding did not play", !stopped to "holding again did not stop",
            !onion to "two presses did not show onion skin", (u1 != u0) to "something was undone"), "undone" to u0 - u1)

        fresh(ink, PenSlot.entries.associateWith { PenTrick.NONE })
        stroke(.4f); val o0 = steps(); val taken = key(KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY, 80); side(120); rest(600); val o1 = steps()
        check("everything off", wrong(taken to "the screen took the key", (o1 != o0) to "something was undone"), "undone" to o0 - o1)
        away()

        // ── and pressed from outside, through Android ──
        // Android learned the stylus button's own key in version 14; an older phone cannot send it.
        for (code in keys.filter { it != KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY || android.os.Build.VERSION.SDK_INT >= 34 }) {
            fresh(ink); stroke(.4f); val a = steps()
            Log.i(BenchRunner.TAG, "penkey $code")
            val undone = waitFor { steps() == a - 1 }
            check("Android's own key $code undoes", wrong(!undone to "nothing was undone in 30 s"))
        }
        fresh(ink, mapOf(PenSlot.REMOTE_HOLD to PenTrick.PLAY_PAUSE)); animation()
        Log.i(BenchRunner.TAG, "penlong ${KeyEvent.KEYCODE_HEADSETHOOK}")
        val played = waitFor { main { screen.playing } }
        check("Android's own long press plays", wrong(!played to "nothing played in 30 s"))
    }

    private fun waitFor(done: () -> Boolean): Boolean { repeat(60) { if (done()) return true; rest(500) }; return false }
}
