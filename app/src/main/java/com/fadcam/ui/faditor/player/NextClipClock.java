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
    /** This long after it began to play a player's own word for its place is right. */
    public static final long SETTLED_MS = 1200L;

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

    /**
     * How long it took from "play" until the clip was heard, wall ms: what it has played is missing that much. Only right
     * {@link #SETTLED_MS} after the start: at first a player does not know how long its sound is on the way, and says it is
     * 70 ms further than it is (Note 9, 12-25: each clip was heard 100 to 143 ms late, and the film fell behind by as much).
     */
    public static long took(long sinceMs, long playedMs, float speed) {
        return sinceMs - SpeedSpan.editorRound(speed, playedMs);
    }

    /** The lead for the next time: what it took, the first time; then half way to it. A start that hung teaches nothing. */
    public static long learn(long lead, long took, boolean first) {
        if (took < 0L || took > LONGEST_LEAD_MS) return lead;
        return first ? took : Math.round((lead + took) / 2.0);
    }
}
