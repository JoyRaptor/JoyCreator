package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.media.DOC_PX_PER_MM
import cc.joycreator.joybrush.core.media.DabBatch
import cc.joycreator.joybrush.core.media.DryStroke
import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.MediaSpline
import cc.joycreator.joybrush.core.media.PasteBrushes
import cc.joycreator.joybrush.core.media.PasteStroke
import cc.joycreator.joybrush.core.media.StickMaterial
import cc.joycreator.joybrush.core.media.Sticks
import cc.joycreator.joybrush.core.media.WETNESS
import cc.joycreator.joybrush.core.media.WetBrushes
import cc.joycreator.joybrush.core.media.WetConstants
import cc.joycreator.joybrush.core.media.WetStroke
import cc.joycreator.joybrush.core.media.opaquePaint
import cc.joycreator.joybrush.core.media.paintFromColor
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Media Atlas v2 B1, the DEVICE proof (debug bench only): three [MediaLayerEngine]s on THIS GPU, side by side, through the
 * very same frames: the window engine, the atlas engine (JB_ATLAS, identity page table, one instance per slot) and the
 * atlas engine with its table off by one tile (the control that must be detected). The strokes are made by the app's
 * own builders (DryStroke, WetStroke, PasteStroke, an eraser batch) with a fixed number of samples per frame, so the
 * frames are the same in all three (a timed replay is not: frame batching would differ run to run). After each stroke the
 * full float state (every plane, raw bits) and the RGBA8 look are read back and compared, window vs atlas (0 required)
 * and window vs broken (> 0 required). The same check runs headless in tools/media_atlas_parity_check.js.
 *
 * A 768² window = 3 × 3 slots, so the middle tile has a neighbour on every side; strokes and passes stay 96 px inside it
 * (at the window's own edge the window clamps and the atlas reads zero, a deliberate difference that B2 removes).
 * GL thread. Allocates three engines (~100 MB each at this size) and releases them.
 */
internal object MediaAtlasProbe {
    private const val SIZE = 768

    fun probe(shaders: ShaderLibrary, paper: MediaPaperGl): String {
        // pasteCopy: the window with one copy-back per paste step (the path before paired steps): must be the window's bits.
        // banded: free placement as scrambled, its water in jobs cut into the smallest slices (WATER_JOBS_20261021), each
        // finished before the next frame: the same passes over the same pixels, band by band, so the window's bits.
        // catchUp: the atlas with the pen up (MediaLayerEngine.catchUp), each frame's 4 steps as two 2-step jobs, the second
        // reusing the first's rectangle: the window's one 4-step job, so the window's bits.
        // parked (ATLAS_ROOM_20261023, P1): free placement as scrambled, and after every wet frame each of its tiles goes into
        // the water park and comes back in ANOTHER slot (the stores would lose the flow and round the state): the window's bits.
        // atOnce (MED-c 12-23): scrambled, its paste steps in compute (blades' many at a time, MED-f: hair brushes' one by one). The same rules in another shader, so a
        // rounding may differ: how far any of it is from the window is reported, and the look must be the same to a level.
        val kinds = listOf("window", "atlas", "scrambled", "broken", "pasteCopy", "banded", "catchUp", "parked", "atOnce", "wide")   // wide (MED-f): atOnce, its blades' steps as jobs of their own
        val PK = kinds.indexOf("parked"); val AO = kinds.indexOf("atOnce"); val WD = kinds.indexOf("wide")
        val engines = kinds.map { k ->
            MediaLayerEngine(shaders, atlasMode = k != "window" && k != "pasteCopy", atlasBroken = k == "broken").also {
                // An atlas engine gets one more row of slots: its last slot is the zero slot (MediaAtlasGl.zeroSlot), never a tile's.
                it.init(SIZE, if (it.atlasMode) SIZE + 256 else SIZE); if (k == "pasteCopy") it.pastePairs = false
                if (k == "banded") { it.waterBudget = 1.0; it.slicedSteps = 0 }
                if (k == "catchUp") { it.waterBudget = 1e12; it.slicedSteps = 2; it.catchUp = true }
            }
        }
        // B2's free placement: the same 3 × 3 tiles, every one in a slot that is not its own (no two neighbours adjacent in
        // the atlas the way they are on the layer). Read back un-shuffled, it must be the window's bits.
        for (i in listOf(2, 5, PK, AO, WD)) engines[i].setResidency(SCRAMBLE.withIndex().associate { (t, slot) -> cc.joycreator.joybrush.core.paint.Tiles.key(t % 3, t / 3) to slot })
        val park = MediaWaterPark(1, 9, cols = 3, rows = 3)
        var parkedSlots = SCRAMBLE.copyOf()
        var parkNs = 0L; var parkTiles = 0
        // The ground is not parked: in the app a tile's ground comes back from its `g` store as it loads (exact RGBA8). The
        // probe has no stores, so it carries each tile's ground across itself, through this 3 x 3-tile stand-in.
        val groundStore = MediaTex.make(SIZE, SIZE, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, GLES30.GL_NEAREST)
        // The look likewise (the app loads it from the tile's look store): a slot's look outside the interior was another tile's.
        val lookStore = MediaTex.make(SIZE, SIZE, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, GLES30.GL_NEAREST)
        // Every tile of the parked engine out to the park and back, each into the slot the next tile had (all of them move).
        fun parkRoundTrip() {
            val e = engines[PK]
            GLES30.glFinish(); val t0 = System.nanoTime()
            val units = IntArray(9) { t -> park.take()!!.also { u -> e.parkSlot(cc.joycreator.joybrush.core.paint.Tiles.key(t % 3, t / 3), parkedSlots[t], park, u) } }
            for (t in 0 until 9) { val (ax, ay) = e.slotTexel(parkedSlots[t]); val gx = (t % 3) * 256; val gy = (t / 3) * 256
                e.blit(e.groundTexture(), ax, ay, ax + 256, ay + 256, groundStore, gx, gy, gx + 256, gy + 256)
                e.blit(e.lookTexture(), ax, ay, ax + 256, ay + 256, lookStore, gx, gy, gx + 256, gy + 256) }
            val before = parkedSlots
            parkedSlots = IntArray(9) { before[(it + 1) % 9] }
            e.setResidency(parkedSlots.withIndex().associate { (t, slot) -> cc.joycreator.joybrush.core.paint.Tiles.key(t % 3, t / 3) to slot })
            for (t in 0 until 9) {
                e.unparkSlot(park, units[t], parkedSlots[t]); park.give(units[t]); e.bakeTile(cc.joycreator.joybrush.core.paint.Tiles.key(t % 3, t / 3), paper)
                val (ax, ay) = e.slotTexel(parkedSlots[t]); val gx = (t % 3) * 256; val gy = (t / 3) * 256
                e.blit(groundStore, gx, gy, gx + 256, gy + 256, e.groundTexture(), ax, ay, ax + 256, ay + 256)
                e.blit(lookStore, gx, gy, gx + 256, gy + 256, e.lookTexture(), ax, ay, ax + 256, ay + 256)
            }
            GLES30.glFinish(); parkNs += System.nanoTime() - t0; parkTiles += 9
        }
        val askedWide = MediaLayerEngine.bladeStepsWide
        for (i in listOf(AO, WD)) { engines[i].bladeAtOnce; engines[i].hairAtOnce }   // built before the first stroke: one that finds them missing paints as passes
        val report = JSONObject().put("probe", "mediaAtlasB1").put("size", SIZE).put("renderer", GLES30.glGetString(GLES30.GL_RENDERER))
        val read = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
        try {
            val strokes = JSONArray()
            val ppm = DOC_PX_PER_MM
            val look = MediaLook(floatArrayOf(0.95f, 0.93f, 0.88f))
            val interior = floatArrayOf(96f, 96f, SIZE - 96f, SIZE - 96f)
            fun compare(name: String, frames: Int) {
                // Each engine against the window as it is read: holding every engine's planes at once ran past the heap (10-24).
                fun snap(i: Int): Map<String, IntArray> { val e = engines[i]; e.finishWaterJob()
                    return snapshot(e, read, e.renderLook(interior, paper, look, ppm), if (i == 2 || i == 5 || i == AO || i == WD) SCRAMBLE else if (i == PK) parkedSlots else null) }
                val base = snap(0)
                val o = JSONObject().put("stroke", name).put("frames", frames)
                for ((i, k) in kinds.withIndex()) if (i > 0) o.put(k, diff(base, snap(i)))
                o.put("changedFromEmpty", base.values.sumOf { a -> a.count { it != 0 } })
                strokes.put(o)
            }
            // A path through the middle tile and across both seam lines, kept off the window's edge.
            fun samples(n: Int, from: Float, to: Float, bend: Float, phase: Double): List<MediaSample> = List(n) { i ->
                val t = i / (n - 1.0)
                val x = from + (to - from) * t; val y = from + 0.8 * (to - from) * t + bend * sin(PI * t + phase)
                MediaSample(x.toDouble(), y, 0.35 + 0.5 * abs(sin(3 * PI * t)), 0.6, 0.4 + t, i * 8.0)
            }
            // 1) pencil (HB): a fixed 6 samples per frame
            run {
                val stick = Sticks.ALL["HB"] ?: Sticks.ALL.values.first()
                val dry = engines.map { DryStroke(stick, paper.stats.toothMm, ppm) }
                val splines = dry.map { d -> MediaSpline(sink = d::add) }
                val pts = samples(90, 230f, 540f, 40f, 0.0)
                var frames = 0
                for (chunk in pts.chunked(6)) {
                    frames++
                    for ((i, e) in engines.withIndex()) {
                        for (s in chunk) splines[i].add(s)
                        val b = dry[i].take()
                        if (b.count > 0) {
                            val last = (b.count - 1) * DabBatch.FLOATS
                            e.dryFrame(b, b.dabs[last + 16].toDouble(), b.dabs[last + 17].toDouble(), paper, StickMaterial.of(stick), ppm)
                        }
                    }
                }
                compare("pencil HB", frames)
            }
            // 2) watercolour (Round), flat, then left to run; 3) a tilted wash over it
            for ((label, slope, brushName) in listOf(Triple("watercolour Round flat", floatArrayOf(0f, 0f), "Round"),
                    Triple("watercolour wash tilted", floatArrayOf(0.2f, 0.35f), "Wash"))) {
                val brush = WetBrushes.ALL[brushName] ?: WetBrushes.ALL.values.first()
                engines.forEach { it.slope = slope }
                val wets = engines.map { WetStroke(brush, paintFromColor(doubleArrayOf(0.2, 0.45, 0.8)), ppm, 7, WETNESS[WETNESS.size / 2]) }
                val splines = wets.map { w -> MediaSpline(sink = w::add) }
                val pts = samples(60, 250f, 520f, -30f, 1.0)
                var frames = 0
                for (chunk in pts.chunked(5)) {
                    frames++
                    for ((i, e) in engines.withIndex()) { for (s in chunk) splines[i].add(s); e.wetFrame(wets[i].take(), paper, ppm, WetConstants()); e.finishWaterJob() }
                    parkRoundTrip()
                }
                repeat(10) { frames++; for (e in engines) { e.wetFrame(null, paper, ppm, WetConstants()); e.finishWaterJob() }; parkRoundTrip() }
                compare(label, frames)
            }
            engines.forEach { it.slope = floatArrayOf(0f, 0f) }
            // 4) oil (Oil round) over the wash
            run {
                val brush = PasteBrushes.ALL["Oil round"] ?: PasteBrushes.ALL.values.first()
                engines.forEach { it.reloadBrush(opaquePaint(doubleArrayOf(0.7, 0.25, 0.1)), brush, 11) }
                val paste = engines.map { PasteStroke(brush, ppm, 1.0) }
                val splines = paste.map { p -> MediaSpline(sink = p::add) }
                val pts = samples(60, 520f, 240f, 25f, 2.0)
                var frames = 0
                for (chunk in pts.chunked(4)) {
                    frames++
                    for ((i, e) in engines.withIndex()) { for (s in chunk) splines[i].add(s); MediaLayerEngine.bladeStepsWide = i == WD; e.pasteSteps(paste[i].take(), brush, paper, ppm, 11, atOnce = i == AO || i == WD) }
                }
                compare("oil round", frames)
            }
            // 4a) MED-f 12-23: the other kinds of hair brush, over what is there: heaps, carry, cover, pull, uneven press.
            for ((i4, name) in listOf("Impasto flat", "Oil flat", "Fan blender", "All-round").withIndex()) {
                val brush = (PasteBrushes.ALL[name] ?: continue).let { it.copy(widthMm = minOf(it.widthMm, 5.0), lenMm = minOf(it.lenMm, 5.0)) }
                engines.forEach { it.reloadBrush(opaquePaint(doubleArrayOf(0.15 + 0.2 * i4, 0.6 - 0.1 * i4, 0.3)), brush, 20 + i4) }
                val paste = engines.map { PasteStroke(brush, ppm, 1.0) }
                val splines = paste.map { p -> MediaSpline(sink = p::add) }
                val pts = samples(50, if (i4 % 2 == 0) 250f else 520f, if (i4 % 2 == 0) 520f else 250f, 30f - 15f * i4, 0.4 * i4)
                var frames = 0
                for (chunk in pts.chunked(5)) {
                    frames++
                    for ((i, e) in engines.withIndex()) { for (s in chunk) splines[i].add(s); MediaLayerEngine.bladeStepsWide = i == WD; e.pasteSteps(paste[i].take(), brush, paper, ppm, 20 + i4, atOnce = i == AO || i == WD) }
                }
                compare("hair: $name", frames)
            }
            // 4b) a palette knife (trowel) back across it: many steps a frame, the paired steps' strips and leftovers
            run {
                val brush = PasteBrushes.ALL["Palette knife 1"] ?: PasteBrushes.ALL.values.first()
                engines.forEach { it.reloadBrush(opaquePaint(doubleArrayOf(0.2, 0.3, 0.75)), brush, 12) }
                val paste = engines.map { PasteStroke(brush, ppm, 1.0) }
                val splines = paste.map { p -> MediaSpline(sink = p::add) }
                val pts = samples(50, 250f, 520f, -20f, 0.5)
                var frames = 0
                for (chunk in pts.chunked(5)) {
                    frames++
                    for ((i, e) in engines.withIndex()) { for (s in chunk) splines[i].add(s); MediaLayerEngine.bladeStepsWide = i == WD; e.pasteSteps(paste[i].take(), brush, paper, ppm, 12, atOnce = i == AO || i == WD) }
                }
                compare("palette knife", frames)
            }
            // 4c) MEDIA-SPEED 12-09: knives on their edge, turned with the pen, whose steps the atlas engines draw band by band
            // (MediaLayerEngine.pasteBands): the window draws each box whole, so any band that missed a pixel shows here. Blades
            // shortened to 10 mm so the edge stays inside the interior.
            for ((label, name) in listOf("palette knife 2 bands" to "Palette knife 2", "scraper bands" to "Scraper")) {
                val brush = (PasteBrushes.ALL[name] ?: continue).copy(bladeLenMm = 10.0)
                engines.forEach { it.reloadBrush(opaquePaint(doubleArrayOf(0.85, 0.75, 0.2)), brush, 13) }
                val paste = engines.map { PasteStroke(brush, ppm, 1.0) }
                val splines = paste.map { p -> MediaSpline(sink = p::add) }
                val pts = samples(36, 330f, 410f, 14f, 0.3)
                var frames = 0
                for (chunk in pts.chunked(4)) {
                    frames++
                    for ((i, e) in engines.withIndex()) { for (s in chunk) splines[i].add(s); MediaLayerEngine.bladeStepsWide = i == WD; e.pasteSteps(paste[i].take(), brush, paper, ppm, 13, atOnce = i == AO || i == WD) }
                }
                compare(label, frames)
            }
            // Free placement (scrambled, banded, parked) is where bands are drawn; the identity atlas keeps its window edge.
            report.put("pasteBandedSteps", engines[2].pasteBandedSteps)
            // MED-c 2: the scrambled engine pairs banded steps too; those pairs are inside its 0 px against the window.
            report.put("pastePairedBandSteps", engines[2].pastePairedBandSteps).put("pasteSettledPairs", engines[2].pasteSettledPairs)
            report.put("pasteAtOnceSteps", engines[AO].pasteAtOnceSteps).put("pasteHairSteps", engines[AO].pasteHairSteps)
            // 5) the eraser across everything, both seams
            run {
                var frames = 0
                for (f in 0 until 8) {
                    frames++
                    val n = 6
                    val dabs = FloatArray(n * DabBatch.FLOATS)
                    var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
                    for (k in 0 until n) {
                        val a = (f * n + k) / (8.0 * n) * 2 * PI
                        val x = SIZE / 2 + 140 * cos(a); val y = SIZE / 2 + 140 * sin(a)
                        val o = k * DabBatch.FLOATS
                        dabs[o] = x.toFloat(); dabs[o + 1] = y.toFloat(); dabs[o + 2] = 18f; dabs[o + 3] = 0.5f + 0.5f * (k % 2)
                        x0 = minOf(x0, x - 18); y0 = minOf(y0, y - 18); x1 = maxOf(x1, x + 18); y1 = maxOf(y1, y + 18)
                    }
                    val batch = DabBatch(dabs, n, doubleArrayOf(x0 - 2, y0 - 2, x1 + 2, y1 + 2))
                    for (e in engines) e.eraseFrame(batch, setOf("p0", "p1", "paper", "w0", "w1"))
                }
                compare("eraser", frames)
            }
            report.put("strokes", strokes)
            var atlasBad = 0L; var brokenSeen = 0L; var vacuous = false
            for (i in 0 until strokes.length()) {
                val s = strokes.getJSONObject(i)
                atlasBad += s.getJSONObject("atlas").getLong("pixels"); brokenSeen += s.getJSONObject("broken").getLong("pixels")
                if (s.getInt("changedFromEmpty") < 1000) vacuous = true
            }
            var scrambledBad = 0L
            for (i in 0 until strokes.length()) scrambledBad += strokes.getJSONObject(i).getJSONObject("scrambled").getLong("pixels")
            var bandedBad = 0L
            for (i in 0 until strokes.length()) bandedBad += strokes.getJSONObject(i).getJSONObject("banded").getLong("pixels")
            var catchUpBad = 0L
            for (i in 0 until strokes.length()) catchUpBad += strokes.getJSONObject(i).getJSONObject("catchUp").getLong("pixels")
            var parkedBad = 0L
            for (i in 0 until strokes.length()) parkedBad += strokes.getJSONObject(i).getJSONObject("parked").getLong("pixels")
            var atOnceBad = 0L; var atOnceLevel = 0; var atOnceMost = 0.0
            for (i in 0 until strokes.length()) strokes.getJSONObject(i).getJSONObject("atOnce").let {
                atOnceBad += it.getLong("pixels"); atOnceLevel = maxOf(atOnceLevel, it.optInt("look most"))
                atOnceMost = maxOf(atOnceMost, it.optDouble("p0 most", 0.0), it.optDouble("p1 most", 0.0))
            }
            val atOncePass = engines[AO].pasteAtOnceSteps > 0L && engines[AO].pasteHairSteps > 0L && atOnceLevel <= 1
            report.put("atOnceVsWindowPixels", atOnceBad).put("atOnceLookLevels", atOnceLevel).put("atOnceMostPaintMm", atOnceMost).put("atOncePass", atOncePass)
            report.put("parkedVsWindowPixels", parkedBad).put("parkRoundTrips", parkTiles / 9)
                .put("parkCopyMsPerTile", if (parkTiles > 0) parkNs / 1e6 / parkTiles else JSONObject.NULL)   // out AND back, 92 B a texel
            var wideBad = 0L
            for (i in 0 until strokes.length()) wideBad += strokes.getJSONObject(i).getJSONObject("wide").getLong("pixels")
            report.put("wideVsWindowPixels", wideBad).put("wideSteps", engines[WD].pasteAtOnceSteps)
            var pasteBad = 0L
            for (i in 0 until strokes.length()) pasteBad += strokes.getJSONObject(i).getJSONObject("pasteCopy").getLong("pixels")
            report.put("atlasVsWindowPixels", atlasBad).put("scrambledVsWindowPixels", scrambledBad).put("pastePairsVsCopyPixels", pasteBad)
                .put("bandedVsWindowPixels", bandedBad).put("catchUpVsWindowPixels", catchUpBad)
                .put("brokenDetectedPixels", brokenSeen).put("nonvacuous", !vacuous)
            // The admission's count (review E3) against what the GL says each engine holds.
            val ledger = org.json.JSONArray(); var ledgerBad = 0
            for (e in engines) {
                val gl = JSONObject(e.memoryReport()).optLong("totalBytes", -1L); val counted = e.heldStoreBytes()
                if (gl != counted) ledgerBad++
                ledger.put(JSONObject().put("gl", gl).put("counted", counted).put("water", e.hasWater).put("coarse", e.coarseWater))
            }
            report.put("ledger", ledger).put("ledgerMismatches", ledgerBad)
            report.put("glError", GLES30.glGetError())
            // Coarse water builds its terrain once a job (MediaLayerEngine.startJob), so two 2-step jobs read a fresher terrain
            // than the window's one 4-step job: catchUp equals the window only with full-resolution water (Note 9 12-09: 0 px
            // fine, 1.3-1.9 M px coarse). It is still reported for coarse water.
            val catchUpCoarse = engines[kinds.indexOf("catchUp")].coarseWater
            report.put("catchUpCompared", !catchUpCoarse)
            report.put("pass", atlasBad == 0L && scrambledBad == 0L && pasteBad == 0L && bandedBad == 0L && (catchUpCoarse || catchUpBad == 0L) && parkedBad == 0L &&
                wideBad == 0L && (atOncePass || !engines[AO].bladeAtOnce || !engines[AO].hairAtOnce) && brokenSeen > 0L && !vacuous &&
                (MediaLayerEngine.pasteBands < 2 || engines[2].pasteBandedSteps > 0L) &&
                (MediaLayerEngine.pasteBands < 2 || !MediaLayerEngine.pairBands || engines[2].pastePairedBandSteps > 0L) && ledgerBad == 0 && ledger.length() > 0)
        } catch (e: Throwable) {
            report.put("pass", false).put("error", e.toString()).put("at", e.stackTrace.take(8).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" })
        } finally {
            MediaLayerEngine.bladeStepsWide = askedWide
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, intArrayOf(read), 0)
            engines.forEach { runCatching { it.release() } }
            runCatching { park.release() }
            runCatching { MediaTex.deleteTex(groundStore, lookStore) }
        }
        return report.toString()
    }

    /** Tile t (column t % 3, row t / 3) lives in slot SCRAMBLE[t] in the scrambled engine. */
    private val SCRAMBLE = intArrayOf(4, 7, 1, 8, 0, 5, 2, 6, 3)

    /** Every state plane as raw float bits, and the look as RGBA8 bytes widened to ints; [slots]: put scrambled tiles back. */
    private fun snapshot(e: MediaLayerEngine, fbo: Int, look: Int, slots: IntArray? = null): Map<String, IntArray> {
        val out = LinkedHashMap<String, IntArray>()
        for ((name, tex) in e.stateTextures().toSortedMap()) {
            val size = SIZE / e.stateTexelPx(name)   // coarse water's planes are at half resolution
            out[name] = unscramble(readFloatBits(fbo, tex, size), slots, size)
        }
        out["look"] = unscramble(readBytes(fbo, look), slots)
        return out
    }

    /** Layer layout from slot layout: tile t's 256² block copied from slot [slots] [t]'s place (4 ints per texel). */
    private fun unscramble(a: IntArray, slots: IntArray?, size: Int = SIZE): IntArray {
        if (slots == null) return a
        val o = IntArray(a.size); val side = 256 * size / SIZE; val n = size / side
        for (t in slots.indices) {
            val tx = t % n; val ty = t / n; val sx = slots[t] % n; val sy = slots[t] / n
            for (row in 0 until side) System.arraycopy(a, ((sy * side + row) * size + sx * side) * 4, o, ((ty * side + row) * size + tx * side) * 4, side * 4)
        }
        return o
    }

    private fun attach(fbo: Int, tex: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
        check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "probe readback target incomplete" }
    }

    private fun readFloatBits(fbo: Int, tex: Int, size: Int = SIZE): IntArray {
        attach(fbo, tex)
        val b = ByteBuffer.allocateDirect(size * size * 16).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_FLOAT, b)
        val ints = IntArray(size * size * 4); b.asIntBuffer().get(ints); return ints
    }

    private fun readBytes(fbo: Int, tex: Int): IntArray {
        attach(fbo, tex)
        val b = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, SIZE, SIZE, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, b)
        return IntArray(SIZE * SIZE * 4) { b.get(it).toInt() and 0xFF }
    }

    /** Pixels (4 channels) that differ in any plane, per plane, and their total. */
    private fun diff(a: Map<String, IntArray>, b: Map<String, IntArray>): JSONObject {
        val o = JSONObject(); var total = 0L
        for ((name, x) in a) {
            val y = b[name] ?: run { o.put(name, "missing"); total += x.size / 4; null } ?: continue
            var px = 0; var most = 0f; var level = 0
            var i = 0
            while (i < x.size) { if (x[i] != y[i] || x[i + 1] != y[i + 1] || x[i + 2] != y[i + 2] || x[i + 3] != y[i + 3]) {
                px++
                for (c in i until i + 4) if (name == "look") level = maxOf(level, abs(x[c] - y[c])) else {
                    val d = abs(Float.fromBits(x[c]) - Float.fromBits(y[c])); most = if (d.isNaN()) Float.MAX_VALUE else maxOf(most, d)
                } }; i += 4 }
            if (px > 0) o.put(name, px).put("$name most", if (name == "look") level else most.toDouble())
            total += px
        }
        return o.put("pixels", total)
    }
}
