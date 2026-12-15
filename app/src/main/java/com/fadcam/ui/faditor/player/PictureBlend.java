package com.fadcam.ui.faditor.player;

/**
 * STU-5q: a picture clip plays through the blend that ends it, and a picture that comes in under a blend goes on from
 * where the blend left it.
 *
 * <p>A picture has no player. It "plays" on the editor's own timer, and that timer knew one thing about the clip's
 * end: the next clip. So a film that PLAYED through a transition out of a picture showed a hard cut where the export
 * blends (paused on the same moment the preview drew the blend, STU-5l/5m). And with clips overlapping at a
 * transition, as the export lays them, a picture that came in under a blend started its timer at 0: its head, which
 * the blend had just shown, played a second time, the playhead stepped back by the blend's length and the film ran
 * that much longer than the file.</p>
 *
 * <p>The rule now: the timer's tick asks {@link #step} where the clip is (before the blend, inside it, over), and a
 * picture that follows a blend starts at {@link #startOffsetMs}. Inside the blend the editor draws it at the timer's
 * own position, the same clock a shader blend out of a video takes from its player ({@code BlendRest}).</p>
 *
 * <p>Pure arithmetic, no Android: {@code tools/jvm-harness/PictureBlendTest.java} runs it against the old rule.</p>
 */
public final class PictureBlend {

    private PictureBlend() {}

    /** What one tick of a picture clip's own timer finds. */
    public enum Step {
        /** Before the blend, or a clip with no blend after it: the picture alone. */
        PLAY,
        /** Inside the blend that ends the clip: it is drawn at the timer's position. */
        BLEND,
        /** The clip is over: the next clip takes the picture (after a blend, from the head the blend showed). */
        OVER
    }

    /**
     * One tick of a picture clip's timer. Times in ms of the clip.
     *
     * @param blendStartMs where in the clip the blend after it opens
     * @param blendMs      the blend's length in the clip; 0 without a transition after it
     */
    public static Step step(long positionMs, long clipMs, long blendStartMs, long blendMs) {
        if (positionMs >= clipMs) return Step.OVER;
        if (blendMs > 0L && positionMs >= blendStartMs) return Step.BLEND;
        return Step.PLAY;
    }

    /**
     * Where the timer of a picture that follows a blend starts, in ms of the clip: after the head the blend showed
     * ({@code PreviewClock.headMediaMs}; 0 when clips do not overlap at transitions, or without a blend before it).
     */
    public static long startOffsetMs(long headMs) {
        return Math.max(0L, headMs);
    }

    /** The old rule, kept as the test's control: a picture's timer never met a blend. */
    public static Step oldStep(long positionMs, long clipMs, long blendStartMs, long blendMs) {
        return positionMs >= clipMs ? Step.OVER : Step.PLAY;
    }

    /** The old rule, kept as the test's control: a picture always started at its first millisecond. */
    public static long oldStartOffsetMs(long headMs) {
        return 0L;
    }
}
