package com.fadcam.ui.library;

import android.os.SystemClock;

/**
 * A double tap opens a thing once. Two quick taps on a card used to start two screens of it: two players sharing one sound, the
 * first left with a black picture, or two new projects from one video (edge hunt 12-22).
 */
public final class OpenOnce {
    private static final long APART_MS = 700;
    private static long last;

    private OpenOnce() {}

    /** False for a tap that lands on the heels of one that opened something. Main thread. */
    public static boolean ok() {
        long now = SystemClock.elapsedRealtime();
        if (last != 0 && now - last < APART_MS) return false;
        last = now;
        return true;
    }
}
