package com.fadcam.vislab.words;

import androidx.annotation.NonNull;

/**
 * A Words layer's Word pace (W1-P041): seconds each typed word stays before the next. The knob is
 * snapped to 0.05 s, so dragging the slider makes a handful of word feeds, not one per frame.
 * The default is the old fixed beat, so saved looks keep their timing.
 */
public final class TypedPace {
    public static final double DEF = 0.6, MIN = 0.2, MAX = 3.0;

    private TypedPace() { }

    /** The knob's value as a beat in seconds: kept in range, snapped to 0.05 s. */
    public static double beat(float knob) {
        double b = Math.max(MIN, Math.min(MAX, Float.isNaN(knob) ? DEF : knob));
        return Math.round(b * 20.0) / 20.0;
    }

    /** When each of {@code n} typed words starts, a beat apart from 0. */
    @NonNull
    public static double[] starts(int n, double beat) {
        double[] s = new double[Math.max(0, n)];
        for (int i = 0; i < s.length; i++) s[i] = i * beat;
        return s;
    }

    /** One word feed per typed text, font and pace. */
    @NonNull
    public static String key(@NonNull String text, @NonNull String font, double beat) {
        return text + '\u0001' + font + '\u0001' + Math.round(beat * 20.0);
    }
}
