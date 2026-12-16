package com.fadcam.ui.faditor.export;

/**
 * STU-8ab: a frame taken out of a film keeps the film's own shade when the export holds it as a picture.
 *
 * <p>The export reads a picture as sRGB and turns it into video's curve on the way in (media3's SDR shader:
 * {@code smpte170mOetf(srgbEotf(x))}). A frame taken out of a film is already on video's curve, so that step darkened it:
 * a still loop's held frame came out 10 to 16 grey levels darker than the clip it holds (165 became about 155, 107 about
 * 93), a visible step where the hold starts. Writing the frame through the inverse first ({@link #lut}) makes media3's
 * step give back the film's own values.</p>
 *
 * <p>Pure maths, no Android: {@code tools/jvm-harness/StillFrameShadeTest.java}.</p>
 */
public final class StillFrameShade {
    private StillFrameShade() {}

    private static final double GAMMA = 1.0 / 0.45;

    /** sRGB electrical to light (IEC 61966-2-1), as media3's {@code srgbEotf}. */
    static double srgbEotf(double e) {
        return e <= 0.04045 ? e / 12.92 : Math.pow((e + 0.055) / 1.055, 2.4);
    }

    /** sRGB light to electrical: the inverse of {@link #srgbEotf}. */
    static double srgbOetf(double l) {
        return l <= 0.0031308 ? l * 12.92 : 1.055 * Math.pow(l, 1.0 / 2.4) - 0.055;
    }

    /** Video (SMPTE 170M) electrical to light, as media3's {@code smpte170mEotf}. */
    static double videoEotf(double e) {
        return e < 0.0812 ? e / 4.5 : Math.pow((e + 0.099) / 1.099, GAMMA);
    }

    /** Video (SMPTE 170M) light to electrical, as media3's {@code smpte170mOetf}. */
    static double videoOetf(double l) {
        return l < 0.018 ? l * 4.5 : 1.099 * Math.pow(l, 0.45) - 0.099;
    }

    /** What the export's picture step makes of an 8-bit value {@code v}: {@code videoOetf(srgbEotf(v))}. */
    public static int exportReads(int v) {
        return clamp((int) Math.round(255.0 * videoOetf(srgbEotf(v / 255.0))));
    }

    private static int[] table;

    /**
     * For each 8-bit film value, the value to write into the picture so that the export's picture step gives the film
     * value back: {@code srgbOetf(videoEotf(v))}.
     */
    public static synchronized int[] lut() {
        if (table == null) {
            int[] t = new int[256];
            for (int v = 0; v < 256; v++) t[v] = clamp((int) Math.round(255.0 * srgbOetf(videoEotf(v / 255.0))));
            table = t;
        }
        return table;
    }

    /** Puts packed ARGB pixels through {@link #lut} in place (alpha kept). */
    public static void apply(int[] argb) {
        int[] t = lut();
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            argb[i] = (p & 0xFF000000) | (t[(p >>> 16) & 255] << 16) | (t[(p >>> 8) & 255] << 8) | t[p & 255];
        }
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }
}
