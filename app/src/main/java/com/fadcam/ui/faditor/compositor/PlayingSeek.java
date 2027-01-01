package com.fadcam.ui.faditor.compositor;

import com.fadcam.ui.faditor.model.SpeedSpan;

/**
 * STU-pipwaits: how a PLAYING picture-in-picture keeps to the playhead.
 *
 * <p>It used to be sent to the playhead's place on every tick on which it did not play yet. Each sending starts the loading
 * afresh, so a small film the playhead came to was sent up to 30 times and came seconds late, or never. Now it plays from the
 * moment it has loaded, from where it is, and runs a little faster until it is level. Nothing is loaded anew for that, so there is
 * no gap in picture or sound. (One exact jump after the loading was tried: on a slow machine it cost up to five times what the
 * loading had, and a short small film was over before it played.)</p>
 *
 * <p>It is sent to another place only when the playhead was moved, when it is seconds late, or far ahead. A little ahead it runs
 * slower; more than that it waits on its picture, silent, as when the film under it stands still. The film itself never waits.</p>
 *
 * <p>Late and ahead are in ms of the film, whatever the small film's own speed. One for each player. Plain Java, tested off the
 * phone ({@code tools/jvm-harness/run-playingseek.sh}).</p>
 */
public final class PlayingSeek {
    /** Leave it where it is. */
    public static final long STAY = Long.MIN_VALUE;
    /** It is level: one picture of 30 a second. It begins to catch up only at {@code stepMs}, so it never goes to and fro. */
    static final long NEAR_MS = 33;
    /** Later than FAST_ON it runs at its fastest, until FAST_OFF. */
    static final long FAST_ON_MS = 300, FAST_OFF_MS = 200;
    /** Further ahead it waits; further than LONGEST_WAIT it is sent back. */
    static final long WAIT_MS = 400;
    /** The playhead has stood for this long: the film under it hangs, and nothing plays on beyond it. */
    static final long STANDS_MS = 250;
    public static final long LONGEST_WAIT_MS = 1500;
    /** Later than this, catching up would take too long: it is sent on. */
    static final long JUMP_MS = 3000;
    /** The playhead went back by more than this, or on by this much more than the time since it last went on: it was moved. */
    static final long BACK_MS = 100, ON_MS = 300;
    /** From one sending on to the next, at first and at the most. */
    static final long REST_MS = 2000, LONGEST_REST_MS = 16_000;
    static final float SLOWER = 0.8f, FASTER = 1.25f, FASTEST = 1.5f;
    /** No small film is run faster than this to catch up, nor slower than that to be caught up with: its own speed counts in it. */
    static final float MOST = 4f, LEAST = 0.1f;

    private static final long NEVER = Long.MIN_VALUE;

    private final long stepMs;
    private long lastAt = NEVER, lastWant, wentAt, sentAt, took, nextAt, rest;
    private boolean sending, waits, refused;
    private float pace = 1, asked;

    /** @param stepMs as far off as it may be while it plays */
    public PlayingSeek(long stepMs) { this.stepMs = stepMs; }

    /** The film stands still: its own speed, and the next tick begins anew. */
    public void rest() {
        lastAt = NEVER;
        sending = false;
        waits = false;
        pace = 1;
        asked = 0;
    }

    /** Whether it is to play now, or to wait for the playhead. */
    public boolean plays() { return !waits; }

    /**
     * The speed its player is to have now.
     *
     * @param own the small film's own speed
     * @param has the speed its player says it has. Another one than was asked for: the phone cannot, and it keeps its own from then on.
     */
    public float speed(float own, float has) {
        if (asked != 0 && has != asked && pace != 1) refused = true;
        asked = refused || pace == 1 ? own : pace > 1 ? Math.max(own, Math.min(own * pace, MOST)) : Math.min(own, Math.max(own * pace, LEAST));
        return asked;
    }

    /**
     * One tick while the film plays.
     *
     * @param now     a clock that runs on, in ms
     * @param want    the place in its file the playhead is on
     * @param pos     where its player says it is (right after a sending: where it was sent)
     * @param loading its player has nothing to play yet
     * @param ended   its player has come to the end of the file
     * @param end     where the small film ends in its file
     * @param speed   its own speed
     * @return where to send it now, or {@link #STAY}
     */
    public long tick(long now, long want, long pos, boolean loading, boolean ended, long end, float speed) {
        boolean begins = lastAt == NEVER;
        long step = want - lastWant, gone = begins ? 0 : SpeedSpan.mediaRound(speed, now - wentAt);     // at a seam it stands, then leaps
        lastAt = now;
        if (begins || step != 0) wentAt = now;
        lastWant = want;
        long late = SpeedSpan.editorRound(speed, want - pos);
        if (begins || step < -BACK_MS || step > gone + ON_MS) {
            nextAt = NEVER;
            rest = REST_MS;
            waits = false;
            pace = 1;
            if (!ended && Math.abs(late) <= stepMs) {      // it is there, or loading just that
                if (loading && !sending) sent(now);
                return STAY;
            }
            sent(now);
            return want;
        }
        if (loading || ended) {
            pace = 1;
            return STAY;
        }
        if (sending) {
            sending = false;
            took = now - sentAt;
        }
        if (late < -LONGEST_WAIT_MS) {
            waits = false;
            pace = 1;
            sent(now);
            return want;
        }
        waits = late < -(waits || now - wentAt >= STANDS_MS ? NEAR_MS : WAIT_MS);
        pace = waits ? 1 : paceFor(late);
        if (late <= JUMP_MS || now < nextAt) return STAY;
        if (end - want <= SpeedSpan.mediaRound(speed, 2 * took)) return STAY;      // it would be over, or nearly: better late
        nextAt = now + took + rest;
        rest = Math.min(rest * 2, LONGEST_REST_MS);
        pace = 1;
        sent(now);
        return want;
    }

    private float paceFor(long late) {
        if (pace > 1 ? late <= NEAR_MS : pace < 1 && late >= -NEAR_MS) return 1;
        if (pace == 1 && Math.abs(late) <= stepMs) return 1;
        if (late < 0) return SLOWER;
        return late > (pace == FASTEST ? FAST_OFF_MS : FAST_ON_MS) ? FASTEST : FASTER;
    }

    private void sent(long now) {
        sentAt = now;
        sending = true;
    }
}
