package com.fadcam.opengl;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.OldRecorder;

import java.util.function.LongUnaryOperator;

/**
 * Draws a take: what a camera (or two, or the screen) sees goes into the film's encoder and onto the page that shows it,
 * with the stamp, the gadgets and the sound's picture laid over. {@link TakePainter} is ours; the one before stays
 * behind "The old recorder" in Settings. Unless a method says otherwise it is called on the drawing thread.
 */
public interface FilmPainter {

    /** Something laid over the film: a picture of exactly {@code w} by {@code h}, or null for nothing this time. */
    interface OverlayFrameSource {
        @Nullable Bitmap renderFrame(int w, int h, float density);
    }

    /** Told on the drawing thread that a camera has a new picture. */
    interface OnFrameAvailableListener {
        void onFrameAvailable();
    }

    /**
     * @param film       where the film's pictures go
     * @param sensorTurn how the camera sits in the phone, in degrees
     * @param w          the camera's picture, as it lies in the phone; for the screen the film's own size
     * @param screen     the screen is filmed, not a camera
     */
    @NonNull
    static FilmPainter make(@NonNull Context c, @NonNull Surface film, String orientation, int sensorTurn, int w, int h,
                            boolean screen) {
        return OldRecorder.painter() ? new GLWatermarkRenderer(c, film, orientation, sensorTurn, w, h, screen)
                : new TakePainter(c, film, sensorTurn, w, h, screen);
    }

    /** Sets everything up on this thread, which draws from then on. Throws when the phone cannot. */
    void initializeEGL();

    /** Two cameras: after {@link #initializeEGL}. */
    void initializePiP(@NonNull DualCameraConfig config);

    /** Where the camera (or the screen) draws. */
    @Nullable Surface getCameraInputSurface();

    @Nullable Surface getSecondaryCameraInputSurface();

    /** A picture into the film and onto the page. @param again the last one once more when there is no new one */
    void renderFrame(boolean again);

    default void renderFrame() {
        renderFrame(false);
    }

    /** Onto the page only: nothing is being filmed. */
    void renderPreviewOnlyFrame();

    /** A black picture into the film, in a missing camera's place. */
    void renderBlackFrame();

    /** What the film would have now, without the stamp; null when there is no picture yet. */
    @Nullable Bitmap photo();

    /** The time (ns) a picture gets in the film, from the one it came with; below 0 it is no part of the film. */
    void setStamps(@Nullable LongUnaryOperator stamps);

    void setOnFrameAvailableListener(@Nullable OnFrameAvailableListener listener);

    /** The film's own size, as it is watched. */
    void setEncoderDimensions(int w, int h);

    /** The size a camera draws in, before its session opens. */
    void setCameraSize(int w, int h);

    void setSecondCameraSize(int w, int h);

    /** The page's surface; null = no page. The same one again changes nothing. */
    void setPreviewSurface(@Nullable Surface page);

    /** Lets go of the page. Any thread. */
    void releasePreviewEGL();

    /** The page shows all the camera sees, the film in the middle of it. */
    void setShowAll(boolean all);

    void setHold(@Nullable PhoneHold hold);

    /** The stamp's lines; empty for none. */
    void setWatermarkText(@Nullable String text);

    /** The sound's own picture along the foot. Any thread. */
    void setVisualizerSource(@Nullable OverlayFrameSource source, boolean on);

    /** The capture gadgets, near the top. Any thread. */
    void setGadgetSource(@Nullable OverlayFrameSource source);

    /** Brighter or darker, in stops. Any thread. */
    void setExposureCompensation(float stops);

    /** A front camera's film as in a mirror. */
    void setFrontVideoMirrorEnabled(boolean on);

    /** Which of two cameras has the big picture; taken up before the next picture. Any thread. */
    void setCamerasSwapped(boolean swapped);

    /** Whether the small picture is in the film, or only on the page. Any thread. */
    void setPipInRecording(boolean in);

    /** One of two cameras is gone: no still picture of it stays in the corner. */
    default void setOnlyOne() { setPipInRecording(false); }

    /** The small picture's place, size and edge. Any thread. */
    void updatePipConfig(@NonNull DualCameraConfig config);

    /** The screen has turned: it is captured at this size, laid sideways into the film or as it is. */
    void setScreenTurned(boolean sideways, int captureW, int captureH);

    /** The screen: a new surface of this size to capture into, or null when it cannot be had. */
    @Nullable Surface freshInput(int w, int h);

    /** The drawing thread's last act: it lets go, so that whoever releases next is the only one doing so. */
    void letGoOfThread();

    /** Any thread; more than once does nothing. */
    void release();
}
