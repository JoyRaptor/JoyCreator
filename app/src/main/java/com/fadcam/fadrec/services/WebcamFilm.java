package com.fadcam.fadrec.services;

import android.content.Context;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.RecordingGeometry;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.encoding.WebcamEncoderPipeline;
import com.fadcam.fadrec.encoding.WebcamSegments;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.media.TakePlace;
import com.fadcam.utils.RecordingStoragePaths;

/**
 * The floating webcam in a film of its own, beside the screen's and to the same clock, so the two can be laid out freely in
 * Studio. It only ever adds: when it cannot be made the screen is filmed as always, with the webcam where it floats.
 */
final class WebcamFilm {
    private static final String TAG = "WebcamFilm";

    private final Context context;
    private final ScreenFilm screen;
    private final WebcamEncoderPipeline film;
    /** What it began with, and where it is now; those in between the film closes itself. */
    private final TakePlace first;
    private TakePlace now;
    private boolean asked, over;

    private WebcamFilm(Context context, ScreenFilm screen, WebcamEncoderPipeline film, TakePlace place) {
        this.context = context;
        this.screen = screen;
        this.film = film;
        first = now = place;
    }

    /**
     * @param first where the screen's film goes; @param full told when this film can no longer be written
     * @param closed told, on any thread, when the webcam is closed in the middle of it
     * @return null when it is not wanted, or cannot be
     */
    @Nullable static WebcamFilm begin(@NonNull Context c, @NonNull ScreenFilm screen, @NonNull TakePlace first, boolean hears,
            @NonNull Runnable full, @NonNull Runnable closed) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (!p.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false)
                || !DualEncoderCapabilityChecker.supportsDualHardwareEncode() || !FloatingWebcamService.isPlainWebcamActive()) return null;
        TakePlace place = null;
        WebcamEncoderPipeline film = null;
        try {
            Size s = FloatingWebcamService.getActivePreviewSize();
            if (s == null || s.getWidth() <= 0 || s.getHeight() <= 0) return null;
            place = first.beside(c, name(c, first));
            if (place == null) return null;
            int fps = p.getScreenRecordingFrameRate();
            WebcamEncoderPipeline.Builder b = new WebcamEncoderPipeline.Builder().setSize(s.getWidth(), s.getHeight())
                    .setVideoConfig(fps, RecordingGeometry.autoBitrate(s.getWidth(), s.getHeight(), fps))
                    .setEnableAudio(hears, Constants.DEFAULT_AUDIO_SAMPLING_RATE)
                    .setOrientationHint(FloatingWebcamService.getActiveSensorOrientation())
                    .setRecordingClock(screen.getRecordingClock());
            if (place.file != null) b.setOutputFile(place.path());
            else b.setOutputFileDescriptor(place.descriptor());
            film = b.build();
            if (!FloatingWebcamService.attachRecordingSurface(film.getInputSurface())) throw new IllegalStateException("the webcam is not there");
            film.setWriteFailureListener(full);
            film.setSoundStoppedListener(() -> {
                if (p.isScreenRecordingMuted()) return false;
                com.fadcam.media.RecorderSays.warn(c, com.fadcam.R.string.webcam_sound_stopped);
                return true;
            });
            film.startRecording();
            if (hears) screen.setAudioTap(film::queueAudioData);
            FloatingWebcamService.setOverlayLifecycleListener(closed::run);
            FLog.i(TAG, "the webcam is filmed into " + place.name);
            return new WebcamFilm(c, screen, film, place);
        } catch (Exception e) {
            FLog.e(TAG, "the webcam gets no film of its own", e);
            if (film != null) {
                quietly(FloatingWebcamService::detachRecordingSurface);
                quietly(film::release);
            }
            if (place != null) place.giveUp(c);
            return null;
        }
    }

    private static String name(Context c, TakePlace screen) {
        boolean readable = RecordingStoragePaths.JoyKind.ofName(screen.name) != null
                || screen.file == null && RecordingStoragePaths.isJoyFolder(c, SharedPreferencesManager.getInstance(c).getCustomStorageUri());
        return WebcamSegments.siblingName(screen.name, readable);
    }

    /** The screen's film goes on in {@code next}: this one does too, beside it. If it cannot, one longer part is better than none. */
    synchronized void goOnBeside(@NonNull TakePlace next) {
        if (asked) return;
        TakePlace mine = next.beside(context, name(context, next));
        if (mine == null) return;
        // It changes over a little later, on a whole picture, and closes the file it is told to when that one is done.
        film.rollToNext(mine.path(), mine.descriptor(), mine::close);
        now = mine;
    }

    /** The first half of the end: nothing more is filmed. It does not wait, so the screen's film is ended meanwhile. */
    synchronized void askToEnd() {
        if (asked) return;
        asked = true;
        screen.setAudioTap(null);
        FloatingWebcamService.setOverlayLifecycleListener(null);
        quietly(FloatingWebcamService::detachRecordingSurface);
        quietly(film::askToEnd);
    }

    boolean lostItsSound() { return film.lostItsSound(); }

    /** Android wants the recorder gone. While {@link #finish} holds the lock on another thread. */
    void endBy(long elapsedRealtime) { film.endBy(elapsedRealtime); }

    /** Waits for its last pictures (CAP-webcamtail), 3 s from {@link #askToEnd} at most, and closes it. */
    synchronized void finish() {
        if (over) return;
        askToEnd();
        over = true;
        quietly(film::stopRecording);
        first.close();
        now.close();
        FLog.i(TAG, "the webcam's film is whole");
    }

    private static void quietly(Runnable does) {
        try {
            does.run();
        } catch (RuntimeException e) {
            FLog.w(TAG, "it did not end well", e);
        }
    }
}
