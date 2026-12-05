package com.fadcam.ui.lobby.hero;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which moments of a finished Studio video the lobby hero jumps between (HERO-1, tier a: zero rendering, the export
 * itself plays muted). Pure Java, tested on a plain JVM.
 *
 * <p>The owner's rules (12-05): spread across the length; skip the first and last two seconds (fades, black leaders,
 * end cards); prefer motion, cuts and titles; skip black, frozen or near-empty frames. The video is cut into as many
 * equal stretches as there are moments, and each stretch gives its best-looking sample. A stretch where every sample
 * is unusable still gives one (its middle), so the hero never comes up short; a video too short for the margins
 * shrinks them.</p>
 */
public final class HeroMoments {

    /** One small look at the video, measured off the main thread (a tiny decoded frame). All values 0..1. */
    public static final class Sample {
        public final long atMs;
        /** Mean brightness. */
        public final float luma;
        /** How much is in the frame (spread of brightness): near 0 is a flat, empty picture. */
        public final float detail;
        /** How different it is from the sample before: near 0 is frozen; a spike is a cut. */
        public final float change;
        /** A title is on screen here (from the project, when known). */
        public final boolean title;

        public Sample(long atMs, float luma, float detail, float change, boolean title) {
            this.atMs = atMs;
            this.luma = luma;
            this.detail = detail;
            this.change = change;
            this.title = title;
        }
    }

    /** Below this brightness the frame is black. */
    static final float BLACK = 0.06f;
    /** Below this spread the frame is empty (one flat colour). */
    static final float EMPTY = 0.025f;
    /** Below this change the picture is frozen. */
    static final float FROZEN = 0.004f;
    /** The margins the owner asked for. */
    static final long EDGE_MS = 2000;

    private HeroMoments() {}

    /**
     * Where each moment starts, in time order, {@code count} of them (fewer only when the video is shorter than
     * {@code count} pieces), each {@code pieceMs} long and never overlapping.
     *
     * @param samples may be empty (the stretches' middles are used); any order
     */
    public static long[] pick(long durationMs, int count, long pieceMs, List<Sample> samples) {
        if (durationMs <= 0 || count <= 0 || pieceMs <= 0) return new long[0];
        if (durationMs <= pieceMs) return new long[]{0};
        int n = (int) Math.max(1, Math.min(count, durationMs / pieceMs));
        // The margins shrink for a short video, so the pieces still fit between them.
        long edge = Math.min(EDGE_MS, Math.max(0, (durationMs - n * pieceMs) / 2));
        long from = edge, to = durationMs - edge - pieceMs;    // a moment starts in [from, to]
        if (to < from) to = from;
        List<Sample> sorted = new ArrayList<>(samples == null ? new ArrayList<>() : samples);
        sorted.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        long[] out = new long[n];
        double span = (to - from) / (double) n;
        for (int i = 0; i < n; i++) {
            long s0 = from + Math.round(span * i), s1 = from + Math.round(span * (i + 1));
            long mid = (s0 + s1) / 2;
            Sample best = null;
            double bestScore = -1;
            for (Sample s : sorted) {
                if (s.atMs < s0 || s.atMs > s1 || s.atMs < from || s.atMs > to) continue;
                if (!usable(s)) continue;
                double sc = score(s, sorted);
                if (sc > bestScore) { bestScore = sc; best = s; }
            }
            out[i] = best != null ? best.atMs : mid;
        }
        return spaced(out, pieceMs, from, to);
    }

    /** Not black, not empty, not frozen. */
    static boolean usable(Sample s) {
        return s.luma >= BLACK && s.detail >= EMPTY && s.change >= FROZEN;
    }

    /** Motion and detail count; a cut (a change well above its neighbours') and a title count extra. */
    static double score(Sample s, List<Sample> all) {
        double sc = Math.min(1.0, s.change * 4) * 2 + Math.min(1.0, s.detail * 4);
        if (isCut(s, all)) sc += 1.0;
        if (s.title) sc += 1.5;
        return sc;
    }

    /** A change at least three times the change of the samples on either side, and large in itself. */
    static boolean isCut(Sample s, List<Sample> all) {
        int i = all.indexOf(s);
        if (i < 0 || s.change < 0.12f) return false;
        float before = i > 0 ? all.get(i - 1).change : 0f, after = i + 1 < all.size() ? all.get(i + 1).change : 0f;
        return s.change >= 3 * Math.max(before, after);
    }

    /**
     * Measure one small decoded frame ({@code argb} pixels): its mean brightness, its detail (the spread of brightness,
     * scaled so a busy picture is near 1) and how much it differs from the frame before ({@code prevLuma}, null for the
     * first). Its brightness per pixel goes into {@code lumaOut} (same length as {@code argb}) for the next call.
     * Returns {@code {luma, detail, change}}, each 0..1.
     */
    public static float[] measure(int[] argb, float[] prevLuma, float[] lumaOut) {
        int n = argb.length;
        if (n == 0) return new float[]{0, 0, 0};
        double sum = 0, sq = 0, diff = 0;
        boolean compare = prevLuma != null && prevLuma.length == n;
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            float y = (0.2126f * ((c >> 16) & 0xFF) + 0.7152f * ((c >> 8) & 0xFF) + 0.0722f * (c & 0xFF)) / 255f;
            lumaOut[i] = y;
            sum += y;
            sq += y * y;
            if (compare) diff += Math.abs(y - prevLuma[i]);
        }
        double mean = sum / n;
        double sd = Math.sqrt(Math.max(0, sq / n - mean * mean));
        return new float[]{(float) mean, (float) Math.min(1, sd * 3.5), compare ? (float) (diff / n) : 1f};
    }

    /** Keep the moments in order and at least a piece apart, inside [from, to]. */
    static long[] spaced(long[] at, long pieceMs, long from, long to) {
        long[] out = at.clone();
        Arrays.sort(out);
        for (int i = 1; i < out.length; i++) {
            if (out[i] < out[i - 1] + pieceMs) out[i] = out[i - 1] + pieceMs;
        }
        // pushed past the end: slide the tail back
        for (int i = out.length - 1; i >= 0; i--) {
            long cap = i == out.length - 1 ? to : out[i + 1] - pieceMs;
            if (out[i] > cap) out[i] = cap;
        }
        for (int i = 0; i < out.length; i++) if (out[i] < 0) out[i] = 0;
        return out;
    }
}
