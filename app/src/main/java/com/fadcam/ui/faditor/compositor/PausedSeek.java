package com.fadcam.ui.faditor.compositor;

/**
 * STU-8 B-2: when a paused picture-in-picture is asked for the frame under the playhead again.
 *
 * <p>Until 12-15 the rule was "only when the player is more than 40 ms from the wanted time". A frame of 30 fps
 * video is 33 ms, so a one-frame move of the playhead left the picture-in-picture on the old frame, and a slow
 * scrub showed it catching up every second frame (owner 12-13: "the preview is not exact; single frames cannot
 * be found"). The rule now follows the playhead: every move is asked for, however small.</p>
 *
 * <p>What the 40 ms band did do stays: a player that cannot reach the wanted time (the playhead sits past the last
 * frame of its file, so it reports a clamped position) is not asked the same thing on every tick, and a seek that
 * was lost while the clip was still loading is asked again. Plain Java, tested off the phone
 * ({@code tools/jvm-harness/run-pausedseek.sh}).</p>
 */
public final class PausedSeek {
    private PausedSeek() {}

    /** Nothing has been asked of this player since it last played or was given a clip. */
    public static final long NEVER = Long.MIN_VALUE;

    /** With the same time already asked for, a player this far off lost the seek: ask again. */
    public static final long HEAL_MS = 40;

    /**
     * @param posMs       where the player says it is (right after a seek it reports the time asked for)
     * @param wantMs      the time in its file the playhead is on
     * @param lastAskedMs the time last asked of it while paused, or {@link #NEVER}
     * @return true when the player must be asked for {@code wantMs} now
     */
    public static boolean shouldSeek(long posMs, long wantMs, long lastAskedMs) {
        // Just paused: always once. While playing it is sent to the nearest whole frame of the file only, and reports the
        // time asked for all the same, so a pause on that very time left the picture up to seconds early (12-24).
        if (lastAskedMs == NEVER) return true;
        if (posMs == wantMs) return false;                    // it is there, or already on its way there
        if (lastAskedMs != wantMs) return true;               // the playhead moved: follow it
        return Math.abs(posMs - wantMs) > HEAL_MS;            // asked before: only a lost seek is asked again
    }

    /** The rule before 12-15, kept for the test's control. */
    public static boolean shouldSeekOld(long posMs, long wantMs) {
        return Math.abs(posMs - wantMs) > HEAL_MS;
    }
}
