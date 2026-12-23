package cc.joycreator.joybrush.android.bench

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.bench.FrameStats
import cc.joycreator.joybrush.androidkit.bench.StrokeReplay
import cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas
import cc.joycreator.joybrush.androidkit.io.JbContents
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.CRC32

/**
 * `mediaSoak`: a painter's half hour (`jb_soak_minutes`), pencil, watercolour and oil in turn on three layers, moving between
 * layers, zooming, panning and undoing (2026-12-23).
 *
 * A stroke a line (`soak: {...}`): its busy frames and pen delay, the app's memory, the phone's battery temperature. The
 * brushes and views come round every [ROUND] strokes, so the end of the half hour is compared with its start like for like.
 *
 * Every [CHECK]th stroke is a CHECK of the paint: the whole drawing's picture (every layer, a checksum a tile) is read
 * around the stroke. The stroke may change its own layer, near itself; its undo gives back the very picture before it, its
 * redo the one after; and choosing another layer, zooming and waiting change nothing.
 */
class MediaSoakBench(private val canvas: JbCanvasView, private val minutes: Double, private val settleMs: Long, private val next: () -> Unit) {
    private class Use(val id: String, val case: String, val sizePx: Float?)
    private val uses = listOf(
        Use("media:dry:2B", "scribble", null), Use("media:wet:Wash", "band3", null), Use("media:paste:Oil round", "slowC", null),
        Use("media:paste:Palette knife 2", "turns", 110f), Use("media:dry:Proto Pencil", "band6", null), Use("media:wet:Round", "slowC", null),
        Use("media:paste:Scraper", "slowC", 110f), Use("media:paste:Impasto flat", "band5", 160f))
    private class View(val zoom: Float, val x: Float, val y: Float)
    private val views = listOf(View(1f, 0f, 0f), View(2.2f, -0.6f, -0.7f), View(0.6f, 0.2f, 0.2f), View(3.4f, -1.4f, -1.1f), View(1.4f, -0.2f, -0.3f))

    private val ui = Handler(Looper.getMainLooper())
    private var began = SystemClock.elapsedRealtime()
    private val problems = JSONArray()
    private val refusals = HashMap<String, Int>()
    private var priorRefused: ((String) -> Unit)? = null
    private var priorStrokeEnded: (() -> Unit)? = null
    private var finished = false
    private var layers: List<String> = emptyList()
    private var k = 0
    private var checks = 0
    /** Busy p50 and pen delay p95 a stroke, by brush and view: the first and the last times round. */
    private val busy = LinkedHashMap<String, ArrayList<Double>>()
    private val delay = LinkedHashMap<String, ArrayList<Double>>()
    private val memory = ArrayList<Int>()
    private var hottest = 0.0

    fun start() {
        priorRefused = canvas.onRefused; canvas.onRefused = { why -> refusals.merge(why, 1, Int::plus) }
        priorStrokeEnded = canvas.onStrokeEnded; canvas.onStrokeEnded = null
        canvas.benchWatch = true; canvas.benchErrors.clear()
        canvas.benchFreshDrawing {
            later(500) {
                val ids = arrayListOf(canvas.activeLayerId)
                repeat(2) { if (canvas.addLayer()) ids += canvas.activeLayerId }
                layers = ids
                if (ids.size < 3) problem("only ${ids.size} layers could be made: $refusals")
                beside(0)
            }
        }
    }

    /**
     * First, the two things a second medium or layer costs a stroke, each the old way and the new in turn (off, on, on, off):
     * a wash still running, then only damp, on another layer ([MediaCanvas.sheetYields]); and the first stroke after another
     * layer was picked ([MediaCanvas.warmOnLayer]).
     */
    private fun beside(i: Int) {
        val brushes = listOf("media:dry:2B" to "scribble", "media:paste:Oil round" to "slowC", "media:paste:Palette knife 2" to "turns")
        val kinds = listOf("running wash", "damp wash", "layer change")
        if (i >= kinds.size * brushes.size * 4) {
            MediaCanvas.sheetYields = true; MediaCanvas.warmOnLayer = true
            canvas.dryWashNow(); later(1500) { began = SystemClock.elapsedRealtime(); turn() }; return
        }
        val kind = kinds[i / (brushes.size * 4)]; val (id, case) = brushes[i / 4 % brushes.size]; val on = i % 4 == 1 || i % 4 == 2
        fun use(b: String) { canvas.preset = BenchBrushOverride.resolve(BrushLibrary.builtIn().first { it.id == b }, if (b.startsWith("media:paste:Pal")) 110f else null) }
        fun go() { stroke(Use(id, case, null), 0, "$kind ${if (on) "new" else "old"}") { later(300) { beside(i + 1) } } }
        MediaCanvas.sheetYields = on; MediaCanvas.warmOnLayer = on
        look(0)
        if (kind == "layer change") {
            canvas.dryWashNow(); use(id)
            canvas.selectLayer(layers[i % 2]); later(1200) { go() }
            return
        }
        fun lay(wait: Long) {
            canvas.dryWashNow()
            later(800) {
                canvas.selectLayer(layers[0]); use("media:wet:Wash")
                later(300) { StrokeReplay.play(canvas, StrokeReplay.case("band3", canvas.width, canvas.height)!!, null, onDown = {}, onUp = {
                    later(300) { canvas.selectLayer(layers[1]); use(id); later(wait) { go() } }
                }) }
            }
        }
        if (kind == "running wash") lay(900)
        else if (i % 4 == 0) lay(32_000)   // one wash gone damp serves the four strokes
        else later(600) { go() }
    }

    private fun turn() {
        if ((SystemClock.elapsedRealtime() - began) / 60_000.0 >= minutes) { canvas.dryWashNow(); later(300) { settle { finish() } }; return }
        val u = uses[k % uses.size]; val v = (k / uses.size) % views.size
        val brush = BrushLibrary.builtIn().firstOrNull { it.id == u.id } ?: run { problem("no brush ${u.id}"); finish(); return }
        canvas.selectLayer(layers[(k / 2) % layers.size])
        look(v)
        canvas.preset = BenchBrushOverride.resolve(brush, u.sizePx)
        val go = {
            if (k % CHECK == CHECK - 1) check(u, v) { step() }
            // Undo as a hand does: now and then the stroke comes off, and sometimes goes back on. At once, water still running.
            else stroke(u, v) { when (k % 7) {
                2 -> { canvas.undo(); later(250) { step() } }
                5 -> { canvas.undo(); later(200) { canvas.redo(); later(200) { step() } } }
                else -> step()
            } }
        }
        later(150) { go() }
    }

    private fun step() { k++; turn() }

    private fun look(v: Int) {
        val w = views[v]
        canvas.view.zoom = w.zoom; canvas.view.panX = w.x * canvas.width; canvas.view.panY = w.y * canvas.height
        canvas.requestRender()
    }

    private fun stroke(u: Use, v: Int, aside: String? = null, then: () -> Unit) {
        val samples = StrokeReplay.case(u.case, canvas.width, canvas.height)!!
        canvas.startFrameStats {
            StrokeReplay.play(canvas, samples, canvas.frameStats, onDown = {}, onUp = {
                later(120) { canvas.finishFrameStats { s -> if (!finished) { note(u, v, s, aside); then() } } }
            })
        }
    }

    private fun note(u: Use, v: Int, s: FrameStats.Summary, aside: String?) {
        val heat = (canvas.context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        hottest = maxOf(hottest, heat)
        val o = JSONObject().put("k", k).put("min", round((SystemClock.elapsedRealtime() - began) / 60_000.0)).put("brush", u.id).put("view", v)
            .put("busyP50", round(s.busy.p50)).put("busyP95", round(s.busy.p95)).put("delayP50", round(s.latency.p50)).put("delayP95", round(s.latency.p95))
            .put("gapP95", round(s.gap.p95)).put("gapMax", round(s.gap.max)).put("firstMs", round(s.firstFrameMs)).put("over34", s.over34)
            .put("heapMb", Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }).put("batteryC", heat).put("refused", refusals.values.sum())
            .put("wet", canvas.washIsWet)
        // What the longest frame was doing: its parts, longest first (ms).
        canvas.frameStats?.hitches()?.maxByOrNull { it.busyMs }?.let { h ->
            o.put("worst", "busy ${round(h.busyMs)} = work ${round(h.workMs)}, display ${round(h.displayMs)}, finish ${round(h.finishMs)}: " +
                h.phases.entries.sortedByDescending { it.value }.take(8).joinToString { "${it.key.removePrefix("JB.media.")} ${round(it.value)}" })
        }
        if (aside != null) { Log.i(TAG, "soak beside: ${o.put("aside", aside)}"); return }
        if (k % 10 == 0) {   // (reading it takes the phone a tenth of a second: between strokes, not every one)
            val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m)
            memory += m.totalPss / 1024
            o.put("pssMb", m.totalPss / 1024).put("graphicsMb", (m.getMemoryStat("summary.graphics")?.toIntOrNull() ?: 0) / 1024)
                .put("nativeMb", (m.getMemoryStat("summary.native-heap")?.toIntOrNull() ?: 0) / 1024)
        }
        val key = "${u.id.substringAfterLast(':')} view $v"
        busy.getOrPut(key) { ArrayList() } += s.busy.p50; delay.getOrPut(key) { ArrayList() } += s.latency.p95
        Log.i(TAG, "soak: $o")
        if (canvas.benchErrors.isNotEmpty()) { problem("stroke $k (${u.id}): ${canvas.benchErrors.toList()}"); canvas.benchErrors.clear() }
    }

    // ---- the paint's own check ----

    /** The drawing's picture: a checksum for each layer's tiles that hold anything. */
    private fun picture(what: String, wet: Boolean = false, then: (Map<String, Long>) -> Unit) = settle(wet) {
        canvas.snapshotPicture({ c -> if (!finished) then(sums(c)) }, { why -> if (!finished) { problem("$what: the drawing could not be read: $why"); step() } }, keepWet = true)
    }

    private fun sums(c: JbContents): Map<String, Long> {
        val out = HashMap<String, Long>()
        for ((key, tile) in c.tiles) if (tile.any { it != 0.toByte() }) out["${key.first}/${key.third}"] = CRC32().run { update(tile); value }
        return out
    }

    private fun differ(a: Map<String, Long>, b: Map<String, Long>) = (a.keys + b.keys).filter { a[it] != b[it] }.sorted()

    private fun check(u: Use, v: Int, then: () -> Unit) {
        checks++
        val layer = canvas.activeLayerId
        val at = "check $checks (stroke $k, ${u.id}, view $v)"
        // A stroke of watercolour goes on running and drying: its own layer may then change by itself, no other may.
        val wet = u.id.startsWith("media:wet:")
        fun same(what: String, a: Map<String, Long>, b: Map<String, Long>, ownRuns: Boolean = false) {
            val d = differ(a, b).filterNot { ownRuns && it.startsWith("$layer/") }
            if (d.isNotEmpty()) problem("$at: $what: ${d.size} tiles differ: ${d.take(6)}")
        }
        canvas.dryWashNow()   // the washes before it, on whatever layer: a wash left wet runs for minutes, and changes as it should
        later(300) { picture("$at before") { before ->
            stroke(u, v) {
                picture("$at after", wet) { after ->
                    val d = differ(before, after)
                    if (d.isEmpty()) problem("$at: the stroke changed nothing (refused: $refusals)")
                    d.filter { !it.startsWith("$layer/") }.let { if (it.isNotEmpty()) problem("$at: the stroke changed another layer: ${it.take(6)}") }
                    val far = d.filter { far(u, it.substringAfter('/')) }
                    if (far.isNotEmpty()) problem("$at: the stroke changed ${far.size} tiles far from it: ${far.take(6)}")
                    canvas.undo()
                    later(400) { picture("$at undone") { undone ->
                        same("undo", before, undone)
                        canvas.redo()
                        later(400) { picture("$at redone", wet) { redone ->
                            same("redo", after, redone, wet)
                            // Only looking: other layers, other views, a wait.
                            for (l in layers) canvas.selectLayer(l)
                            look((v + 2) % views.size)
                            later(700) { look(v); canvas.selectLayer(layer); later(1500) { picture("$at looked at", wet) { idle ->
                                same("only looking at it", redone, idle, wet)
                                Log.i(TAG, "soak: $at: ${after.size} tiles, ${d.size} changed by the stroke, problems so far ${problems.length()}")
                                then()
                            } } }
                        } }
                    } }
                }
            }
        } }
    }

    /** Whether tile [t] ("tx_ty") lies farther than [REACH_PX] page px outside the stroke's own box. */
    private fun far(u: Use, t: String): Boolean {
        val s = StrokeReplay.case(u.case, canvas.width, canvas.height)!!.map { canvas.view.screenToDoc(it.x, it.y) }
        val (tx, ty) = t.split('_').map { it.toInt() * 256 }
        return tx > s.maxOf { it.first } + REACH_PX || tx + 256 < s.minOf { it.first } - REACH_PX ||
            ty > s.maxOf { it.second } + REACH_PX || ty + 256 < s.minOf { it.second } - REACH_PX
    }

    // ---- plumbing ----

    /** Waits for the canvas to be idle; [wet]: a wash is on it, which stays busy until it dries, so only for its first runs. */
    private fun settle(wet: Boolean = false, then: () -> Unit) {
        val t0 = SystemClock.uptimeMillis()
        var calm = 0
        fun poll() {
            canvas.benchState(readPixels = false) { st, _ ->
                if (finished) return@benchState
                calm = if (st?.idle == true && !canvas.strokeInProgress) calm + 1 else 0
                val late = SystemClock.uptimeMillis() - t0 > if (wet) 4_000L else 60_000L
                if (late && !wet) problem("stroke $k: the canvas was still busy after a minute")
                if (calm >= 2 || late) then() else ui.postDelayed({ if (!finished) poll() }, 250)
            }
        }
        poll()
    }

    private fun later(ms: Long, block: () -> Unit) { ui.postDelayed({ if (!finished) block() }, ms) }
    private fun problem(what: String) { Log.w(TAG, "soak: PROBLEM $what"); if (problems.length() < 40) problems.put(what) }
    private fun round(x: Double) = Math.round(x * 10) / 10.0

    private fun finish() {
        if (finished) return
        finished = true
        canvas.onRefused = priorRefused; canvas.onStrokeEnded = priorStrokeEnded; canvas.benchWatch = false
        look(0)
        // The same brush in the same view, its first two times and its last two.
        val drift = JSONObject()
        for ((key, b) in busy) if (b.size >= 4) {
            val d = delay.getValue(key)
            drift.put(key, "busy ${round(b.take(2).average())} -> ${round(b.takeLast(2).average())}, delay ${round(d.take(2).average())} -> ${round(d.takeLast(2).average())} ms (${b.size} strokes)")
        }
        val o = JSONObject().put("case", "mediaSoak").put("minutes", round((SystemClock.elapsedRealtime() - began) / 60_000.0)).put("strokes", k).put("checks", checks)
            .put("memoryMb", JSONArray(memory)).put("hottestC", hottest).put("drift", drift)
            .put("refusals", JSONObject(refusals as Map<*, *>)).put("problems", problems).put("pass", problems.length() == 0 && checks > 0)
        Log.i(TAG, "soak done: $o")
        ui.postDelayed({ next() }, settleMs)
    }

    private companion object {
        const val TAG = BenchRunner.TAG
        /** Every brush in every view: after this many strokes the half hour repeats itself. */
        const val ROUND = 8 * 5
        const val CHECK = 9
        /** Page px a stroke's paint may lie outside its pen's path: the widest brush here, and how far a wash runs. */
        const val REACH_PX = 420
    }
}
