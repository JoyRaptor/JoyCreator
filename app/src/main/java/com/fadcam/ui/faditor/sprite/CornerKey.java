package com.fadcam.ui.faditor.sprite;

/**
 * P059: guess the background colour of a clip's frame so it can be keyed out (the sheet's existing Bg key does the
 * keying; this only picks the colour). A clip shot against a flat backdrop (green screen, white sheet) has that
 * colour in all four corners. If three or more corners agree, that is the backdrop; if not, there is no safe guess
 * and nothing is keyed, so a busy background is never half-eaten.
 */
public final class CornerKey {
    /** How far apart two corners' colours may be, per channel (0..255), and still count as the same backdrop. */
    public static final int SAME = 24;

    private CornerKey() {}

    /** @return opaque 0xFFRRGGBB of the backdrop, or 0 when the corners do not agree. */
    public static int pick(int[] argb, int w, int h) {
        if (argb == null || w < 2 || h < 2 || argb.length < w * h) return 0;
        int b = Math.max(1, Math.min(w, h) / 20);
        int[][] c = new int[4][];
        c[0] = mean(argb, w, 0, 0, b, b);
        c[1] = mean(argb, w, w - b, 0, b, b);
        c[2] = mean(argb, w, 0, h - b, b, b);
        c[3] = mean(argb, w, w - b, h - b, b, b);
        int bestCount = 0, best = -1;
        for (int i = 0; i < 4; i++) {
            int n = 0;
            for (int j = 0; j < 4; j++) if (near(c[i], c[j])) n++;
            if (n > bestCount) { bestCount = n; best = i; }
        }
        if (bestCount < 3) return 0;
        int r = 0, g = 0, bl = 0, n = 0;
        for (int j = 0; j < 4; j++) {
            if (!near(c[best], c[j])) continue;
            r += c[j][0]; g += c[j][1]; bl += c[j][2]; n++;
        }
        return 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (bl / n);
    }

    private static boolean near(int[] a, int[] b) {
        return Math.abs(a[0] - b[0]) <= SAME && Math.abs(a[1] - b[1]) <= SAME && Math.abs(a[2] - b[2]) <= SAME;
    }

    private static int[] mean(int[] px, int w, int x0, int y0, int bw, int bh) {
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = y0; y < y0 + bh; y++) {
            for (int x = x0; x < x0 + bw; x++) {
                int p = px[y * w + x];
                r += (p >> 16) & 0xFF; g += (p >> 8) & 0xFF; b += p & 0xFF; n++;
            }
        }
        return new int[]{(int) (r / n), (int) (g / n), (int) (b / n)};
    }
}
