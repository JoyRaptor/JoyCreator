package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How far the whole picture moved between two frames (PTK-11 Steady it): a shift and a slight turn, measured on small
 * grey frames. A 3x3 grid of textured blocks is matched coarse-to-fine (half size first, then full), the blocks'
 * shifts are fitted to one shift plus one turn about the middle, and blocks that disagree (something moving in the
 * picture, a flat wall) are dropped. Pure Java, so it runs the same on the phone and in the PC tests.
 */
public final class ShakeTracker {

    private ShakeTracker() {}

    /** Search range at full analysis size, in pixels each way. */
    static final int SEARCH = 12;

    /**
     * @return {dx, dy, turn}: where the picture's content went from {@code prev} to {@code cur} (pixels right and
     *         down, radians clockwise), or zeros when nothing could be measured
     */
    public static double[] motion(byte[] prev, byte[] cur, int w, int h) {
        int bs = Math.max(8, Math.min(w, h) / 5) & ~1;
        int[] hp = half(prev, w, h), hc = half(cur, w, h);
        int hw = w / 2, hh = h / 2, hbs = bs / 2, hs = SEARCH / 2 + 1;
        int[] fp = toInt(prev), fc = toInt(cur);
        List<double[]> pts = new ArrayList<>();          // {x, y (from the middle), dx, dy}
        for (int gy = 0; gy < 3; gy++) {
            for (int gx = 0; gx < 3; gx++) {
                int x = (int) Math.round((gx + 1) * w / 4.0) - bs / 2, y = (int) Math.round((gy + 1) * h / 4.0) - bs / 2;
                if (x - SEARCH < 0 || y - SEARCH < 0 || x + bs + SEARCH > w || y + bs + SEARCH > h) continue;
                if (contrast(prev, w, x, y, bs) < 6) continue;          // a flat block cannot be matched
                int[] c = best(hp, hc, hw, hh, x / 2, y / 2, hbs, hs, 0, 0);
                int[] f = best(fp, fc, w, h, x, y, bs, 2, c[0] * 2, c[1] * 2);
                double sx = sub(sad(fp, fc, w, h, x, y, bs, f[0] - 1, f[1]), sad(fp, fc, w, h, x, y, bs, f[0], f[1]),
                        sad(fp, fc, w, h, x, y, bs, f[0] + 1, f[1]));
                double sy = sub(sad(fp, fc, w, h, x, y, bs, f[0], f[1] - 1), sad(fp, fc, w, h, x, y, bs, f[0], f[1]),
                        sad(fp, fc, w, h, x, y, bs, f[0], f[1] + 1));
                pts.add(new double[]{x + bs / 2.0 - w / 2.0, y + bs / 2.0 - h / 2.0, f[0] + sx, f[1] + sy});
            }
        }
        if (pts.size() < 3) return new double[]{0, 0, 0};
        double[] m = fit(pts);
        // drop blocks far from the fit (something moving on its own), fit again
        double[] res = new double[pts.size()];
        for (int i = 0; i < pts.size(); i++) res[i] = residual(pts.get(i), m);
        double[] sorted = res.clone();
        Arrays.sort(sorted);
        double cut = Math.max(1.0, 2.5 * sorted[sorted.length / 2]);
        List<double[]> keep = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) if (res[i] <= cut) keep.add(pts.get(i));
        return keep.size() >= 3 ? fit(keep) : m;
    }

    /** Least squares: d = t + a * (-y, x) about the middle. */
    static double[] fit(List<double[]> pts) {
        double mx = 0, my = 0, mdx = 0, mdy = 0;
        for (double[] p : pts) { mx += p[0]; my += p[1]; mdx += p[2]; mdy += p[3]; }
        int n = pts.size();
        mx /= n; my /= n; mdx /= n; mdy /= n;
        double num = 0, den = 0;
        for (double[] p : pts) {
            double x = p[0] - mx, y = p[1] - my, dx = p[2] - mdx, dy = p[3] - mdy;
            num += -y * dx + x * dy;
            den += x * x + y * y;
        }
        double a = den > 0 ? num / den : 0;
        // the shift at the middle of the picture (mean point may sit off-centre when blocks were dropped)
        double tx = mdx + a * my, ty = mdy - a * mx;
        return new double[]{tx, ty, a};
    }

    private static double residual(double[] p, double[] m) {
        double ex = m[0] - m[2] * p[1], ey = m[1] + m[2] * p[0];
        return Math.hypot(p[2] - ex, p[3] - ey);
    }

    /** The shift of the block at (x, y) that matches best, searched around (sx, sy) by r each way. */
    private static int[] best(int[] a, int[] b, int w, int h, int x, int y, int bs, int r, int sx, int sy) {
        long bestSad = Long.MAX_VALUE;
        int bx = sx, by = sy;
        for (int dy = sy - r; dy <= sy + r; dy++) {
            for (int dx = sx - r; dx <= sx + r; dx++) {
                if (x + dx < 0 || y + dy < 0 || x + dx + bs > w || y + dy + bs > h) continue;
                long sad = 0;
                for (int j = 0; j < bs && sad < bestSad; j++) {
                    int ra = (y + j) * w + x, rb = (y + dy + j) * w + x + dx;
                    for (int i = 0; i < bs; i++) sad += Math.abs(a[ra + i] - b[rb + i]);
                }
                // ties go to the smaller shift, so a still picture reads as still
                if (sad < bestSad || (sad == bestSad && Math.abs(dx) + Math.abs(dy) < Math.abs(bx) + Math.abs(by))) {
                    bestSad = sad; bx = dx; by = dy;
                }
            }
        }
        return new int[]{bx, by};
    }

    /** The match cost of shift (dx, dy), or -1 off the picture. */
    private static long sad(int[] a, int[] b, int w, int h, int x, int y, int bs, int dx, int dy) {
        if (x + dx < 0 || y + dy < 0 || x + dx + bs > w || y + dy + bs > h) return -1;
        long s = 0;
        for (int j = 0; j < bs; j++) {
            int ra = (y + j) * w + x, rb = (y + dy + j) * w + x + dx;
            for (int i = 0; i < bs; i++) s += Math.abs(a[ra + i] - b[rb + i]);
        }
        return s;
    }

    /** Sub-pixel: the low point of a parabola through the costs either side of the best, within half a pixel. */
    static double sub(long left, long mid, long right) {
        if (left < 0 || right < 0) return 0;
        double den = left - 2.0 * mid + right;
        return den <= 0 ? 0 : Math.max(-0.5, Math.min(0.5, 0.5 * (left - right) / den));
    }

    private static double contrast(byte[] g, int w, int x, int y, int bs) {
        double s = 0, s2 = 0;
        int n = bs * bs;
        for (int j = 0; j < bs; j++) for (int i = 0; i < bs; i++) { int v = g[(y + j) * w + x + i] & 255; s += v; s2 += v * v; }
        double mean = s / n;
        return Math.sqrt(Math.max(0, s2 / n - mean * mean));
    }

    private static int[] half(byte[] g, int w, int h) {
        int hw = w / 2, hh = h / 2;
        int[] o = new int[hw * hh];
        for (int y = 0; y < hh; y++) for (int x = 0; x < hw; x++) {
            int i = 2 * y * w + 2 * x;
            o[y * hw + x] = ((g[i] & 255) + (g[i + 1] & 255) + (g[i + w] & 255) + (g[i + w + 1] & 255)) >> 2;
        }
        return o;
    }

    private static int[] toInt(byte[] g) {
        int[] o = new int[g.length];
        for (int i = 0; i < g.length; i++) o[i] = g[i] & 255;
        return o;
    }
}
