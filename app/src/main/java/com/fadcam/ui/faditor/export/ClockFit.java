package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

/**
 * How much faster than its timestamps a recording's sound runs, for the stretch a clip plays. Our recorders stamp sound with
 * the wall clock and the microphone delivers slightly more than that; see {@code ExportManager.fitToSpan}.
 */
final class ClockFit {
    private ClockFit() {}

    /** @param pts the start of every 1024-sample packet, us, in order; @return 1 when the sound fits as it is */
    static float of(@NonNull long[] pts, int rate, long inMs, long outMs) { return of(pts, rate, inMs, outMs, 0); }

    /** @param laidUs the silence that is laid into the stretch ({@link SoundHoles}): it plays as the sound does */
    static float of(@NonNull long[] pts, int rate, long inMs, long outMs, long laidUs) {
        if (outMs <= inMs || pts.length == 0) return 1f;
        long packetUs = 1024L * 1_000_000L / rate;
        long from = Math.max(inMs * 1000L, pts[0]);
        long to = Math.min(outMs * 1000L, end(pts, rate));
        if (to - from < 1_000_000L) return 1f;   // under a second: nothing to drift
        int a = first(pts, inMs * 1000L), b = first(pts, outMs * 1000L);
        // The last packet nearly always sticks out past the cut. That is not a fast clock: SpanEnd cuts it off. Counted here,
        // it sped every AAC clip up, and its sound ran up to 21 ms ahead of the picture (AUD-late, 12-22).
        double over = b > a ? Math.max(0, Math.min(packetUs, pts[b - 1] + packetUs - to)) : 0;
        // The packet the cut falls in plays from the cut on (our media3 patch trims it; it used to be left out).
        double head = a > 0 ? Math.max(0, pts[a - 1] + packetUs - from) : 0;
        double heldUs = (b - a) * 1024.0 * 1_000_000.0 / rate + head - over + laidUs;
        double spanUs = to - from;
        // SHORT is Media3's job, not ours: it pads an item's missing sound with silence at its
        // end, BEFORE the processors - so stretching a short clip also stretched that silence
        // and made it LONG (the first version of this fit: +0.37 s over the lecture). The
        // recorder stamps frames in batches (8 frames, then a ~150 ms jump), so a cut lands up
        // to ~170 ms either way: a "short" clip is that jitter, and a few ms of silence at its
        // end is the honest fill. Only sound that runs LONG is squeezed, to the millisecond.
        if (heldUs - spanUs < 2_000) return 1f;
        float fit = (float) (heldUs / spanUs);
        // A clock runs a fraction of a percent off. Anything wilder is not drift (a broken
        // index, a variable frame size) - leave it as it was rather than guess.
        return fit < 0.97f || fit > 1.03f ? 1f : fit;
    }

    /**
     * Where the file's sound ends. Not simply a packet after the last stamp: our old recorders stamped packets in bunches, all of
     * one within a few ms, so the last stamp of a bunch of eight is 128 ms early. Taken as the end, that much was squeezed out of
     * every such film's sound, and its end came 0.1 s before the picture's (STU-exportholes). A bunch's first stamp is right.
     */
    private static long end(@NonNull long[] pts, int rate) {
        long end = 0;
        for (int n = pts.length, k = Math.max(0, n - SoundHoles.BUNCH); k < n; k++) end = Math.max(end, pts[k] + (n - k) * 1024L * 1_000_000L / rate);
        return end;
    }

    /** First index whose value is >= v. */
    private static int first(long[] a, long v) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < v) lo = mid + 1; else hi = mid;
        }
        return lo;
    }
}
