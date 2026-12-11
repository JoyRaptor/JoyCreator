package com.fadcam.ui.capture.prompter;

import com.fadcam.ui.capture.CaptureRule.Mode;

/**
 * DOC-1g: the teleprompter around a take (pure Java, PC-tested in tools/capture-tests): which modes offer it, when the
 * Screen-mode card asks first (owner pick H2), the 3-2-1 before the words roll, rehearsing, and the one-take "hide the
 * words" answer. The view and the recorder stay out of it; {@link Prompter} feeds it the take's state each tick.
 */
public final class PrompterTake {

    /** The countdown starts here and shows each number this long. */
    public static final int FROM = 3;
    public static final long STEP_MS = 1000L;

    /** What a tick of the take's state means for the words. */
    public enum Edge { NONE, BEGAN, ENDED }

    private boolean live;
    private long countFrom = -1L;
    private boolean rehearsing;
    private float rehearseFrom;
    private boolean hiddenThisTake;

    /** Camera and Screen offer the teleprompter (H2: Screen too, behind its card); Audio has no picture to put it on. */
    public static boolean offered(Mode m) {
        return m == Mode.CAMERA || m == Mode.SCREEN;
    }

    /** Pressing record in Screen mode with the words showing asks first: they would be in the recording. */
    public static boolean warnBeforeScreen(Mode m, boolean shown, boolean takeLive) {
        return m == Mode.SCREEN && shown && !takeLive;
    }

    // ── the take ─────────────────────────────────────────────────────────────

    /** The recorder's state, every tick: says when a take began or ended (a take that ends clears "hide the words"). */
    public Edge take(boolean nowLive) {
        if (nowLive == live) return Edge.NONE;
        live = nowLive;
        if (!nowLive) {
            hiddenThisTake = false;
            countFrom = -1L;
        }
        return nowLive ? Edge.BEGAN : Edge.ENDED;
    }

    public boolean live() {
        return live;
    }

    /** H2 "Hide the words": the prompter stays out of sight for this take only. */
    public void hideThisTake(boolean on) {
        hiddenThisTake = on;
    }

    public boolean hiddenThisTake() {
        return hiddenThisTake;
    }

    // ── the countdown ────────────────────────────────────────────────────────

    public void count(long now) {
        countFrom = now;
    }

    public void cancelCount() {
        countFrom = -1L;
    }

    public boolean counting() {
        return countFrom >= 0L;
    }

    /** The number to show at {@code now} (3, 2, 1), 0 when it is time to roll (the count is then over), -1 when idle. */
    public int showing(long now) {
        if (countFrom < 0L) return -1;
        long gone = Math.max(0L, now - countFrom);
        int n = FROM - (int) (gone / STEP_MS);
        if (n <= 0) {
            countFrom = -1L;
            return 0;
        }
        return n;
    }

    /** How long until the number on show changes (for the next frame's timer). */
    public long untilNext(long now) {
        if (countFrom < 0L) return -1L;
        long gone = Math.max(0L, now - countFrom);
        return STEP_MS - gone % STEP_MS;
    }

    // ── rehearsing ───────────────────────────────────────────────────────────

    /** Rehearse on: remember where it started. */
    public void rehearse(float place) {
        rehearsing = true;
        rehearseFrom = place;
    }

    /** Rehearse off: the place to go back to, so the real take starts where the rehearsal did. */
    public float stopRehearsing() {
        rehearsing = false;
        return rehearseFrom;
    }

    public boolean rehearsing() {
        return rehearsing;
    }
}
