package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Joybot's cut-out (owner, 12-09: "a cut-out tool"; picture generation is an ingredient our tools then cut, trace and rig).
 * Takes the plain background away from a picture: the background is the colour that touches the picture's edge, flooded
 * inward through every pixel close to it, so a hole of the same colour INSIDE the subject (an eye's white on a white sheet)
 * stays unless it reaches the edge. Edges get a soft alpha and the background colour un-mixed out of them (no white halo),
 * and stray specks far smaller than the subject go too. Pure Java on ARGB ints: tested on the PC, no Android.
 *
 * <p>Honest by measurement: {@link Result#cutFraction} says how much went; the caller refuses to call a near-nothing or
 * near-everything result a cut-out. A photo with a busy background is a job for a segmenter model, which this is not.</p>
 */
public final class CutOut {
    private CutOut() { }

    /** What came of it. */
    public static final class Result {
        /** The picture with the background see-through (same size). */
        @NonNull public final int[] argb;
        /** The background colour it cut, 0xRRGGBB. */
        public final int background;
        /** 0..1 of the picture that became see-through. */
        public final double cutFraction;
        /** Specks removed (separate bits much smaller than the subject). */
        public final int specks;

        Result(@NonNull int[] argb, int background, double cutFraction, int specks) {
            this.argb = argb;
            this.background = background;
            this.cutFraction = cutFraction;
            this.specks = specks;
        }
    }

    /**
     * @param tolerance 0..1: how far from the background colour a pixel may be and still be background (0.12 suits a plain
     *                  generated background; raise it for a slightly uneven one)
     * @param background 0xRRGGBB to cut, or null to read it off the picture's edge
     * @param keepSpecks false removes separate bits under 2% of the biggest one
     */
    @NonNull
    public static Result cut(@NonNull int[] src, int w, int h, double tolerance, @Nullable Integer background, boolean keepSpecks) {
        if (w <= 0 || h <= 0 || src.length < w * h) throw new IllegalArgumentException("picture size");
        int bg = background != null ? background & 0xFFFFFF : edgeColour(src, w, h);
        double thr = Math.max(0.01, Math.min(0.9, tolerance)) * 441.673;   // 441.67 = the RGB cube's diagonal
        double soft = thr * 1.8;
        int n = w * h;
        float[] dist = new float[n];
        for (int i = 0; i < n; i++) dist[i] = (float) distance(src[i], bg);

        // 1. flood the background in from the edge
        boolean[] back = new boolean[n];
        int[] queue = new int[n];
        int head = 0, tail = 0;
        for (int x = 0; x < w; x++) { tail = seed(src, dist, thr, back, queue, tail, x); tail = seed(src, dist, thr, back, queue, tail, (h - 1) * w + x); }
        for (int y = 0; y < h; y++) { tail = seed(src, dist, thr, back, queue, tail, y * w); tail = seed(src, dist, thr, back, queue, tail, y * w + w - 1); }
        while (head < tail) {
            int p = queue[head++];
            int x = p % w, y = p / w;
            if (x > 0) tail = seed(src, dist, thr, back, queue, tail, p - 1);
            if (x < w - 1) tail = seed(src, dist, thr, back, queue, tail, p + 1);
            if (y > 0) tail = seed(src, dist, thr, back, queue, tail, p - w);
            if (y < h - 1) tail = seed(src, dist, thr, back, queue, tail, p + w);
        }

        // 2. specks: separate foreground bits much smaller than the biggest one go with the background
        int specks = 0;
        if (!keepSpecks) {
            int[] label = new int[n];
            java.util.ArrayList<Integer> sizes = new java.util.ArrayList<>();
            sizes.add(0);
            for (int s = 0; s < n; s++) {
                if (back[s] || label[s] != 0) continue;
                int id = sizes.size();
                int size = 0;
                head = 0; tail = 0;
                queue[tail++] = s; label[s] = id;
                while (head < tail) {
                    int p = queue[head++]; size++;
                    int x = p % w, y = p / w;
                    if (x > 0 && !back[p - 1] && label[p - 1] == 0) { label[p - 1] = id; queue[tail++] = p - 1; }
                    if (x < w - 1 && !back[p + 1] && label[p + 1] == 0) { label[p + 1] = id; queue[tail++] = p + 1; }
                    if (y > 0 && !back[p - w] && label[p - w] == 0) { label[p - w] = id; queue[tail++] = p - w; }
                    if (y < h - 1 && !back[p + w] && label[p + w] == 0) { label[p + w] = id; queue[tail++] = p + w; }
                }
                sizes.add(size);
            }
            int biggest = 0;
            for (int s : sizes) biggest = Math.max(biggest, s);
            boolean[] drop = new boolean[sizes.size()];
            for (int i = 1; i < sizes.size(); i++) if (sizes.get(i) < biggest * 0.02) { drop[i] = true; specks++; }
            if (specks > 0) for (int p = 0; p < n; p++) if (!back[p] && drop[label[p]]) back[p] = true;
        }

        // 3. the picture: background clear, edges soft with the background colour taken out of them
        int[] out = new int[n];
        int cut = 0;
        int br = (bg >> 16) & 255, bgg = (bg >> 8) & 255, bb = bg & 255;
        for (int p = 0; p < n; p++) {
            int c = src[p];
            int a0 = (c >>> 24);
            if (back[p]) { out[p] = 0; cut++; continue; }
            boolean edge = touchesBack(back, p, w, h);
            if (!edge) { out[p] = c; continue; }
            // On the rim a pixel is a mix of the background and the subject beside it: how much subject is where it sits
            // on the line between the two colours (the subject's colour read one pixel further in). Colour un-mixed.
            int fg = innerColour(src, back, p, w, h);
            double a;
            if (fg == -1) {
                a = Math.max(0.0, Math.min(1.0, (dist[p] - thr * 0.5) / (soft - thr * 0.5)));
            } else {
                int fr = ((fg >> 16) & 255) - br, fgg = ((fg >> 8) & 255) - bgg, fb = (fg & 255) - bb;
                double len2 = fr * fr + fgg * fgg + fb * fb;
                if (len2 < thr * thr) { out[p] = c; continue; }   // subject too close to the background colour to tell
                double dot = (((c >> 16) & 255) - br) * fr + (((c >> 8) & 255) - bgg) * fgg + ((c & 255) - bb) * fb;
                a = Math.max(0.0, Math.min(1.0, dot / len2));
            }
            if (a >= 0.97) { out[p] = c; continue; }
            if (a <= 0.02) { out[p] = 0; cut++; continue; }
            int r = unmix((c >> 16) & 255, br, a), g = unmix((c >> 8) & 255, bgg, a), b = unmix(c & 255, bb, a);
            int alpha = (int) Math.round(a * a0);
            out[p] = (alpha << 24) | (r << 16) | (g << 8) | b;
        }
        return new Result(out, bg, cut / (double) n, specks);
    }

    private static int seed(int[] src, float[] dist, double thr, boolean[] back, int[] queue, int tail, int p) {
        if (back[p]) return tail;
        if (dist[p] <= thr || (src[p] >>> 24) < 16) { back[p] = true; queue[tail++] = p; }
        return tail;
    }

    /** The colour of a foreground pixel next to [p] that is not itself on the rim, or -1 when there is none. */
    private static int innerColour(int[] src, boolean[] back, int p, int w, int h) {
        int x = p % w, y = p / w;
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}};
        for (int[] s : steps) {
            int nx = x + s[0], ny = y + s[1];
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
            int q = ny * w + nx;
            if (!back[q] && !touchesBack(back, q, w, h)) return src[q] & 0xFFFFFF;
        }
        return -1;
    }

    private static boolean touchesBack(boolean[] back, int p, int w, int h) {
        int x = p % w, y = p / w;
        return (x > 0 && back[p - 1]) || (x < w - 1 && back[p + 1]) || (y > 0 && back[p - w]) || (y < h - 1 && back[p + w]);
    }

    private static int unmix(int c, int bg, double a) {
        return (int) Math.max(0, Math.min(255, Math.round((c - (1 - a) * bg) / a)));
    }

    /** RGB distance (0..441.67); a see-through pixel is far from everything but counts as background when seeding. */
    static double distance(int c, int rgb) {
        int dr = ((c >> 16) & 255) - ((rgb >> 16) & 255);
        int dg = ((c >> 8) & 255) - ((rgb >> 8) & 255);
        int db = (c & 255) - (rgb & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** The colour most of the picture's edge shares: the middle value of each channel over the opaque edge pixels. */
    static int edgeColour(@NonNull int[] src, int w, int h) {
        int[][] hist = new int[3][256];
        int count = 0;
        for (int x = 0; x < w; x++) { count += tally(hist, src[x]); count += tally(hist, src[(h - 1) * w + x]); }
        for (int y = 1; y < h - 1; y++) { count += tally(hist, src[y * w]); count += tally(hist, src[y * w + w - 1]); }
        if (count == 0) return 0xFFFFFF;
        int rgb = 0;
        for (int ch = 0; ch < 3; ch++) {
            int acc = 0, half = (count + 1) / 2, v = 0;
            while (v < 255 && acc + hist[ch][v] < half) acc += hist[ch][v++];
            rgb = (rgb << 8) | v;
        }
        return rgb;
    }

    private static int tally(int[][] hist, int c) {
        if ((c >>> 24) < 16) return 0;
        hist[0][(c >> 16) & 255]++; hist[1][(c >> 8) & 255]++; hist[2][c & 255]++;
        return 1;
    }
}
