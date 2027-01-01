package com.fadcam.media;

/**
 * How much of a take's sound is not in its film (CAP-screensound), for the one sentence after Stop. Silence that was heard or
 * wanted is not missing: a quiet room, a muted stretch, a microphone that gives nothing (that has words of its own), a pause, and
 * the moment before the microphone came on. Any thread.
 */
public final class SoundTally {
    public static final int NOTHING = 0, SECONDS = 1, MINUTES = 2, ALMOST_ALL = 3;
    private static final long WORTH_SAYING_US = 500_000;

    private long there, missing, owed;

    synchronized void there(long us) { there += Math.max(0, us); }

    synchronized void missing(long us) { missing += Math.max(0, us); }

    /** Lost just now: the hole that the next sound leaves before it will count it; if no more comes it counts as it is. 0 = it was counted. */
    synchronized void owed(long us) { owed = us == 0 ? 0 : owed + Math.max(0, us); }

    public synchronized long missingMs() { return (missing + owed) / 1000; }

    /** What is to be said: one of the four. */
    public synchronized int what() {
        long gone = missing + owed;
        if (gone <= WORTH_SAYING_US) return NOTHING;
        if (gone > there) return ALMOST_ALL;
        return seconds(gone) < 60 ? SECONDS : MINUTES;
    }

    /** How many of them. */
    public synchronized int number() {
        long gone = missing + owed;
        return (int) Math.max(1, what() == MINUTES ? Math.round(gone / 60e6) : seconds(gone));
    }

    private static long seconds(long us) { return Math.round(us / 1e6); }
}
