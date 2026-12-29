package cc.joycreator.torch;

import java.util.Locale;

/**
 * The torch while it burns: its pattern, and the time it goes out by itself. It says "on" only of a lamp that took it.
 * Knows nothing of Android; all of it is called from one thread ({@link Lamp}'s).
 */
public final class TorchRun {

    public interface Lamps {
        /** False when the phone would not (a camera has the lamp, or there is none). */
        boolean light(boolean on);
    }

    public interface Later {
        long now();
        void run(long inMs, Runnable what);
        void forget(Runnable what);
    }

    public interface Ear {
        /** It went on or out. */
        void changed();
        void refused();
    }

    private final Lamps lamps;
    private final Later later;
    private final Ear ear;
    private final Runnable step = this::step, end = () -> turn(false);

    private volatile TorchBeat beat = TorchBeat.STEADY;
    private volatile boolean on, lit;
    private long since;
    /** How long it is to burn, 0 for as long as you like; and once it burns, until when. */
    private volatile long burn, until;

    public TorchRun(Lamps lamps, Later later, Ear ear) {
        this.lamps = lamps;
        this.later = later;
        this.ear = ear;
    }

    /** Switched on; between two flashes too. */
    public boolean on() { return on; }

    /** Light comes out of it at this moment. */
    public boolean lit() { return lit; }

    public TorchBeat beat() { return beat; }

    public void turn(boolean want) {
        if (want == on) return;
        if (!want) {
            lamps.light(false);
            putOut();
        } else if (!lamps.light(true)) {
            lamps.light(false);                 // of two lamps one may have
            ear.refused();
        } else {
            on = true;
            begin();
            count();
            ear.changed();
        }
    }

    /** The lamp is dark already: somebody else did that. */
    public void putOut() {
        later.forget(step);
        later.forget(end);
        burn = 0;
        if (!on) return;
        on = lit = false;
        ear.changed();
    }

    public void beat(TorchBeat b) {
        if (b == beat) return;
        beat = b;
        if (!on) return;
        later.forget(step);
        if (lit || lamps.light(true)) begin();
        else lost();
    }

    private void begin() {
        lit = true;
        since = later.now();
        plan(beat.next(0));
    }

    private void plan(long ms) {
        if (ms >= 0) later.run(ms, step);
    }

    private void step() {
        long at = later.now() - since;
        boolean want = beat.litAt(at);
        if (want != lit) {
            if (!lamps.light(want)) {
                lost();
                return;
            }
            lit = want;
        }
        plan(beat.next(at));
    }

    private void lost() {
        putOut();
        ear.refused();
    }

    /** Goes out by itself after this long, counted from now or from when it is lit; 0: never. For one time only. */
    public void offAfter(long ms) {
        later.forget(end);
        burn = Math.max(0, ms);
        if (on) count();
    }

    private void count() {
        if (burn == 0) return;
        until = later.now() + burn;
        later.run(burn, end);
    }

    /** The time picked for it, 0 for none. */
    public long burn() { return burn; }

    /** Until it goes out by itself; 0 when it will not. */
    public long left() {
        return burn == 0 ? 0 : on ? Math.max(0, until - later.now()) : burn;
    }

    /** 1:05:00, 5:00, 0:30: a second that has begun still counts. */
    public static String clock(long ms) {
        long s = (ms + 999) / 1000;
        return s >= 3600 ? String.format(Locale.getDefault(), "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60);
    }
}
