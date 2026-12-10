package com.fadcam.ui.capture.voice;

/**
 * How the reel-to-reel turns: slowly, only while recording, a little faster when the voice is
 * loud. Tape winds from the left reel onto the right one over {@link #TAPE_MS} and starts again.
 * Pure, so the drawing view stays a plain painter.
 */
public final class VoiceReel {
    /** A full turn every 12 s at rest: slow. */
    public static final float DEG_PER_SEC = 30f;
    /** Up to half as fast again when the level is at its loudest. */
    public static final float LEVEL_BOOST = 0.5f;
    /** A stalled frame (the phone busy) never makes the reels jump more than this. */
    public static final long MAX_STEP_MS = 100;
    /** One side of tape. */
    public static final long TAPE_MS = 30L * 60_000L;

    private VoiceReel() {}

    /** The reel angle after {@code dtMs}, in 0..360. Unchanged when not turning. */
    public static float advance(float deg, long dtMs, boolean turning, float level) {
        if (!turning || dtMs <= 0) return deg;
        float l = Math.max(0f, Math.min(1f, level));
        float dt = Math.min(dtMs, MAX_STEP_MS) / 1000f;
        float next = (deg + DEG_PER_SEC * (1f + LEVEL_BOOST * l) * dt) % 360f;
        return next < 0 ? next + 360f : next;
    }

    /** Share of the tape wound onto the right reel, 0..1, starting again every {@link #TAPE_MS}. */
    public static float tapeShare(long elapsedMs) {
        if (elapsedMs <= 0) return 0f;
        return (elapsedMs % TAPE_MS) / (float) TAPE_MS;
    }
}
