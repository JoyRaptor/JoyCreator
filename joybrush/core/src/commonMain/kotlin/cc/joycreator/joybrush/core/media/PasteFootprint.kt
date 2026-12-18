package cc.joycreator.joybrush.core.media

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Where a paste step can change the canvas: a tight, oriented, conservative box around the brush footprint's SUPPORT.
 *
 * WHY. Each paste step (one per 0.3 mm of pen travel) ran the canvas-side dab pass, and the copy back, over a square
 * of half-size `hypot(halfW, lenMax) + 0.3 mm` (a blade: `bladeLen + bladeHalf + 1.5 mm`). For Oil round that is a
 * 416 px square (~173k px) around a footprint of 15-30k px, and the pass is fill-bound on the Note 9 (Adreno 630,
 * ~54 ms/frame on a scribble). The dab shader (`jb_paste_dab.frag`) starts with `o_p0 = p0; o_p1 = p1` (line 40) and
 * returns that unchanged input at line 47 (blade: `cov <= 0`) and line 83 (hair/trowel/edge: `cover <= 0`); every
 * other write comes after those returns, and NaN results also fall back to the input (lines 72, 141). So any pixel
 * where the shader's coverage is zero is a passthrough, and skipping it (leaving the destination as it was, which is
 * what the copy back would have written) is BIT-EXACT. This file bounds where coverage can be non-zero.
 *
 * The engine must keep drawing the OLD square quad and SCISSOR it to this box, not draw a smaller quad: the vertex
 * shader interpolates `v_docPx`/`v_layerPx` across the quad, so a different quad rounds them differently, which moves
 * the shader's noise by an ulp and breaks bit-exactness (measured on SwiftShader by media_paste_rect_parity_check.js:
 * a smaller quad changes ~10% of the layer's pixels by ulps; scissoring the same quad changes none).
 *
 * It is a pure function of the step, the brush and the two scales, so it is unit-testable without a GPU
 * (PasteFootprintTest) and checked against the real shaders in `tools/media_paste_rect_parity_check.js`.
 *
 * All derivations below are in the shader's own units (mm; one layer px is `px = 1/(pxPerMm * layerScale)` mm) and
 * every bound is an over-estimate: a box that is too big costs a little fill, one that is too small changes pixels.
 *
 * ### Hair brushes (round 0, flat/fan 1, trowel knife 2 and cutting edge 3 without `blade`): `jb_pasteCover`
 *  - ALONG, `b = dot(rel, lDir)`: jb_paste.glsl line 73 returns 0 unless `-aaB <= b <= len + aaB` with `aaB = px`. The flat brush's
 *    arc "lead" (line 90, `b -= lead`) happens AFTER that test and only tightens it further, and the end ramp
 *    (lines 113-114, `aaE = max(aaB, 1.2 slideMm)`) is wider than line 73 so line 73 is the binding limit. The arc
 *    (a fan's deep arc included) therefore needs NO term here: it moves the front inward, never outward.
 *  - ACROSS, `a = dot(rel, wDir) / halfW'` with `halfW' = max(halfW, 1e-3)` (jb_paste_dab.frag line 77), then scaled
 *    by `1 - rag` where `rag = jb_pasteRag` (dab.frag line 78; defined at jb_paste.glsl lines 62-67). The side test is
 *    `smoothstep(half_ + aaA, half_ - aaA, |a|)` (jb_paste.glsl line 99), non-zero only for `|a| < half_ + aaA`, and
 *    `half_ <= 1` for every shape (round: glsl lines 81/85; flat 94, knife 97), `aaA = px / halfW'` (dab.frag line 82).
 *    So `|dot(rel, wDir)| < (halfW' + px) / (1 - rag)`.
 *    `rag` is bounded by its noise range ([0,1) noise, so each `noise - 0.5` is within +-0.5): hair shapes
 *    `|u_rag| * (0.10 * 0.5 + 0.06 * 0.5) = 0.08 |u_rag|` (line 66), shapes above 1.5 `0.14 * 0.5 + 0.05 * 0.5 = 0.095`
 *    (line 65). The worst case is the largest positive `rag` (it shrinks `a`, widening the footprint in mm).
 *  - A fan's `u_sparse` (line 101-104) and the fingers (107-110) only multiply `side` by a factor <= 1, so they never
 *    extend the support.
 *
 * ### Rigid blade (`blade` brushes: Palette knife 2, Scraper): `jb_bladeCover` (jb_paste.glsl 187-195)
 *  - Blade frame: `xb = dot(rel, bladeDir)` along the edge, `yb = dot(rel, perp(bladeDir))` across (lines 188-189).
 *  - `jb_bladeHalf` (184-186) is `bladeHalfW * mix(0.35, 1, smoothstep(0, ., xb))`, so `0.35 bladeHalfW` for `xb <= 0`
 *    and `<= bladeHalfW` everywhere. Edges ramp over `aaS = max(px, 1.2 slideMm)` (line 192).
 *  - `along` (193) is non-zero for `-0.3 half_ - aaS < xb < bladeLen + aaS`; for `xb <= 0` (where the lower limit
 *    lives) `half_ = 0.35 bladeHalfW`, giving `xb > -0.105 bladeHalfW - aaS`.
 *  - The across factor (194) is non-zero for `|yb| < half_ + aaS <= bladeHalfW + aaS`.
 *
 * ### Mapping to the layer
 * The box's four corners are mapped back to doc px with the SAME frame the shader reads
 * (`rel = (docPx - center) / pxPerMm`, so `docPx = center + pxPerMm * (u * uAxis + v * vAxis)`), padded by
 * [SAFETY_PAD_PX] layer px for float32 rounding of `v_docPx` (it is rebuilt from `p / u_layerScale` per pixel), and
 * the axis-aligned bounds of the four corners are taken. Finally the result is intersected with the LEGACY square, so
 * the new rectangle is never larger than the old one (and anything the old square clipped stays clipped: the same
 * behaviour as before, bit for bit). Unit-orthogonal frames are assumed (the step builder produces them); a frame that
 * is not falls back to the legacy square rather than guessing.
 */
object PasteFootprint {
    /** Extra layer px added around the box on every side (float32 rounding of the per-pixel doc position). */
    const val SAFETY_PAD_PX = 2.0

    /** How much more ragged a loaded brush is where it lands (jb_paste.glsl `JB_LAND_RAG`, times `u_land`). */
    const val LAND_RAG = 2.0

    /** How much wider a loaded brush planted hard splays its hairs (jb_paste.glsl `JB_LAND_SPLAY`, times `u_land`). */
    const val LAND_SPLAY = 0.14

    /** `rag` is divided out of the across axis; beyond this the bound explodes, so use the legacy square instead. */
    private const val MAX_RAG = 0.5

    /** An oriented box in a step's frame: `u` along [uX],[uY] (unit, doc space) and `v` along [vX],[vY], in mm from the pen point. */
    class OrientedBox(
        val uX: Double, val uY: Double, val vX: Double, val vY: Double,
        val uMin: Double, val uMax: Double, val vMin: Double, val vMax: Double,
    )

    /** The half-size, in doc px, of the square every paste step used before this existed (still available as the A/B reference). */
    fun legacyHalfSizePx(st: PasteStep, b: PasteBrush, pxPerMm: Double): Double =
        (if (b.blade) (st.bladeLen ?: b.bladeLenMm) + b.bladeHalfMm + 1.5
         else hypot(st.halfW * landWiden(st, b), st.lenMax) + 0.3 + max(heapAheadMm(st, b, 1.0 / pxPerMm), heapSideMm(st, b, 1.0 / pxPerMm))) * pxPerMm

    /** Whether this step draws the heap ([PasteHeap]): a heaping brush's marked step. Every other step keeps its old box. */
    fun heaps(st: PasteStep, b: PasteBrush): Boolean = b.heapNow > 0.0 && st.heapSteps > 0

    /**
     * How far ahead of its front (mm) a heap step ([heaps]) pushes paint: as far as the steps it stands for slid
     * ([PasteStep.heapSlideMm]), plus [pxMm] twice (the push is rounded to whole layer pixels, MediaLayerEngine.heapOffsets).
     * 0 on every other step, so its box is the one before the heap, to the bit.
     */
    fun heapAheadMm(st: PasteStep, b: PasteBrush, pxMm: Double): Double =
        if (heaps(st, b)) st.heapSlideMm + 2 * pxMm else 0.0

    /** How far past its sides (mm) a heap step squeezes paint ([PasteHeap.sideMm]), plus two pixels; 0 on every other step. */
    fun heapSideMm(st: PasteStep, b: PasteBrush, pxMm: Double): Double =
        if (heaps(st, b)) PasteHeap.sideMm(st) + 2 * pxMm else 0.0

    /**
     * A loaded hair brush's landing reaches wider than the square was drawn for (its splay and its more ragged edge), so the
     * square (the quad the dab pass draws) widens with it: exactly 1 on every other step, so every other square, and every
     * clean-cut brush's, is the one before. Without it a planted Fan blender's splay was cut off straight (PasteFootprintTest).
     */
    fun landWiden(st: PasteStep, b: PasteBrush): Double {
        if (!b.loadedEnds || b.shape > 1 || st.land <= 0.0) return 1.0
        val rag0 = abs(b.rag ?: 1.0) * (0.10 * 0.5 + 0.06 * 0.5)
        return (1 + LAND_SPLAY * st.land) * (1 - rag0) / max(1 - rag0 * (1 + LAND_RAG * st.land), 0.5)
    }

    /** The old square as doc px bounds `[x0, y0, x1, y1]`. */
    fun legacyBounds(st: PasteStep, b: PasteBrush, pxPerMm: Double): DoubleArray {
        val r = legacyHalfSizePx(st, b, pxPerMm)
        return doubleArrayOf(st.x - r, st.y - r, st.x + r, st.y + r)
    }

    /**
     * The oriented support box in mm (see the class notes for every bound), or null when the frame is degenerate and
     * the caller must use the legacy square. Uses the same uniform defaults the engine uploads (`rag` 1, blade sizes
     * from the step first).
     */
    fun orientedBox(st: PasteStep, b: PasteBrush, layerScale: Double, pxPerMm: Double): OrientedBox? {
        val px = 1.0 / (pxPerMm * layerScale)   // one LAYER px in mm: the shader's `px` (dab.frag line 80) / `pxB` (line 44)
        if (!(px > 0.0) || !px.isFinite()) return null
        if (b.blade) {
            val bladeLen = st.bladeLen ?: b.bladeLenMm.takeIf { it != 0.0 } ?: 1.0
            val half = st.bladeHalf ?: b.bladeHalfMm.takeIf { it != 0.0 } ?: 1.0
            if (!unitFrame(st.bladeDirX, st.bladeDirY, -st.bladeDirY, st.bladeDirX)) return null
            val aaS = max(px, 1.2 * st.slideMm)
            return OrientedBox(
                st.bladeDirX, st.bladeDirY, -st.bladeDirY, st.bladeDirX,
                uMin = -0.3 * 0.35 * half - aaS, uMax = bladeLen + aaS,
                vMin = -(half + aaS), vMax = half + aaS,
            )
        }
        if (!unitFrame(st.wDirX, st.wDirY, st.lDirX, st.lDirY)) return null
        // A loaded brush's landing is more ragged (jb_paste.glsl JB_LAND_RAG); its other ends only move inward along the hair.
        val landed = if (b.loadedEnds) 1.0 + LAND_RAG * st.land else 1.0
        val ragMax = if (b.shape > 1) 0.14 * 0.5 + 0.05 * 0.5 else landed * abs(b.rag ?: 1.0) * (0.10 * 0.5 + 0.06 * 0.5)
        if (ragMax > MAX_RAG) return null
        val halfW = max(st.halfW * (if (b.loadedEnds && b.shape <= 1) 1.0 + LAND_SPLAY * st.land else 1.0), 1e-3)
        // A heap step's pushed paint lands past its plain outline: ahead, and squeezed out at the sides.
        val across = max((halfW + px) / (1.0 - ragMax), halfW + heapSideMm(st, b, px))
        return OrientedBox(
            st.wDirX, st.wDirY, st.lDirX, st.lDirY,
            uMin = -across, uMax = across,
            vMin = -max(px, heapAheadMm(st, b, px)), vMax = st.len + px,
        )
    }

    /**
     * The doc-px bounds `[x0, y0, x1, y1]` of [orientedBox], padded, BEFORE the intersection with the legacy square
     * (what the unit tests check against the shader's support); null = fall back to the legacy square.
     */
    fun supportBounds(st: PasteStep, b: PasteBrush, layerScale: Double, pxPerMm: Double): DoubleArray? {
        val box = orientedBox(st, b, layerScale, pxPerMm) ?: return null
        var x0 = Double.POSITIVE_INFINITY; var y0 = Double.POSITIVE_INFINITY
        var x1 = Double.NEGATIVE_INFINITY; var y1 = Double.NEGATIVE_INFINITY
        for (u in doubleArrayOf(box.uMin, box.uMax)) for (v in doubleArrayOf(box.vMin, box.vMax)) {
            val x = st.x + pxPerMm * (u * box.uX + v * box.vX)
            val y = st.y + pxPerMm * (u * box.uY + v * box.vY)
            x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y)
        }
        val pad = SAFETY_PAD_PX / layerScale
        return doubleArrayOf(x0 - pad, y0 - pad, x1 + pad, y1 + pad)
    }

    /** What the engine uses: [supportBounds] clipped to the legacy square (never larger than before), or the square itself. */
    fun docBounds(st: PasteStep, b: PasteBrush, layerScale: Double, pxPerMm: Double): DoubleArray {
        val old = legacyBounds(st, b, pxPerMm)
        val s = supportBounds(st, b, layerScale, pxPerMm) ?: return old
        return doubleArrayOf(max(old[0], s[0]), max(old[1], s[1]), min(old[2], s[2]), min(old[3], s[3]))
    }

    /**
     * [docBounds] cut into at most [maxBands] bands that hug the turned footprint (MEDIA-SPEED, big knives, 2026-12-09).
     *
     * WHY. A knife's edge (Palette knife 2, 3, the Scraper held on its edge) is about 1.2 mm thick and up to 24 mm long, and a
     * grown knife much longer; turned 45 degrees its axis-aligned box is a square around a thin diagonal line, about
     * (length / thickness) / pi times the pixels that can change on average over the angles, and every step shaded and
     * copied all of it (Note 9 12-04: big knives 150-1000 ms a frame, nearly all paste steps). The bands are slices of that
     * box along its longer side, each cut down to where the padded oriented box crosses it, so together they hold every
     * pixel [docBounds] holds that the brush can change. The engine draws and copies band by band in free atlas placement,
     * where no varying is interpolated across the quad: the same pixels, bit for bit; only fewer of the passthrough ones.
     *
     * One band ([docBounds] itself) when the box is not mostly empty (round and flat hair brushes, a knife held square to
     * the page): the bands cost a draw and a copy each. [maxBands] < 2 turns them off.
     */
    fun bands(st: PasteStep, b: PasteBrush, layerScale: Double, pxPerMm: Double, maxBands: Int): List<DoubleArray> {
        val rect = docBounds(st, b, layerScale, pxPerMm)
        val w = rect[2] - rect[0]; val h = rect[3] - rect[1]
        if (maxBands < 2 || !(w > 0.0) || !(h > 0.0)) return listOf(rect)
        val box = orientedBox(st, b, layerScale, pxPerMm) ?: return listOf(rect)
        val pad = SAFETY_PAD_PX / layerScale   // doc px, as supportBounds pads
        val padMm = pad / pxPerMm
        val u0 = box.uMin - padMm; val u1 = box.uMax + padMm; val v0 = box.vMin - padMm; val v1 = box.vMax + padMm
        val boxArea = (u1 - u0) * (v1 - v0) * pxPerMm * pxPerMm
        val area = w * h
        if (!(boxArea > 0.0) || area < BAND_MIN_AREA_PX || area < bandWorth * boxArea) return listOf(rect)
        val n = min(maxBands, kotlin.math.ceil(area / (bandWorth * boxArea)).toInt()).coerceAtLeast(2)
        // The padded oriented box's corners in doc px, in order round it.
        val xs = DoubleArray(4); val ys = DoubleArray(4)
        val us = doubleArrayOf(u0, u1, u1, u0); val vs = doubleArrayOf(v0, v0, v1, v1)
        for (i in 0 until 4) {
            xs[i] = st.x + pxPerMm * (us[i] * box.uX + vs[i] * box.vX)
            ys[i] = st.y + pxPerMm * (us[i] * box.uY + vs[i] * box.vY)
        }
        val alongY = h >= w   // slice along the longer side
        val lo = if (alongY) rect[1] else rect[0]
        val hi = if (alongY) rect[3] else rect[2]
        val out = ArrayList<DoubleArray>(n)
        for (k in 0 until n) {
            val s0 = lo + (hi - lo) * k / n
            val s1 = if (k == n - 1) hi else lo + (hi - lo) * (k + 1) / n
            // Across this slice (with the pad either side, for rounding), how far the padded box reaches on the other axis.
            val span = (if (alongY) crossSpan(xs, ys, s0 - pad, s1 + pad) else crossSpan(ys, xs, s0 - pad, s1 + pad)) ?: continue
            val c0 = max(span[0] - pad, if (alongY) rect[0] else rect[1])
            val c1 = min(span[1] + pad, if (alongY) rect[2] else rect[3])
            if (c1 <= c0) continue
            out += if (alongY) doubleArrayOf(c0, s0, c1, s1) else doubleArrayOf(s0, c0, s1, c1)
        }
        return if (out.isEmpty()) listOf(rect) else out
    }

    /** Below this many doc px a step's box is drawn whole: a band's draw and copy cost more than the pixels they save. */
    const val BAND_MIN_AREA_PX = 128.0 * 128.0

    /** Bands are cut only where the box is at least this many times the oriented footprint, and about one band per that much. */
    const val BAND_WORTH = 2.0
    /** MED-b PROBE ONLY: [BAND_WORTH] as a knob (bench `jb_band_worth`). */
    var bandWorth = BAND_WORTH

    /**
     * The [c] range (min, max) of the convex polygon ([c], [s]) where its [s] lies within [s0]..[s1]: its corners in the slice
     * and where its edges cross the slice's two lines. Null when the polygon misses the slice.
     */
    private fun crossSpan(c: DoubleArray, s: DoubleArray, s0: Double, s1: Double): DoubleArray? {
        var mn = Double.POSITIVE_INFINITY; var mx = Double.NEGATIVE_INFINITY
        val n = c.size
        for (i in 0 until n) {
            if (s[i] in s0..s1) { mn = min(mn, c[i]); mx = max(mx, c[i]) }
            val j = (i + 1) % n
            val ds = s[j] - s[i]
            if (ds == 0.0) continue
            for (line in doubleArrayOf(s0, s1)) {
                val t = (line - s[i]) / ds
                if (t in 0.0..1.0) { val x = c[i] + (c[j] - c[i]) * t; mn = min(mn, x); mx = max(mx, x) }
            }
        }
        return if (mn <= mx) doubleArrayOf(mn, mx) else null
    }

    private fun unitFrame(ux: Double, uy: Double, vx: Double, vy: Double): Boolean {
        val tol = 1e-3
        return abs(hypot(ux, uy) - 1.0) < tol && abs(hypot(vx, vy) - 1.0) < tol && abs(ux * vx + uy * vy) < tol
    }
}
