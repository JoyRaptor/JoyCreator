package com.fadcam.ui.faditor.sprite;

/**
 * P059: the arithmetic of turning a video clip into a sprite sheet, with no Android in it so it can be proven off
 * the phone. Which moments to take, how the frames lie on the grid, how big each cell is, and how fast the result plays.
 */
public final class VideoFramePlan {
    /** Most frames one sheet takes: more than this is a film, not a sprite. */
    public static final int MAX_FRAMES = 64;
    /** Longest edge of one cell. A sprite does not need the clip's full resolution, and the sheet is a texture. */
    public static final int MAX_CELL_EDGE = 512;
    /** The sheet's longest side, the same floor SequencePacker uses for the Note 9 tier. */
    public static final int MAX_SHEET_SIDE = 4096;

    private VideoFramePlan() {}

    /** The count asked for, held to 1..MAX_FRAMES. */
    public static int clampCount(int want) {
        return Math.max(1, Math.min(MAX_FRAMES, want));
    }

    /**
     * The moments to grab, microseconds: the middle of each of {@code count} equal slices of the clip, so the first
     * and last frames are not the black or half-faded edges of a clip.
     */
    public static long[] timesUs(long durationMs, int count) {
        return timesUs(0, Math.max(1, durationMs), count);
    }

    /** As above, along the part from {@code fromMs} to {@code toMs} only. */
    public static long[] timesUs(long fromMs, long toMs, int count) {
        int n = clampCount(count);
        long[] out = new long[n];
        long from = Math.max(0, fromMs) * 1000L, total = Math.max(1, toMs - Math.max(0, fromMs)) * 1000L;
        for (int i = 0; i < n; i++) out[i] = from + (long) ((i + 0.5) * total / n);
        return out;
    }

    /** The moments left once the ones marked in {@code out} are left out. Never empty: with all of them out, nothing is left out. */
    public static long[] without(long[] times, boolean[] out) {
        int n = 0;
        for (int i = 0; i < times.length; i++) if (!isOut(out, i)) n++;
        if (n == 0) return times.clone();
        long[] kept = new long[n];
        for (int i = 0, k = 0; i < times.length; i++) if (!isOut(out, i)) kept[k++] = times[i];
        return kept;
    }

    private static boolean isOut(boolean[] out, int i) {
        return out != null && i < out.length && out[i];
    }

    /** The shortest part of a clip that can be taken. */
    public static final long MIN_PART_MS = 100;

    /** {from, to} after one end is dragged to {@code ms}: inside the clip, and never closer than {@link #MIN_PART_MS} to the other end. */
    public static long[] drag(long fromMs, long toMs, long durationMs, boolean start, long ms) {
        long least = Math.min(MIN_PART_MS, Math.max(1, durationMs));
        if (start) return new long[]{Math.max(0, Math.min(ms, toMs - least)), toMs};
        return new long[]{fromMs, Math.min(durationMs, Math.max(ms, fromMs + least))};
    }

    /** Which end a finger at {@code x} takes hold of: the nearer one (both in one place: the one that can still move that way). */
    public static boolean takesStart(float x, float startX, float endX) {
        float a = Math.abs(x - startX), b = Math.abs(x - endX);
        return a == b ? x < startX || startX > 0 && x == startX : a < b;
    }

    /** {cols, rows}: square-ish, like every other packer here. */
    public static int[] grid(int count) {
        int n = clampCount(count);
        int cols = (int) Math.ceil(Math.sqrt(n));
        return new int[]{cols, (n + cols - 1) / cols};
    }

    /** {cellW, cellH}: the clip's shape, shrunk to MAX_CELL_EDGE and then until the whole sheet fits MAX_SHEET_SIDE. */
    public static int[] cell(int srcW, int srcH, int cols, int rows) {
        if (srcW <= 0 || srcH <= 0) return new int[]{1, 1};
        float s = Math.min(1f, MAX_CELL_EDGE / (float) Math.max(srcW, srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        while ((long) cols * w > MAX_SHEET_SIDE || (long) rows * h > MAX_SHEET_SIDE) {
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        return new int[]{w, h};
    }

    /** Frames per second that plays the sampled frames back over the clip's own length, held to 1..24. */
    public static float fps(int count, long durationMs) {
        if (durationMs <= 0) return 12f;
        float f = clampCount(count) * 1000f / durationMs;
        return Math.max(1f, Math.min(24f, f));
    }
}
