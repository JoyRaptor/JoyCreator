package com.fadcam.ui.faditor;

/**
 * A smooth playhead for live performing (W1-P004).
 *
 * <p>Studio's playhead value only moves every 50 ms (the time readout's tick), so anything written against it while
 * performing landed in 50 ms steps: puppet keys alternated 33/66 ms apart and carried a pose from up to 50 ms after
 * their stamp; face samples on a fast screen piled up on one value. This runs the clock on between ticks while the
 * transport rolls, and never moves it backwards, so a take is written at even steps against the picture.</p>
 *
 * <p>It never runs more than {@link #MAX_LEAD_MS} past the last real tick: when playback stalls (buffering, a slow
 * clip load) the clock waits for the picture instead of running away from it. A playhead that moves back further than
 * {@link #JUMP_BACK_MS} (a scrub, a seek, the loop back to the start) is a jump: the clock follows it, and
 * {@link #takeJump()} reports it once so a take can end there.</p>
 *
 * <p>Plain Java: the caller passes the raw playhead, the time now (uptime ms) and whether the transport rolls.</p>
 */
public final class PlayheadClock {
    /** The furthest the clock runs past the last real playhead tick (a little over two ticks). */
    public static final long MAX_LEAD_MS = 120;
    /** A playhead this far behind the clock is a jump back, not tick jitter. */
    public static final long JUMP_BACK_MS = 150;

    private long tickMs = Long.MIN_VALUE;   // the last raw playhead seen
    private long tickAt;                    // when it was first seen
    private long lastOut = Long.MIN_VALUE;  // the last value handed out (never handed out lower while it follows)
    private boolean jumped;

    /**
     * The playhead now.
     *
     * @param rawMs   Studio's playhead value (it changes in steps)
     * @param nowMs   a steady clock in ms (uptime)
     * @param rolling whether the transport is moving
     */
    public long now(long rawMs, long nowMs, boolean rolling) {
        if (rawMs != tickMs) {
            if (lastOut != Long.MIN_VALUE && rawMs < lastOut - JUMP_BACK_MS) {
                jumped = true;
                lastOut = Long.MIN_VALUE;
            }
            tickMs = rawMs;
            tickAt = nowMs;
        }
        if (!rolling) {
            // at rest the playhead is exactly where it was put (a small scrub back while posing must be followed)
            lastOut = tickMs;
            return tickMs;
        }
        long t = tickMs + Math.min(MAX_LEAD_MS, Math.max(0, nowMs - tickAt));
        if (lastOut != Long.MIN_VALUE && t < lastOut) t = lastOut;
        lastOut = t;
        return t;
    }

    /** True once after the playhead jumped back (a scrub, seek or loop); the clock already follows it. */
    public boolean takeJump() {
        boolean j = jumped;
        jumped = false;
        return j;
    }

    /** Forget everything (a new take begins at wherever the playhead is). */
    public void reset() {
        tickMs = Long.MIN_VALUE;
        lastOut = Long.MIN_VALUE;
        jumped = false;
    }
}
