package com.fadcam.ui.faditor.tools.sound;

/**
 * VOX-3d: how much of a clean-up is left while it runs, and how a length of time is said. How long the whole will take is the
 * audio package's StepCosts. Plain arithmetic (no Android), checked by PreviewTapeTest.
 */
final class RunTime {
    private RunTime() {}

    /** What is left when {@code done} (0..1) took {@code spentMs}; -1 until enough is done to say. */
    static long left(float done, long spentMs) {
        if (done < 0.05f || done >= 1f || spentMs < 3000) return -1;
        return Math.round(spentMs * (1.0 - done) / done);
    }

    /** The nearest whole minute; 0 for under a minute. Rounded up, 2:03 was said to be 3 minutes. */
    static int minutes(long ms) { return ms < 60_000 ? 0 : (int) ((ms + 30_000) / 60_000); }
}
