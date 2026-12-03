package com.fadcam.ui.faditor.move;

/**
 * Whole-span move maths for the object time-scrubber, shared by every kind of object that is
 * moved with it (text, sticker, sprite, visualizer): the START goes to the new time and the
 * END goes with it, so the length stays the same. This is a move, not a trim. An open-ended
 * object ({@code end == Long.MAX_VALUE}, or an end at or before its start) stays open-ended.
 */
public final class ObjectTimeShift {
    private ObjectTimeShift() {}

    public static long clampStart(long start) { return Math.max(0, start); }

    /** The end to pair with {@code newStart} so the span keeps its length. */
    public static long newEnd(long oldStart, long oldEnd, long newStart) {
        long s = clampStart(newStart);
        long from = clampStart(oldStart);
        if (oldEnd == Long.MAX_VALUE || oldEnd <= from) return Long.MAX_VALUE;
        return Math.max(s + 1, s + (oldEnd - from));
    }
}
