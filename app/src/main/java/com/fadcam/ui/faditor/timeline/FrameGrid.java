package com.fadcam.ui.faditor.timeline;

/**
 * STU-8c, frames by deep zoom (owner, 12-15: zoomed in far enough, the timeline shows single frames and the playhead
 * lands on them; no frame-step buttons). Where a film clip's real frames fall on the timeline, and the moment the
 * playhead must take to show one exact frame.
 *
 * <p>Frames are the film's own presentation times ({@code ptsUs}, microseconds of the source, ascending), read from
 * the file around the part being looked at (FrameTimes), not a guessed frame rate: phone films change rate as they
 * record. A clip shows source {@code in + mediaAt(t)} at timeline {@code t}, where {@code mediaAt} is EXACTLY the
 * editor's own seek sum ({@code PreviewClock.seekMediaMs}: whole ms, truncated). The player shows the last frame whose
 * time is at or before what it was sought to, so a frame's timeline start is the first whole ms whose source time is
 * at or after that frame's time.</p>
 *
 * <p>Pure Java (no Android types) so the JVM harness can test it.</p>
 */
public final class FrameGrid {

    private FrameGrid() {}

    /** Frame lines show, and the playhead lands on whole frames, once a frame is at least this wide. */
    public static final float LINES_DP = 10f;
    /** Each frame gets its own picture once it is at least this wide. */
    public static final float PICTURES_DP = 24f;

    /** The clip's media offset (ms after its in-point) at timeline {@code t}: the editor's seek sum. */
    public static long mediaAt(long t, long clipStartMs, float speed) {
        long local = Math.max(0L, t - clipStartMs);
        return speed > 0f ? (long) (local * speed) : local;
    }

    /** The first timeline ms that shows the frame at {@code ptsUs} (source) of a clip starting at {@code clipStartMs}. */
    public static long frameStartMs(long ptsUs, long clipStartMs, long inMs, float speed) {
        long needUs = ptsUs - inMs * 1000L;                 // the media offset the frame needs, in us
        long need = needUs <= 0 ? 0L : (needUs + 999L) / 1000L;   // ... as whole ms, at or after it
        float s = speed > 0f ? speed : 1f;
        long t = clipStartMs + (long) Math.ceil(need / (double) s);
        while (t > clipStartMs && mediaAt(t - 1, clipStartMs, s) >= need) t--;
        while (mediaAt(t, clipStartMs, s) < need) t++;
        return t;
    }

    /** The index of the last frame at or before {@code us} in ascending {@code ptsUs}, or -1. */
    public static int frameAt(long[] ptsUs, long us) {
        if (ptsUs == null || ptsUs.length == 0 || us < ptsUs[0]) return -1;
        int lo = 0, hi = ptsUs.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (ptsUs[mid] <= us) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    /**
     * Where the playhead lands for timeline {@code t}: the start of the frame on screen there. {@link Long#MIN_VALUE}
     * when the frames there are not known (outside the read window, or before the first one), so the caller leaves the
     * playhead where the finger put it. The last known frame is not snapped to: what follows it is not known.
     */
    public static long snap(long[] ptsUs, long t, long clipStartMs, long inMs, float speed) {
        long us = (inMs + mediaAt(t, clipStartMs, speed)) * 1000L;
        int k = frameAt(ptsUs, us);
        if (k < 0 || k >= ptsUs.length - 1) return Long.MIN_VALUE;
        return frameStartMs(ptsUs[k], clipStartMs, inMs, speed);
    }

    /** How wide one frame is, in dp, at {@code dpPerSecond} for a film of about {@code fps} played at {@code speed}. */
    public static float frameDp(float dpPerSecond, float fps, float speed) {
        if (fps <= 0f) fps = 30f;
        float s = speed > 0f ? speed : 1f;
        return dpPerSecond / (fps * s);
    }

    /** Ascending, without repeats (a reader that walks decode order can see a frame time twice). */
    public static long[] sortedUnique(long[] raw, int n) {
        long[] a = java.util.Arrays.copyOf(raw, n);
        java.util.Arrays.sort(a);
        int w = 0;
        for (int i = 0; i < a.length; i++) if (w == 0 || a[i] != a[w - 1]) a[w++] = a[i];
        return java.util.Arrays.copyOf(a, w);
    }
}
