package com.fadcam.ui.faditor.move;

/**
 * The "move in time" arithmetic shared by every object kind (text, sprite, visualizer, picture-in-picture).
 *
 * <p>A move shifts the WHOLE span (start and end together); it is not a trim. An open-ended object
 * (end == {@link Long#MAX_VALUE}) stays open-ended. Pure maths so it can be proved on the host.</p>
 */
public final class ObjectTimeSpan {
    private ObjectTimeSpan() {}

    /** Returns {newStart, newEnd} for moving a span that is {oldStart, oldEnd} so it starts at {@code newStart}. */
    public static long[] shift(long oldStart, long oldEnd, long newStart) {
        long start = Math.max(0, newStart);
        long end = (oldEnd == Long.MAX_VALUE) ? Long.MAX_VALUE
                : Math.max(start + 1, start + (oldEnd - oldStart));
        return new long[] { start, end };
    }

    /** The span of an object whose payload stores only a start and a play length (picture-in-picture). */
    public static long displayLength(long start, long end, long timelineTotalMs) {
        long s = Math.max(0, start);
        return (end == Long.MAX_VALUE || end <= s) ? Math.max(1, timelineTotalMs - s) : (end - s);
    }
}
