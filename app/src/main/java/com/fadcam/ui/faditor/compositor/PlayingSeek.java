package com.fadcam.ui.faditor.compositor;

import com.fadcam.ui.faditor.model.SpeedSpan;

/**
 * STU-pipwaits: when a PLAYING picture-in-picture is sent to another place in its file, and when it waits.
 *
 * <p>It used to be sent to the playhead's place on every tick on which it did not play yet. Each sending starts the loading
 * afresh, so a small film the playhead came to was sent up to 30 times and came seconds late, or never. And it was sent to
 * the nearest whole frame of its file, which can lie seconds off. Now it is sent once, to the exact place, and left to load.
 * What the loading took is made up for once, by aiming that far ahead; the next correction comes only after a pause that
 * grows, so on a slow machine it plays late and not never.</p>
 *
 * <p>A small film ahead of the playhead waits on its picture, silent, until the playhead is there: that costs no loading and no
 * jump. So it also stands still soon after the film under it does, while that loads.</p>
 *
 * <p>One for each player. Plain Java, tested off the phone ({@code tools/jvm-harness/run-playingseek.sh}).</p>
 */
public final class PlayingSeek {
    /** Leave it where it is. */
    public static final long STAY = Long.MIN_VALUE;
    /** A wait ends this close to the playhead: one frame of 30 fps. */
    static final long NEAR_MS = 33;
    /** Further ahead than this it does not wait, it is sent back. */
    public static final long LONGEST_WAIT_MS = 1500;
    /** The playhead went back by more than this, or on by this much more than the time that passed: it was moved. */
    static final long BACK_MS = 100, ON_MS = 300;
    /** From one correction to the next, at first and at the most. */
    static final long REST_MS = 2000, LONGEST_REST_MS = 16_000;

    private static final long NEVER = Long.MIN_VALUE;

    private final long stepMs;
    private long lastAt = NEVER, lastWant, sentAt, took, lead, nextAt, rest;
    private boolean sending, opening, waits;

    /** @param stepMs as far off as it may be while it plays */
    public PlayingSeek(long stepMs) { this.stepMs = stepMs; }

    /** The film stands still: the next tick begins anew. What its file takes to load is still known. */
    public void rest() {
        lastAt = NEVER;
        sending = false;
        waits = false;
    }

    /** Whether it is to play now, or to wait for the playhead. */
    public boolean plays() { return !waits; }

    /**
     * One tick while the film plays.
     *
     * @param now     a clock that runs on, in ms
     * @param want    the place in its file the playhead is on
     * @param pos     where its player says it is (right after a sending: where it was sent)
     * @param loading its player has nothing to play yet
     * @param ended   its player has come to the end of the file
     * @param end     where the small film ends in its file
     * @return where to send it now, or {@link #STAY}
     */
    public long tick(long now, long want, long pos, boolean loading, boolean ended, long end, float speed) {
        boolean begins = lastAt == NEVER;
        long step = want - lastWant, gone = begins ? 0 : SpeedSpan.mediaRound(speed, now - lastAt);
        lastAt = now;
        lastWant = want;
        if (begins || step < -BACK_MS || step > gone + ON_MS) {
            nextAt = NEVER;
            rest = REST_MS;
            waits = false;
            if (!ended && Math.abs(pos - want) <= stepMs) {      // it is there, or loading just that
                if (loading && !sending) sent(now, true);
                return STAY;
            }
            long to = want + SpeedSpan.mediaRound(speed, lead);
            sent(now, loading);
            return to < end ? to : want;
        }
        if (loading || ended) return STAY;
        if (sending) {
            sending = false;
            took = now - sentAt;
            lead = opening ? took / 2 : took;       // opening the file is in it, and is not done again
        }
        long ahead = pos - want;
        if (ahead > LONGEST_WAIT_MS) {
            waits = false;
            sent(now, false);
            return want;
        }
        if (waits) waits = ahead > NEAR_MS;
        else if (ahead > stepMs) waits = true;
        if (-ahead <= stepMs || now < nextAt) return STAY;
        long to = want + SpeedSpan.mediaRound(speed, lead);
        if (to >= end) return STAY;                 // it would be over by then: better late
        nextAt = now + took + rest;
        rest = Math.min(rest * 2, LONGEST_REST_MS);
        sent(now, false);
        return to;
    }

    private void sent(long now, boolean opens) {
        sentAt = now;
        sending = true;
        opening = opens;
    }
}
