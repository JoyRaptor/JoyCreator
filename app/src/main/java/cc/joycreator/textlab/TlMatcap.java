package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * P046: a material from a photo. A photo of a shiny ball (a Christmas bauble, a ball bearing, a marble, a spoon's
 * back) is how that material catches the room's light at every angle, which is exactly the picture TextLab's
 * "material sphere" holds. This finds the ball in the photo and makes it the sphere: the letters then wear that metal,
 * glaze or plastic, lit by the real room the photo was taken in.
 *
 * <p>Finding the ball: the ground's colour is read from the photo's border; the ball is the box where most pixels
 * differ from it. A photo where the ball fills the frame (no ground to see) uses the centre circle. Pixels just
 * outside the ball's circle take the rim's colour, so a blurry (rough) read of the sphere never pulls in the ground.</p>
 *
 * <p>Pure maths, no Android: tools/jvm-harness/TlMatcapTest.java.</p>
 */
final class TlMatcap {

    /** Where a look keeps its material photo: a path in the Joy Creator folder (a copy made when it was picked). */
    static final String KEY = "material";
    /** The sphere picture's side (the baked sphere's size; a power of two, so it has blurrier copies). */
    static final int SIZE = 512;
    /** A pixel this far from the ground's colour (sum of R, G, B differences) is ball. */
    static final int DIFF = 60;
    /** The ball's rim is trimmed by this share of its radius (a photo's dark outline and soft edge). */
    static final double TRIM = 0.04;

    private TlMatcap() {
    }

    /** The ball's circle in the photo: centre x, y and radius, px. */
    static final class Circle {
        final double x, y, r;
        /** True when the ball was found against a ground; false when the centre circle was used. */
        final boolean found;

        Circle(double x, double y, double r, boolean found) {
            this.x = x;
            this.y = y;
            this.r = r;
            this.found = found;
        }
    }

    /** Where the ball is in {@code argb} (rows top to bottom), or null for a photo too small to read. */
    @Nullable
    static Circle find(@NonNull int[] argb, int w, int h) {
        if (w < 16 || h < 16) return null;
        int ground = borderColour(argb, w, h);
        int[] rows = new int[h], cols = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (dist(argb[y * w + x], ground) > DIFF) {
                    rows[y]++;
                    cols[x]++;
                }
            }
        }
        // a row or column is ball where a fair share of it is (noise and a stray highlight on the table are not)
        int y0 = first(rows, w / 20 + 1), y1 = last(rows, w / 20 + 1);
        int x0 = first(cols, h / 20 + 1), x1 = last(cols, h / 20 + 1);
        double side = Math.min(w, h);
        if (y0 >= 0 && x0 >= 0) {
            double bw = x1 - x0 + 1, bh = y1 - y0 + 1;
            double aspect = bw / bh;
            boolean roundIt = bw < w * 0.97 || bh < h * 0.97;   // some ground is left round it
            if (roundIt && aspect > 0.75 && aspect < 1.33 && Math.min(bw, bh) >= side * 0.15) {
                return new Circle((x0 + x1 + 1) / 2.0, (y0 + y1 + 1) / 2.0, Math.min(bw, bh) / 2.0 * (1 - TRIM), true);
            }
        }
        return new Circle(w / 2.0, h / 2.0, side / 2.0 * (1 - TRIM), false);
    }

    /**
     * The sphere picture: {@code size} x {@code size} ARGB, rows BOTTOM to top (the GPU's way up, so it lines up with
     * the baked sphere: up on the ball is up on the letters). Outside the circle the rim's colour carries on.
     */
    @NonNull
    static int[] sphere(@NonNull int[] argb, int w, int h, @NonNull Circle c, int size) {
        int[] out = new int[size * size];
        for (int j = 0; j < size; j++) {
            double v = 1 - (j + 0.5) / size * 2;            // +1 at the top of the photo's ball
            int row = size - 1 - j;                          // bottom to top
            for (int i = 0; i < size; i++) {
                double u = (i + 0.5) / size * 2 - 1;
                double d = Math.sqrt(u * u + v * v);
                double k = d > 1 ? 1 / d : 1;               // outside the circle: its rim
                double px = c.x + u * k * c.r - 0.5, py = c.y - v * k * c.r - 0.5;
                out[row * size + i] = bilinear(argb, w, h, px, py);
            }
        }
        return out;
    }

    /** The commonest colour round the photo's edge (median of each channel over the border). */
    static int borderColour(@NonNull int[] argb, int w, int h) {
        int n = 2 * w + 2 * (h - 2);
        int[] r = new int[n], g = new int[n], b = new int[n];
        int k = 0;
        for (int x = 0; x < w; x++) {
            k = put(argb[x], r, g, b, k);
            k = put(argb[(h - 1) * w + x], r, g, b, k);
        }
        for (int y = 1; y < h - 1; y++) {
            k = put(argb[y * w], r, g, b, k);
            k = put(argb[y * w + w - 1], r, g, b, k);
        }
        java.util.Arrays.sort(r, 0, k);
        java.util.Arrays.sort(g, 0, k);
        java.util.Arrays.sort(b, 0, k);
        return 0xff000000 | (r[k / 2] << 16) | (g[k / 2] << 8) | b[k / 2];
    }

    private static int put(int c, int[] r, int[] g, int[] b, int k) {
        r[k] = (c >> 16) & 255;
        g[k] = (c >> 8) & 255;
        b[k] = c & 255;
        return k + 1;
    }

    static int dist(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
                + Math.abs((a & 255) - (b & 255));
    }

    private static int first(int[] counts, int min) {
        for (int i = 0; i < counts.length; i++) if (counts[i] >= min) return i;
        return -1;
    }

    private static int last(int[] counts, int min) {
        for (int i = counts.length - 1; i >= 0; i--) if (counts[i] >= min) return i;
        return -1;
    }

    private static int bilinear(int[] argb, int w, int h, double x, double y) {
        x = Math.max(0, Math.min(w - 1, x));
        y = Math.max(0, Math.min(h - 1, y));
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        double fx = x - x0, fy = y - y0;
        int a = argb[y0 * w + x0], b = argb[y0 * w + x1], c = argb[y1 * w + x0], d = argb[y1 * w + x1];
        int out = 0xff000000;
        for (int s = 16; s >= 0; s -= 8) {
            double top = ((a >> s) & 255) * (1 - fx) + ((b >> s) & 255) * fx;
            double bot = ((c >> s) & 255) * (1 - fx) + ((d >> s) & 255) * fx;
            out |= ((int) Math.round(top * (1 - fy) + bot * fy)) << s;
        }
        return out;
    }
}
