package com.fadcam.ui.faditor.audio;

import java.util.Arrays;

/**
 * Where a voice take belongs on the timeline. The film needs a moment to start after the microphone does (or the other way
 * round), so the first word would lie that much late against the picture: this listens to both clocks as the film gets going
 * and says how far apart they are. Plain Java: {@code VoiceTakeTest} on the PC.
 */
public final class TakeClock {
    /** The film has settled by then; before it, its clock still jumps. */
    private static final long SETTLED_MS = 400, MOST_MS = 3000;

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

    /** Where the take begins on the timeline. */
    public long offsetMs() { return Math.max(0, startMs - apartMs()); }

    /** At the very front of the film there is no earlier place: that much of the take's start lies before it (kept, trimmed). */
    public long inMs() { return Math.max(0, apartMs() - startMs); }
}
