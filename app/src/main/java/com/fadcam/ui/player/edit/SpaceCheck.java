package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * Before a real file is written (Export, Share, Save as new: PTK-r, owner 12-18): never leave the phone with less
 * than about 2 GB free. The answer is plain words with the file's size, or null to go ahead. Pure.
 */
public final class SpaceCheck {

    /** What an export must leave free. */
    public static final long RESERVE = 2L << 30;

    /** While an edit is made in the app's cache: with less than this free it stops, before the phone itself runs into trouble. */
    public static final long FLOOR = 200L << 20;
    public static final String FULL = "The phone is full, so I stopped and changed nothing. "
            + "Clear the edit cache or some old videos, then try again.";

    private SpaceCheck() {}

    /** Below zero = could not be read: never stop on a guess. */
    public static boolean tooFull(long freeBytes) { return freeBytes >= 0 && freeBytes < FLOOR; }

    /** True for what Android and FFmpeg say when a write found no room. */
    public static boolean outOfSpace(String message) {
        return message != null && (message.contains("No space left") || message.contains("ENOSPC"));
    }

    /**
     * Null when writing {@code estimate} bytes leaves at least {@link #RESERVE} free; else why not. A free space
     * below zero means it could not be read: never block on a guess.
     */
    public static String refusal(long freeBytes, long estimateBytes) {
        if (freeBytes < 0) return null;
        if (freeBytes - Math.max(0, estimateBytes) >= RESERVE) return null;
        return "That would be about " + size(estimateBytes) + ", and the phone has only " + size(freeBytes)
                + " free. I keep 2 GB free so the phone keeps working: clear the edit cache or some old videos, "
                + "then try again.";
    }

    /** "1.5 GB", "300 MB" (whole megabytes, at least 1). */
    public static String size(long bytes) {
        double mb = bytes / (double) (1L << 20);
        if (mb >= 1024) return String.format(Locale.ROOT, "%.1f GB", mb / 1024);
        return Math.max(1, Math.round(mb)) + " MB";
    }
}
