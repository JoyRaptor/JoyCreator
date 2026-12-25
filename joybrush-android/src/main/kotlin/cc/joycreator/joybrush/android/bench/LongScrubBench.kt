package cc.joycreator.joybrush.android.bench

import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import cc.joycreator.joybrush.android.board.BoardRuntimeController
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionFrames
import org.json.JSONArray
import org.json.JSONObject

/**
 * `jb_bench longScrub` (ANIM-H): a finger dragged along a clip of 300 frames on ten animated layers, there, back and there,
 * three seconds each. Every screen frame asks for the frame under the finger, as the strip does ([JbCanvasView.selectBoardFrame]),
 * and notes how many frames the drawing is behind it, and how long it takes to catch up when the finger stops. Never opens or
 * saves a working drawing.
 */
class LongScrubBench(private val canvas: JbCanvasView, private val clips: BoardRuntimeController?, private val done: () -> Unit) {
    private val sweeps = JSONArray()

    fun start() {
        if (!canvas.surfaceReady || canvas.width == 0) { canvas.postDelayed({ start() }, 200); return }
        canvas.benchWatch = true; canvas.benchErrors.clear()
        canvas.load(contents()) { clips?.select(CLIP); canvas.postDelayed({ sweep(0) }, 2500) }
    }

    private fun shown(): Int = canvas.boardDocument?.boards?.firstOrNull { it.id == CLIP }?.currentFrameId?.removePrefix("f")?.toIntOrNull() ?: -1

    private fun sweep(n: Int) {
        if (n == SWEEPS) return finish()
        canvas.startFrameStats {
            // The last sweep is read as it goes, so its own numbers are a little slower than the others.
            val sampler = if (n == SWEEPS - 1) MainThreadSampler().start() else null
            val began = SystemClock.uptimeMillis()
            var asked = -1; var asks = 0; var ticks = 0; var lagSum = 0L; var lagMax = 0; var stopped = 0L; var lastVsync = 0L; var gapMax = 0.0
            Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(at: Long) {
                    val now = SystemClock.uptimeMillis()
                    if (lastVsync != 0L) gapMax = maxOf(gapMax, (at - lastVsync) / 1e6)
                    lastVsync = at
                    val along = ((now - began).toFloat() / SWEEP_MS).coerceAtMost(1f)
                    val step = (along * (FRAMES - 1)).toInt()
                    val want = if (n % 2 == 0) step else FRAMES - 1 - step
                    if (stopped == 0L) {
                        ticks++
                        if (asked >= 0) { val lag = kotlin.math.abs(asked - shown()); lagSum += lag; lagMax = maxOf(lagMax, lag) }
                        if (want != asked) { asked = want; asks++; canvas.selectBoardFrame(CLIP, "f$want") }
                        if (along >= 1f) stopped = now
                    }
                    if (stopped != 0L && (shown() == asked || now - stopped > 20_000)) {
                        sampler?.stop()?.chunked(6)?.forEach { Log.i(BenchRunner.TAG, "longScrub busy ${it.joinToString(" | ")}") }
                        val caught = shown() == asked
                        canvas.finishFrameStats { s ->
                            val one = JSONObject().put("sweep", n + 1).put("asks", asks).put("uiFps", Math.round(ticks * 1000.0 / (stopped - began)))
                                .put("behindMeanFrames", Math.round(lagSum * 10.0 / ticks) / 10.0).put("behindMaxFrames", lagMax)
                                .put("catchUpMs", now - stopped).put("caughtUp", caught).put("uiGapMaxMs", Math.round(gapMax))
                                .put("drawn", s.frames).put("busyP50Ms", s.busy.p50).put("busyP95Ms", s.busy.p95).put("busyMaxMs", s.busy.max).put("over34", s.over34)
                            sweeps.put(one); Log.i(BenchRunner.TAG, "longScrub sweep $one")
                            canvas.postDelayed({ sweep(n + 1) }, 1500)
                        }
                    } else Choreographer.getInstance().postFrameCallback(this)
                }
            })
        }
    }

    private fun finish() {
        val errors = canvas.benchErrors.toList(); canvas.benchWatch = false
        val pass = errors.isEmpty() && (0 until sweeps.length()).all { sweeps.getJSONObject(it).getBoolean("caughtUp") }
        Log.i(BenchRunner.TAG, JSONObject().put("longScrub", sweeps).put("errors", JSONArray(errors)).put("pass", pass).toString())
        Log.i(BenchRunner.TAG, "longScrub TOTAL failed=${if (pass) 0 else 1}")
        done()
    }

    companion object {
        private const val CLIP = "scrub-clip"
        internal const val FRAMES = 300
        internal const val LAYERS = 10
        private const val SWEEPS = 3
        private const val SWEEP_MS = 3000L

        /** Every layer has its own drawing for every frame; one frame in thirty carries paint, so it stays small in memory. */
        internal fun contents(): JbContents {
            val frames = List(FRAMES) { Frame("f$it") }
            val tiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
            val key = DocOps.key(1, 1)
            val layers = List(LAYERS) { l ->
                Layer("s$l", "Layer ${l + 1}", LayerKind.PAINT, sharedCelId = "s$l-shared",
                    cels = listOf(Cel("s$l-shared")) + frames.mapIndexed { n, f ->
                        val painted = n % 30 == l * 3
                        if (painted) tiles[Triple("s$l", "s$l-${f.id}", key)] = ByteArray(256 * 256 * 4).also { b ->
                            for (at in b.indices step 4) if (at / 1024 / 24 == l) { b[at + l % 3] = 200.toByte(); b[at + 3] = 220.toByte() }
                        }
                        Cel("s$l-${f.id}", tiles = if (painted) listOf(key) else emptyList())
                    },
                    regions = listOf(RegionFrames(CLIP, frames.associate { it.id to "s$l-${it.id}" })))
            }
            val doc = JbDocument(id = "long-scrub-bench", name = "Long scrub bench", layers = layers, activeLayerId = layers.last().id,
                boards = listOf(Board("scrub-canvas", "Canvas", BoardKind.CANVAS, RectPx(0, 0, 768, 1024)),
                    Board(CLIP, "Long clip", BoardKind.ANIMATION, RectPx(256, 256, 256, 256), fps = 24f, frames = frames, currentFrameId = "f0")))
            check(DocOps.validate(doc).isEmpty()) { DocOps.validate(doc).joinToString() }
            return JbContents(doc, tiles, emptyMap())
        }
    }
}
