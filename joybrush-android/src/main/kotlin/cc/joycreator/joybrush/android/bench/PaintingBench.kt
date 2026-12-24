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
import cc.joycreator.joybrush.core.chrome.ToolMemory
import java.io.File

/**
 * `jb_bench painting`: a whole picture painted by the app's own brushes from a list of pen strokes, for the store pictures
 * (SH2-g): what they show is paint JoyBrush made, never a picture laid on the page. The list is `bench/painting.txt` in the
 * app's own shared folder (tools/show/plan_painting.py writes it), one line each:
 *
 *     B <brush name or id>|<size px>|<rrggbb>     the brush from here on; the size is for a canvas 1080 px wide
 *     S x y p x y p ...                           one stroke: x and y in ten-thousandths of the canvas, p in hundredths
 *     W <ms>                                      wait: wet paint settles
 *
 * Paints on the bench's fresh drawing and saves nothing. "painting TOTAL strokes=.. refused=.." in the log at the end.
 */
class PaintingBench(private val canvas: JbCanvasView, private val holdMs: Long, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val linesBefore = canvas.editableLines
    private var active = true
    private var refused = 0
    private var painted = 0

    fun abort() { if (active) cleanup() }
    private fun cleanup() { active = false; ui.removeCallbacksAndMessages(null); canvas.onRefused = refusedBefore; canvas.editableLines = linesBefore }
    private fun later(ms: Long, then: () -> Unit) { ui.postDelayed({ if (active) then() }, ms) }

    fun start() {
        val file = File(canvas.context.getExternalFilesDir("bench"), "painting.txt")
        val jobs = if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
        if (jobs.isEmpty()) { end("nothing to paint in ${file.path}"); return }
        canvas.onRefused = { refused++; Log.w(BenchRunner.TAG, "painting refused: $it"); refusedBefore?.invoke(it) }
        if (!canvas.surfaceReady || canvas.width == 0) { later(300) { start() }; return }
        canvas.benchFreshDrawing { later(900) { canvas.editableLines = false; next(jobs, 0) } }
    }

    private fun next(jobs: List<String>, i: Int) {
        if (!active) return
        if (i == jobs.size) { end(null); return }
        val line = jobs[i]
        when (line[0]) {
            'B' -> { val (name, size, colour) = line.substring(2).split('|')
                val preset = find(name) ?: run { end("no brush '$name'"); return }
                canvas.preset = ToolMemory.sized(preset, size.toFloat() * canvas.width / 1080f, preset.opacity.base)
                canvas.colorArgb = 0xFF000000.toInt() or colour.trim().toInt(16)
                next(jobs, i + 1) }
            'W' -> later(line.substring(2).trim().toLong()) { next(jobs, i + 1) }
            else -> { stroke(line.substring(2).trim().split(' ').map { it.toFloat() }); painted++
                if (painted % 50 == 0) Log.i(BenchRunner.TAG, "painting $painted")
                rested { next(jobs, i + 1) } }
        }
    }

    private fun find(name: String): BrushPreset? = BrushLibrary.builtIn().let { all -> all.firstOrNull { it.id.equals(name, true) } ?: all.firstOrNull { it.name.equals(name, true) } }

    /** The paint has gone the whole of its way: the drawing thread has caught up and no stroke is open. */
    private fun rested(then: () -> Unit) { canvas.queueEvent { ui.post { if (active) { if (canvas.strokeInProgress) later(16) { rested(then) } else then() } } } }

    private fun stroke(v: List<Float>) {
        val n = v.size / 3; val base = SystemClock.uptimeMillis(); val held = canvas.tool; canvas.tool = null
        try {
            for (k in 0..n) {
                val i = minOf(k, n - 1)
                val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
                val at = arrayOf(MotionEvent.PointerCoords().apply { x = v[i * 3] / 10000f * canvas.width; y = v[i * 3 + 1] / 10000f * canvas.height
                    pressure = v[i * 3 + 2] / 100f; size = .02f })
                val action = if (k == 0) MotionEvent.ACTION_DOWN else if (k == n) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val e = MotionEvent.obtain(base, base + k * 8L, action, 1, props, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
                try { canvas.dispatchTouchEvent(e) } finally { e.recycle() }
            }
        } finally { canvas.tool = held }
    }

    private fun end(problem: String?) {
        Log.i(BenchRunner.TAG, "painting TOTAL strokes=$painted refused=$refused" + (problem?.let { " problem=$it" } ?: ""))
        later(holdMs) { Log.i(BenchRunner.TAG, "done"); cleanup(); finished() }
    }
}
