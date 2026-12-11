package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.doc.Paper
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
    /** Frames the water may run on after the last stroke; the same in both runs. */
    private const val DRY_FRAMES = 600

    private class Run(val tiles: Map<String, String>, val frames: Int, val parked: Int, val misses: Int, val blocks: Int, val evictions: Int, val wet: Boolean,
                      val slots: String, val refused: String?,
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
        try {
            MediaAtlasGl.enabled = true
            MediaAtlasPark.units = 0
            // Watercolour goes to the wet sheet when it is on (the app's default; MediaCanvas.begin), where no tile is placed,
            // parked or evicted: queue 93 (12-11) got the same pixels with no atlas at all. The ledger is the atlas's.
            WetSheet.enabled = false
            val roomy = paint(paper, presets, memory, null, keepRaw = true)
            // The control: the same run again. On the fixed clock (MediaSimClock, L2) it must be the same bytes; when it is
            // not, something other than the clock still varies and the comparison below is inconclusive.
            val again = paint(paper, presets, memory, null)
            // What the fixed clock buys: one roomy run on today's clock. Water's wet age and its ledger read that clock, so it
            // may differ from the fixed runs (11-01: 87 tiles). Reported, never part of the verdict.
            val wallClock = paint(paper, presets, memory, null, fixedClock = false)
            MediaAtlasPark.units = parkUnits
            // How far the squeezed tiles are from the roomy ones, pixel by pixel (L2, 12-11: the hashes alone could not say
            // whether 65 differing tiles were rounding or real loss). Reported, never part of the verdict.
            val pixels = PixelDiff()
            val squeezed = paint(paper, presets, memory, tight, against = roomy.raw, diff = pixels)
            report.put("pixelDiff", pixels.json())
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
                .put("clock", "fixed, $FRAME_MS ms a frame").put("wallClockDiffering", (roomy.tiles.keys + wallClock.tiles.keys).count { (roomy.tiles[it] ?: ZERO) != (wallClock.tiles[it] ?: ZERO) })
                .put("wallClockRefused", wallClock.refused ?: JSONObject.NULL)
            val glError = GLES30.glGetError()
            report.put("glError", glError)
            val painted = roomy.tiles.keys.count { it.startsWith("look ") }
            // Not a pass unless the squeezed atlas really squeezed (parked or evicted): the same pixels with nothing moved
            // prove nothing. Every reason is said (MediaAtlasLedgerPlan.failures, host-tested).
            val failures = MediaAtlasLedgerPlan.failures(MediaAtlasLedgerPlan.Outcome(
                roomyRefused = roomy.refused, squeezedRefused = squeezed.refused, unexplained = unexplained.size, paintedLookTiles = painted,
                squeezedAtlas = squeezed.atlasMade, evictions = squeezed.evictions, parked = squeezed.parked, wet = squeezed.wet,
                roomyFrames = roomy.frames, squeezedFrames = squeezed.frames, glOk = glError == GLES30.GL_NO_ERROR))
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
            WetSheet.enabled = sheetBefore
        }
        return report.toString()
    }

    /**
     * One fresh engine and canvas, every stroke, the water left to run, everything written back, then every tile hashed.
     * [fixedClock]: the water's clock ([MediaSimClock]) is this run's synthetic frame clock, so the run repeats exactly.
     */
    private fun paint(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?, fixedClock: Boolean = true,
                      keepRaw: Boolean = false, against: Map<String, ByteArray>? = null, diff: PixelDiff? = null): Run {
        val clock = SimTime()
        val read = Read(keepRaw, against, diff)
        return if (fixedClock) MediaSimClock.fixed({ clock.ms * 1_000_000L }) { paintAt(paper, presets, memory, grid, clock, read) }
            else paintAt(paper, presets, memory, grid, clock, read)
    }

    /** How a run's tiles are read at its end: hashed always; kept ([keep]); measured against another run's bytes ([against]). */
    private class Read(val keep: Boolean, val against: Map<String, ByteArray>?, val diff: PixelDiff?)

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

    /**
     * One fresh engine and canvas, every stroke, the water left to run, everything written back, then every tile hashed.
     * [fixedClock]: the water's clock ([MediaSimClock]) is this run's synthetic frame clock, so the run repeats exactly.
     */
    private fun paint(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?, fixedClock: Boolean = true,
                      keepRaw: Boolean = false, against: Map<String, ByteArray>? = null, diff: PixelDiff? = null): Run {
        val clock = SimTime()
        val read = Read(keepRaw, against, diff)
        return if (fixedClock) MediaSimClock.fixed({ clock.ms * 1_000_000L }) { paintAt(paper, presets, memory, grid, clock, read) }
            else paintAt(paper, presets, memory, grid, clock, read)
    }

    /** How a run's tiles are read at its end: hashed always; kept ([keep]); measured against another run's bytes ([against]). */
    private class Read(val keep: Boolean, val against: Map<String, ByteArray>?, val diff: PixelDiff?)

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
        private fun half(b: ByteArray?, i: Int): Float {
            if (b == null || 2 * i + 1 >= b.size) return 0f
            val h = (b[2 * i].toInt() and 0xFF) or ((b[2 * i + 1].toInt() and 0xFF) shl 8)
            val sign = if (h and 0x8000 != 0) -1f else 1f
            val e = (h shr 10) and 0x1F; val m = h and 0x3FF
            return sign * when (e) {
                0 -> m / 1024f * 6.1035156e-5f
                31 -> if (m == 0) Float.POSITIVE_INFINITY else Float.NaN
                else -> (1f + m / 1024f) * Math.scalb(1f, e - 15)
            }
        }
    }

    /** The run's synthetic frame clock (ms). */
    private class SimTime { var ms = 1_000L }

    private fun paintAt(paper: Paper, presets: List<BrushPreset>, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?, clock: SimTime, read: Read): Run {
        val engine = GlPaintEngine()
        val canvas = MediaCanvas(engine, memory)
        var parked = 0; var misses = 0; var blocks = 0; var evictions = 0; var wet = false; var slots = NO_ATLAS
        try {
            engine.init()
            engine.setDocumentPaper(paper)
            engine.addLayer(LAYER)
            canvas.slotGrid = grid
            var frames = 0
            try {
                fun counters() { wet = wet || canvas.running; canvas.atlas?.let { a -> parked = maxOf(parked, a.parkedTotal); misses = maxOf(misses, a.admissionMisses)
                    blocks = maxOf(blocks, a.blocksRun); evictions = maxOf(evictions, a.evictions); slots = "${a.media.slotCount} slots, ${a.media.slotColumns} wide" } }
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
                        counters()
                    }
                    canvas.end()
                    counters()
                }
                var dry = 0
                while (dry < DRY_FRAMES) { clock.ms += FRAME_MS; dry++; frames++; val more = canvas.frame(clock.ms); counters(); if (!more) break }
            } catch (room: cc.joycreator.joybrush.androidkit.gl.MediaRoomException) {
                // Refused mid-stroke: what the frame count reached tells how far it got.
                return Run(emptyMap(), frames, parked, misses, blocks, evictions, wet, slots, "frame $frames: ${room.message}")
            }
            canvas.releaseWindow()
            val raw = if (read.keep) HashMap<String, ByteArray>() else null
            return Run(hashes(engine, raw, read), frames, parked, misses, blocks, evictions, wet, slots, null, raw.orEmpty())
        } finally {
            runCatching { canvas.release() }
            if (engine.ready) runCatching { engine.release() }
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
