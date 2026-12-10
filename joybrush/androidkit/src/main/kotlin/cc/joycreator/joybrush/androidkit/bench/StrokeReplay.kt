package cc.joycreator.joybrush.androidkit.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Synthetic S Pen strokes for the debug replay (LEAD_PLAN_20261010 step 3): the same pen path every run, so a change
 * can be timed before and after on the phone. Samples are in VIEW pixels, at [HZ] like an EMR pen, and go through the
 * view's own [View.dispatchTouchEvent], so everything after the hardware is the real path (palm rules, smoothing,
 * dabbing, media, rendering).
 */
object StrokeReplay {
    const val HZ = 240.0

    /** One pen report: view px, pressure 0..1, tilt (rad from upright), orientation (rad), time from pen-down (ms). */
    class Sample(val x: Float, val y: Float, val pressure: Float, val tilt: Float, val orientation: Float, val tMs: Double)

    /** The named cases, each sized to the view. */
    fun case(name: String, w: Int, h: Int): List<Sample>? = when (name) {
        // The owner's complaint (Note 20, 2026-10-08): a large quick C. 270 degrees, radius 35% of the width, 120 ms.
        // The window patch's proof: a flick across ~1500 px in 120 ms lands in one or two frames, wider than the window.
        "wideFlick" -> line(w * 0.04f, h * 0.08f, w * 0.96f, h * 0.62f, 120.0)
        "fastC" -> arc(w * 0.5f, h * 0.5f, w * 0.35f, 135.0, -135.0 - 0.0, 120.0)
        // A slower C, same shape: 600 ms.
        "slowC" -> arc(w * 0.5f, h * 0.5f, w * 0.35f, 135.0, -135.0, 600.0)
        // DRG-c: a closed loop for the fill pen (one full turn, left of the middle so a mirror copy does not touch it).
        "loop" -> arc(w * 0.32f, h * 0.45f, w * 0.15f, 90.0, 450.0, 900.0)
        // Three seconds of back-and-forth shading down the page (pencil hatching, fast).
        "scribble" -> sweep(3000.0) { t ->
            val x = w * (0.15f + 0.7f * tri(t * 1.6))
            val y = h * (0.25f + 0.5f * t.toFloat())
            x to y
        }
        // A long fast spiral that leaves any 1024 px window several times (media window stress).
        "spiral" -> sweep(1500.0) { t ->
            val a = t * 6 * PI
            val r = w * (0.08f + 0.36f * t.toFloat())
            (w * 0.5f + (r * cos(a)).toFloat()) to (h * 0.5f + (r * sin(a)).toFloat())
        }
        // The owner's watercolour comparison (2026-10-11): a dense scribble across the upper half…
        "topScribble" -> sweep(3500.0) { t ->
            val x = w * (0.12f + 0.76f * tri(t * 3.2))
            val y = h * (0.14f + 0.22f * t.toFloat())
            x to y
        }
        // …then lines that start on dry paper and run into it, crossing it a little.
        // The atlas room (ATLAS_ROOM_20261023): a dense wash over the whole screen, more wet tiles than the Note 9's atlas holds
        // at once (what zoomed-out painting meets): main refuses it; out of core it must run, slower.
        "wideWash" -> zigzag(w * 0.04f, w * 0.96f, h * 0.04f, h * 0.96f, 16, 6000.0)
        // The owner's sharp turns (2026-10-31): one stroke, a 7, a right angle, then doubling straight back.
        "turns" -> corners(listOf(0.20f to 0.30f, 0.75f to 0.30f, 0.32f to 0.62f, 0.75f to 0.62f, 0.75f to 0.42f, 0.42f to 0.42f, 0.70f to 0.42f), w, h, 2600.0)
        // Palette knife 3 held as a hand holds it (the owner, 2026-11-11): a spread with the face laid flat, a light pull down a
        // slope (snow breaking), a push point first into the paint (carving).
        "knifeSpread" -> held(w * 0.15f, h * 0.30f, w * 0.85f, h * 0.30f, 1100.0, 0.6f, 1.4f, PI.toFloat())
        "knifeSnow" -> held(w * 0.30f, h * 0.45f, w * 0.62f, h * 0.62f, 900.0, 0.16f, 1.3f, (PI / 4).toFloat())
        "knifeCarve" -> held(w * 0.80f, h * 0.28f, w * 0.25f, h * 0.34f, 1200.0, 0.9f, 0.8f, (PI / 2).toFloat())
        "blue1" -> line(w * 0.05f, h * 0.55f, w * 0.45f, h * 0.30f, 900.0)
        "blue2" -> line(w * 0.95f, h * 0.50f, w * 0.60f, h * 0.27f, 900.0)
        "blue3" -> line(w * 0.25f, h * 0.62f, w * 0.75f, h * 0.48f, 900.0)
        // A long session (the drawing's media room, 2026-10-21): "band0".."band9", a zigzag across the page in its own tenth.
        // Bob Ross's evergreen: the knife's edge lying level, touched lightly and drawn a few millimetres down, row after row,
        // more of the edge laid down each row (more tilt), left and right of the trunk in turn. "tree0".."tree9".
        else -> name.removePrefix("tree").toIntOrNull()?.takeIf { name.startsWith("tree") && it in 0..9 }?.let { i ->
            val y = h * (0.18f + 0.045f * i)
            val x = w * 0.5f + (if (i % 2 == 0) -1 else 1) * w * 0.004f * i
            held(x, y, x + w * 0.012f * (if (i % 2 == 0) 1 else -1), y + h * 0.02f, 260.0, 0.22f, (0.12f + 0.08f * i).coerceAtMost(0.84f),
                if (i % 2 == 0) (PI / 2).toFloat() else (-PI / 2).toFloat())
        } ?: name.removePrefix("band").toIntOrNull()?.takeIf { name.startsWith("band") && it in 0..9 }?.let { i ->
            zigzag(w * 0.06f, w * 0.94f, h * (0.06f + 0.088f * i), h * (0.06f + 0.088f * i + 0.07f), 6, 1400.0)
        } ?: name.removePrefix("vert").toIntOrNull()?.takeIf { name.startsWith("vert") && it in 0..5 }?.let { i ->
            // The oil brushes' starts and ends (2026-10-23): straight strokes down the page, one per column, the pen pressing
            // in, holding and lifting off as a hand does: light, medium, firm, a quick flick, a slow drag, and medium at one
            // pressure with no press-in or lift. Clear of the tool strip (left) and the layers panel (top right).
            val x = w * (0.16f + 0.135f * i)
            val ms = doubleArrayOf(800.0, 800.0, 800.0, 320.0, 1800.0, 800.0)[i]
            stroke(x, h * 0.22f, x, h * 0.84f, ms, floatArrayOf(0.3f, 0.55f, 0.85f, 0.55f, 0.55f, 0.55f)[i], ramps = i != 5)
        } ?: name.removePrefix("across").toIntOrNull()?.takeIf { name.startsWith("across") && it in 0..2 }?.let { i ->
            // …and strokes across them (new colour over old paint, colour carried from one to the next).
            val y = h * (0.36f + 0.17f * i)
            stroke(w * 0.10f, y, w * 0.90f, y, 1300.0, 0.55f, ramps = true)
        } ?: BrushSetCases.case(name, w, h)   // the brush lane's sheets: proko*, pcol*, setA*, setB* (2026-11-13)
    }

    /** A straight stroke at one pressure with the pen held at [tilt] (rad from upright) leaning toward [az] (rad), whatever the way it goes. */
    // The bench's orientation is a quarter turn from the lean the engine reads (as [stroke]'s heading + PI / 2 shows).
    private fun held(x0: Float, y0: Float, x1: Float, y1: Float, ms: Double, press: Float, tilt: Float, az: Float): List<Sample> {
        val n = (ms / 1000.0 * HZ).toInt().coerceAtLeast(2)
        return List(n + 1) { i ->
            val t = i.toFloat() / n
            Sample(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, press, tilt, az, t * ms)
        }
    }

    /** Straight runs between [points] (shares of the view) at one speed, with square corners. */
    private fun corners(points: List<Pair<Float, Float>>, w: Int, h: Int, ms: Double): List<Sample> {
        val runs = points.zipWithNext { a, b -> kotlin.math.hypot((b.first - a.first) * w, (b.second - a.second) * h).toDouble() }
        val total = runs.sum()
        return sweep(ms) { t ->
            var left = t * total
            var i = 0
            while (i < runs.lastIndex && left > runs[i]) { left -= runs[i]; i++ }
            val k = (left / runs[i]).toFloat().coerceIn(0f, 1f)
            val (a, b) = points[i] to points[i + 1]
            (w * (a.first + (b.first - a.first) * k)) to (h * (a.second + (b.second - a.second) * k))
        }
    }

    /**
     * A straight stroke at [press] with a steady lean, as a hand makes one: with [ramps], pressure rises from a touch over the
     * first 70 ms and falls back to a touch over the last 110 ms while the pen keeps moving (the lift-off).
     */
    private fun stroke(x0: Float, y0: Float, x1: Float, y1: Float, ms: Double, press: Float, ramps: Boolean): List<Sample> {
        val n = (ms / 1000.0 * HZ).toInt().coerceAtLeast(2)
        val heading = kotlin.math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
        return List(n + 1) { i ->
            val t = i.toDouble() / n
            val tMs = t * ms
            val p = if (!ramps) press else {
                val inK = (tMs / 70.0).coerceIn(0.0, 1.0)
                val outK = ((ms - tMs) / 110.0).coerceIn(0.0, 1.0)
                (0.05 + (press - 0.05) * (1 - (1 - inK) * (1 - inK)) * outK * outK).toFloat()
            }
            // The pen leans back along the way it came (a right-hander pulling the brush), 35 degrees from upright.
            Sample(x0 + (x1 - x0) * t.toFloat(), y0 + (y1 - y0) * t.toFloat(), p, 0.6f, (heading + PI / 2).toFloat(), tMs)
        }
    }

    /**
     * The device matrix's stroke: [passes] sweeps between [x0] and [x1] while the pen descends from [y0] to [y1], all in view px
     * ([x1] may lie past [x0] or before it). Scribble-like: the pen keeps turning, and pressure swells and fades as in every case.
     */
    fun zigzag(x0: Float, x1: Float, y0: Float, y1: Float, passes: Int, ms: Double): List<Sample> = sweep(ms) { t ->
        (x0 + (x1 - x0) * tri(t * passes / 2.0)) to (y0 + (y1 - y0) * t.toFloat())
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, ms: Double): List<Sample> =
        sweep(ms) { t -> (x0 + (x1 - x0) * t.toFloat()) to (y0 + (y1 - y0) * t.toFloat()) }

    private fun arc(cx: Float, cy: Float, r: Float, fromDeg: Double, toDeg: Double, ms: Double): List<Sample> = sweep(ms) { t ->
        val a = (fromDeg + (toDeg - fromDeg) * t) * PI / 180
        (cx + (r * cos(a)).toFloat()) to (cy - (r * sin(a)).toFloat())
    }

    /** [path] maps 0..1 to a view point; pressure swells and fades, the pen leans ~35 degrees and turns slowly. */
    private fun sweep(ms: Double, path: (Double) -> Pair<Float, Float>): List<Sample> {
        val n = (ms / 1000.0 * HZ).toInt().coerceAtLeast(2)
        return List(n + 1) { i ->
            val t = i.toDouble() / n
            val (x, y) = path(t)
            val pressure = (0.25 + 0.55 * sin(PI * t)).toFloat()
            Sample(x, y, pressure, 0.6f, (0.9 + 0.4 * sin(2 * PI * t)).toFloat(), t * ms)
        }
    }

    private fun tri(x: Double): Float { val f = x - Math.floor(x); return (1 - abs(2 * f - 1)).toFloat() }

    /**
     * Plays [samples] into [view] in real time on the main thread, one event per report (as with unbuffered dispatch).
     * [onDown] runs just before the first event; [onUp] just after the last.
     */
    fun play(view: View, samples: List<Sample>, stats: FrameStats?, onDown: () -> Unit, onUp: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        val base = SystemClock.uptimeMillis() + 50
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        samples.forEachIndexed { i, s ->
            val at = base + s.tMs.toLong()
            handler.postAtTime({
                if (i == 0) onDown()
                val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; samples.lastIndex -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
                val c = MotionEvent.PointerCoords().apply {
                    x = s.x; y = s.y; pressure = s.pressure; size = 0.01f; orientation = s.orientation
                    setAxisValue(MotionEvent.AXIS_TILT, s.tilt)
                }
                val ev = MotionEvent.obtain(base, at, action, 1, props, arrayOf(c), 0, 0, 1f, 1f, 0, 0,
                    InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0)
                view.dispatchTouchEvent(ev)
                stats?.noteInput()
                ev.recycle()
                if (i == samples.lastIndex) { stats?.noteUp(); onUp() }
            }, at)
        }
    }
}
