package com.fadcam.ui.faditor.move;

/**
 * The span arithmetic behind "Move in time" for every object kind (audit 2026-12-03 #11).
 * Android-free so it is provable off the phone; {@link TimedItemMove} maps each payload onto it.
 * A move shifts start and end together; an open end ({@code Long.MAX_VALUE}) stays open.
 */
public final class SpanShift {
    private SpanShift() {}

    public static final long OPEN = Long.MAX_VALUE;

    /** New start, clamped to 0. */
    public static long start(long newStart) { return Math.max(0, newStart); }

    /** New end after moving a span {@code [oldStart, oldEnd)} to {@code newStart}; open stays open. */
    public static long end(long oldStart, long oldEnd, long newStart) {
        long s = start(newStart);
        if (oldEnd == OPEN) return OPEN;
        return Math.max(s + 1, s + (oldEnd - oldStart));
    }

    /** Length on the timeline; an open or inverted end runs to {@code totalMs}; at least 1 ms. */
    public static long duration(long start, long end, long totalMs) {
        return (end == OPEN || end <= start) ? Math.max(1, totalMs - start) : end - start;
    }
}
