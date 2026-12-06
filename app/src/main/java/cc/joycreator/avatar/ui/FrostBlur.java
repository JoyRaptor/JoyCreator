package cc.joycreator.avatar.ui;

/** SheetFrost's blur (checklist 19), free of Android so SheetFrostTest checks it on the PC. */
public final class FrostBlur {
    private FrostBlur() {}

    /** The copy is this many times smaller than the screen each way. */
    public static final int SCALE = 8;
    /** The pilot's #sheet blur: 18 CSS px, its standard deviation, here in dp. */
    public static final float BLUR_DP = 18f;
    /** Box passes (three box blurs make a near-Gaussian one). */
    public static final int PASSES = 3;

    /** The box radius, in copy pixels, whose {@link #PASSES} passes have the pilot's 18 dp standard deviation at this density. */
    public static int radius(float density) {
        double sigma = BLUR_DP * density / SCALE;                 // in copy pixels
        // one box of radius r has variance ((2r+1)^2 - 1) / 12; PASSES of them add up
        double r = (Math.sqrt(12.0 * sigma * sigma / PASSES + 1) - 1) / 2;
        return Math.max(1, (int) Math.round(r));
    }

    /** Blurs ARGB pixels in place: {@code passes} box blurs of radius {@code r}, across then down, edges held. */
    public static void blur(int[] px, int w, int h, int r, int passes) {
        if (r < 1 || w < 1 || h < 1) return;
        int[] tmp = new int[px.length];
        for (int p = 0; p < passes; p++) {
            pass(px, tmp, w, h, r, true);
            pass(tmp, px, w, h, r, false);
        }
    }

    private static void pass(int[] src, int[] dst, int w, int h, int r, boolean across) {
        int n = across ? w : h, lines = across ? h : w, div = 2 * r + 1;
        for (int l = 0; l < lines; l++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[at(l, clamp(i, n), w, across)];
                sa += c >>> 24; sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255;
            }
            for (int i = 0; i < n; i++) {
                dst[at(l, i, w, across)] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int out = src[at(l, clamp(i - r, n), w, across)], in = src[at(l, clamp(i + r + 1, n), w, across)];
                sa += (in >>> 24) - (out >>> 24);
                sr += ((in >> 16) & 255) - ((out >> 16) & 255);
                sg += ((in >> 8) & 255) - ((out >> 8) & 255);
                sb += (in & 255) - (out & 255);
            }
        }
    }

    private static int at(int line, int i, int w, boolean across) {
        return across ? line * w + i : i * w + line;
    }

    private static int clamp(int i, int n) {
        return i < 0 ? 0 : i >= n ? n - 1 : i;
    }
}
