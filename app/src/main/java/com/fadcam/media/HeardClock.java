package com.fadcam.media;

/**
 * When a block of samples was heard, not when it was read (AUD-rec): a recorder reads its microphone up to a second late.
 * Android says which sample arrived when; where it does not (some outside microphones), or says nonsense, the arrival of the
 * blocks tells it: none can come before it was heard, so the quickest one is the truest. The answer runs on evenly and never
 * backwards. One thread.
 */
public final class HeardClock {
    private static final long JUMP = 25_000_000L, STALE = 2_500_000_000L, FRESH = 250_000_000L, LATENCY = 40_000_000L;

    private final int rate;
    /** Samples read since the microphone was last started. */
    private long since;
    /**
     * What Android's count has that ours has not: nothing for a microphone just opened. One that was stopped and started goes on
     * counting, with the samples it threw away when it stopped; then it is found again by how far behind the count a reader
     * who has emptied the microphone always is ({@link #behind}, learned while the count was sure).
     */
    private double extra, behind = Double.NaN, least = Double.MAX_VALUE;
    private boolean sure = true;
    /** When sample 0 (of {@link #since}) was heard; {@link #known} = there is one. */
    private double zero;
    private boolean known, told;
    /** Where the last block ended, and the earliest the next one may begin. */
    private long end = Long.MIN_VALUE, floor = Long.MIN_VALUE;

    public HeardClock(int rate) { this.rate = rate; }

    /** The microphone was stopped, or rested so long that samples were lost. */
    public void restarted() {
        since = 0;
        known = false;
        told = false;
        unsure();
    }

    /** Another microphone. */
    public void reopened() {
        restarted();
        sure = true;
        extra = 0;
    }

    private void unsure() {
        sure = false;
        least = Double.MAX_VALUE;
    }

    private double nanos(double frames) { return frames * 1e9 / rate; }

    /**
     * @param n       samples just read (of each channel)
     * @param now     {@code System.nanoTime} after reading them
     * @param fresh   nothing was waiting behind them: they were heard only just now
     * @param position and {@code when}: the sample Android put a time to, and that time; when 0 or less = it did not
     * @return when the first of them was heard
     */
    public long heard(int n, long now, boolean fresh, long position, long when) {
        long last = since + n;
        double said = Double.NaN;       // when the last of them was heard
        if (when > 0 && when <= now + 5_000_000L && when >= now - STALE) {
            double ahead = position + (now - when) * (rate / 1e9) - last;
            if (sure && fresh && ahead * 1e9 / rate > FRESH) unsure();      // it threw samples away: nobody read for too long
            if (sure) {
                if (fresh && !(ahead >= behind)) behind = ahead;
            } else if (fresh) {
                least = Math.min(least, ahead);
                extra = least - (Double.isNaN(behind) ? rate / 50.0 : behind);
            }
            if (sure || least < Double.MAX_VALUE) {
                double z = when + nanos(last + extra - position);
                if (z <= now + 5e6 && z >= now - STALE) said = z;
            }
        }
        if (!Double.isNaN(said)) {
            double z = said - nanos(last);
            if (!known || !told || Math.abs(z - zero) > JUMP) zero = z; else zero += (z - zero) * 0.05;
            known = told = true;
        } else {
            if (!known) zero = now - LATENCY - nanos(last);
            else if (fresh && zero + nanos(last) < now - FRESH) zero = now - LATENCY - nanos(last);   // samples were lost
            else if (zero + nanos(last) > now) zero = now - nanos(last);
            known = true;
        }
        long first = Math.round(zero + nanos(since));
        first = Math.max(first, floor);
        since = last;
        ends(first, n);
        return first;
    }

    /** After a correction backwards the time goes on at half its pace until it is right again: never back, never stuck late. */
    private void ends(long first, int n) {
        end = first + Math.round(nanos(n));
        floor = first + Math.round(nanos(n) / 2);
    }

    /** Silence put in for a microphone that gives nothing: it goes on from the last sound. @return when it begins */
    public long silence(int n, long now) {
        long length = Math.round(nanos(n));
        long first = Math.max(floor, end == Long.MIN_VALUE || end < now - STALE ? now - length : end);
        ends(first, n);
        known = false;
        told = false;
        since = 0;
        unsure();
        return first;
    }
}
