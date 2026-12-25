package com.fadcam.ui.faditor.player;

import com.fadcam.ui.faditor.model.SpeedSpan;

/**
 * When the clip after the one playing has to start so that it takes over in step (AUD-live2). A film with a transition
 * plays clip by clip; the next clip's player ({@link NextClipPlayer}) runs silently under the blend and becomes the
 * film at its end. Before, the clip was loaded at that moment, and the film stood still while it was: 0.4 s each time.
 *
 * <p>"Place" is a clip's own film time from its in-point; waits and differences are wall time. Pure
 * ({@code tools/jvm-harness/run-nextclip.sh}).</p>
 */
public final class NextClipClock {
    /** How long before its turn the next clip is made ready. */
    public static final long WARM_MS = 3000L;
    /** It may be this much behind the film when it takes over: that much is seen again. */
    private static final long BEHIND_MS = 250L;
    /**
     * And this much ahead. It runs on its own clock, so when it is ahead it is the film that stood for a moment (a busy phone):
     * going on from the next clip's place makes that good, where loading it anew would cost as much again.
     */
    private static final long AHEAD_MS = 1000L;
    /** Under a blend that lasts, this far off is put right once more. */
    private static final long PUT_RIGHT_MS = 90L;
    private static final long LONGEST_LEAD_MS = 400L;

    private NextClipClock() { }

    /** Is it time to make the next clip ready? */
    public static boolean near(long place, long opensAt, float speed) {
        return opensAt != Long.MAX_VALUE && opensAt - place <= SpeedSpan.mediaRound(speed, WARM_MS);
    }

    /** Wall ms until the next clip is told to play: {@code lead} early, the time a player takes to get going. */
    public static long startsIn(long place, long opensAt, float speed, long lead) {
        return leftMs(place, opensAt, speed) - lead;
    }

    /** Wall ms from {@code place} to {@code until} in the playing clip. */
    public static long leftMs(long place, long until, float speed) {
        return SpeedSpan.editorRound(speed, until - place);
    }

    /** Where the next clip should be while the playing one is at {@code place}; below 0 before its turn. */
    public static long due(long place, long opensAt, float speed, float nextSpeed) {
        return SpeedSpan.mediaRound(nextSpeed, leftMs(opensAt, place, speed));
    }

    /** How far ahead (behind: below 0) of where it should be the next clip is, in wall ms. */
    public static long off(long nextPlace, long due, float nextSpeed) {
        return SpeedSpan.editorRound(nextSpeed, nextPlace - due);
    }

    public static boolean fits(long off) { return off >= -BEHIND_MS && off <= AHEAD_MS; }

    /** Worth a jump under the blend: far enough off, with time to settle before it takes over. */
    public static boolean putRight(long off, long leftMs) { return Math.abs(off) > PUT_RIGHT_MS && leftMs >= 500L; }

    /** The lead for the next time: half way to what would have been right. */
    public static long learn(long lead, long off) {
        return Math.max(0L, Math.min(LONGEST_LEAD_MS, lead - Math.round(off / 2.0)));
    }
}
