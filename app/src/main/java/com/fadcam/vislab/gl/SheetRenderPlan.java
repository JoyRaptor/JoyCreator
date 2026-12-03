package com.fadcam.vislab.gl;

/**
 * Timing for "save this particle or effect as a sprite sheet": render N frames of the look's loop
 * and keep their timing, so the sheet plays at the loop's speed on another emitter card, in
 * Studio, or as a GIF. The last frame stops one step short of the loop end, so the loop does not
 * show its first frame twice. Pure Java: the JVM harness tests it.
 */
public final class SheetRenderPlan {

    /** Note 9 budget: one atlas, so a sheet stays small. */
    public static final int MAX_FRAMES = 64;

    private SheetRenderPlan() {}

    /** Frames to render for a loop of {@code loopSec} at {@code fps}: 1..MAX_FRAMES. */
    public static int frameCount(float loopSec, float fps) {
        int n = Math.round(loopSec * fps);
        return Math.max(1, Math.min(MAX_FRAMES, n));
    }

    /** The look's clock at each frame: {@code start + i * loopSec / n}. */
    public static float[] frameTimes(float loopSec, int n, float start) {
        n = Math.max(1, n);
        float[] t = new float[n];
        for (int i = 0; i < n; i++) t[i] = start + i * loopSec / n;
        return t;
    }

    /** GIF-style delays in ms, one per frame; they add up to the loop length exactly. */
    public static int[] delaysMs(float loopSec, int n) {
        n = Math.max(1, n);
        int total = Math.max(n, Math.round(loopSec * 1000f));
        int[] d = new int[n];
        for (int i = 0; i < n; i++) d[i] = (int) ((long) total * (i + 1) / n - (long) total * i / n);
        return d;
    }

    /** The frame rate the saved sheet plays at. */
    public static float fps(float loopSec, int n) {
        return loopSec > 0f ? n / loopSec : 8f;
    }
}
