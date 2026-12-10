package com.fadcam.ui.faditor.compositor;

/**
 * STU-6a: when {@link FxPreviewTextureView} draws. A decoder frame always draws at once; a STATE
 * change (the editor's playhead tick pushing grade, plan, overlays...) rides the next decoder
 * frame while the video is playing, and draws at once only when no decoder frame is coming.
 *
 * <p>Why: every draw re-runs the whole effect chain at video resolution and swaps a new frame
 * into the TextureView, which makes the UI's RenderThread compose one more frame. The playhead
 * tick used to post its own draw on top of the decoder's, so a 30 fps clip was drawn about 55
 * times a second (Note 9, queue 31, 12-10: 2340 GLPilot frames in 43 s of a 30 fps clip with
 * Steamed Glass; gfxinfo 2517 UI frames against 1272 for the same clip with no effect). The
 * extra draws were the same picture again, and their GPU time is what the RenderThread waited
 * on (dequeueBuffer about 8 ms a frame). Each frame that IS drawn is unchanged: same programs,
 * same uniforms, read from the newest state at the moment it draws.</p>
 *
 * <p>Pure Java with the time passed in, so the JVM harness can drive it
 * ({@code tools/jvm-harness/PreviewDrawPacerTest.java}). Thread-safe: state changes arrive on
 * the main thread, frames and draws on the GL thread.</p>
 */
final class PreviewDrawPacer {
    /**
     * How long after a decoder frame the next one is still expected. Longer than one frame of a
     * 15 fps clip (67 ms), short enough that a state change made just as playback stops (pause,
     * the end of a clip) shows within a blink.
     */
    static final long LIVE_WINDOW_NS = 80_000_000L;
    /** {@link #onStateChange}: draw now. */
    static final long DRAW_NOW = 0L;
    /** {@link #onStateChange}: the next decoder frame, or the check already posted, will draw it. */
    static final long RIDES_NEXT_FRAME = -1L;

    private boolean anyDecoderFrame;
    private long lastDecoderFrameNs;
    private boolean stateOwed;
    private boolean checkPosted;

    /** A decoder (or PiP decoder) frame arrived; the caller draws it now. */
    synchronized void onDecoderFrame(long nowNs) {
        anyDecoderFrame = true;
        lastDecoderFrameNs = nowNs;
    }

    /**
     * Something the picture depends on changed. Returns {@link #DRAW_NOW}, {@link
     * #RIDES_NEXT_FRAME}, or a delay in nanoseconds after which the caller must call {@link
     * #onCheck} (in case the frames stopped and no decoder frame took the change).
     */
    synchronized long onStateChange(long nowNs) {
        long age = nowNs - lastDecoderFrameNs;
        if (!anyDecoderFrame || age < 0 || age >= LIVE_WINDOW_NS) return DRAW_NOW;
        stateOwed = true;
        if (checkPosted) return RIDES_NEXT_FRAME;
        checkPosted = true;
        return LIVE_WINDOW_NS - age;
    }

    /**
     * The posted check fired. {@link #DRAW_NOW} when a change is still owed and the frames have
     * stopped; {@link #RIDES_NEXT_FRAME} when a frame already drew it; otherwise frames are still
     * coming but the change arrived after the newest one, so check again after the returned delay.
     */
    synchronized long onCheck(long nowNs) {
        checkPosted = false;
        if (!stateOwed) return RIDES_NEXT_FRAME;
        long age = nowNs - lastDecoderFrameNs;
        if (age < 0 || age >= LIVE_WINDOW_NS) return DRAW_NOW;
        checkPosted = true;
        return LIVE_WINDOW_NS - age;
    }

    /** A draw is starting; it reads the newest state, so whatever was owed is in it. */
    synchronized void onDrawStart() {
        stateOwed = false;
    }
}
