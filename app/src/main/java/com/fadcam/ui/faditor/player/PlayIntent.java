package com.fadcam.ui.faditor.player;

/**
 * STU-8 B-1, step 1: what the USER last asked the film to do.
 *
 * <p>Studio had no such record. "Is it playing" was asked of whichever player was at hand, and a player says "no"
 * while it is still starting and "no" again after it has stopped by itself. Two reports came from that
 * (owner, 12-03 to 12-13, "pause does not pause"):</p>
 * <ul>
 *   <li><b>A pause tap while play was still starting was read as play.</b> Play waits for the sound lanes to be
 *       ready (up to 400 ms). In that window nothing is rolling yet, so the second tap took the play branch again
 *       and the film started anyway.</li>
 *   <li><b>The editor started the film again by itself after a pause.</b> The loop wrap and the step to the next clip
 *       run on a tick that may already be queued when the user pauses; both called play without asking.</li>
 * </ul>
 *
 * <p>This holds the two facts those paths were missing: a play request is under way, and the last word was the
 * user's pause. It starts nothing and stops nothing itself; the editor asks it. Pure Java
 * ({@code tools/jvm-harness/run-playintent.sh}).</p>
 */
public final class PlayIntent {

    /**
     * How long a play tap counts as "still starting" when nobody says the start has run: the 400 ms the sound lanes
     * may take, and as much again for a busy main thread. A start called off by a scrub never says so; this is
     * what keeps it from swallowing the next tap for long.
     */
    public static final long ARMING_MS = 800L;

    /** The last word was the user's pause, and the film has not rolled since. */
    private boolean userPaused;
    /** When the play tap that is still starting was made; -1 when none is. */
    private long armedAtMs = -1L;
    /** Debug builds only: answer by the rule before STU-8, the control in the emulator check. */
    private boolean oldRule;

    /**
     * Debug builds only ({@code studio_debug_old_play_rule}): taps and automatic starts are answered as before STU-8,
     * so one APK can show the fault in {@code stu8_pause_in_start.sh}.
     */
    public void useOldRuleForTest() {
        oldRule = true;
    }

    /** The user pressed play. */
    public void playTapped(long nowMs) {
        userPaused = false;
        armedAtMs = nowMs;
    }

    /** The user pressed pause. */
    public void pauseTapped() {
        userPaused = true;
        armedAtMs = -1L;
    }

    /**
     * The start that was being armed has run (or was refused): from here on the players say whether the film
     * rolls, as they always did.
     */
    public void startRan() {
        armedAtMs = -1L;
    }

    /** A player reports that the film is really rolling: the start is over, and whoever started it, it plays. */
    public void rolling() {
        userPaused = false;
        armedAtMs = -1L;
    }

    /** A play tap is still on its way to a rolling film. */
    public boolean isArming(long nowMs) {
        return armedAtMs >= 0L && nowMs >= armedAtMs && nowMs - armedAtMs < ARMING_MS;
    }

    /**
     * What a tap on the play/pause button means.
     *
     * @param rollingNow what the players say (the old, only test)
     */
    public boolean tapMeansPause(boolean rollingNow, long nowMs) {
        if (oldRule) return oldTapMeansPause(rollingNow);
        return rollingNow || isArming(nowMs);
    }

    /**
     * May the editor start a player BY ITSELF: a loop coming round, the next clip, the start that was being armed?
     * Not when the last word was the user's pause.
     */
    public boolean mayStartByItself() {
        return oldRule || !userPaused;
    }

    /** The rule before STU-8: only the players were asked. The control in the test. */
    public static boolean oldTapMeansPause(boolean rollingNow) {
        return rollingNow;
    }
}
