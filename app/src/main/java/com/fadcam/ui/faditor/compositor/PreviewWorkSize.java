package com.fadcam.ui.faditor.compositor;

/**
 * The size the live preview's chain works at for one frame. Android-free, so the harness can
 * hold it to its rules (tools/jvm-harness/PreviewWorkSizeTest.java).
 *
 * <p><b>Paused: the source's size.</b> The frame the user stops on is the exact picture the
 * export makes (owner rule), and so is a test readback.</p>
 *
 * <p><b>Playing: the size it is shown at.</b> STU-6a round 3: a 1920x1080 clip is shown about
 * 1080x608 in the editor on a phone, yet every pass of the chain ran at 1920x1080, 3.2 times
 * the pixels the screen can show. On the Note 9 (queue 35) Caustics and Stained Glass then cost
 * ~21 ms of GPU per frame against a 16.7 ms display budget and 47% of frames were janky; the
 * plain clip was 5.6%. The finished frame was blitted down to the view anyway, so working at
 * the shown size loses nothing the screen shows while it moves. Sampler effects keep their
 * meaning: the caller keeps {@code uTexel} one SOURCE pixel, so a radius covers the same part of
 * the picture, sampled coarser. Never larger than the source.</p>
 *
 * <p><b>Playing with a motion blur shutter:</b> STU-7j's gate, long side
 * {@link #PLAYING_BLUR_LONG_SIDE}, unchanged.</p>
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
     * @param exact           the frame must be the source's size (a test readback, a degraded
     *                        chain, a picture that remembers earlier frames)
     */
    static int[] choose(int vw, int vh, int surfaceW, int surfaceH, boolean playing,
                        boolean shutterPlaying, boolean exact) {
        if (exact || vw <= 0 || vh <= 0) return new int[]{vw, vh};
        if (shutterPlaying) return scaled(vw, vh, PLAYING_BLUR_LONG_SIDE / (float) Math.max(vw, vh));
        if (playing && surfaceW > 0 && surfaceH > 0) {
            // drawPresent's own fit, so the work is exactly the rectangle the screen shows.
            return scaled(vw, vh, Math.min((float) surfaceW / vw, (float) surfaceH / vh));
        }
        return new int[]{vw, vh};
    }

    /** {@code vw x vh} times {@code s}, never larger than the source and never under 2 px. */
    private static int[] scaled(int vw, int vh, float s) {
        if (!(s < 1f)) return new int[]{vw, vh};
        return new int[]{Math.max(2, Math.round(vw * s)), Math.max(2, Math.round(vh * s))};
    }
}
