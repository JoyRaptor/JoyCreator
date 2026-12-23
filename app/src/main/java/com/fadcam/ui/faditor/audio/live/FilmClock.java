package com.fadcam.ui.faditor.audio.live;

import java.util.Arrays;

/**
 * Where the film is heard at any moment, from the places it is seen at every 50 ms. A place can be told late but not early, so
 * the furthest on count: of the last few while they agree (a film that steps at a cut is followed at once), of the last second
 * when they do not (an editor that is busy tells them anything up to a tenth of a second late). A jump counts when it is reported twice, and a film that stands still stands still here too.
 * In samples at {@link LaneMixer#RATE}; times in nanoseconds.
 */
public final class FilmClock {
    private static final int KEPT = 20, FEW = 5;
    private static final long AGREE = LaneMixer.RATE * 8L / 1000;
    private static final long JUMP = LaneMixer.RATE * 60L / 1000, STILL = LaneMixer.RATE * 4L / 1000;

    private final long[] offsets = new long[KEPT];
    private int kept;
    private boolean running;
    private long lastNs, lastFrame, startNs, startFrame, odd = Long.MIN_VALUE;
    private int stills;

    private static long frames(long ns) { return Math.round(ns * (LaneMixer.RATE / 1e9)); }

    /** The film is told to play from {@code frame} and is expected to be heard from {@code ns} on. */
    public synchronized void expect(long ns, long frame) {
        kept = 0;
        stills = 0;
        odd = Long.MIN_VALUE;
        running = true;
        startNs = ns;
        startFrame = lastFrame = frame;
        lastNs = ns;
    }

    public synchronized void stop() { running = false; }

    /** The film is at {@code frame} now. @return how late it began after {@link #expect}, once, in ns; else Long.MIN_VALUE */
    public synchronized long seen(long ns, long frame) {
        long began = Long.MIN_VALUE;
        if (!running) { expect(ns, frame); }
        if (kept == 0 && frame - startFrame < STILL && frame >= startFrame) {   // not begun yet
            if (ns > startNs) startNs = ns;
            lastNs = ns;
            lastFrame = frame;
            return began;
        }
        long offset = frame - frames(ns);
        if (kept == 0) began = ns - Math.round((frame - startFrame) * 1e9 / LaneMixer.RATE) - startNs;
        else {
            if (frame - lastFrame < STILL && frame >= lastFrame && ns - lastNs > 20_000_000L) stills++;
            else stills = 0;
            if (Math.abs(offset - middle()) > JUMP) {
                if (odd == Long.MIN_VALUE || Math.abs(offset - odd) > JUMP) { odd = offset; lastNs = ns; lastFrame = frame; return began; }
                kept = 0;   // twice in a row: it is there
            }
        }
        odd = Long.MIN_VALUE;
        if (kept == KEPT) { System.arraycopy(offsets, 1, offsets, 0, KEPT - 1); kept--; }
        offsets[kept++] = offset;
        lastNs = ns;
        lastFrame = frame;
        return began;
    }

    private long middle() {
        long[] o = Arrays.copyOfRange(offsets, Math.max(0, kept - FEW), kept);
        Arrays.sort(o);
        if (o[o.length - 1] - o[0] <= AGREE) return o[Math.max(0, o.length - 2)];
        long most = Long.MIN_VALUE;
        for (int i = 0; i < kept; i++) most = Math.max(most, offsets[i]);
        return most;
    }

    /** The film's frame heard at {@code ns}, or -1 while it is not playing or stands still. */
    public synchronized long at(long ns) {
        if (!running || stills >= 2) return -1;
        if (kept == 0) return ns < startNs ? -1 : startFrame + frames(ns - startNs);
        return Math.max(0, frames(ns) + middle());
    }
}
