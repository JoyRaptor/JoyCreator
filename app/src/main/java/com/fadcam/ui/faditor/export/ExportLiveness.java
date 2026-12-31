package com.fadcam.ui.faditor.export;

/**
 * STU-1n (12-09): telling a running export from one whose process died.
 *
 * <p>Export runs in its own process ({@code :export}) and reports by broadcast. When that process
 * dies outright (Kaleidoscope did on the Note 9, 12-09) no "failed" broadcast is ever sent, so the
 * editor kept "Exporting... 33%" up and the Library's pill kept saying Exporting, forever. The
 * watchers now ask, every tick, whether the export is still alive (its process and its
 * notification, see {@link ExportService#isAlive}); this class holds the two decisions, kept free
 * of Android so they are host-tested:</p>
 * <ul>
 *   <li>{@link #goneFor}: only a silence that lasts {@link #GRACE_MS} counts, so the moment between
 *   a tap and the service coming up, or between the last progress and the "done" broadcast, never
 *   reads as a death;</li>
 *   <li>{@link #verdict}: the service's ledger says when an export last started and when the last
 *   one ended (done, failed or cancelled). Started after the last ending and not alive = died.</li>
 * </ul>
 */
public final class ExportLiveness {

    /** How long an export must be gone, unannounced, before it is called dead. */
    public static final long GRACE_MS = 10_000L;

    /** What an export that is not visibly running really is. */
    public enum Verdict {
        /** Still going. */
        RUNNING,
        /** It ended and said so (done, failed or cancelled), or none was ever started. */
        ENDED,
        /** It started, never said it ended, and its process is gone. */
        DIED
    }

    /**
     * @param startedAtMs  when the ledger last saw an export start (0 = never)
     * @param terminalAtMs when the ledger last saw one end, any way (0 = never)
     * @param alive        whether the export process is still working on it
     */
    public static Verdict verdict(long startedAtMs, long terminalAtMs, boolean alive) {
        if (startedAtMs <= 0L || terminalAtMs >= startedAtMs) return Verdict.ENDED;
        return alive ? Verdict.RUNNING : Verdict.DIED;
    }

    /** How long an export asked for may take to get a process at all. No shorter than Android's own limit for coming to the front. */
    public static final long START_GRACE_MS = 30_000L;

    /**
     * The same, for an export that may never have begun: on a very slow device Android ends the export's process while it is
     * still loading, before the service can write that it started. So the asking side writes that it asked.
     *
     * @param askedAtMs    when an export was last asked for (0 = never)
     * @param processThere whether the export's process exists, whatever it is doing: a slow start is not a death
     */
    public static Verdict verdict(long askedAtMs, long startedAtMs, long terminalAtMs, long nowMs, boolean alive, boolean processThere) {
        if (askedAtMs <= Math.max(startedAtMs, terminalAtMs)) return verdict(startedAtMs, terminalAtMs, alive);
        return alive || processThere || nowMs - askedAtMs < START_GRACE_MS ? Verdict.RUNNING : Verdict.DIED;
    }

    private long goneSinceMs = -1L;

    /**
     * Feed one look at the export. True once it has been gone, with every look, for
     * {@link #GRACE_MS}; any look that finds it alive starts the count again.
     */
    public boolean goneFor(boolean alive, long nowMs) {
        if (alive) {
            goneSinceMs = -1L;
            return false;
        }
        if (goneSinceMs < 0L) goneSinceMs = nowMs;
        return nowMs - goneSinceMs >= GRACE_MS;
    }

    /** Forget the count (a new export, or the watch stopped). */
    public void reset() {
        goneSinceMs = -1L;
    }
}
