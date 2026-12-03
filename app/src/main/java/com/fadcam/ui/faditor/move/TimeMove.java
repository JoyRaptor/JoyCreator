package com.fadcam.ui.faditor.move;

/**
 * The move-in-time maths every movable Studio object shares (text, sprites, sound, picture-in-picture),
 * Android-free so it is proved on the host (tools/jvm-harness/TimeMoveTest.java).
 *
 * <p>An object is a {@link Target}: an id, a start, an end ({@code Long.MAX_VALUE} = open to the end)
 * and a way to set both at once. A move shifts the WHOLE span (never a trim) and keeps an open end open;
 * targets whose end is derived (sound: offset + trimmed length; PiP: start + clip length) simply ignore
 * the end they are handed.</p>
 */
public final class TimeMove {
    private TimeMove() {}

    public interface Target {
        String id();
        long startMs();
        /** End on the timeline, or {@code Long.MAX_VALUE} when open to the end. */
        long endMs();
        /** Set start and end together; derived-end targets use only {@code startMs}. */
        void setSpan(long startMs, long endMs);
    }

    /** {start, end} after moving a span to {@code newStart}; length and open-endedness are kept. */
    public static long[] shifted(long start, long end, long newStart) {
        long ns = Math.max(0, newStart);
        long ne = (end == Long.MAX_VALUE) ? Long.MAX_VALUE
                : Math.max(ns + 1, ns + (end - start));
        return new long[] {ns, ne};
    }

    /** Length the scrubber should move: the span, or "to the project end" when open or degenerate. */
    public static long spanMs(long start, long end, long totalMs) {
        long s = Math.max(0, start);
        return (end == Long.MAX_VALUE || end <= s) ? Math.max(1, totalMs - s) : (end - s);
    }

    public static void apply(Target t, long newStart) {
        long[] r = shifted(t.startMs(), t.endMs(), newStart);
        t.setSpan(r[0], r[1]);
    }

    public static long[] snapshot(Target t) { return new long[] {t.startMs(), t.endMs()}; }

    public static void restore(Target t, long start, long end) { t.setSpan(start, end); }
}
