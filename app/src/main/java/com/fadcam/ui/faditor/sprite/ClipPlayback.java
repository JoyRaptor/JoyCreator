package com.fadcam.ui.faditor.sprite;

import java.util.List;

/**
 * Which frame of a saved SpriteLab clip is on screen at a given tick, and how long a tick lasts.
 *
 * <p>One rule for every place a clip moves: the small chip on the Clips shelf and the large preview
 * of the picked clip (P057) both ask here, so they can never disagree with each other or with the
 * timeline (it is the same {@link SequenceTiming} arithmetic: holds count, ping-pong turns round).
 * A "once" clip repeats here on purpose: a preview keeps showing what the clip is.</p>
 *
 * <p>Pure Java, so the rule is tested off the phone.</p>
 */
public final class ClipPlayback {
    private ClipPlayback() { }

    /** The longest a tick may last, i.e. the slowest a clip is allowed to play (1 fps). */
    public static final float MIN_FPS = 1f, MAX_FPS = 60f;

    /** The cell on show at {@code tick}, or {@code fallback} when the clip has no frames. */
    public static int cellAtTick(String type, List<Integer> frames, List<Integer> weights,
                                 long tick, int fallback) {
        int n = frames == null ? 0 : frames.size();
        if (n == 0) return fallback;
        long t = Math.max(0L, tick);
        int i;
        if ("pingpong".equals(type) && n > 1) {
            long period = SequenceTiming.pingPongPeriod(weights, n);
            i = SequenceTiming.pingPongIndexAtTick(weights, n, t % period);
        } else {
            i = SequenceTiming.indexAtTick(weights, n, t % SequenceTiming.totalWeight(weights, n));
        }
        Integer f = frames.get(Math.max(0, Math.min(n - 1, i)));
        return f == null ? fallback : f;
    }

    /** Milliseconds per tick: the clip's own speed, else the sheet's, kept between 1 and 60 fps. */
    public static long tickMs(float clipFps, float sheetFps) {
        float fps = clipFps > 0f ? clipFps : sheetFps;
        if (!(fps > 0f)) fps = 8f;
        return (long) (1000f / Math.max(MIN_FPS, Math.min(MAX_FPS, fps)));
    }
}
