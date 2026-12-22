package com.fadcam.ui.faditor.tools.sound;

/**
 * VOX-3d: how long a clean-up of the whole clip will take, from how long its own preview took on this phone, and how
 * much is left while it runs. Plain arithmetic (no Android), checked by PreviewTapeTest.
 */
final class RunTime {
    private RunTime() {}

    /** Work for {@code clipMs} of sound when {@code spanMs} of it took {@code workMs}; -1 when not known. */
    static long whole(long workMs, long spanMs, long clipMs) {
        if (workMs <= 0 || spanMs <= 0 || clipMs <= 0) return -1;
        return Math.round((double) workMs * clipMs / spanMs);
    }

    /** What is left when {@code done} (0..1) took {@code spentMs}; -1 until enough is done to say. */
    static long left(float done, long spentMs) {
        if (done < 0.05f || done >= 1f || spentMs < 3000) return -1;
        return Math.round(spentMs * (1.0 - done) / done);
    }

    /** Whole minutes, rounded up; 0 for under a minute. */
    static int minutes(long ms) { return ms < 60_000 ? 0 : (int) ((ms + 59_999) / 60_000); }
}
