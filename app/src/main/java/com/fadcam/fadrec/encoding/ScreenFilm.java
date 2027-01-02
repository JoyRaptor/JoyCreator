package com.fadcam.fadrec.encoding;

import android.content.Context;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.media.OldRecorder;
import com.fadcam.opengl.FilmPainter;
import com.fadcam.opengl.WatermarkInfoProvider;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Films the screen: pictures, sound and files of a take. {@link ScreenTake} is ours; the one before stays behind "The old
 * recorder" in Settings. Made ready to go, {@link #startRecording}, {@link #stopRecording}; after that it is done with.
 */
public interface ScreenFilm {

    /** What is to be filmed, and into what. */
    final class Plan {
        final Context context;
        final MediaProjection screen;
        int w, h, density, fps, bits;
        boolean fill;
        /** One of Constants.AUDIO_SOURCE_…, or null for a film without sound. */
        @Nullable String sound;
        @Nullable Runnable beforeMic;
        @Nullable String path;
        @Nullable FileDescriptor fd;
        long most;
        @Nullable Files files;
        @Nullable VirtualDisplay display;
        @Nullable WatermarkInfoProvider words;

        public Plan(@NonNull Context context, @NonNull MediaProjection screen) {
            this.context = context.getApplicationContext();
            this.screen = screen;
        }

        /** @param fill a film of another shape than the screen is filled, cutting off what does not fit; else black around it */
        @NonNull public Plan picture(int w, int h, int density, boolean fill, int fps, int bits) {
            this.w = w;
            this.h = h;
            this.density = density;
            this.fill = fill;
            this.fps = fps;
            this.bits = bits;
            return this;
        }

        @NonNull public Plan sound(@Nullable String source) {
            sound = source;
            return this;
        }

        /** @param say run each time before the sound is opened: Android gives it only to a service that has said it uses it */
        @NonNull public Plan beforeMic(@Nullable Runnable say) {
            beforeMic = say;
            return this;
        }

        /** One of the two. */
        @NonNull public Plan into(@Nullable String path, @Nullable FileDescriptor fd) {
            this.path = path;
            this.fd = fd;
            return this;
        }

        /** @param most bytes in a file before the next one follows */
        @NonNull public Plan files(long most, @NonNull Files files) {
            this.most = most;
            this.files = files;
            return this;
        }

        /** The screen as an earlier take had it ({@link #giveUpDisplay}): Android lets a permission make only one. */
        @NonNull public Plan display(@Nullable VirtualDisplay display) {
            this.display = display;
            return this;
        }

        /** @param words the stamp's lines */
        @NonNull public Plan stamp(@Nullable WatermarkInfoProvider words) {
            this.words = words;
            return this;
        }
    }

    /** The take goes on in another file: opens it and hands it over with {@link #setNextOutputPath}. On the files' thread. */
    interface Files { void onSegmentRollover(int nextSegmentNumber); }

    /** Takes the take's sound along into another film. */
    interface AudioTap {
        /** @param pcm from its position to its limit; @param heardAt when its first sample was heard ({@code System.nanoTime}) */
        void onPcm(ByteBuffer pcm, int size, long heardAt);
    }

    /** The sound for a look drawn while recording: when it was heard does not matter to it. */
    interface LookTap { void onPcm(ByteBuffer pcm, int size); }

    @NonNull static ScreenFilm make(@NonNull Plan plan) throws IOException {
        return OldRecorder.screen() ? new ScreenRecordingPipeline(plan) : new ScreenTake(plan);
    }

    void startRecording() throws IOException;

    void pauseRecording();

    void resumeRecording();

    /** Waits until the film is whole and in its file. */
    void stopRecording();

    /** Android wants the recorder gone: the end of the film may not be waited for as long as usual. It does not wait. */
    default void hurry() { }

    /** Lets go of everything, also of a take that never began. */
    void release();

    /** Before {@link #stopRecording}: hands over the screen, for a take that follows this one. */
    @Nullable VirtualDisplay giveUpDisplay();

    long picturesWritten();

    /** True when a screen on which nothing moves still gives pictures: then none at all is a fault. */
    boolean drawsStillScreens();

    /** For a second film beside this one. */
    @NonNull RecordingClock getRecordingClock();

    /** The answer to {@link Files#onSegmentRollover}: one of the two. */
    void setNextOutputPath(@Nullable String path, @Nullable FileDescriptor fd);

    /** Told when a file can no longer be written. */
    void setWriteFailureListener(@Nullable Runnable listener);

    void setAudioMuted(boolean muted);

    void setAudioTap(@Nullable AudioTap tap);

    /** A look that moves with the sound, drawn into the film; null for none. */
    void setLiveVisualizer(@Nullable FilmPainter.OverlayFrameSource source, @Nullable LookTap sound);

    /** Where the film is shown while it is made; null for nowhere. */
    void setPreviewSurface(@Nullable Surface page, int w, int h);
}
