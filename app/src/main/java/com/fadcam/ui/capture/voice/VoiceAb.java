package com.fadcam.ui.capture.voice;

/**
 * A-B repeat as three presses: the first sets A, the second sets B and starts the loop, the third
 * clears it. A B closer to A than {@link #MIN_LOOP_MS} is not taken (the press is ignored, so a
 * double tap never makes a loop too short to hear). Immutable; pure.
 */
public final class VoiceAb {
    public static final long MIN_LOOP_MS = 500;
    public static final VoiceAb OFF = new VoiceAb(-1, -1);

    /** -1 when not set. */
    public final long a, b;

    private VoiceAb(long a, long b) {
        this.a = a;
        this.b = b;
    }

    public boolean hasA() { return a >= 0; }

    public boolean looping() { return a >= 0 && b >= 0; }

    /** The next state after a press at {@code posMs}. */
    public VoiceAb press(long posMs) {
        long p = Math.max(0, posMs);
        if (!hasA()) return new VoiceAb(p, -1);
        if (!looping()) return Math.abs(p - a) < MIN_LOOP_MS ? this : new VoiceAb(Math.min(a, p), Math.max(a, p));
        return OFF;
    }

    /** Where to play from: inside the loop carries on, outside (or at B) goes back to A. */
    public long next(long posMs) {
        return looping() ? VoiceRules.abNext(a, b, posMs) : posMs;
    }

    @Override public boolean equals(Object o) {
        return o instanceof VoiceAb && ((VoiceAb) o).a == a && ((VoiceAb) o).b == b;
    }

    @Override public int hashCode() { return Long.hashCode(a) * 31 + Long.hashCode(b); }
}
