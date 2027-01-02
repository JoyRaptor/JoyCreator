package com.fadcam.media;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * The one clock of a take (AUD-rec): where in the film a moment of the phone's own time ({@code System.nanoTime}) belongs,
 * the pauses taken out. It remembers every pause, because sound and pictures reach the file later than they happened: a
 * word said just before a pause is still that word when it arrives after it. Any thread.
 */
public final class TakeClock {
    private long start = -1, restingSince = -1;
    private final List<long[]> rests = new ArrayList<>();

    public synchronized void start(long now) {
        start = now;
        restingSince = -1;
        rests.clear();
    }

    /** Begins now, unless it runs already. */
    public synchronized void startIfNew(long now) { if (start < 0) start(now); }

    public synchronized void pause(long now) { if (start >= 0 && restingSince < 0) restingSince = Math.max(now, start); }

    public synchronized void resume(long now) {
        if (restingSince < 0) return;
        rests.add(new long[]{restingSince, Math.max(now, restingSince)});
        restingSince = -1;
    }

    public synchronized boolean paused() { return restingSince >= 0; }

    /** Microseconds into the film; a moment in a pause is where the pause began, one before the take is 0. */
    public synchronized long at(long moment) {
        if (start < 0 || moment <= start) return 0;
        long t = restingSince >= 0 ? Math.min(moment, restingSince) : moment, out = 0;
        for (long[] r : rests) if (t > r[0]) out += Math.min(t, r[1]) - r[0];
        return (t - start - out) / 1000;
    }

    /** The first moment from this one on that is in the film: itself, or the end of the pause it is in; MAX_VALUE = not yet. */
    public synchronized long nextIn(long moment) {
        if (start < 0) return Long.MAX_VALUE;
        if (moment < start) return nextIn(start);
        for (long[] r : rests) if (moment >= r[0] && moment < r[1]) return nextIn(r[1]);
        return restingSince >= 0 && moment >= restingSince ? Long.MAX_VALUE : moment;
    }

    /** When the pause after this moment begins; MAX_VALUE = there is none yet. */
    public synchronized long nextOut(long moment) {
        long out = restingSince >= 0 && restingSince > moment ? restingSince : Long.MAX_VALUE;
        for (long[] r : rests) if (r[0] > moment) out = Math.min(out, r[0]);
        return out;
    }

    /** How long after a pause began this moment is, in milliseconds; 0 = it is in the film. */
    public synchronized long into(long moment) {
        for (long[] r : rests) if (moment >= r[0] && moment < r[1]) return (moment - r[0]) / 1_000_000 + 1;
        return restingSince >= 0 && moment >= restingSince ? (moment - restingSince) / 1_000_000 + 1 : 0;
    }

    /** Not in a pause; what was before the take counts as its beginning. */
    public synchronized boolean in(long moment) { return moment < start || nextIn(moment) == moment; }

    private final AtomicReference<BooleanSupplier> tell = new AtomicReference<>();

    /** Asked when sound is missing in a film of this take, until it says true: the person was told. */
    void onLost(BooleanSupplier t) { tell.set(t); }

    private volatile boolean muted;

    /** The person switched the sound off: what is missing from now on is no loss. */
    public void mute(boolean yes) { muted = yes; }

    boolean muted() { return muted; }

    /** Sound is missing in a film of this take; two films side by side tell it once (CAP-soundhole). */
    void lost() {
        BooleanSupplier t = tell.getAndSet(null);
        if (t != null && !t.getAsBoolean()) tell.compareAndSet(null, t);
    }

    private static final long LATE = 10_000_000_000L, EARLY = 50_000_000L;

    /**
     * When a camera or the screen says a picture was taken, on {@code System.nanoTime}. Some cameras count the time the phone
     * slept, some do not. -1 = neither: a clock of its own.
     *
     * @param nano and {@code elapsed}: the two clocks now
     */
    public static long pictureTime(long said, long nano, long elapsed) {
        long a = nano - said, b = elapsed - said;
        boolean isA = a >= -EARLY && a <= LATE, isB = b >= -EARLY && b <= LATE;
        if (isA && (!isB || Math.abs(a) <= Math.abs(b))) return Math.min(said, nano);
        return isB ? Math.min(said + nano - elapsed, nano) : -1;
    }
}
