package com.fadcam.ui.library;

import androidx.annotation.Nullable;

/**
 * LIB-x1 "Show in Library": the card the next Library paint scrolls to and briefly lights. One at a time,
 * process-wide; taken by the Library once the card is on screen (or given up after {@link #KEEP_MS}).
 */
public final class LibraryFocus {

    /** How long a request waits for its card (a slow folder read) before it is dropped. */
    static final long KEEP_MS = 15_000L;

    private static String key;
    private static long at;

    private LibraryFocus() { }

    public static synchronized void request(@Nullable String itemKey) {
        key = itemKey;
        at = System.currentTimeMillis();
    }

    /** The waiting key, or null; it stays until {@link #done}. */
    @Nullable
    static synchronized String waiting() {
        if (key != null && System.currentTimeMillis() - at > KEEP_MS) key = null;
        return key;
    }

    static synchronized void done(@Nullable String itemKey) {
        if (itemKey != null && itemKey.equals(key)) key = null;
    }
}
