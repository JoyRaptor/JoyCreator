package com.fadcam.ui.faditor.player;

/**
 * STU-8d (B-1, the buffering blip): the picture's player stops for a moment while it still means to play (a stall: it is
 * waiting for frames, most often on a sped-up clip). The sound lanes wait with it and go on from where they stopped.
 *
 * <p>Before, every stall was taken for a pause: all sound lanes were paused and parked, and when the picture played again
 * every lane was seeked hard to the playhead and started, which is heard as a skip each time (the owner's "the sound clip
 * skips when the main clip is 1.5x", 12-12). The drift lock that runs on every tick still pulls a lane back in line, and
 * re-seeks one that stays far out.</p>
 *
 * <p>Pure: no Android types, so the rules run on the JVM ({@code tools/jvm-harness/SoundStallTest}).</p>
 */
public final class SoundStall {
    private SoundStall() { }

    /**
     * How far the playhead may have moved between the stall and the restart for the lanes to go on in place. A stall
     * holds the playhead (the tick stops with the player), and the next clip loading at a seam moves it by at most a
     * tick; a larger move is a jump (a seek, a loop wrap) and the lanes are seeked to it as before. It is the drift
     * lock's own trim range (AudioLayerSync.TRIM_MS): anything closer is pulled back without a seek.
     */
    public static final long JUMP_MS = 120L;

    /**
     * The picture stopped playing. True when it is a stall: the player still means to play and has not reached the end.
     * A pause (the user's, a sheet's, the end of the film) is not.
     */
    public static boolean isStall(boolean stillMeansToPlay, boolean ended) {
        return stillMeansToPlay && !ended;
    }

    /**
     * The picture plays again. True when the sound lanes go on where they stopped: the stop was a stall and the playhead
     * has not jumped since.
     */
    public static boolean resumeInPlace(boolean wasStall, long playheadAtStallMs, long playheadNowMs) {
        return wasStall && Math.abs(playheadNowMs - playheadAtStallMs) <= JUMP_MS;
    }

    /** What a sound lane does when the picture plays again after a stall it has not jumped away from. */
    public enum Lane { GO_ON, SEEK_AND_START, STOP, LEAVE }

    /**
     * One lane, as the picture goes on in place after a stall.
     *
     * @param heldByStall the stall paused this lane (it was sounding)
     * @param inRange     the playhead is inside the lane's place on the timeline
     * @param sounding    the lane is sounding now
     */
    public static Lane lane(boolean heldByStall, boolean inRange, boolean sounding) {
        if (!inRange) return sounding ? Lane.STOP : Lane.LEAVE;
        if (sounding) return Lane.LEAVE;
        return heldByStall ? Lane.GO_ON : Lane.SEEK_AND_START;   // a lane the stall did not hold has no place to go on from
    }

    /** The rule before the fix, kept for the test's control: every stop was a pause. */
    public static boolean oldIsStall(boolean stillMeansToPlay, boolean ended) {
        return false;
    }

    /** The rule before the fix, kept for the test's control: every restart seeked every lane. */
    public static boolean oldResumeInPlace(boolean wasStall, long playheadAtStallMs, long playheadNowMs) {
        return false;
    }
}
