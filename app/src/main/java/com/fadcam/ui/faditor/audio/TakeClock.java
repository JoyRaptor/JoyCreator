package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.util.Arrays;

/**
 * Where a voice take belongs on the timeline. The film needs a moment to start after the microphone does (or the other way
 * round), so the first word would lie that much late against the picture: this listens to both clocks as the film gets going
 * and says how far apart they are. Plain Java: {@code VoiceTakeTest} on the PC.
 */
public final class TakeClock {
    /** The film has settled by then; before it, its clock still jumps. A slow phone can take seconds to start from the middle. */
    private static final long SETTLED_MS = 400, MOST_MS = 8000;

    private final long startMs;
    private final long[] apart = new long[15];
    private int n;

    public TakeClock(long startMs) { this.startMs = startMs; }

    /** While it records: how much voice there is, and where the film is. True once it knows enough. */
    public boolean heard(long voiceMs, long filmMs) {
        long went = filmMs - startMs, d = voiceMs - went;
        if (n < apart.length && went >= SETTLED_MS && Math.abs(d) <= MOST_MS) apart[n++] = d;
        return n == apart.length;
    }

    /** How much later than the voice the film began; 0 when it never moved. */
    public long apartMs() {
        if (n == 0) return 0;
        long[] s = Arrays.copyOf(apart, n);
        Arrays.sort(s);
        return s[n / 2];
    }

    public long startMs() { return startMs; }

    /**
     * Where a take goes so that it is in step: {its place on the timeline, how much of its start is trimmed}. What came
     * before the film moved is trimmed as long as nobody spoke in it, so the take begins where the playhead stood. A word
     * said that early is never cut: the take then begins a little before that, or, at the very front, with the film.
     */
    public static long[] place(File wav, int rate, long startMs, long apartMs) {
        if (apartMs <= 0) return new long[]{startMs - apartMs, 0};
        long in = Math.min(Math.max(0, VoiceWav.ms(wav, rate) - 1), VoiceWav.quietMs(wav, rate, apartMs));
        return new long[]{Math.max(0, startMs - (apartMs - in)), in};
    }
}
