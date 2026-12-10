package com.fadcam.ui.capture.voice;

import java.util.ArrayList;
import java.util.List;

/**
 * Skip silences. A level array (one value per frame of {@code frameMs}) becomes quiet spans:
 * runs of frames below the threshold lasting at least {@link #MIN_SILENCE_MS} (or the given
 * minimum). Playback inside a quiet span jumps to its end.
 */
public final class VoiceSilence {
    /** The shortest pause worth skipping; shorter pauses are part of speech. */
    public static final long MIN_SILENCE_MS = 700;

    private VoiceSilence() {}

    /** Quiet spans as {fromMs, toMs} pairs in order. */
    public static List<long[]> quietSpans(float[] levels, long frameMs, float threshold, long minSilenceMs) {
        List<long[]> out = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= levels.length; i++) {
            boolean quiet = i < levels.length && levels[i] < threshold;
            if (quiet && start < 0) start = i;
            if (!quiet && start >= 0) {
                long from = start * frameMs, to = i * frameMs;
                if (to - from >= minSilenceMs) out.add(new long[]{from, to});
                start = -1;
            }
        }
        return out;
    }

    /** The next playable place at or after {@code posMs}: the end of a quiet span it is in, clamped to length. */
    public static long nextPlayable(long posMs, List<long[]> quiet, long lengthMs) {
        long p = posMs;
        for (long[] q : quiet) if (p >= q[0] && p < q[1]) p = q[1];
        return Math.max(0, Math.min(p, lengthMs));
    }
}
