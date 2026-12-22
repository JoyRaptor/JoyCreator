package com.fadcam.ui.faditor.tools.sound;

import com.fadcam.ui.faditor.audio.fx.EqBand;

/**
 * EQ-1: where a pitch and a level sit on the graph, the colour of a pitch, and the starting points named for what is
 * wrong with the sound. Plain arithmetic (no Android), checked by EqScaleTest.
 */
final class EqScale {
    /** Top and bottom of the graph, dB. */
    static final float DB = 20f;

    private EqScale() {}

    static float x(double hz) { return (float) (Math.log(hz / EqBand.MIN_HZ) / Math.log(EqBand.MAX_HZ / EqBand.MIN_HZ)); }

    static double hz(float x) { return EqBand.MIN_HZ * Math.pow(EqBand.MAX_HZ / EqBand.MIN_HZ, clamp(x, 0, 1)); }

    static float y(double db) { return (float) (0.5 - db / (2 * DB)); }

    static double db(float y) { return (0.5 - y) * 2 * DB; }

    static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }

    /** How high a point sits: its gain, or for a cut the bump at its corner. */
    static double height(EqBand b) { return EqBand.isCut(b.type) ? 20 * Math.log10(b.q) : b.gainDb; }

    /** Put a band's point at a spot on the graph. */
    static void place(EqBand b, float x, float y) {
        b.hz = hz(x);
        double db = db(y);
        if (EqBand.isCut(b.type)) b.q = Math.max(EqBand.MIN_Q, Math.min(4, Math.pow(10, db / 20)));
        else {
            b.gainDb = Math.max(-EqBand.MAX_DB, Math.min(EqBand.MAX_DB, db));
            if (Math.abs(b.gainDb) < 0.35) b.gainDb = 0;   // the line has a little pull
        }
    }

    private static final double[] STOP = {60, 350, 2600, 9000};

    /** The tape's own colours along the pitch: bass, voice, presence, highs, blended between. */
    static int colour(double hz, int[] bands) {
        double l = Math.log(hz);
        for (int i = 0; i < STOP.length; i++) {
            if (l > Math.log(STOP[i])) continue;
            if (i == 0) return bands[0];
            double a = Math.log(STOP[i - 1]), t = (l - a) / (Math.log(STOP[i]) - a);
            return mix(bands[i - 1], bands[i], t * t * (3 - 2 * t));
        }
        return bands[3];
    }

    static int mix(int a, int b, double t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int p = (a >>> sh) & 255, q = (b >>> sh) & 255;
            out |= (int) Math.round(p + (q - p) * t) << sh;
        }
        return out;
    }

    // ── starting points ──

    static final String[] STARTERS = {"muddy", "thin", "far", "harsh", "boomy", "under", "sparkle", "phone"};

    /** The points of a starting point (the rest are off). */
    static EqBand[] starter(String key) {
        switch (key) {
            case "muddy": return all(b(EqBand.LOW_CUT, 75, 0, 0.707), b(EqBand.PEAK, 280, -4.5, 1.1), b(EqBand.PEAK, 3200, 2.5, 0.9));
            case "thin": return all(b(EqBand.LOW_SHELF, 170, 4, 0.707), b(EqBand.PEAK, 3500, -1.5, 1));
            case "far": return all(b(EqBand.LOW_CUT, 90, 0, 0.707), b(EqBand.PEAK, 420, -3.5, 1), b(EqBand.PEAK, 4200, 4, 0.8),
                    b(EqBand.HIGH_SHELF, 10000, 2, 0.707));
            case "harsh": return all(b(EqBand.PEAK, 3600, -3.5, 1.3), b(EqBand.PEAK, 7000, -3, 2), b(EqBand.HIGH_SHELF, 10000, -3, 0.707));
            case "boomy": return all(b(EqBand.LOW_CUT, 85, 0, 0.707), b(EqBand.PEAK, 160, -5.5, 1.2));
            case "under": return all(b(EqBand.PEAK, 1800, -5, 0.5), b(EqBand.HIGH_SHELF, 8000, -1.5, 0.707));
            case "sparkle": return all(b(EqBand.HIGH_SHELF, 9500, 4, 0.707), b(EqBand.PEAK, 250, -1.5, 0.9));
            case "phone": return all(b(EqBand.LOW_CUT, 380, 0, 1), b(EqBand.PEAK, 1500, 5, 0.9), b(EqBand.HIGH_CUT, 3200, 0, 1));
            default: throw new IllegalArgumentException(key);
        }
    }

    private static EqBand b(int type, double hz, double db, double q) { return new EqBand(type, true, hz, db, q); }

    private static EqBand[] all(EqBand... b) { return b; }
}
