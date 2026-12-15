package com.fadcam.ui.faditor.player;

import android.view.Choreographer;

import androidx.annotation.NonNull;

/**
 * A call on every display frame that the phone's animation settings cannot shorten or skip.
 *
 * <p>Anything that is PLAYBACK must not run off an {@code Animator}: an animator's length is multiplied by the
 * system's animation scale, so with animations switched off (Accessibility, "Remove animations"; many power-saving
 * modes) it is over at its first frame. A shader blend did run off one, and on such a phone the blend was never
 * seen and the film jumped the blend's whole length ahead (STU-8d). The pump only says "a frame is due"; what is
 * drawn comes from the film's own clock ({@link BlendRest#frame}).</p>
 *
 * <p>Main thread only.</p>
 */
public final class FramePump implements Choreographer.FrameCallback {

    /** One display frame. */
    public interface OnFrame {
        /** @return false to stop the pump */
        boolean onFrame();
    }

    @NonNull private final OnFrame onFrame;
    private boolean running;

    public FramePump(@NonNull OnFrame onFrame) {
        this.onFrame = onFrame;
    }

    /** Frames from the next display frame on, until {@link #cancel} or the callback returns false. */
    public void start() {
        if (running) return;
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    public void cancel() {
        if (!running) return;
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        boolean more = onFrame.onFrame();
        if (!running) return;               // cancelled from inside the callback
        if (more) Choreographer.getInstance().postFrameCallback(this);
        else running = false;
    }
}
