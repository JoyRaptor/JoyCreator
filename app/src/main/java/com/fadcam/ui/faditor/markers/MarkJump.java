package com.fadcam.ui.faditor.markers;

/** Previous/next mark time from a playhead position. Marks = bookmarks, region starts and ends. */
public final class MarkJump {
    private MarkJump() { }

    public static long next(MarkerWorkspace.State s, long fromMs) { return next(s, fromMs, -1); }
    public static long prev(MarkerWorkspace.State s, long fromMs) { return prev(s, fromMs, -1); }

    /** Smallest mark time after {@code fromMs}, or -1. {@code extraMs} is a pending flag (or -1). */
    public static long next(MarkerWorkspace.State s, long fromMs, long extraMs) {
        long best = -1;
        for (long t : times(s, extraMs)) if (t > fromMs && (best < 0 || t < best)) best = t;
        return best;
    }

    /** Largest mark time before {@code fromMs}, or -1. */
    public static long prev(MarkerWorkspace.State s, long fromMs, long extraMs) {
        long best = -1;
        for (long t : times(s, extraMs)) if (t < fromMs && t > best) best = t;
        return best;
    }

    private static long[] times(MarkerWorkspace.State s, long extraMs) {
        java.util.ArrayList<Long> all = new java.util.ArrayList<>();
        for (MarkerWorkspace.Point p : s.points) if (p != null) all.add(p.timeMs);
        for (MarkerWorkspace.Region r : s.regions) if (r != null) { all.add(r.inMs); all.add(r.outMs); }
        if (extraMs >= 0) all.add(extraMs);
        long[] out = new long[all.size()];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i);
        return out;
    }
}
