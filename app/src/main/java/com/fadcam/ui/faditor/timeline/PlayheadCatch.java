package com.fadcam.ui.faditor.timeline;

import java.util.List;

/**
 * W1-P013 (KineMaster-style playhead): while a finger scrubs, the playhead is caught by a
 * bookmark it passes close to, so it parks on the bookmark exactly and lights up in the
 * bookmark's colour (the timeline draws that when the playhead sits on a mark).
 *
 * <p>Without a catch the light-up was nearly unreachable by hand: a bookmark only counts as
 * "under the playhead" within half a frame, a few milliseconds, which a scrubbing thumb
 * cannot hit. The reach is in PIXELS, so it is the same thumb distance at every zoom.
 *
 * <p>The finger is never trapped: the caller keeps the finger's own, uncaught position
 * ({@link #residualPx}) and feeds it back on the next move, so a slow drag walks off the
 * bookmark as soon as the finger itself is out of reach, exactly as if there were no catch.
 *
 * <p>Pure Java (no Android types) so the JVM harness can test it.
 */
public final class PlayheadCatch {

    /** The finger's real x minus the drawn (caught) x, in content pixels. 0 when not caught. */
    private float residualPx = 0f;
    /** The bookmark currently holding the playhead, or {@link Long#MIN_VALUE}. */
    private long caughtMs = Long.MIN_VALUE;

    /** A new touch starts uncaught. */
    public void reset() {
        residualPx = 0f;
        caughtMs = Long.MIN_VALUE;
    }

    public float residualPx() { return residualPx; }

    /** The bookmark the playhead is parked on, or {@link Long#MIN_VALUE}. */
    public long caughtMs() { return caughtMs; }

    /**
     * The nearest mark within {@code reachMs} of {@code ms}, or {@link Long#MIN_VALUE}.
     * {@code marks} must be sorted ascending (the timeline keeps them sorted).
     */
    public static long nearest(List<Long> marks, long ms, long reachMs) {
        if (marks == null || marks.isEmpty() || reachMs <= 0) return Long.MIN_VALUE;
        int lo = 0, hi = marks.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (marks.get(mid) < ms) lo = mid + 1; else hi = mid;
        }
        long best = Long.MIN_VALUE;
        long bestD = Long.MAX_VALUE;
        for (int i = Math.max(0, lo - 1); i <= Math.min(marks.size() - 1, lo); i++) {
            long d = Math.abs(marks.get(i) - ms);
            if (d <= reachMs && d < bestD) { bestD = d; best = marks.get(i); }
        }
        return best;
    }

    /**
     * One scrub step.
     *
     * @param fingerX   where the finger's own movement puts the playhead, content px, WITHOUT
     *                  the residual (the caller adds {@link #residualPx()} back first: see
     *                  {@link #fingerX(float)})
     * @param fingerMs  that position as timeline ms
     * @param marks     bookmarks, sorted ascending
     * @param reachMs   catch reach in ms at the current zoom (0 turns the catch off)
     * @param pxPerMs   current zoom, content px per ms
     * @return the timeline ms to show: a bookmark when caught, else {@code fingerMs}
     */
    public long step(float fingerX, long fingerMs, List<Long> marks, long reachMs, float pxPerMs) {
        long hit = nearest(marks, fingerMs, reachMs);
        if (hit == Long.MIN_VALUE || pxPerMs <= 0f) {
            residualPx = 0f;
            caughtMs = Long.MIN_VALUE;
            return fingerMs;
        }
        residualPx = (fingerMs - hit) * pxPerMs;
        caughtMs = hit;
        return hit;
    }

    /**
     * STU-8c: the playhead is drawn at {@code shownMs} (a frame's start) while the finger is at {@code fingerMs}. Like
     * a catch, the finger keeps its own place for the next move; unlike one, nothing is "caught" (no bookmark light).
     */
    public void holdAt(long fingerMs, long shownMs, float pxPerMs) {
        residualPx = pxPerMs > 0f ? (fingerMs - shownMs) * pxPerMs : 0f;
    }

    /** Recover the finger's own x from the drawn x the last step left behind. */
    public float fingerX(float drawnX) { return drawnX + residualPx; }

    /** True when this step newly caught a bookmark (a fresh catch earns one haptic tick). */
    public static boolean newlyCaught(long before, long after) {
        return after != Long.MIN_VALUE && after != before;
    }
}
