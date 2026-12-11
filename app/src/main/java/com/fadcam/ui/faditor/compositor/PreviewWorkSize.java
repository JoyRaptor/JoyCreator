package com.fadcam.ui.faditor.compositor;

/**
 * The size the live preview's chain works at for one frame. Android-free, so the harness can
 * hold it to its rules (tools/jvm-harness/PreviewWorkSizeTest.java).
 *
 * <p>The chain normally works at the decoded video's size, so a paused frame is the exact
 * picture the export makes. STU-7j: a PLAYING frame that draws a motion blur shutter works at
 * the plan's gate size instead (long side {@link #PLAYING_BLUR_LONG_SIDE}).</p>
 */
final class PreviewWorkSize {

    private PreviewWorkSize() {}

    /** STU-7j: MOTION_BLUR_PLAN §8's gate, 720p (long side 1280). */
    static final int PLAYING_BLUR_LONG_SIDE = 1280;

    /**
     * The working {@code {width, height}} for a {@code vw x vh} video.
     *
     * @param surfaceW        the view's surface width (the finished frame is fit into it)
     * @param surfaceH        the view's surface height
     * @param playing         the decoder is playing (not paused or scrubbing)
     * @param shutterPlaying  a playing frame that draws a motion blur shutter
     * @param exact           the frame must be the source's size (a test readback, a degraded chain)
     */
    static int[] choose(int vw, int vh, int surfaceW, int surfaceH, boolean playing,
                        boolean shutterPlaying, boolean exact) {
        if (exact || vw <= 0 || vh <= 0) return new int[]{vw, vh};
        if (shutterPlaying) return scaled(vw, vh, PLAYING_BLUR_LONG_SIDE / (float) Math.max(vw, vh));
        return new int[]{vw, vh};
    }

    /** {@code vw x vh} times {@code s}, never larger than the source and never under 2 px. */
    private static int[] scaled(int vw, int vh, float s) {
        if (!(s < 1f)) return new int[]{vw, vh};
        return new int[]{Math.max(2, Math.round(vw * s)), Math.max(2, Math.round(vh * s))};
    }
}
