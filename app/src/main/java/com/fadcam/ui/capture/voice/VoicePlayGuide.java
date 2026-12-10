package com.fadcam.ui.capture.voice;

import java.util.List;

/**
 * Where playback should be right now, given A-B repeat and skip silences. The saved view asks
 * this on every tick and seeks only when the answer differs from where it is. Pure.
 */
public final class VoicePlayGuide {
    /** A jump shorter than this is not worth a seek (it would only stutter). */
    public static final long MIN_JUMP_MS = 60;

    private VoicePlayGuide() {}

    /**
     * The place to play at. A-B first; then a quiet span is jumped to its end, except that a jump
     * past B lands back on A, so a loop never escapes through a silence.
     */
    public static long where(long posMs, VoiceAb ab, List<long[]> quiet, boolean skipSilences, long lengthMs) {
        long p = ab.next(Math.max(0, Math.min(posMs, lengthMs)));
        if (skipSilences) {
            long s = VoiceSilence.nextPlayable(p, quiet, lengthMs);
            p = ab.looping() && s >= ab.b ? ab.a : s;
        }
        return p;
    }

    /** True when the player should seek from {@code posMs} to {@code target}. */
    public static boolean shouldSeek(long posMs, long target) {
        return Math.abs(target - posMs) >= MIN_JUMP_MS;
    }
}
