package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.media.MediaAtlasDraw
import cc.joycreator.joybrush.core.media.MediaStores
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Atlas A2, the park ledger on the REAL host (debug bench only; tasks/joybrush/reviews/ATLAS_A2_PROBE_SCOUT_20261027.md).
 * The same strokes are painted twice, each time on a fresh probe-owned [GlPaintEngine] and [MediaCanvas] (the production
 * path: admission, eviction, write-back, the water park, blocks), with a fixed number of samples a frame and a synthetic
 * clock, so the frames are the same in both: once in a roomy atlas ([MediaCanvas.slotGrid] none, the phone's own size, park
 * off) and once squeezed into [tight] slots with the park on, so tiles must leave and come back mid-stroke and while the
 * water runs. What a save would read ([GlPaintEngine.readMediaTile] for every payload store, [GlPaintEngine.readTile] for
 * the look) must be the same bytes in both (a blank tile counts as no tile); the tight run must have evicted, and parked
 * if it had water (not vacuous); GL error 0.
 *
 * GL thread. The user's canvas is not touched; the process-wide atlas and park switches are put back.
 */
internal object MediaAtlasLedgerProbe {
    private const val LAYER = "atlas-ledger-probe"
    private const val FRAME_MS = 16L
    private const val SAMPLES_PER_FRAME = 5
    /** Frames the water may run on after the last stroke; the same in both runs (600 ran the squeezed run past a phone slot). */
    private const val DRY_FRAMES = 60
    private const val ROOM_MB = 1200L
    private const val ROOM_WAIT_S = 40
    /** L2: frames traced from the first tile that leaves the squeezed atlas. */
    private const val TRACE_FRAMES = 90

    private class Run(val tiles: Map<String, String>, val frames: Int, val parked: Int, val misses: Int, val blocks: Int, val evictions: Int, val wet: Boolean,
                      val slots: String, val refused: String?, val firstEviction: Int = -1,
                      /** The bytes of every tile that is not blank (kept for the roomy run only, to measure the squeezed one against). */
                      val raw: Map<String, ByteArray> = emptyMap()) {
        /** The run made an atlas (its slots were read at least once). */
        val atlasMade: Boolean get() = slots != NO_ATLAS
    }

    fun probe(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, tight: Pair<Int, Int>, parkUnits: Int): String {
        val report = JSONObject().put("probe", "mediaAtlasLedgerA2").put("renderer", GLES30.glGetString(GLES30.GL_RENDERER))
            .put("brushes", presets.joinToString(",") { it.id }).put("tight", "${tight.first}x${tight.second}").put("parkUnits", parkUnits)
        val atlasBefore = MediaAtlasGl.enabled
        val parkBefore = MediaAtlasPark.units
        val sheetBefore = WetSheet.enabled
        report.put("wetSheetWas", sheetBefore)
        room.clear()
        try {
            MediaAtlasGl.enabled = true
            MediaAtlasPark.units = 0
            // Watercolour goes to the wet sheet when it is on (the app's default; MediaCanvas.begin), where no tile is placed,
            // parked or evicted: queue 93 (12-11) got the same pixels with no atlas at all. The ledger is the atlas's.
            WetSheet.enabled = false
            MediaWaterJobs.on = true; MediaWaterJobs.take()
            val roomy = paint(paper, presets, memory, null, keepRaw = true)
            val roomyJobs = MediaWaterJobs.take()
            // The control: the same run again. On the fixed clock (MediaSimClock, L2) it must be the same bytes; when it is
            // not, something other than the clock still varies and the comparison below is inconclusive.
            val again = paint(paper, presets, memory, null)
            MediaAtlasPark.units = parkUnits
            // How far the squeezed tiles are from the roomy ones, pixel by pixel (L2, 12-11: the hashes alone could not say
            // whether 65 differing tiles were rounding or real loss). Reported, never part of the verdict.
            val pixels = PixelDiff()
            MediaAtlasLeave.reset()
            MediaWaterJobs.take()
            val squeezed = paint(paper, presets, memory, tight, against = roomy.raw, diff = pixels)
            val parkFull = MediaAtlasLeave.parkFull   // before the traced runs add theirs
            val leavings = MediaAtlasLeave.json()
            val squeezedJobs = MediaWaterJobs.take()
            MediaWaterJobs.on = false
            // L2: where do they first part? The two runs again, every water job finished in its own frame (so no pacing), from
            // just before the first tile leaves.
            if (squeezed.firstEviction >= 0 && roomy.refused == null && squeezed.refused == null) {
                val trace = MediaAtlasTrace(maxOf(1, squeezed.firstEviction - 1), squeezed.firstEviction + TRACE_FRAMES)
                MediaAtlasPark.units = 0
                val tracedRoomy = paint(paper, presets, memory, null, trace = trace)
                MediaAtlasPark.units = parkUnits
                val tracedTight = paint(paper, presets, memory, tight, trace = trace, traceSqueezed = true)
                val traceRefused = tracedRoomy.refused ?: tracedTight.refused   // nothing compared then says nothing
                report.put("trace", JSONObject().put("firstEviction", squeezed.firstEviction).put("frames", TRACE_FRAMES).put("tilePlanesCompared", trace.compared)
                    .put("refused", traceRefused ?: JSONObject.NULL).put("firstDiffFrame", trace.firstDiffFrame).put("firstDiff", org.json.JSONArray(trace.firstDiff))
                    .put("movedAwayTiles", trace.movedAwayTiles).put("movedAway", org.json.JSONArray(trace.movedAway)))
            }
            // L2: do the two runs start the same water jobs at the same moments, with the same steps and rectangles?
            val firstJobDiff = (0 until maxOf(roomyJobs.size, squeezedJobs.size)).firstOrNull { roomyJobs.getOrNull(it) != squeezedJobs.getOrNull(it) }
            report.put("waterJobs", JSONObject().put("roomy", roomyJobs.size).put("squeezed", squeezedJobs.size)
                .put("roomySteps", roomyJobs.sumOf { it.split(':')[1].toIntOrNull() ?: 0 }).put("squeezedSteps", squeezedJobs.sumOf { it.split(':')[1].toIntOrNull() ?: 0 })
                // Forced finishes (F) and wet tiles coming back (R), by caller: "F:parkSlot" 12, ...
                .put("roomyEvents", JSONObject(roomyJobs.filter { it.split(':')[1].toIntOrNull() == null }.groupingBy { it.substringAfter(':') }.eachCount()))
                .put("squeezedEvents", JSONObject(squeezedJobs.filter { it.split(':')[1].toIntOrNull() == null }.groupingBy { it.substringAfter(':') }.eachCount()))
                .put("firstDiffering", firstJobDiff ?: JSONObject.NULL)
                .put("around", firstJobDiff?.let { i -> JSONObject().put("roomy", roomyJobs.subList(maxOf(0, i - 4), minOf(roomyJobs.size, i + 4)).joinToString(" "))
                    .put("squeezed", squeezedJobs.subList(maxOf(0, i - 4), minOf(squeezedJobs.size, i + 4)).joinToString(" ")) } ?: JSONObject.NULL))
            report.put("pixelDiff", pixels.json()).put("leavings", leavings)
            fun side(r: Run) = JSONObject().put("tiles", r.tiles.size).put("frames", r.frames).put("parkedTotal", r.parked)
                .put("admissionMisses", r.misses).put("blocksRun", r.blocks).put("evictions", r.evictions).put("water", r.wet).put("slots", r.slots).put("refused", r.refused ?: JSONObject.NULL)
            report.put("roomy", side(roomy)).put("squeezed", side(squeezed))
            // A blank tile and no tile save the same drawing: compared as equal, counted apart.
            val all = (roomy.tiles.keys + squeezed.tiles.keys).sorted()
            val differ = all.filter { (roomy.tiles[it] ?: ZERO) != (squeezed.tiles[it] ?: ZERO) }
            val blankOnly = all.count { roomy.tiles[it] != squeezed.tiles[it] } - differ.size
            report.put("differingTiles", differ.size).put("blankVsAbsentTiles", blankOnly)
                .put("firstDiffering", differ.take(12).joinToString(" ") { k -> k + " " + (roomy.tiles[k] ?: "absent").take(8) + "/" + (squeezed.tiles[k] ?: "absent").take(8) })
            val noisy = (roomy.tiles.keys + again.tiles.keys).filter { (roomy.tiles[it] ?: ZERO) != (again.tiles[it] ?: ZERO) }.toSet()
            val unexplained = differ.filter { it !in noisy }
            report.put("roomyAgainDiffering", noisy.size).put("differingByStore", JSONObject(differ.groupingBy { it.substringBefore(' ') }.eachCount()))
                .put("unexplainedDiffering", unexplained.size).put("firstUnexplained", unexplained.take(12).joinToString(" "))
                // Two roomy runs differing means no exact answer exists here: not a pass, not proof of a fault.
                .put("inconclusive", noisy.isNotEmpty())
                .put("clock", "fixed, $FRAME_MS ms a frame")
            val glError = GLES30.glGetError()
            report.put("glError", glError)
            val painted = roomy.tiles.keys.count { it.startsWith("look ") }
            // Not a pass unless the squeezed atlas really squeezed (parked or evicted): the same pixels with nothing moved
            // prove nothing. Every reason is said (MediaAtlasLedgerPlan.failures, host-tested).
            val failures = MediaAtlasLedgerPlan.failures(MediaAtlasLedgerPlan.Outcome(
                roomyRefused = roomy.refused, squeezedRefused = squeezed.refused, unexplained = unexplained.size, paintedLookTiles = painted,
                squeezedAtlas = squeezed.atlasMade, evictions = squeezed.evictions, parked = squeezed.parked, wet = squeezed.wet,
                roomyFrames = roomy.frames, squeezedFrames = squeezed.frames, glOk = glError == GLES30.GL_NO_ERROR, parkFull = parkFull))
            val pass = failures.isEmpty()
            report.put("squeezedNothing", squeezed.evictions + squeezed.parked == 0)
                .put("failReasons", if (pass) JSONObject.NULL else failures.joinToString("; "))
            report.put("pass", pass)
                // L2: parity proved, not excused: a pass with a quiet control, so no differing tile was let off as noise.
                .put("parityProved", pass && noisy.isEmpty())
        } catch (e: Throwable) {
            report.put("pass", false).put("error", e.toString()).put("at", e.stackTrace.take(8).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" })
        } finally {
            MediaAtlasGl.enabled = atlasBefore
            MediaAtlasPark.units = parkBefore
            MediaWaterJobs.on = false
            WetSheet.enabled = sheetBefore
        }
        report.put("roomMb", room.joinToString(", "))
        return report.toString()
    }

    /**
     * One fresh engine and canvas, every stroke, the water left to run, everything written back, then every tile hashed.
     * The water's clock ([MediaSimClock]) is this run's synthetic frame clock, so the run repeats exactly.
     */
    private fun paint(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?,
                      keepRaw: Boolean = false, against: Map<String, ByteArray>? = null, diff: PixelDiff? = null,
                      trace: MediaAtlasTrace? = null, traceSqueezed: Boolean = false): Run {
        val clock = SimTime()
        val read = Read(keepRaw, against, diff, trace, traceSqueezed)
        return MediaSimClock.fixed({ clock.ms * 1_000_000L }) { paintAt(paper, presets, memory, grid, clock, read) }
    }

    /** Free memory at the start of each run, MB beyond twice the low-memory mark (what LayerBudget.fits counts), and the seconds waited. */
    private val room = ArrayList<String>()

    /**
     * The runs come one after another, and what the last one held is given back late: the squeezed run was refused for want
     * of memory (Note 9, 12-22), which says nothing about parity. Waits until [ROOM_MB] are free, at most [ROOM_WAIT_S].
     */
    private fun awaitRoom(memory: () -> Pair<Long, Long>) {
        GLES30.glFinish()
        fun free() = memory().let { (avail, low) -> (avail - 2 * low) shr 20 }
        var waited = 0
        val at = free()
        while (free() < ROOM_MB && waited < ROOM_WAIT_S) { System.gc(); Thread.sleep(1000); waited++ }
        room += "$at>${free()} (${waited}s)"
    }

    /** How a run's tiles are read at its end: hashed always; kept ([keep]); measured against another run's bytes ([against]). */
    private class Read(val keep: Boolean, val against: Map<String, ByteArray>?, val diff: PixelDiff?,
                       val trace: MediaAtlasTrace?, val traceSqueezed: Boolean)

    /**
     * Per store, how far the squeezed tiles lie from the roomy ones: channel values that differ, the largest difference, and
     * how many differences are rounding-sized. Half-float stores in their own units; the look and the ground in 8-bit levels.
     */
    private class PixelDiff {
        private class Of { var tiles = 0; var channels = 0L; var max = 0.0; var sum = 0.0; var small = 0L; var mid = 0L; var big = 0L; var worst = "" }
        private val by = sortedMapOf<String, Of>()

        fun tile(key: String, roomy: ByteArray?, squeezed: ByteArray?) {
            val store = key.substringBefore(' ')
            val bytes8 = store == "look" || store == MediaStores.GROUND
            val n = maxOf(roomy?.size ?: 0, squeezed?.size ?: 0)
            if (n == 0) return
            val o = by.getOrPut(store) { Of() }
            var any = false
            // Rounding-sized: a half float's last bit or two near 1, or one 8-bit level; mid: up to 1 %; big: past that.
            val small = if (bytes8) 1.0 else 1e-3
            val mid = if (bytes8) 3.0 else 1e-2
            if (bytes8) {
                for (i in 0 until n) {
                    val d = kotlin.math.abs(u8(roomy, i) - u8(squeezed, i)).toDouble()
                    if (d == 0.0) continue
                    any = true; o.channels++; o.sum += d
                    if (d > o.max) { o.max = d; o.worst = key }
                    if (d <= small) o.small++ else if (d <= mid) o.mid++ else o.big++
                }
            } else {
                for (i in 0 until n / 2) {
                    val d = kotlin.math.abs(half(roomy, i) - half(squeezed, i)).toDouble()
                    if (d == 0.0 || d.isNaN()) { if (d.isNaN()) { any = true; o.big++ }; continue }
                    any = true; o.channels++; o.sum += d
                    if (d > o.max) { o.max = d; o.worst = key }
                    if (d <= small) o.small++ else if (d <= mid) o.mid++ else o.big++
                }
            }
            if (any) o.tiles++
        }

        fun json(): JSONObject = JSONObject().also { j ->
            for ((s, o) in by) if (o.tiles > 0) j.put(s, JSONObject().put("tiles", o.tiles).put("channels", o.channels).put("max", o.max)
                .put("mean", if (o.channels > 0) o.sum / o.channels else 0.0).put("rounding", o.small).put("upTo1pc", o.mid).put("past1pc", o.big)
                .put("units", if (s == "look" || s == MediaStores.GROUND) "8-bit levels" else "half float").put("worst", o.worst))
        }

        private fun u8(b: ByteArray?, i: Int): Int = if (b == null || i >= b.size) 0 else b[i].toInt() and 0xFF

        /** Half float [i] of [b] (little-endian, as GlPaintEngine.readStoreTexture hands it back); 0 past the end. */
        private fun half(b: ByteArray?, i: Int): Float =
            if (b == null || 2 * i + 1 >= b.size) 0f
            else cc.joycreator.joybrush.core.media.HalfFloat.toFloat((b[2 * i].toInt() and 0xFF) or ((b[2 * i + 1].toInt() and 0xFF) shl 8))
    }

    /** The run's synthetic frame clock (ms). */
    private class SimTime { var ms = 1_000L }

    private fun paintAt(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?, clock: SimTime, read: Read): Run {
        awaitRoom(memory)
        val engine = GlPaintEngine()
        val canvas = MediaCanvas(engine, memory)
        var parked = 0; var misses = 0; var blocks = 0; var evictions = 0; var wet = false; var slots = NO_ATLAS; var firstEviction = -1
        try {
            engine.init()
            engine.setDocumentPaper(paper)
            engine.addLayer(LAYER)
            canvas.slotGrid = grid
            // Each frame's water whole. The app's jobs run as far as a time budget reaches, and a squeezed atlas spends it on
            // other things: 380 steps against 338 for the same strokes (12-22), which no exact park can make equal.
            canvas.waterJobs = false
            var frames = 0
            try {
                fun trace() {
                    if (firstEviction < 0 && (canvas.atlas?.evictions ?: 0) > 0) firstEviction = frames
                    val t = read.trace?.takeIf { it.wants(frames) } ?: return
                    canvas.atlas?.let { traceFrame(it, t, frames, read.traceSqueezed) }
                }
                fun counters() { wet = wet || canvas.running; canvas.atlas?.let { a -> parked = maxOf(parked, a.parkedTotal); misses = maxOf(misses, a.admissionMisses)
                    blocks = maxOf(blocks, a.blocksRun); evictions = maxOf(evictions, a.evictions); slots = "${a.media.slotCount} slots, ${a.media.slotColumns} wide" } }
                /** A traced run is read by its trace alone, so it ends with it. */
                fun traced() = Run(emptyMap(), frames, parked, misses, blocks, evictions, wet, slots, null, firstEviction)
                for ((i, preset) in presets.withIndex()) {
                    val pts = MediaAtlasLedgerPlan.path(i, wet = preset.media?.medium == MEDIUM_WET)
                    val colour = COLOURS[i % COLOURS.size]
                    canvas.begin(LAYER, preset, colour, null, pts[0].x, pts[0].y, clock.ms)?.let { why ->
                        return Run(emptyMap(), frames, parked, misses, blocks, evictions, wet, slots, why)
                    }
                    for (chunk in pts.chunked(SAMPLES_PER_FRAME)) {
                        canvas.addSamples(chunk)
                        clock.ms += FRAME_MS; frames++
                        canvas.frame(clock.ms)
                        counters(); trace()
                        if (read.trace?.over(frames) == true) return traced()
                    }
                    canvas.end()
                    counters()
                }
                var dry = 0
                while (dry < DRY_FRAMES) { clock.ms += FRAME_MS; dry++; frames++; val more = canvas.frame(clock.ms); counters(); trace(); if (read.trace?.over(frames) == true) return traced(); if (!more) break }
                // The page is compared at rest: the water dries as it does by itself, and the picture must be the last one.
                // While water runs in blocks a tile shows the step before (each block draws its look as it is entered).
                if (read.trace == null && canvas.running) { canvas.benchWetSeconds = 0.0; clock.ms += FRAME_MS; frames++; canvas.frame(clock.ms); counters() }
            } catch (room: cc.joycreator.joybrush.androidkit.gl.MediaRoomException) {
                // Refused mid-stroke: what the frame count reached tells how far it got.
                return Run(emptyMap(), frames, parked, misses, blocks, evictions, wet, slots, "frame $frames: ${room.message}")
            }
            canvas.releaseWindow()
            val raw = if (read.keep) HashMap<String, ByteArray>() else null
            return Run(hashes(engine, raw, read), frames, parked, misses, blocks, evictions, wet, slots, null, firstEviction, raw.orEmpty())
        } finally {
            runCatching { canvas.release() }
            if (engine.ready) runCatching { engine.release() }
        }
    }

    /** One frame's tiles into the trace: the finished water and paint of every resident slot. */
    private fun traceFrame(a: MediaAtlas, t: MediaAtlasTrace, frame: Int, squeezed: Boolean) {
        val e = a.media
        val tex = e.stateTextures()   // finishes the job, which moves tiles between slots: only then ask where they are
        val tiles = a.probeTiles()
        val ids = IntArray(1); GLES30.glGenFramebuffers(1, ids, 0)
        val buf = java.nio.ByteBuffer.allocateDirect(MediaAtlasDraw.SIDE * MediaAtlasDraw.SIDE * 16).order(java.nio.ByteOrder.nativeOrder())
        val n = MediaAtlasTrace.BLOCKS * MediaAtlasTrace.BLOCKS
        val none = MediaAtlasTrace.Blocks(IntArray(n), FloatArray(n), FloatArray(n))
        try {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
            val read = { key: Long, plane: String ->
                val name = tex[plane]
                if (name == null) none else {
                    val px = e.stateTexelPx(plane); val side = MediaAtlasDraw.SIDE / px
                    val (ax, ay) = e.slotTexel(tiles.getValue(key).first)
                    GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, name, 0)
                    buf.clear()
                    GLES30.glReadPixels(ax / px, ay / px, side, side, GLES30.GL_RGBA, GLES30.GL_FLOAT, buf)
                    MediaAtlasTrace.blocks(buf.asFloatBuffer(), side)
                }
            }
            val states = tiles.mapValues { it.value.second }
            if (squeezed) t.squeezed(frame, states, read) else t.roomy(frame, states, read)
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, ids, 0)
        }
    }

    /** "store key" -> SHA-256 of what a save reads: every payload store tile, and every look tile. */
    private fun hashes(engine: GlPaintEngine, raw: MutableMap<String, ByteArray>?, read: Read): Map<String, String> {
        val out = sortedMapOf<String, String>()
        fun take(k: String, b: ByteArray) {
            val h = sha(b)
            out[k] = h
            if (h != ZERO) raw?.put(k, b)
            // Measured only where the hashes differ: identical bytes need no pass over them.
            val a = read.against ?: return
            if ((a[k]?.let(::sha) ?: ZERO) != h) read.diff?.tile(k, a[k], b)
        }
        for (store in MediaStores.PAYLOAD) for (key in engine.mediaTileKeys(LAYER, store)) {
            engine.readMediaTile(LAYER, store, key)?.let { take("$store $key", it) }
        }
        for (key in engine.tileKeys(LAYER)) engine.readTile(LAYER, key)?.let { take("look $key", it) }
        // What the other run painted and this one has no tile for at all: measured against nothing (a blank tile).
        read.against?.let { a -> for ((k, b) in a) if (k !in out) read.diff?.tile(k, b, null) }
        return out
    }

    private fun sha(b: ByteArray) = if (b.all { it.toInt() == 0 }) ZERO else hex(b)

    private const val ZERO = "zero"

    /** A run's slots when no atlas was ever made (queue 93's watercolour, taken by the wet sheet). */
    private const val NO_ATLAS = "?"

    private fun hex(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val COLOURS = intArrayOf(0xFF2E6FCC.toInt(), 0xFFB8461A.toInt(), 0xFF2F7D3A.toInt(), 0xFF6A3C9A.toInt())
}
