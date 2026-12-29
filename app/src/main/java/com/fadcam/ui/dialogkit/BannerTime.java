package com.fadcam.ui.dialogkit;

/**
 * How long a message stays up (12-25: 173 letters were gone after 3.5 s). Up to {@link #USUAL} letters as ever; a longer one has at
 * least {@link #READ_MS}, and a second more for every {@link #PER_SECOND} letters beyond.
 */
final class BannerTime {

    private BannerTime() { }

    static final int USUAL = 50, PER_SECOND = 15;
    static final long READ_MS = 3500L, MOST_MS = 14_000L;

    /**
     * {@code least}: what it would have whatever its length (its buttons counted), ms. {@code asked}: what the person has set in
     * Android for time to read or to act, or {@code least}; the longest wins, also over {@link #MOST_MS}.
     */
    static long of(long least, int letters, long asked) {
        long read = letters <= USUAL ? 0L : Math.min(MOST_MS, READ_MS + (letters - USUAL) * 1000L / PER_SECOND);
        return Math.max(asked, Math.max(least, read));
    }
}