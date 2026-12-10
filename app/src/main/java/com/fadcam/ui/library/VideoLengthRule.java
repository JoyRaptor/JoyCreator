package com.fadcam.ui.library;

/**
 * When a video card's running time may be measured, and how FFprobe's answer is read (REB-REC 12-10).
 * Pure, no Android, so the Library tests check it on a plain JVM; {@link VideoLengths} does the measuring.
 */
public final class VideoLengthRule {

    /**
     * A file changed this recently may still be recording: measuring it would file a part-length that the
     * old Records list then shows too (both read the same saved length). It is measured on a later visit.
     */
    public static final long STILL_WRITING_MS = 30_000L;

    private VideoLengthRule() {}

    /**
     * @param triedThisSize this file, at this exact size, was already measured this run (whether or not it
     *                      gave an answer): a file FFprobe cannot read is not tried again until it changes
     */
    public static boolean shouldMeasure(boolean isVideo, String uri, long durationMs, long modified, long now,
                                 boolean triedThisSize) {
        if (!isVideo || uri == null || uri.isEmpty() || durationMs > 0 || triedThisSize) return false;
        return now - modified >= STILL_WRITING_MS;
    }

    /** FFprobe's duration ("12.480000", seconds) in milliseconds; -1 when missing, unreadable or not positive. */
    public static long millis(String seconds) {
        if (seconds == null) return -1L;
        try {
            double s = Double.parseDouble(seconds.trim());
            if (Double.isNaN(s) || Double.isInfinite(s) || s <= 0) return -1L;
            return Math.round(s * 1000.0);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
