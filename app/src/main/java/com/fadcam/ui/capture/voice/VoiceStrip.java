package com.fadcam.ui.capture.voice;

/**
 * The bookmark strip under the reels: the whole take, left to right, with a flag at each
 * bookmark. Pure placement and hit-testing.
 */
public final class VoiceStrip {
    /** The strip spans at least this, so the first flags do not all sit at the far right. */
    public static final long MIN_SPAN_MS = 10_000;

    private VoiceStrip() {}

    public static long spanMs(long takeMs) { return Math.max(MIN_SPAN_MS, takeMs); }

    /** Where a flag at {@code atMs} sits on a strip from {@code left}, {@code width} wide. */
    public static float flagX(long atMs, long spanMs, float left, float width) {
        if (spanMs <= 0 || width <= 0) return left;
        float f = Math.max(0f, Math.min(1f, atMs / (float) spanMs));
        return left + f * width;
    }

    /** The inverse of {@link #flagX}: the time under {@code x}, kept inside 0..span. */
    public static long timeAt(float x, long spanMs, float left, float width) {
        if (spanMs <= 0 || width <= 0) return 0;
        float f = Math.max(0f, Math.min(1f, (x - left) / width));
        return Math.round(f * (double) spanMs);
    }

    /** The flag nearest {@code x} within {@code slop}; on a tie the later one (drawn on top). -1 when none. */
    public static int hit(float x, float[] flagXs, float slop) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < flagXs.length; i++) {
            float d = Math.abs(flagXs[i] - x);
            if (d <= slop && d <= bestD) { best = i; bestD = d; }
        }
        return best;
    }
}
