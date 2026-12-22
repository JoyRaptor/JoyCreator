package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PTK-14 Auto fix: a dark or colour-cast shot set right in one tap. From a few small frames of the clip it measures the
 * grey balance (an even scene averages grey, so a blue or orange average is a cast) and the light (how dark the middle
 * tone is, how much of the range is used), then makes ONE exact colour correction for FFmpeg ({@code lutrgb}): a gain
 * per colour, a black and white point, a brightness curve. The slider says how far to go. Pure: the phone and the
 * PC tests run this same code.
 */
public final class AutoFix {

    /** The middle tone it brings the picture to (0..1). */
    static final double TARGET_MID = 0.46;

    private AutoFix() {}

    /** What the sampled frames look like: average colour of the mid tones, and luma at 1%, 50% and 99% (0..255). */
    public static final class Stats {
        public final double r, g, b, lo, mid, hi;

        Stats(double r, double g, double b, double lo, double mid, double hi) {
            this.r = r; this.g = g; this.b = b; this.lo = lo; this.mid = mid; this.hi = hi;
        }

        @Override public String toString() {
            return String.format(Locale.ROOT, "rgb %.0f/%.0f/%.0f, luma %.0f..%.0f..%.0f", r, g, b, lo, mid, hi);
        }
    }

    /** Measures {@code pixels} RGB pixels (3 bytes each). */
    public static Stats stats(byte[] rgb, int pixels) {
        int n = Math.min(pixels, rgb.length / 3);
        if (n <= 0) return new Stats(128, 128, 128, 0, 128, 255);
        long[] hist = new long[256];
        double sr = 0, sg = 0, sb = 0, ar = 0, ag = 0, ab = 0;
        long k = 0;
        for (int i = 0; i < n; i++) {
            int r = rgb[i * 3] & 0xff, g = rgb[i * 3 + 1] & 0xff, b = rgb[i * 3 + 2] & 0xff;
            int y = (int) Math.round(0.2126 * r + 0.7152 * g + 0.0722 * b);
            hist[Math.min(255, y)]++;
            ar += r; ag += g; ab += b;
            // the grey balance from the mid tones: clipped blacks and whites say nothing about a cast
            if (y > 12 && y < 243) { sr += r; sg += g; sb += b; k++; }
        }
        if (k < n / 10) { sr = ar; sg = ag; sb = ab; k = n; }
        return new Stats(sr / k, sg / k, sb / k, pct(hist, n, 0.01), pct(hist, n, 0.5), pct(hist, n, 0.99));
    }

    private static double pct(long[] hist, int n, double p) {
        long want = (long) Math.ceil(p * n), seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen >= want) return v;
        }
        return 255;
    }

    /** The correction: a gain per colour, then black/white points, then a curve (exponent on 0..1). */
    public static final class Fix {
        public final double gr, gg, gb, lo, hi, exp;

        Fix(double gr, double gg, double gb, double lo, double hi, double exp) {
            this.gr = gr; this.gg = gg; this.gb = gb; this.lo = lo; this.hi = hi; this.exp = exp;
        }

        /** True when it changes the picture visibly. */
        public boolean needed() {
            return Math.abs(gr - 1) > 0.03 || Math.abs(gg - 1) > 0.03 || Math.abs(gb - 1) > 0.03
                    || lo > 3 || hi < 252 || Math.abs(exp - 1) > 0.05;
        }

        /** A colour (0..255 each) after the fix. */
        public double[] apply(double r, double g, double b) {
            return new double[]{one(r, gr), one(g, gg), one(b, gb)};
        }

        private double one(double v, double gain) {
            double x = Math.max(0, Math.min(1, (v * gain - lo) / (hi - lo)));
            return 255 * Math.pow(x, exp);
        }

        /** FFmpeg's filter for it. */
        public String filter() {
            return "lutrgb=r='" + expr(gr) + "':g='" + expr(gg) + "':b='" + expr(gb) + "'";
        }

        private String expr(double gain) {
            return String.format(Locale.ROOT, "255*pow(clip((val*%.4f-%.2f)/%.2f,0,1),%.4f)", gain, lo, hi - lo, exp);
        }

        /** What it did, in a few words for Joybot ("brighter, less blue"). */
        public String words() {
            List<String> w = new ArrayList<>();
            if (exp < 0.95) w.add("brighter");
            else if (exp > 1.05) w.add("a little darker");
            if (lo > 3 || hi < 252) w.add("more contrast");
            double min = Math.min(gr, Math.min(gg, gb));
            if (gb > 1.03 && gb >= gr && gb >= gg) {
                // blue is short: orange when red is well over green, else yellow
                w.add(gr < gg - 0.08 ? "less orange" : "less yellow");
            } else if (min < 0.97) {
                w.add(min == gb ? "less blue" : min == gr ? "less red" : "less green");
            }
            return w.isEmpty() ? "balanced" : String.join(", ", w);
        }
    }

    /** The fix for a clip that measures {@code s}, {@code amount} of the way (0..1). */
    public static Fix of(Stats s, double amount) {
        double a = Math.max(0, Math.min(1, amount));
        double m = (s.r + s.g + s.b) / 3;
        double gr = gain(m, s.r, a), gg = gain(m, s.g, a), gb = gain(m, s.b, a);
        // black and white points: only when the shot leaves part of the range unused
        double lo = s.lo > 6 ? Math.min(s.lo, 40) * a : 0;
        double hi = s.hi < 248 ? 255 - (255 - Math.max(s.hi, 170)) * a : 255;
        // the middle tone after gains and points, then a curve that brings it near the middle
        double avg = (gr + gg + gb) / 3;
        double mid = Math.max(0.02, Math.min(0.98, (s.mid * avg - lo) / (hi - lo)));
        double exp = 1;
        if (Math.abs(Math.log(mid / TARGET_MID)) > Math.log(1.12)) {
            double want = Math.log(TARGET_MID) / Math.log(mid);
            want = Math.max(0.5, Math.min(1.6, want));
            exp = 1 + (want - 1) * a;
        }
        return new Fix(gr, gg, gb, lo, hi, exp);
    }

    /** Grey world: the gain that brings this colour's average to the mean, kept mild and scaled by the strength. */
    private static double gain(double mean, double c, double a) {
        if (c < 1) return 1;
        double g = Math.max(0.7, Math.min(1.45, mean / c));
        return 1 + (g - 1) * a;
    }
}
