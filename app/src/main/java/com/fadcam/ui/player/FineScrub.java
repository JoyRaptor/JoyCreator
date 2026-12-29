package com.fadcam.ui.player;

/**
 * Where a finger on the player's bar stands in the film (PLAY-g2, owner 12-27: "scrubbing a short clip couldn't get a
 * specific frame"). On the bar the finger goes to where it points. The further it is lifted off the bar, the slower it
 * moves the film, down to one frame for every {@link #FRAME_DP} of its way, so every frame can be reached in a film of any
 * length, with one finger and no step buttons. Going from one speed to another never jumps. Plain Java.
 */
final class FineScrub {

    /** So far above the bar the finger moves the film slower, and so far a frame at a time. */
    static final float SLOW_DP = 48f, FRAMES_DP = 112f;
    static final float SLOW = 1 / 3f, SLOWEST = 1 / 8f;
    /** At the finest, one frame takes at least this much of the finger's way. */
    static final float FRAME_DP = 8f;

    enum Step { BAR, SLOW, FRAMES }

    private final float width, density;
    private final long lengthMs;
    private final float frameMs;
    private float x;
    private double at;
    private long ms;
    private Step step = Step.BAR;

    FineScrub(float x, int width, float density, long lengthMs, float frameMs) {
        this.width = Math.max(1, width);
        this.density = Math.max(0.1f, density);
        this.lengthMs = Math.max(0, lengthMs);
        this.frameMs = frameMs > 0 ? frameMs : 1000f / 30f;
        this.x = x;
        at = PlayerRule.fraction(x, width) * (double) this.lengthMs;
        ms = Math.round(at);
    }

    /** @param offPx how far the finger is above the bar (0 or less: on it) */
    long move(float toX, float offPx) {
        step = stepAt(offPx / density);
        if (toX == x) return ms;                                  // up or down only: the picture stays
        at += (toX - x) * msPerPx(step);
        x = toX;
        // the ends stay within reach of a finger that comes back to the bar
        if (step == Step.BAR && toX <= 0) at = 0;
        if (step == Step.BAR && toX >= width) at = lengthMs;
        at = Math.max(0, Math.min(lengthMs, at));
        ms = step == Step.FRAMES && at > 0 && at < lengthMs ? inFrame() : Math.round(at);
        return ms;
    }

    /** The player shows the first frame that starts at or after a time. Asked for on the very line between two frames,
     *  a rounded millisecond picks one or the other; half a frame before the wanted one it is always that one. */
    private long inFrame() {
        double frame = Math.ceil(at / frameMs - 0.1);
        return Math.max(0L, Math.round((frame - 0.5) * frameMs));
    }

    long ms() { return ms; }

    Step step() { return step; }

    /** How wide one frame is under the finger now, in dp. */
    float frameDp() { return (float) (frameMs / msPerPx(step) / density); }

    static Step stepAt(float offDp) { return offDp >= FRAMES_DP ? Step.FRAMES : offDp >= SLOW_DP ? Step.SLOW : Step.BAR; }

    private double msPerPx(Step s) {
        double bar = lengthMs / (double) width;
        if (s == Step.BAR || bar <= 0) return Math.max(bar, 1e-6);
        return s == Step.SLOW ? bar * SLOW : Math.min(bar * SLOWEST, frameMs / (FRAME_DP * density));
    }
}
