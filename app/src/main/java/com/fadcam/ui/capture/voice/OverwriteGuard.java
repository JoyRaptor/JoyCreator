package com.fadcam.ui.capture.voice;

/**
 * Decides whether "record" appends or overwrites. Overwriting is only allowed when it was armed
 * on purpose: {@link #arm} (the person chose "record from this bookmark") or {@link #armAt} ("record
 * from here" on the play line) and then {@link #confirm}
 * (they said yes on the warning sheet) within {@link #WINDOW_MS}. A plain record press always
 * appends. Any other action, or the window running out, disarms. The screen owns the sheet; this
 * class only answers append or overwrite.
 */
public final class OverwriteGuard {
    /** How long an armed overwrite waits for its confirmation. */
    public static final long WINDOW_MS = 10_000;

    /** What a record press means. */
    public static final class Decision {
        public static final Decision APPEND = new Decision(false, -1, -1);
        public final boolean overwrite;
        /** The bookmark to record from; -1 when appending or recording from a place on the play line. */
        public final long bookmarkId;
        /** The place in the take to record from when no bookmark was chosen; -1 otherwise. */
        public final long atMs;

        private Decision(boolean overwrite, long bookmarkId, long atMs) {
            this.overwrite = overwrite;
            this.bookmarkId = bookmarkId;
            this.atMs = atMs;
        }
    }

    private long armedId = -1;
    /** Set instead of {@link #armedId} when armed from a place on the play line. */
    private long armedTakeMs = -1;
    private long armedAtMs;

    /** The person asked to record from this bookmark; the warning sheet shows now. */
    public void arm(long bookmarkId, long nowMs) {
        armedId = bookmarkId;
        armedTakeMs = -1;
        armedAtMs = nowMs;
    }

    /** The person asked to record from this place on the play line (no bookmark); the warning shows now. */
    public void armAt(long takeMs, long nowMs) {
        armedId = -1;
        armedTakeMs = Math.max(0, takeMs);
        armedAtMs = nowMs;
    }

    /** True while an arm is waiting and still inside the window. */
    public boolean isArmed(long nowMs) {
        if (armedId < 0 && armedTakeMs < 0) return false;
        if (nowMs - armedAtMs > WINDOW_MS || nowMs < armedAtMs) { disarm(); return false; }
        return true;
    }

    /** The bookmark armed, or -1. */
    public long armedBookmark(long nowMs) { return isArmed(nowMs) ? armedId : -1; }

    /** Yes on the warning sheet: overwrite if armed in time, else append. Always disarms. */
    public Decision confirm(long nowMs) {
        Decision d = isArmed(nowMs) ? new Decision(true, armedId, armedId >= 0 ? -1 : armedTakeMs) : Decision.APPEND;
        disarm();
        return d;
    }

    /** A plain record press: always append, and it disarms. */
    public Decision recordPress(long nowMs) {
        disarm();
        return Decision.APPEND;
    }

    /** Any other action (play, seek, bookmark, cancel, leaving the screen) disarms. */
    public void otherAction() { disarm(); }

    public void disarm() { armedId = -1; armedTakeMs = -1; }
}
