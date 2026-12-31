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
     * @param sure          its length is known, and of the film as it is now
     * @param triedThisSize this file, at this exact size, was already measured this run (whether or not it
     *                      gave an answer): a file FFprobe cannot read is not tried again until it changes
     */
    public static boolean shouldMeasure(boolean isVideo, String uri, boolean sure, long modified, long now,
                                 boolean triedThisSize) {
        if (!isVideo || uri == null || uri.isEmpty() || sure || triedThisSize) return false;
        return now - modified >= STILL_WRITING_MS;
    }

    /** The film itself, not what a list said of it: the list is not renewed while something is being filmed. */
    public interface Film {
        /** Bytes and time of the last change as they are now; -1 when the phone cannot tell. */
        long size();
        long modified();
        /** Its length in milliseconds, -1 when it cannot be read. Slow. */
        long probe();
    }

    /** The film is still changing: measured at a later visit. */
    public static final long NOT_YET = -2L;
    /** The film is no longer as the list has it: the list has to look first. */
    public static final long LIST_BEHIND = -3L;

    /** Measures a film, unless it changed a moment ago, is not the one the list knows, or changes meanwhile. */
    public static long measure(Film f, long listSize, long now) {
        long size = f.size(), modified = f.modified();
        if (modified > 0 && now - modified < STILL_WRITING_MS) return NOT_YET;
        if (size > 0 && listSize > 0 && size != listSize) return LIST_BEHIND;
        long ms = f.probe();
        return f.size() != size || f.modified() != modified ? NOT_YET : ms;
    }

    private static final String OF = "length of ";

    /** What a saved length was measured of. Kept beside it: a length without it, or of another state, is measured again. */
    public static String of(long size, long modified) { return OF + size + ' ' + modified; }

    /** The saved length belongs to the film as it is now. */
    public static boolean sure(long ms, String of, long size, long modified) {
        return ms > 0 && of(size, modified).equals(of);
    }

    /**
     * The saved length a card may show, or -1. One saved before {@link #of} was kept is shown until it has been measured
     * again; one of an earlier state of the film is not.
     */
    public static long shown(long ms, String of, long size, long modified) {
        if (ms <= 0) return -1L;
        return of == null || !of.startsWith(OF) || sure(ms, of, size, modified) ? ms : -1L;
    }

    /**
     * Whether FFprobe can run on a phone or computer with these processors, the one it is built for first. The app brings FFmpeg
     * for ARM only. An x86 tablet or a Chromebook loads it through a translator, and it ended the app there (12-31): it is not asked.
     */
    public static boolean ffprobeRuns(String[] abis) {
        return abis != null && abis.length > 0 && abis[0] != null && abis[0].startsWith("arm");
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
