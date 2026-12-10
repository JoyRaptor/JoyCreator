package com.fadcam.ui.faditor.model;

/**
 * Where to cut a clip that is not at normal speed so its two halves keep its length (STU-5c, code review D9).
 *
 * <p>A clip's length on the timeline is its media length divided by its speed, cut off to whole milliseconds
 * ({@link Clip#getTrimmedDurationMs}). Cut at a media point and each half is cut off separately, so the halves could
 * add up to one millisecond less than the clip: every split of a sped clip pulled everything after it 1 ms earlier.
 * This moves the media point by the fewest milliseconds (under one frame) so the halves add up exactly. At normal speed
 * and at slow speeds the halves already add up, and the point is returned as given.</p>
 *
 * <p>Plain Java.</p>
 */
public final class SplitPoint {
    private SplitPoint() {}

    /** A media stretch's length on the timeline, exactly as {@link Clip#getTrimmedDurationMs} works it out. */
    public static long timelineMs(long fromMs, long toMs, float speed) {
        return (long) ((toMs - fromMs) / speed);
    }

    /**
     * The media point to cut at: {@code splitMs} itself when the halves already add up, else the nearest point within
     * {@code minMs..maxMs} where they do. Never further than the speed (in ms of media) from {@code splitMs}.
     */
    public static long balanced(long inMs, long outMs, long splitMs, float speed, long minMs, long maxMs) {
        if (speed <= 0f || speed == 1f) return splitMs;
        long whole = timelineMs(inMs, outMs, speed);
        if (adds(inMs, outMs, splitMs, speed, whole)) return splitMs;
        int reach = (int) Math.ceil(speed) + 1;
        for (int d = 1; d <= reach; d++) {
            long a = splitMs - d, b = splitMs + d;
            if (a >= minMs && adds(inMs, outMs, a, speed, whole)) return a;
            if (b <= maxMs && adds(inMs, outMs, b, speed, whole)) return b;
        }
        return splitMs;
    }

    private static boolean adds(long inMs, long outMs, long m, float speed, long whole) {
        return timelineMs(inMs, m, speed) + timelineMs(m, outMs, speed) == whole;
    }
}
