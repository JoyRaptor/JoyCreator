package com.fadcam.opengl;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.VideoCodec;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.fadrec.encoding.RecordingClock;
import com.fadcam.media.OldRecorder;

import java.io.FileDescriptor;

/**
 * Films what one or two cameras see: pictures, sound and files of a take, and the page that shows it. {@link CameraTake} is
 * ours; the one before stays behind "The old recorder" in Settings.
 *
 * <p>Order: made, {@link #prepareSurfaces}, the cameras draw into its surfaces, {@link #startRecording} (or
 * {@link #startPreviewOnlyRendering} when nothing is to be kept), {@link #stopRecording}. After that it is done with.</p>
 */
public interface CameraFilm {

    /** What is to be filmed, and into what. */
    final class Plan {
        final Context context;
        final WatermarkInfoProvider words;
        int w, h, fps, sensorTurn, number = 1;
        VideoCodec codec = VideoCodec.AVC;
        String orientation = "portrait";
        @Nullable String path;
        @Nullable FileDescriptor fd;
        @Nullable Files files;
        long most;
        @Nullable Surface page;
        @Nullable Float latitude, longitude;
        @Nullable DualCameraConfig both;

        /** @param words the stamp's lines */
        public Plan(@NonNull Context context, @NonNull WatermarkInfoProvider words) {
            this.context = context;
            this.words = words;
        }

        /** @param w the camera's picture as it lies in the phone; @param orientation how the film is to stand */
        @NonNull public Plan picture(int w, int h, int fps, @NonNull VideoCodec codec, String orientation, int sensorTurn) {
            this.w = w;
            this.h = h;
            this.fps = fps;
            this.codec = codec;
            this.orientation = orientation;
            this.sensorTurn = sensorTurn;
            return this;
        }

        /** One of the two; without either nothing can be filmed, only shown. */
        @NonNull public Plan into(@Nullable String path, @Nullable FileDescriptor fd) {
            this.path = path;
            this.fd = fd;
            return this;
        }

        /** @param most bytes in a file before the next one follows */
        @NonNull public Plan files(long most, int number, @NonNull Files files) {
            this.most = most;
            this.number = number;
            this.files = files;
            return this;
        }

        @NonNull public Plan page(@Nullable Surface page) {
            this.page = page;
            return this;
        }

        @NonNull public Plan place(@Nullable Float latitude, @Nullable Float longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
            return this;
        }

        @NonNull public Plan both(@Nullable DualCameraConfig both) {
            this.both = both;
            return this;
        }
    }

    /** Whoever keeps the files of a take. */
    interface Files {
        /** The take goes on in another file: opens it and hands it over with {@link #setNextOutput}. On the files' thread. */
        void onSegmentRollover(int nextSegmentNumber);

        /** The next file begins now; it is opened a little later. */
        default void onSegmentCut(int nextSegmentNumber) { }
    }

    interface Photo { void onCaptured(@Nullable Bitmap bitmap); }

    /** Hears what the microphone hears, in a pause too. */
    interface Ear { void onSound(byte[] pcm, int length); }

    @NonNull static CameraFilm make(@NonNull Plan plan) {
        return OldRecorder.camera() ? new GLRecordingPipeline(plan) : new CameraTake(plan);
    }

    /** Everything a camera needs to draw into. Throws when the phone cannot. */
    void prepareSurfaces();

    @Nullable Surface getCameraInputSurface();

    @Nullable Surface getSecondaryCameraInputSurface();

    void startRecording();

    void pauseRecording();

    void resumeRecording();

    /** Waits until the film is whole and in its file. */
    void stopRecording();

    /**
     * {@link #stopRecording} has not come back and another take begins: the phone's microphone is given back now, not when that one
     * has it, and Remote's page gets no more of this film. Its file goes on. Never waits.
     */
    void leaveBehind();

    /** The page shows the camera, nothing is kept. */
    void startPreviewOnlyRendering();

    void stopPreviewOnlyRendering();

    /** The page's surface, a moment later: a page that is being turned gives several in a row. Null = none. */
    void setPreviewSurface(@Nullable Surface page);

    void setPreviewSurfaceImmediate(@Nullable Surface page);

    void releasePreviewResources();

    /** What the film shows, without the stamp; null when there is nothing yet. */
    void capturePhotoFrame(@Nullable Photo to);

    void setSoundListener(@Nullable Ear ear);

    boolean hasMicrophone();

    long picturesWritten();

    /** For a second film beside this one, that begins, rests and ends with it. */
    @NonNull RecordingClock clockForSecondFile();

    /** The answer to {@link Files#onSegmentRollover}: one of the two. */
    void setNextOutput(@Nullable String path, @Nullable FileDescriptor fd);

    /** Told once, when a file can no longer be written. */
    void setWriteFailureListener(@Nullable Runnable listener);

    /** A black picture in the place of a camera that is away. */
    void renderBlackFrame();

    /** Asks for the stamp's lines now, not at the next second. */
    void updateWatermark();

    void setCameraSize(int w, int h);

    void setSecondCameraSize(int w, int h);

    /** The page shows all the camera sees, the film in the middle of it. */
    void setShowAll(boolean all);

    void setExposureCompensation(float stops);

    void setFrontVideoMirrorEnabled(boolean on);

    void setCamerasSwapped(boolean swapped);

    void setSecondaryInRecording(boolean in);

    /** One of two cameras is gone for good: no still picture of it stays in the corner. */
    default void onlyOneLeft() { setSecondaryInRecording(false); }

    void updateConfig(@NonNull DualCameraConfig config);

    int getVideoWidth();

    int getVideoHeight();
}
