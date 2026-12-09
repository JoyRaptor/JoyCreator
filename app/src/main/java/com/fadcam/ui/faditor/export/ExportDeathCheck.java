package com.fadcam.ui.faditor.export;

/**
 * STU-1n: decides when a running export has died without saying so. Pure Java, host-tested
 * ({@code run-exportdeath.sh}); {@link ExportDeathWatch} feeds it what it sees on the phone.
 *
 * <p>The export runs in its own {@code :export} process. When that process is killed (a shader
 * that aborts the GPU driver did, 12-09) no error broadcast is ever sent, so every screen kept
 * "Exporting 33%" up forever. Armed by any export broadcast, disarmed by a finished, failed or
 * cancelled one. While armed, each look reports whether the export process is alive and
 * whether its progress notice is still up. Two looks in a row with neither means it died:
 * one miss alone can be the moment between a finish and its broadcast.</p>
 */
public final class ExportDeathCheck {

    /** Looks in a row with no process and no notice before the export counts as dead. */
    public static final int MISSES_TO_CALL_DEAD = 2;

    private boolean armed;
    private int misses;

    /** An export is running (any started or progress broadcast). */
    public synchronized void arm() {
        armed = true;
        misses = 0;
    }

    /** The export ended and said so (finished, failed or cancelled). */
    public synchronized void disarm() {
        armed = false;
        misses = 0;
    }

    public synchronized boolean armed() { return armed; }

    /**
     * One look. True exactly once, when the export is judged dead (the check then disarms, so
     * the death is announced a single time).
     */
    public synchronized boolean look(boolean processAlive, boolean noticeUp) {
        if (!armed) return false;
        if (processAlive || noticeUp) {
            misses = 0;
            return false;
        }
        if (++misses < MISSES_TO_CALL_DEAD) return false;
        disarm();
        return true;
    }
}
