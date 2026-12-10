package com.fadcam.ui.capture.voice;

import java.util.Locale;

/**
 * The big clock while recording: time recorded since the person pressed record, not counting
 * pauses. A pause ends a part (its length is added here); resuming starts a new part, whose live
 * length is passed in. Stop leaves the total on show until the next session begins. Pure.
 */
public final class VoiceElapsed {
    private long doneMs;

    /** A new session: the first record press after Stop. */
    public void begin() { doneMs = 0; }

    /** A part ended (pause or stop) and kept {@code partMs} of sound. */
    public void partEnded(long partMs) { doneMs += Math.max(0, partMs); }

    /** Recorded so far this session, with the part still recording. */
    public long elapsed(long livePartMs) { return doneMs + Math.max(0, livePartMs); }

    /** The big clock: "m:ss.cc" (hundredths) under an hour, "h:mm:ss.cc" from an hour. */
    public static String bigClock(long ms) {
        long safe = Math.max(0, ms);
        return VoiceRules.clock(safe) + String.format(Locale.ROOT, ".%02d", (safe % 1000) / 10);
    }
}
