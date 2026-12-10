package com.fadcam.ui.lobby;

/**
 * Three quick taps on Joybot ask him to show off (BOT5-d, owner's pick B6 of 12-10). Quick: each tap within
 * {@link #GAP_MS} of the one before, all three within {@link #WINDOW_MS}. The third tap fires once; the count then
 * starts again, so a fourth and fifth tap do not fire again. Pure Java.
 */
public final class JoybotTriple {
    public static final long GAP_MS = 450L, WINDOW_MS = 1100L;

    private final long[] at = new long[3];
    private int n;

    /** A tap at {@code t} ms (uptime). True when it is the third quick one. */
    public boolean tap(long t) {
        if (n > 0 && t - at[n - 1] > GAP_MS) n = 0;                  // too slow: this tap starts a new count
        at[n++] = t;
        while (n > 1 && t - at[0] > WINDOW_MS) {                      // the first fell out of the window
            System.arraycopy(at, 1, at, 0, n - 1);
            n--;
        }
        if (n < 3) return false;
        n = 0;
        return true;
    }

    /** Forget the taps so far (he was flung, or fell asleep). */
    public void reset() { n = 0; }
}
