package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * TX-k: a drawing as the letters. Turns the person's picture (hand lettering in JoyBrush, a signature, a doodle)
 * into the coverage TextLab makes a letter's distance picture from, so any look can dress it.
 *
 * <p>Two kinds of picture: one with see-through parts (a drawing saved on its own layer) is its own coverage;
 * one without (ink on white paper, a photo of a page) is read as dark marks on a light ground, the paper's
 * shade and the ink's found from the picture itself, so a grey scan still gives solid strokes.</p>
 *
 * <p>Pure maths, no Android: tools/jvm-harness/TlInkTest.java.</p>
 */
final class TlInk {

    /** Where a look keeps its drawing: a path in the Joy Creator folder (a copy made when it was picked). */
    static final String KEY = "ink";
    /** Marks fainter than this (of 255) are not ink: specks and paper grain are not cropped round. */
    static final int FAINT = 24;
    /** The widest a drawing may be, in its own heights (a long signature is shrunk to fit). */
    static final double MAX_WIDE = 8;

    private TlInk() {
    }

    /** Coverage 0..255 of every pixel (ARGB, rows top to bottom). */
    @NonNull
    static int[] coverage(@NonNull int[] argb, int w, int h) {
        int n = w * h, clear = 0;
        for (int c : argb) if ((c >>> 24) < 128) clear++;
        int[] out = new int[n];
        if (clear * 50 >= n) {                           // 2% or more see-through: the picture's own cover
            for (int i = 0; i < n; i++) {
                int c = argb[i], a = c >>> 24;
                out[i] = a;
            }
            return out;
        }
        int[] hist = new int[256];
        int[] lum = new int[n];
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            int l = (((c >> 16) & 255) * 54 + ((c >> 8) & 255) * 183 + (c & 255) * 19) >> 8;
            lum[i] = l;
            hist[l]++;
        }
        int ink = percentile(hist, n, 0.02), paper = percentile(hist, n, 0.6);
        if (paper - ink < 40) return out;                // a blank page: nothing to draw
        double span = paper - ink;
        for (int i = 0; i < n; i++) {
            double k = (paper - lum[i]) / span;
            out[i] = (int) Math.round(255 * Math.min(1, Math.max(0, (k - 0.15) / 0.7)));
        }
        return out;
    }

    /** W1-P037: the box (x, y, w, h) round the marks of a coverage picture, as {@link #fit} crops it; null = none. */
    @Nullable
    static int[] marks(@NonNull int[] cov, int w, int h) {
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (cov[y * w + x] < FAINT) continue;
                if (x < x0) x0 = x;
                if (x > x1) x1 = x;
                if (y < y0) y0 = y;
                if (y > y1) y1 = y;
            }
        }
        return x1 < 0 ? null : new int[]{x0, y0, x1 - x0 + 1, y1 - y0 + 1};
    }

    /**
     * W1-P037: a dressed picture put back over the drawing it came from. {@code marks} is the marks' box in the drawing
     * (px), {@code drawn} where the look drew those marks in its picture (x, y, w, h, px). Gives {scale, x, y}: draw the
     * picture that much bigger with its top-left there, and its marks sit on the old ones. Null when nothing was drawn.
     */
    @Nullable
    static double[] place(@NonNull int[] marks, @NonNull double[] drawn) {
        if (drawn[3] <= 0 || marks[3] <= 0) return null;
        double s = marks[3] / drawn[3];   // fit keeps the marks' shape, so one scale fits both sides
        return new double[]{s, marks[0] - drawn[0] * s, marks[1] - drawn[1] * s};
    }

    /**
     * W1-P037: what to keep of a dressed picture ({@code w} x {@code h}) whose marks are at {@code marks} (x, y, w, h px):
     * the marks and {@link #KEEP_ROUND} of their height round them, inside the picture; (x, y, w, h). Null = nothing.
     * A look's far-flung extras (a reflection, rising bubbles, its wide margins) would make the paint too large to
     * put down in one go (Note 9 run 108); the glow and edges next to the marks stay.
     */
    @Nullable
    static int[] keep(int w, int h, @NonNull double[] marks) {
        double pad = marks[3] * KEEP_ROUND;
        int x0 = (int) Math.max(0, Math.floor(marks[0] - pad)), y0 = (int) Math.max(0, Math.floor(marks[1] - pad));
        int x1 = (int) Math.min(w, Math.ceil(marks[0] + marks[2] + pad));
        int y1 = (int) Math.min(h, Math.ceil(marks[1] + marks[3] + pad));
        return x1 <= x0 || y1 <= y0 ? null : new int[]{x0, y0, x1 - x0, y1 - y0};
    }

    /** How far round the marks a dressed picture is kept, in the marks' heights. */
    static final double KEEP_ROUND = 0.25;

    private static int percentile(int[] hist, int n, double q) {
        long need = (long) Math.ceil(n * q), seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen >= need) return v;
        }
        return 255;
    }

    /** A drawing fitted for the distance transform: its coverage, its size, and how far in its marks start. */
    static final class Fit {
        final int[] alpha;
        final int w, h, pad, inkW, inkH;

        Fit(int[] alpha, int w, int h, int pad, int inkW, int inkH) {
            this.alpha = alpha;
            this.w = w;
            this.h = h;
            this.pad = pad;
            this.inkW = inkW;
            this.inkH = inkH;
        }
    }

    /**
     * Crop to the marks, scale so they are {@code tall} pixels high (no wider than {@link #MAX_WIDE} of that),
     * and leave {@code pad} empty pixels all round; both sides even, as the distance transform needs.
     * Null when there are no marks.
     */
    @Nullable
    static Fit fit(@NonNull int[] cov, int w, int h, int tall, int pad) {
        int[] m = marks(cov, w, h);
        if (m == null) return null;
        int x0 = m[0], y0 = m[1], cw = m[2], ch = m[3];
        double s = (double) tall / ch;
        if (cw * s > tall * MAX_WIDE) s = tall * MAX_WIDE / cw;
        int iw = Math.max(1, (int) Math.round(cw * s)), ih = Math.max(1, (int) Math.round(ch * s));
        int W = iw + 2 * pad, H = ih + 2 * pad;
        W += W % 2;
        H += H % 2;
        int[] out = new int[W * H];
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                // the source area this pixel covers, averaged (shrinking) or read between pixels (growing)
                double sx0 = x / s, sx1 = (x + 1) / s, sy0 = y / s, sy1 = (y + 1) / s;
                int v;
                if (sx1 - sx0 > 1) v = boxMean(cov, w, x0, y0, cw, ch, sx0, sy0, sx1, sy1);
                else v = bilinear(cov, w, x0, y0, cw, ch, (sx0 + sx1) / 2 - 0.5, (sy0 + sy1) / 2 - 0.5);
                out[(y + pad) * W + x + pad] = v;
            }
        }
        return new Fit(out, W, H, pad, iw, ih);
    }

    private static int boxMean(int[] c, int w, int ox, int oy, int cw, int ch, double ax, double ay, double bx, double by) {
        int xa = (int) Math.floor(ax), xb = Math.min(cw, (int) Math.ceil(bx)), ya = (int) Math.floor(ay), yb = Math.min(ch, (int) Math.ceil(by));
        long sum = 0;
        int n = 0;
        for (int y = ya; y < yb; y++) for (int x = xa; x < xb; x++) { sum += c[(oy + y) * w + ox + x]; n++; }
        return n == 0 ? 0 : (int) (sum / n);
    }

    private static int bilinear(int[] c, int w, int ox, int oy, int cw, int ch, double fx, double fy) {
        fx = Math.max(0, Math.min(cw - 1, fx));
        fy = Math.max(0, Math.min(ch - 1, fy));
        int xa = (int) fx, ya = (int) fy, xb = Math.min(cw - 1, xa + 1), yb = Math.min(ch - 1, ya + 1);
        double tx = fx - xa, ty = fy - ya;
        double top = c[(oy + ya) * w + ox + xa] * (1 - tx) + c[(oy + ya) * w + ox + xb] * tx;
        double bot = c[(oy + yb) * w + ox + xa] * (1 - tx) + c[(oy + yb) * w + ox + xb] * tx;
        return (int) Math.round(top * (1 - ty) + bot * ty);
    }
}
