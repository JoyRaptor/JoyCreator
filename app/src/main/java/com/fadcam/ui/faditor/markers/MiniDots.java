package com.fadcam.ui.faditor.markers;

/** Where the bookmark dots sit along the top of the mini-map, and which one a tap means. Pure sums. */
public final class MiniDots {
    private MiniDots() { }

    /** X of a time on the strip, which starts at {@code margin} and is {@code width} wide. */
    public static float x(long timeMs, long spanMs, float margin, float width) {
        if (spanMs <= 0) return margin;
        return margin + Math.max(0L, Math.min(spanMs, timeMs)) / (float) spanMs * width;
    }

    /**
     * The dot a tap at {@code tapX} means: the nearest within {@code reach}, or -1. Times past the end of the
     * project have no dot (the mark is kept, for when the film grows back), so they are never picked.
     */
    public static int nearest(long[] timesMs, long spanMs, float margin, float width, float tapX, float reach) {
        int best = -1;
        float bestGap = reach;
        for (int i = 0; i < timesMs.length; i++) {
            if (timesMs[i] > spanMs) continue;
            float gap = Math.abs(x(timesMs[i], spanMs, margin, width) - tapX);
            if (gap <= bestGap) { best = i; bestGap = gap; }
        }
        return best;
    }
}
