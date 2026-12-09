package com.fadcam.ui.faditor.export;

import androidx.annotation.Nullable;

/**
 * STU-1n (Note 9, 12-09): when is a watched export's {@code :export} process dead?
 *
 * <p>The export runs in its own process and reports only by broadcast. When that process died
 * outright (the GL driver aborted it mid-export), nothing ever said so: the export screen sat at
 * "Exporting... 33%" and the Library's pill stayed up for good. {@link ExportDeathWatch} asks
 * Android every few seconds whether the process still exists; this class decides, from those
 * answers, when to call it dead. Pure Java with no clock of its own, so it is host-tested
 * ({@code run-deadexport.sh}).</p>
 *
 * <p>Rules: only the process's existence counts, never how long it has been quiet, so a slow but
 * alive export (a long encode, a big finalize) is never declared dead. An unknown answer counts as
 * alive. Absences in the first {@link #START_GRACE_MS} after watching begins do not count (the
 * process may not be up yet). Two absences in a row are needed, and the verdict is given once.</p>
 */
public final class DeadExportRule {

    /** How often the watch asks whether the process exists. */
    public static final long CHECK_EVERY_MS = 3000L;
    /** The process may still be starting this long after an export was asked for. */
    public static final long START_GRACE_MS = 20000L;
    /** Absences in a row before the export is called dead. */
    public static final int MISSES_TO_DECLARE = 2;

    private boolean watching;
    private long sinceMs;
    private int misses;

    /** An export is (or is about to be) running. Arming one already watched keeps its start. */
    public void arm(long nowMs) {
        if (watching) return;
        watching = true;
        sinceMs = nowMs;
        misses = 0;
    }

    /** The export ended and said so (done, failed, cancelled): stop watching. */
    public void disarm() {
        watching = false;
        misses = 0;
    }

    public boolean isWatching() {
        return watching;
    }

    /**
     * One look at the process. {@code processAlive} null = Android could not say.
     *
     * @return true exactly once, when the export is to be reported dead (watching then stops).
     */
    public boolean check(long nowMs, @Nullable Boolean processAlive) {
        if (!watching) return false;
        if (processAlive == null || processAlive) {
            misses = 0;
            return false;
        }
        if (nowMs - sinceMs < START_GRACE_MS) return false;
        if (++misses < MISSES_TO_DECLARE) return false;
        disarm();
        return true;
    }
}
