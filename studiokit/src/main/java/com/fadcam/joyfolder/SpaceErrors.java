package com.fadcam.joyfolder;

import java.util.Locale;

/**
 * FILE-1, large share-ins: a copy that runs out of room must say so in plain words, not in an operating-system line
 * ("write failed: ENOSPC (No space left on device)"). Pure Java so it is tested off the device.
 */
public final class SpaceErrors {
    private SpaceErrors() {}

    /** True when this failure, or anything it was caused by, is the phone running out of storage. */
    public static boolean isOutOfSpace(Throwable t) {
        for (int depth = 0; t != null && depth < 8; depth++, t = t.getCause()) {
            String m = t.getMessage();
            if (m == null) continue;
            String s = m.toLowerCase(Locale.US);
            if (s.contains("enospc") || s.contains("no space left") || s.contains("not enough space")
                    || s.contains("not enough storage") || s.contains("insufficient storage")
                    || s.contains("disk full") || s.contains("quota exceeded") || s.contains("edquot")) {
                return true;
            }
        }
        return false;
    }

    /** Less than this left is as good as none: the system keeps a little to itself. */
    private static final long GOOD_AS_FULL = 2L * 1024 * 1024;

    /**
     * {@link #isOutOfSpace(Throwable)}, or the phone has no room left whatever the failure said: Android's folder service
     * can end a write that did not fit with words of its own. {@code on}: any file or folder on the phone's storage.
     */
    public static boolean isOutOfSpace(Throwable t, java.io.File on) {
        return isOutOfSpace(t) || on.getTotalSpace() > 0 && on.getUsableSpace() < GOOD_AS_FULL;
    }

    /**
     * A sentence for the person. Out of room says so and that nothing was half-saved; anything else keeps the system's own
     * words (never null).
     */
    public static String plain(Throwable t) {
        if (isOutOfSpace(t)) {
            return "the phone ran out of room, so nothing half-finished was kept. Free some space and share again";
        }
        // A refused read must not show the system's line ("com.fadcam.beta has no access to content://..."): the
        // owner's rule is no technical errors on screen (test Fold, Library paste, 12-09).
        if (isRefusedRead(t)) {
            return "the app it came from didn't let Joy Creator read it. Save it in that app first, then share it again";
        }
        if (isMissing(t)) return "it isn't there any more";
        return ownWords(t);
    }

    /** The failure's own words, unless they are the system's ("read failed: EIO (I/O error)"). */
    private static String ownWords(Throwable t) {
        String m = t == null ? null : t.getMessage();
        if (m == null || m.trim().isEmpty()) return "an unknown problem";
        // the sending app closed its end: "Remote error: ...", "Remote side is dead"
        if (m.contains("Remote side") || m.contains("Remote error")) return "the app it came from stopped part way. Share it again";
        if (m.contains("EFBIG")) return "it is larger than the card your Joy Creator folder is on can hold in one file";
        if (m.matches("(?s).*\\bE[A-Z0-9]{2,} \\(.*")) return "the phone couldn't read or write it just now. Try again";
        return m;
    }

    /** {@link #plain} for work inside the folder (Trash, a tidy-up), where nothing was shared: the same causes, the right advice. */
    public static String plainHere(Throwable t) {
        if (isOutOfSpace(t)) return "the phone ran out of room. Free some space, then try again";
        String m = t == null ? null : t.getMessage();
        if (isRefusedRead(t) || (m != null && m.contains("not reachable"))) return "your Joy Creator folder can't be reached right now";
        if (isMissing(t)) return "it isn't there any more";
        return ownWords(t);
    }

    /** True when the file itself was not found. */
    private static boolean isMissing(Throwable t) {
        for (int depth = 0; t != null && depth < 8; depth++, t = t.getCause()) {
            String m = t.getMessage();
            if (t instanceof java.io.FileNotFoundException && (m == null || !m.contains("EACCES"))) return true;
            if (m != null && (m.contains("ENOENT") || m.contains("No such file"))) return true;
        }
        return false;
    }

    /** True when Android refused to hand over the file (a permission it never granted, or one that has lapsed). */
    public static boolean isRefusedRead(Throwable t) {
        for (int depth = 0; t != null && depth < 8; depth++, t = t.getCause()) {
            if (t instanceof SecurityException) return true;
            String m = t.getMessage();
            if (m == null) continue;
            String s = m.toLowerCase(Locale.US);
            if (s.contains("permission denial") || s.contains("has no access to content:")
                    || s.contains("does not have permission") || s.contains("eacces")) {
                return true;
            }
        }
        return false;
    }
}
