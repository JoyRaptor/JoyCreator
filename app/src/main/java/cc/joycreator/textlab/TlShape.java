package cc.joycreator.textlab;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The outline maths TextLab's letters are built on, for any shape: a coverage picture to a distance
 * picture, the distance picture to points on its outline (with the outward direction), inside it and
 * at its corners. TextLab's letters use it ({@link TlGlyphs}); VisLab's Particles use it to throw sparks
 * off a picture's outline (TX-i / W1-P039, {@link #emitter}). Pure Java: no Android, no GL.
 */
public final class TlShape {

    /** Pixels per em in a distance picture, and how much larger the coverage is drawn first. */
    static final int GLYPH_EM = 208;
    static final int SS = 2;
    /** em: the field stores no distance beyond this. */
    static final double SPREAD = 0.25;
    private static final double INF = 1e20;

    /** The particle emitter: 64 points across, rows 0..63 the outline, 64..127 inside. */
    public static final int COLS = 64, ROWS = 128;
    /** An empty slot (no particle is born there). */
    public static final float NONE = -99f;

    private TlShape() { }

    // ---- the distance transform -------------------------------------------------------------

    /** Felzenszwalb and Huttenlocher's exact distance transform, one row or column at a time. */
    private static void edt1d(double[] grid, int offset, int stride, int length, double[] f, int[] v, double[] z) {
        v[0] = 0;
        z[0] = -INF;
        z[1] = INF;
        f[0] = grid[offset];
        for (int q = 1, k = 0; q < length; q++) {
            f[q] = grid[offset + q * stride];
            double q2 = (double) q * q;
            double s;
            do {
                int r = v[k];
                s = (f[q] - f[r] + q2 - (double) r * r) / (q - r) / 2;
            } while (s <= z[k] && --k > -1);
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = INF;
        }
        for (int q = 0, k = 0; q < length; q++) {
            while (z[k + 1] < q) k++;
            int r = v[k];
            double qr = q - r;
            grid[offset + q * stride] = f[r] + qr * qr;
        }
    }

    private static void edt(double[] grid, int w, int h) {
        int n = Math.max(w, h);
        double[] f = new double[n];
        int[] v = new int[n];
        double[] z = new double[n + 1];
        for (int x = 0; x < w; x++) edt1d(grid, x, w, h, f, v, z);
        for (int y = 0; y < h; y++) edt1d(grid, y * w, 1, w, f, v, z);
    }

    /**
     * Coverage (0..255, rows top to bottom, w x h both even) to a distance picture at half that size:
     * em, positive inside, rows bottom to top, {@code (w / SS) x (h / SS)}. Edge pixels use their coverage
     * as a sub-pixel distance, which keeps a bevel from shimmering.
     */
    @NonNull
    static float[] distanceFromCoverage(@NonNull int[] alpha, int w, int h) {
        return distanceFromCoverage(alpha, w, h, GLYPH_EM);
    }

    /** As {@link #distanceFromCoverage(int[], int, int)}, for a picture drawn at {@code em} distance pixels to the em. */
    @NonNull
    static float[] distanceFromCoverage(@NonNull int[] alpha, int w, int h, double em) {
        double[] outer = new double[w * h], inner = new double[w * h];
        for (int i = 0; i < w * h; i++) {
            double a = alpha[i] / 255.0;
            if (a <= 0) {
                outer[i] = INF;
                inner[i] = 0;
            } else if (a >= 1) {
                outer[i] = 0;
                inner[i] = INF;
            } else {
                double d = 0.5 - a;
                outer[i] = d > 0 ? d * d : 0;
                inner[i] = d < 0 ? d * d : 0;
            }
        }
        edt(outer, w, h);
        edt(inner, w, h);
        int ow = w / SS, oh = h / SS;
        float[] out = new float[ow * oh];
        double toEm = 1.0 / (SS * em);
        for (int y = 0; y < oh; y++) {
            for (int x = 0; x < ow; x++) {
                double s = 0;
                for (int j = 0; j < SS; j++) {
                    for (int i = 0; i < SS; i++) {
                        int k = (y * SS + j) * w + x * SS + i;
                        s += Math.sqrt(inner[k]) - Math.sqrt(outer[k]);
                    }
                }
                out[(oh - 1 - y) * ow + x] = (float) Math.max(s / (SS * SS) * toEm, -SPREAD);
            }
        }
        return out;
    }

    // ---- points ---------------------------------------------------------------------------

    private static double[] dirAt(float[] d, int w, int x, int y) {
        double gx = d[y * w + x + 1] - d[y * w + x - 1], gy = d[(y + 1) * w + x] - d[(y - 1) * w + x];
        double l = Math.hypot(gx, gy);
        if (l == 0) l = 1;
        return new double[]{gx / l, gy / l};
    }

    /** A growing list of doubles. */
    private static final class Doubles {
        double[] a = new double[64];
        int n;

        void add(double... xs) {
            for (double x : xs) {
                if (n == a.length) a = Arrays.copyOf(a, n * 2);
                a[n++] = x;
            }
        }

        double[] toArray() {
            return Arrays.copyOf(a, n);
        }
    }

    /**
     * Outline (with the outward direction), inside, and CORNERS (where a made object catches a glint) of a
     * distance picture: three lists of (x, y em from the bottom left, direction x, y).
     */
    @NonNull
    static double[][] pointsOf(@NonNull float[] d, int w, int h) {
        return pointsOf(d, w, h, 0.6);
    }

    /**
     * As {@link #pointsOf(float[], int, int)}, taking outline points within {@code band} distance pixels of the
     * edge. Letters (soft-edged) use 0.6; a picture's hard edge sits 0.75 px either side, so pictures use 0.8.
     */
    @NonNull
    static double[][] pointsOf(@NonNull float[] d, int w, int h, double band) {
        return pointsOf(d, w, h, band, GLYPH_EM);
    }

    /** As {@link #pointsOf(float[], int, int, double)}, for a picture of {@code em} distance pixels to the em. */
    @NonNull
    static double[][] pointsOf(@NonNull float[] d, int w, int h, double band, double em) {
        int R = 3;
        double half = band / em;
        Doubles edge = new Doubles(), fill = new Doubles();
        List<double[]> cand = new ArrayList<>();
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                double v = d[y * w + x];
                if (Math.abs(v) < half) {
                    double gx = d[y * w + x + 1] - d[y * w + x - 1], gy = d[(y + 1) * w + x] - d[(y - 1) * w + x];
                    double l = Math.hypot(gx, gy);
                    if (l == 0) l = 1;
                    edge.add((x + 0.5) / em, (y + 0.5) / em, -gx / l, -gy / l);
                    if (x > R && y > R && x < w - R - 1 && y < h - R - 1) {
                        double div = (dirAt(d, w, x + R, y)[0] - dirAt(d, w, x - R, y)[0]
                                + dirAt(d, w, x, y + R)[1] - dirAt(d, w, x, y - R)[1]) / (2 * R);
                        if (div < -0.07) cand.add(new double[]{-div, (x + 0.5) / em, (y + 0.5) / em, -gx / l, -gy / l});
                    }
                } else if (v > 0.012 && ((x * 7 + y * 13) % 5) == 0) {
                    fill.add((x + 0.5) / em, (y + 0.5) / em, 0, 1);
                }
            }
        }
        cand.sort((a, b) -> Double.compare(b[0], a[0]));
        Doubles corner = new Doubles();
        for (double[] c : cand) {
            boolean near = false;
            for (int i = 0; i < corner.n && !near; i += 4) near = Math.hypot(corner.a[i] - c[1], corner.a[i + 1] - c[2]) < 0.07;
            if (!near) corner.add(c[1], c[2], c[3], c[4]);
            if (corner.n >= 4 * 16) break;
        }
        return new double[][]{edge.toArray(), fill.toArray(), corner.toArray()};
    }

    // ---- VisLab's particle emitter ------------------------------------------------------------

    /**
     * A picture's coverage (0..255, rows top to bottom; any size, odd sizes lose their last row or column)
     * to particle birthplaces: {@link #COLS} x {@link #ROWS} RGBA, each (x, y, outward x, y). Positions are in
     * picture heights from the picture's centre, y up (the picture spans y -0.5..0.5). Rows 0..63 are points
     * on the outline, 64..127 inside; points are spread evenly over each list. Unused slots are {@link #NONE}.
     */
    @NonNull
    public static float[] emitter(@NonNull int[] alpha, int w, int h) {
        int ew = w & ~1, eh = h & ~1;
        int[] a = alpha;
        if (ew != w || eh != h) {
            a = new int[ew * eh];
            for (int y = 0; y < eh; y++) System.arraycopy(alpha, y * w, a, y * ew, ew);
        }
        float[] out = new float[COLS * ROWS * 4];
        for (int i = 0; i < out.length; i += 4) out[i] = NONE;
        if (ew < 4 || eh < 4) return out;
        int dw = ew / SS, dh = eh / SS;
        double[][] p = pointsOf(distanceFromCoverage(a, ew, eh), dw, dh, 0.8);
        double em = (double) dh / GLYPH_EM, cx = (double) dw / GLYPH_EM / 2, cy = em / 2;
        int per = COLS * 64;
        for (int list = 0; list < 2; list++) {
            double[] src = p[list];
            int n = src.length / 4;
            if (n == 0) continue;
            for (int s = 0; s < per; s++) {
                int i = (int) ((long) s * n / per) * 4;
                int k = (list * per + s) * 4;
                out[k] = (float) ((src[i] - cx) / em);
                out[k + 1] = (float) ((src[i + 1] - cy) / em);
                out[k + 2] = (float) src[i + 2];
                out[k + 3] = (float) src[i + 3];
            }
        }
        return out;
    }
}
