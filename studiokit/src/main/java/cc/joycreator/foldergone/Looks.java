package cc.joycreator.foldergone;

/**
 * When to look for what is gone from the folder: soon after the app comes to the front, whatever screen it opens on, and again when
 * the last look asked for it; never while the app is behind. A look the lobby made counts as well. All times are of a clock nobody
 * can set.
 */
public final class Looks {

    /** The app is given this long to open its screen first. */
    public static final long AFTER_MS = 5_000;
    /** Coming to the front again this soon after a look is no reason for another. */
    public static final long APART_MS = 60_000;

    private boolean front, looked;
    private long last;
    /** When the next look is due; -1: none is. */
    private long due = -1;

    /** The app has come to the front. In so many milliseconds {@link #isDue} is worth asking. */
    public synchronized long front(long now) {
        front = true;
        due = looked ? Math.max(now + AFTER_MS, last + APART_MS) : now + AFTER_MS;
        return due - now;
    }

    /** The app has gone behind: nothing is looked at until it is back. */
    public synchronized void behind() {
        front = false;
        due = -1;
    }

    /** Is it time? Once only: the look it says yes to reports with {@link #looked}. */
    public synchronized boolean isDue(long now) {
        if (!front || due < 0 || now < due) return false;
        due = -1;
        return true;
    }

    /**
     * A look is over.
     *
     * @param again what it asked for ({@link GonePass.Outcome#again}); -1: nothing
     * @return the next one is due in so many milliseconds; -1: none is
     */
    public synchronized long looked(long again, long now) {
        looked = true;
        last = now;
        due = front && again >= 0 ? now + again + 1_000 : -1;
        return due < 0 ? -1 : due - now;
    }
}
