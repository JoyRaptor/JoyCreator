package com.fadcam.ui.faditor.player;

/**
 * STU-8d: where the film rests when it stops INSIDE a blend, and where a blend that playback joins part-way starts.
 *
 * <p>A shader blend ran off its own wall-clock animation, with a second player under it, and neither was told about
 * a pause: the picture finished the blend and landed on the next clip while the playhead stood still (owner, 12-03 to
 * 12-13: "pause does not pause"). And a blend met part-way (play pressed inside it) started its animation over from
 * the first frame, so the part already seen played a second time.</p>
 *
 * <p>The rule now: the blend stops with the film and rests on the blend moment that was ON SCREEN
 * ({@link #restAt}); play from inside a blend starts its animation where the film's own clock is
 * ({@link #startProgress}) and runs only the part that is left ({@link #remainingMs}). A blend met at its opening
 * still plays whole from its first frame, as it always did.</p>
 *
 * <p>Pure arithmetic, no Android: {@code tools/jvm-harness/BlendRestTest.java} runs it against the old rule.</p>
 */
public final class BlendRest {

    private BlendRest() {}

    /** No blend frame of its own was on screen (a dissolve follows the film's clock; a shader blend not drawn yet). */
    public static final float NOT_SHOWN = -1f;

    /** A blend met this soon after it opens (ms at normal speed, about three ticks) plays whole, as before. */
    public static final long OPENING_SLACK_MS = 150L;

    /** The rest stays this far short of the blend's end (ms of the outgoing clip): the end itself is the next clip. */
    public static final long END_GUARD_MS = 40L;

    /** How far the film's own clock is into the blend, 0 to 1. Times in ms of the outgoing clip. */
    public static float clockProgress(long clockMs, long startMs, long lengthMs) {
        long len = Math.max(1L, lengthMs);
        float p = (clockMs - startMs) / (float) len;
        return Math.max(0f, Math.min(1f, p));
    }

    /**
     * The moment the film rests on, in ms of the outgoing clip: the blend progress that was on screen when the
     * blend drew its own ({@code shownProgress} 0 to 1), else the film's clock. Always inside the blend and short
     * of its end, so the paused picture is still the blend and never the next clip.
     */
    public static long restAt(long startMs, long lengthMs, float shownProgress, long clockMs) {
        long len = Math.max(1L, lengthMs);
        long last = startMs + Math.max(0L, len - END_GUARD_MS);
        long at = shownProgress >= 0f
                ? startMs + Math.round(len * (double) Math.min(1f, shownProgress))
                : clockMs;
        return Math.max(startMs, Math.min(last, at));
    }

    /**
     * Where a blend's own animation starts when playback meets the blend at {@code clockMs}: 0 at its opening
     * (within {@link #OPENING_SLACK_MS} of film at this clip's speed), else the clock's own progress.
     */
    public static float startProgress(long clockMs, long startMs, long lengthMs, float speed) {
        long slack = Math.round(OPENING_SLACK_MS * (double) Math.max(0.1f, speed));
        if (clockMs - startMs <= slack) return 0f;
        return clockProgress(clockMs, startMs, lengthMs);
    }

    /** How long the rest of a blend runs, of {@code wholeMs}, when it starts at {@code fromProgress}. */
    public static long remainingMs(long wholeMs, float fromProgress) {
        float left = 1f - Math.max(0f, Math.min(1f, fromProgress));
        return Math.max(1L, Math.round(Math.max(0L, wholeMs) * (double) left));
    }

    /** The old rule, kept as the test's control: after a pause the blend ran on to its end, the next clip. */
    public static long oldRestAt(long startMs, long lengthMs, float shownProgress, long clockMs) {
        return startMs + Math.max(1L, lengthMs);
    }

    /** The old rule, kept as the test's control: a blend met anywhere started its animation over. */
    public static float oldStartProgress(long clockMs, long startMs, long lengthMs, float speed) {
        return 0f;
    }
}
