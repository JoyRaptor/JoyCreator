package com.fadcam.ui.capture.voice;

import java.util.Locale;

/** Small pure helpers for the voice screens: clock, skips, A-B repeat, speeds. */
public final class VoiceRules {
    public static final long SKIP_SMALL_MS = 1_000;
    public static final long SKIP_BIG_MS = 3_000;
    /** The speed choices, slowest first. */
    public static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private VoiceRules() {}

    /** "m:ss" under an hour, "h:mm:ss" from an hour. Never negative. */
    public static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    /** Moves by {@code deltaMs} (e.g. ±1 s, ±3 s), kept inside 0..length. */
    public static long skip(long posMs, long deltaMs, long lengthMs) {
        return Math.max(0, Math.min(posMs + deltaMs, Math.max(0, lengthMs)));
    }

    /**
     * A-B repeat: where to play next. A and B are swapped if set backwards. Before A or at/after B
     * goes back to A; between them carries on. Equal A and B is no loop: the position stays.
     */
    public static long abNext(long a, long b, long posMs) {
        long lo = Math.min(a, b), hi = Math.max(a, b);
        if (lo == hi) return posMs;
        return posMs < lo || posMs >= hi ? lo : posMs;
    }

    /** The next speed in the list after {@code current}, wrapping to the slowest. */
    public static float nextSpeed(float current) {
        for (float s : SPEEDS) if (s > current + 1e-4f) return s;
        return SPEEDS[0];
    }

    /**
     * The warning card's number: how much sound already sits after {@code atMs}, which is the most
     * a recording from there can replace (a punch-in replaces only as much as is recorded). 0 at or
     * past the end: recording there only adds.
     */
    public static long replaceableMs(long atMs, long lengthMs) {
        long len = Math.max(0, lengthMs);
        return len - Math.max(0, Math.min(atMs, len));
    }
}
