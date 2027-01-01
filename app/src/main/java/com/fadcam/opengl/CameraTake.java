package com.fadcam.opengl;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.AudioDeviceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.fadrec.encoding.RecordingClock;
import com.fadcam.gadgets.CaptureGadgets;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.Microphone;
import com.fadcam.media.PictureMaker;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.SoundRoute;
import com.fadcam.media.TakeClock;
import com.fadcam.media.TakeFilm;
import com.fadcam.media.TakeSound;
import com.fadcam.media.TakeZero;
import com.fadcam.streaming.RemoteStreamManager;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

/**
 * Joy Creator's own {@link CameraFilm}. One thread draws, whenever a camera has a new picture; the pictures' encoder, the
 * microphone and the sound's encoder each have a thread of their own ({@link PictureMaker}, {@link TakeSound}) and meet in
 * the {@link TakeFilm}. So a slow picture makes the film less smooth and never costs a word.
 */
public final class CameraTake implements CameraFilm {
    private static final String TAG = "CameraTake";
    private static final int CHANNELS = 2, STREAM_BITS = 5_000_000;
    private static final long WORDS_MS = 1000, PAGE_MS = 200;

    private final Plan plan;
    private final Context context;
    private final SharedPreferencesManager prefs;
    private final TakeClock take = new TakeClock();
    private final TakeZero.Shared zero = new TakeZero.Shared();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CaptureGadgets gadgets;

    private volatile boolean filming, showing, over;
    /** A test says that no picture reaches the film. */
    private volatile boolean filmless;

    @Nullable private volatile DrawingThread drawing;
    @Nullable private volatile Surface camera, camera2, page;
    @Nullable private PictureMaker pictures;
    @Nullable private volatile TakeFilm film;
    @Nullable private volatile TakeSound sound;
    @Nullable private volatile SoundRoute route;
    @Nullable private PhoneHold hold;
    @Nullable private volatile Ear ear;
    @Nullable private volatile Runnable writeFailureListener;
    private volatile boolean mirrored;

    @Nullable private String nextPath;
    @Nullable private FileDescriptor nextFd;
    private long lastGiven = Long.MIN_VALUE, lastAt = -1;

    CameraTake(@NonNull Plan plan) {
        this.plan = plan;
        context = plan.context;
        prefs = SharedPreferencesManager.getInstance(context);
        page = plan.page;
        mirrored = prefs.isFrontVideoMirrorEnabled();
        gadgets = new CaptureGadgets(context);
    }

    // ---- getting ready

    @Override public synchronized void prepareSurfaces() {
        if (over || drawing != null) return;
        try {
            boolean upright = "portrait".equalsIgnoreCase(plan.orientation), turned = upright != plan.h > plan.w;
            int w = turned ? plan.h : plan.w, h = turned ? plan.w : plan.h;
            RemoteStreamManager browsers = RemoteStreamManager.getInstance();
            boolean watched = browsers.isStreamingEnabled();
            pictures = PictureMaker.camera(context, plan.codec.getMimeType(), w, h, plan.fps, bits(watched), watched);
            if (plan.path != null || plan.fd != null) {
                TakeFilm f = new TakeFilm(prefs.isRecordAudioEnabled(), plan.files == null ? 0 : plan.most, plan.number,
                        plan.latitude == null || plan.longitude == null ? null : new float[]{plan.latitude, plan.longitude},
                        true, zero, this::next, new Tell());
                f.open(plan.path, plan.fd);
                f.onLost(this::lost);
                film = f;
            }
            comeUp(w, h);
            words();
        } catch (IOException | RuntimeException e) {
            FLog.e(TAG, "The cameras have nothing to draw into", e);
            throw new IllegalStateException("This take cannot begin", e);
        }
    }

    /** What a browser was promised, or what the person set. */
    private int bits(boolean watched) {
        if (!watched) return prefs.getCurrentBitrate();
        SharedPreferences p = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        int set = p.getInt("stream_bitrate", -1);
        return set > 0 ? set : STREAM_BITS;
    }

    private void comeUp(int w, int h) {
        FilmPainter p = FilmPainter.make(context, pictures.surface(), plan.orientation, plan.sensorTurn, plan.w, plan.h, false);
        hold = new PhoneHold(context);
        p.setHold(hold);
        p.setStamps(this::stamp);
        p.setFrontVideoMirrorEnabled(mirrored);
        p.setGadgetSource(gadgets);
        p.setEncoderDimensions(w, h);
        p.setOnFrameAvailableListener(this::pictureCame);

        DrawingThread d = new DrawingThread("CameraTake");
        drawing = d;
        d.comeUp(p, x -> {
            if (plan.both != null) x.initializePiP(plan.both);
            Surface shown = page;
            if (shown != null && shown.isValid()) x.setPreviewSurface(shown);
        });
        camera = p.getCameraInputSurface();
        camera2 = plan.both == null ? null : p.getSecondaryCameraInputSurface();
        if (camera == null || !camera.isValid()) throw new IllegalStateException("Nothing for the camera to draw into");
    }

    @Override @Nullable public Surface getCameraInputSurface() { return camera; }

    @Override @Nullable public Surface getSecondaryCameraInputSurface() { return camera2; }

    // ---- drawing

    /** On the drawing thread, or a camera's. */
    private void pictureCame() {
        DrawingThread d = drawing;
        if (d == null || !filming && !showing) {
            cc.joycreator.record.TakeTimes.mark("a picture came and was not asked for: drawing " + (d != null) + ", filming " + filming + ", showing " + showing);
            return;
        }
        d.draw(p -> {
            if (filming) p.renderFrame(plan.both != null);     // two cameras: whichever came, both are drawn
            else if (showing) p.renderPreviewOnlyFrame();
        });
    }

    private void withPainter(Consumer<FilmPainter> does) {
        DrawingThread d = drawing;
        if (d != null) d.with(does);
    }

    /** The time a picture gets in the film; below 0 it is from a pause. On the drawing thread. */
    private long stamp(long given) {
        if (take.paused()) return -1;
        long now = System.nanoTime();
        take.startIfNew(now);
        long taken = given == lastGiven ? now : TakeClock.pictureTime(given, now, SystemClock.elapsedRealtimeNanos());
        lastGiven = given;
        if (taken < 0) taken = now;     // a camera with a clock of its own
        if (!take.in(taken)) return -1;
        lastAt = Math.max(take.at(taken), lastAt + 1);
        return lastAt * 1000;
    }

    @Override public void renderBlackFrame() {
        if (filming) withPainter(p -> {
            if (filming) p.renderBlackFrame();
        });
    }

    @Override public void capturePhotoFrame(@Nullable Photo to) {
        if (to == null) return;
        DrawingThread d = drawing;
        boolean can = d != null && (filming || showing) && d.post(() -> {
            Bitmap seen = null;
            FilmPainter p = d.painter();
            try {
                if (p != null && !over) seen = p.photo();
                if (seen != null && GLRecordingPipeline.isClearlyBlankFrame(seen)) {
                    seen.recycle();
                    seen = null;
                }
            } catch (RuntimeException e) {
                FLog.w(TAG, "no photo", e);
            }
            to.onCaptured(seen);
        });
        if (!can) to.onCaptured(null);
    }

    // ---- the stamp's lines, asked for on the app's own thread

    private final Runnable everySecond = new Runnable() {
        @Override public void run() {
            if (over || !filming && !showing) return;
            words();
            main.postDelayed(this, WORDS_MS);
        }
    };

    private void keepWords() {
        main.removeCallbacks(everySecond);
        main.post(everySecond);
    }

    private void words() {
        try {
            String now = plan.words.getWatermarkText();
            withPainter(p -> p.setWatermarkText(now == null ? "" : now));
        } catch (RuntimeException e) {
            FLog.w(TAG, "The stamp keeps its old words", e);
        }
    }

    @Override public void updateWatermark() { words(); }

    // ---- the take

    @Override public synchronized void startRecording() {
        if (filming || over) return;
        cc.joycreator.record.TakeTimes.begin("ours");
        try {
            if (drawing == null) prepareSurfaces();
            TakeFilm f = film;
            if (f == null || pictures == null) throw new IllegalStateException("There is no file to film into");
            if (hold != null) hold.keep();
            filmless = FilmWatch.filmless();
            TakeSound s = prefs.isRecordAudioEnabled() ? microphone(f) : null;
            take.start(System.nanoTime());
            pictures.start(f, at -> filmless ? -1 : at);
            if (s != null) s.start(f);
            gadgets.start(true);
            cc.joycreator.record.TakeTimes.slowStart();
            filming = true;
            cc.joycreator.record.TakeTimes.mark("the take says it films");
            keepWords();
            // A camera that gave a picture before this moment tells of no other until that one is taken in: take it now.
            pictureCame();
        } catch (RuntimeException e) {
            FLog.e(TAG, "The take did not begin", e);
            stopRecording();
        }
    }

    /** Ready to listen; null when this phone cannot, and then the film is without. */
    @Nullable private TakeSound microphone(TakeFilm f) {
        AudioDeviceInfo chosen = Microphone.chosen(context);
        int rate = prefs.getAudioSamplingRate();
        TakeSound s = new TakeSound(context, rate, CHANNELS, prefs.getAudioBitrate(),
                any -> Microphone.open(context, rate, CHANNELS, any ? null : chosen, chosen != null),
                RecorderSays.microphone(context), this::heard, take);
        s.listenInPause(ear != null);
        try {
            s.open();
        } catch (IOException e) {
            FLog.e(TAG, "This take has no sound", e);
            s.finish();
            f.withoutSound();
            RecorderSays.warn(context, R.string.mic_gives_nothing);
            return null;
        }
        sound = s;
        route = new SoundRoute(context, Microphone.bluetooth(chosen), true);
        route.take();
        return s;
    }

    private void heard(byte[] pcm, int n, boolean inPause, long heardAt) {
        Ear e = ear;
        if (e != null) e.onSound(pcm, n);
        if (!inPause && gadgets.wantsPcm()) gadgets.onPcm(pcm, n);
    }

    @Override public void setSoundListener(@Nullable Ear listener) {
        ear = listener;
        TakeSound s = sound;
        if (s != null) s.listenInPause(listener != null);
    }

    @Override public boolean hasMicrophone() {
        TakeSound s = sound;
        return s != null && s.has();
    }

    @Override public synchronized void pauseRecording() {
        if (!filming || over) return;
        take.pause(System.nanoTime());
        filming = false;
        TakeSound s = sound;
        if (s != null) s.pause();
        FLog.i(TAG, "Pause: " + film);
    }

    @Override public synchronized void resumeRecording() {
        if (filming || over || film == null || pictures == null) return;
        take.resume(System.nanoTime());
        TakeSound s = sound;
        if (s != null) s.resume();
        filming = true;
        pictures.askWhole();
        keepWords();
        pictureCame();
        FLog.i(TAG, "Goes on: " + film);
    }

    @Override public void startPreviewOnlyRendering() {
        if (over) return;
        showing = true;
        if (!filming) gadgets.start(false);
        keepWords();
        pictureCame();
    }

    @Override public void stopPreviewOnlyRendering() {
        showing = false;
        if (!filming) gadgets.stop();
    }

    // ---- the files

    private final class Tell implements TakeFilm.Tell {
        @Override public void cut(int number) {
            if (plan.files != null) plan.files.onSegmentCut(number);
        }

        @Override public void whole() {
            PictureMaker p = pictures;
            if (p != null) p.askWhole();
        }

        @Override public void silent() { RecorderSays.warn(context, R.string.mic_gives_nothing); }
    }

    /** On the files' thread. */
    private FileOutputStream next(int number) throws IOException {
        nextPath = null;
        nextFd = null;
        if (plan.files != null) plan.files.onSegmentRollover(number);
        if (nextFd != null) return new FileOutputStream(nextFd);
        if (nextPath != null) return new FileOutputStream(nextPath);
        throw new IOException("There is no next file");
    }

    @Override public void setNextOutput(@Nullable String path, @Nullable FileDescriptor fd) {
        nextPath = path;
        nextFd = fd;
    }

    @Override public void setWriteFailureListener(@Nullable Runnable listener) { writeFailureListener = listener; }

    private void lost() {
        Runnable l = writeFailureListener;
        if (l != null) l.run();
    }

    @Override public long picturesWritten() {
        TakeFilm f = film;
        return f == null ? 0 : f.pictures();
    }

    @Override @NonNull public RecordingClock clockForSecondFile() { return new RecordingClock(take, zero); }

    // ---- the end

    @Override public void stopRecording() {
        long now = System.nanoTime();
        boolean was = filming;
        if (over) return;
        over = true;
        DrawingThread early = drawing;
        if (early != null) early.enough();      // whoever waits for the drawing part to come up waits no longer
        synchronized (this) {
            // The clock rests from now on, so what was heard later is left out, and what was heard before is not.
            take.pause(now);
            filming = showing = false;
            main.removeCallbacks(everySecond);
            main.removeCallbacks(putPage);
            TakeSound s = sound;
            if (s != null) s.stopAt(now, was);
            gadgets.stop();
            if (hold != null) hold.disable();

            DrawingThread d = drawing;
            if (d != null) d.stop();
            TakeFilm f = film;
            if (pictures != null) pictures.finish(lastAt >= 0);
            if (s != null) s.finish();
            if (route != null) route.giveBack();
            if (was) EngineWait.closing();      // a take; the picture between takes has no film to close
            if (f != null) f.end();

            if (d != null) d.free(pictures);
            else if (pictures != null) pictures.release();
            drawing = null;
            camera = camera2 = page = null;
        }
    }

    @Override public void leaveBehind() {
        SoundRoute r = route;
        if (r != null) r.giveBack();
        TakeFilm f = film;
        if (f != null) f.noMoreOnRemote();
    }

    // ---- the page

    private final Runnable putPage = () -> setPreviewSurfaceImmediate(page);

    @Override public void setPreviewSurface(@Nullable Surface to) {
        page = to;
        main.removeCallbacks(putPage);
        main.postDelayed(putPage, PAGE_MS);
    }

    @Override public void setPreviewSurfaceImmediate(@Nullable Surface to) {
        page = to;
        main.removeCallbacks(putPage);
        withPainter(p -> {
            if (to != null && to.isValid()) p.setPreviewSurface(to);
            else p.releasePreviewEGL();
        });
        pictureCame();
    }

    @Override public void releasePreviewResources() {
        now(FilmPainter::releasePreviewEGL);
    }

    // ---- how it is drawn

    private void now(Consumer<FilmPainter> does) {
        DrawingThread d = drawing;
        FilmPainter p = d == null ? null : d.painter();
        if (p != null) does.accept(p);
    }

    @Override public void setCameraSize(int w, int h) { now(p -> p.setCameraSize(w, h)); }

    @Override public void setSecondCameraSize(int w, int h) { now(p -> p.setSecondCameraSize(w, h)); }

    @Override public void setShowAll(boolean all) { now(p -> p.setShowAll(all)); }

    @Override public void setExposureCompensation(float stops) { now(p -> p.setExposureCompensation(stops)); }

    @Override public void setCamerasSwapped(boolean swapped) { now(p -> p.setCamerasSwapped(swapped)); }

    @Override public void setSecondaryInRecording(boolean in) { now(p -> p.setPipInRecording(in)); }

    @Override public void onlyOneLeft() { now(FilmPainter::setOnlyOne); }

    @Override public void setFrontVideoMirrorEnabled(boolean on) {
        mirrored = on;
        withPainter(p -> p.setFrontVideoMirrorEnabled(on));
        pictureCame();
    }

    @Override public void updateConfig(@NonNull DualCameraConfig config) {
        plan.both = config;
        now(p -> p.updatePipConfig(config));
    }

    @Override public int getVideoWidth() { return plan.w; }

    @Override public int getVideoHeight() { return plan.h; }
}
