package com.fadcam.ui.faditor.export;

/**
 * The sums of {@link ResamplingAudioProcessor}: each new sample is weighed from the 32 around it (more when the rate goes
 * down, so that what the lower rate cannot hold is taken out instead of folding over). A windowed sinc; flat to about
 * 18 kHz for a 44.1 kHz sound. Pure numbers, nothing kept between samples: where a sample lies follows from its number alone.
 */
final class RateFilter {
    private static final int HALF = 16;
    private static final double CUT = 0.97, KAISER = 7.0;
    /** Weights are worked out for this many places between two samples at the most; common rates need 1 to 640. */
    private static final int PLACES = 4096;

    private static RateFilter last;

    /** How many frames before {@link #inputAt} a sample is weighed from, and how many after. */
    final int before, after;
    private final long up, down;   // the two rates, shortened
    private final int places, taps;
    private final float[] weights;

    /** The last one is kept: a film's pieces ask for the same again and again. */
    static synchronized RateFilter of(int from, int to) {
        long g = gcd(from, to);
        if (last == null || last.up != to / g || last.down != from / g) last = new RateFilter(to / g, from / g);
        return last;
    }

    private RateFilter(long up, long down) {
        this.up = up;
        this.down = down;
        if (up == down) {
            before = after = 0;
            places = taps = 1;
            weights = new float[]{1f};
            return;
        }
        double low = Math.min(1.0, (double) up / down);
        int half = (int) Math.ceil(HALF / low);
        before = half - 1;
        after = half;
        taps = 2 * half;
        places = (int) Math.min(up, PLACES);
        weights = new float[places * taps];
        for (int p = 0; p < places; p++) {
            double sum = 0;
            double[] w = new double[taps];
            for (int k = 0; k < taps; k++) {
                double x = k - before - (double) p / places;
                double r = x / half;
                double window = Math.abs(r) >= 1 ? 0 : bessel(KAISER * Math.sqrt(1 - r * r)) / bessel(KAISER);
                double a = Math.PI * x * low * CUT;
                w[k] = (Math.abs(a) < 1e-9 ? 1 : Math.sin(a) / a) * window;
                sum += w[k];
            }
            for (int k = 0; k < taps; k++) weights[p * taps + k] = (float) (w[k] / sum);
        }
    }

    /** The input frame at or just before output frame {@code out}. */
    long inputAt(long out) { return out * down / up; }

    /** How many output frames {@code in} input frames are enough for, while more may come. */
    long outputsWithin(long in) {
        long last = in - 1 - after;   // the newest input frame an output may lie on
        return last < 0 ? 0 : ((last + 1) * up + down - 1) / down;
    }

    /** How long {@code in} input frames are, in output frames. */
    long outputsOwed(long in) { return (in * up + down / 2) / down; }

    /** Where between two samples output frame {@code out} lies, for {@link #at}. */
    int place(long out) { return (int) (out * down % up * places / up) * taps; }

    /** The output frame at {@code p} ({@link #place}), from the samples at {@code at}, {@code at + step}, ... */
    short at(int p, short[] x, int at, int step) {
        if (taps == 1) return x[at];
        float s = 0;
        for (int k = 0; k < taps; k++, at += step) s += x[at] * weights[p + k];
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(s)));
    }

    private static double bessel(double x) {
        double sum = 1, term = 1;
        for (int i = 1; i < 40; i++) {
            term *= (x / 2 / i) * (x / 2 / i);
            sum += term;
        }
        return sum;
    }

    private static long gcd(long a, long b) { return b == 0 ? a : gcd(b, a % b); }
}
