package com.fadcam.opengl;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.AudioDeviceInfo;
import android.os.Handler;
import android.os.HandlerThread;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Joy Creator's own {@link CameraFilm}. One thread draws, whenever a camera has a new picture; the pictures' encoder, the
 * microphone and the sound's encoder each have a thread of their own ({@link PictureMaker}, {@link TakeSound}) and meet in
 * the {@link TakeFilm}. So a slow picture makes the film less smooth and never costs a word.
 */
public final class CameraTake implements CameraFilm {
    private static final String TAG = "CameraTake";
    private static final int CHANNELS = 2, STREAM_BITS = 5_000_000;
    private static final long WORDS_MS = 1000, PAGE_MS = 200, THREAD_MS = 300, THREAD_LATE_MS = 2500, SLOW_MS = 80, SAY_SLOW_MS = 3000;

    private final Plan plan;
    private final Context context;
    private final SharedPreferencesManager prefs;
    private final TakeClock take = new TakeClock();
    private final TakeZero.Shared zero = new TakeZero.Shared();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean asked = new AtomicBoolean();
    private final CaptureGadgets gadgets;

    private volatile boolean filming, showing, over;
    /** A test says that no picture reaches the film. */
    private volatile boolean filmless;

    @Nullable private HandlerThread thread;
    @Nullable private volatile Handler gl;
    @Nullable private volatile FilmPainter painter;
    @Nullable private volatile Surface camera, camera2, page;
    @Nullable private PictureMaker pictures;
    @Nullable private volatile TakeFilm film;
    @Nullable private volatile TakeSound sound;
    @Nullable private SoundRoute route;
    @Nullable private PhoneHold hold;
    @Nullable private volatile Ear ear;
    @Nullable private volatile Runnable writeFailureListener;
    private volatile boolean mirrored;

    @Nullable private String nextPath;
    @Nullable private FileDescriptor nextFd;
    private long lastGiven = Long.MIN_VALUE, lastAt = -1, slowSaid;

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
        if (over || painter != null) return;
        try {
            boolean upright = "portrait".equalsIgnoreCase(plan.orientation), turned = upright != plan.h > plan.w;
            int w = turned ? plan.h : plan.w, h = turned ? plan.w : plan.h;
            RemoteStreamManager browsers = RemoteStreamManager.getInstance();
            boolean watched = browsers.isStreamingEnabled();
            pictures = new PictureMaker(context, plan.codec.getMimeType(), w, h, plan.fps, bits(watched), watched);
            if (plan.path != null || plan.fd != null) {
                TakeFilm f = new TakeFilm(prefs.isRecordAudioEnabled(), plan.files == null ? 0 : plan.most, plan.number,
                        plan.latitude == null || plan.longitude == null ? null : new float[]{plan.latitude, plan.longitude},
                        true, zero, this::next, new Tell());
                f.open(plan.path, plan.fd);
                f.onLost(this::lost);
                film = f;
            }
            thread = new HandlerThread("CameraTake");
            thread.start();
            gl = new Handler(thread.getLooper());
            painter = comeUp(w, h);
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

    /** The part that draws, on its own thread. It may come up too late for whoever waits: then it lets go of itself again. */
    private FilmPainter comeUp(int w, int h) {
        FilmPainter p = FilmPainter.make(context, pictures.surface(), plan.orientation, plan.sensorTurn, plan.w, plan.h, false);
        hold = new PhoneHold(context);
        p.setHold(hold);
        p.setStamps(this::stamp);
        p.setFrontVideoMirrorEnabled(mirrored);
        p.setGadgetSource(gadgets);
        p.setEncoderDimensions(w, h);
        p.setOnFrameAvailableListener(this::pictureCame);

        CountDownLatch up = new CountDownLatch(1);
        AtomicBoolean decided = new AtomicBoolean();
        Throwable[] trouble = new Throwable[1];
        Handler g = gl;
        g.post(() -> {
            try {
                if (EngineWait.lateForTestMs > 0) SystemClock.sleep(EngineWait.lateForTestMs);
                p.initializeEGL();
                if (plan.both != null) p.initializePiP(plan.both);
                Surface shown = page;
                if (shown != null && shown.isValid()) p.setPreviewSurface(shown);
            } catch (RuntimeException | Error e) {
                trouble[0] = e;
            }
            if (!decided.compareAndSet(false, true)) p.release();
            up.countDown();
        });
        long wait = Looper.myLooper() == Looper.getMainLooper() ? Math.min(EngineWait.ON_MAIN_MS, EngineWait.ms) : EngineWait.ms;
        boolean ready = false, broken = false;
        for (long until = SystemClock.elapsedRealtime() + wait; !ready && !over && SystemClock.elapsedRealtime() < until; ) {
            try {
                ready = up.await(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                broken = true;
            }
        }
        if (broken) Thread.currentThread().interrupt();
        if (!ready && decided.compareAndSet(false, true)) throw new IllegalStateException("The drawing part did not come up in " + wait + " ms");
        if (trouble[0] != null) {
            p.release();
            throw new IllegalStateException("The drawing part did not come up", trouble[0]);
        }
        camera = p.getCameraInputSurface();
        camera2 = plan.both == null ? null : p.getSecondaryCameraInputSurface();
        if (camera == null || !camera.isValid()) {
            p.release();
            throw new IllegalStateException("Nothing for the camera to draw into");
        }
        return p;
    }

    @Override @Nullable public Surface getCameraInputSurface() { return camera; }

    @Override @Nullable public Surface getSecondaryCameraInputSurface() { return camera2; }

    // ---- drawing

    /** On the drawing thread, or a camera's. */
    private void pictureCame() {
        if ((filming || showing) && asked.compareAndSet(false, true) && !onGl(this::draw)) asked.set(false);
    }

    private boolean onGl(Runnable r) {
        Handler g = gl;
        return g != null && g.post(r);
    }

    private void withPainter(Consumer<FilmPainter> does) {
        onGl(() -> {
            FilmPainter p = painter;
            if (p == null || over) return;
            try {
                does.accept(p);
            } catch (RuntimeException e) {
                FLog.w(TAG, "drawing", e);
            }
        });
    }

    private void draw() {
        asked.set(false);
        FilmPainter p = painter;
        if (p == null || over) return;
        long since = SystemClock.elapsedRealtime();
        try {
            if (filming) p.renderFrame(plan.both != null);     // two cameras: whichever came, both are drawn
            else if (showing) p.renderPreviewOnlyFrame();
        } catch (RuntimeException e) {
            FLog.e(TAG, "A picture could not be drawn", e);
        }
        if (EngineWait.slowForTestMs > 0) SystemClock.sleep(EngineWait.slowForTestMs);
        long now = SystemClock.elapsedRealtime();
        if (now - since > SLOW_MS && now - slowSaid > SAY_SLOW_MS) {
            slowSaid = now;
            FLog.w(TAG, "a picture took " + (now - since) + " ms");
        }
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
        boolean can = painter != null && (filming || showing) && onGl(() -> {
            Bitmap seen = null;
            FilmPainter p = painter;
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
        try {
            if (painter == null) prepareSurfaces();
            TakeFilm f = film;
            if (f == null || pictures == null) throw new IllegalStateException("There is no file to film into");
            if (hold != null) hold.keep();
            filmless = FilmWatch.filmless();
            take.start(System.nanoTime());
            pictures.start(f, () -> !filmless);
            if (prefs.isRecordAudioEnabled()) listen(f);
            gadgets.start(true);
            filming = true;
            keepWords();
        } catch (RuntimeException e) {
            FLog.e(TAG, "The take did not begin", e);
            stopRecording();
        }
    }

    private void listen(TakeFilm f) {
        AudioDeviceInfo chosen = Microphone.chosen(context);
        int rate = prefs.getAudioSamplingRate();
        TakeSound s = new TakeSound(context, rate, CHANNELS, prefs.getAudioBitrate(),
                any -> Microphone.open(context, rate, CHANNELS, any ? null : chosen, chosen != null),
                RecorderSays.microphone(context), this::heard, take);
        s.listenInPause(ear != null);
        try {
            s.start(f);
            sound = s;
        } catch (IOException e) {
            FLog.e(TAG, "This take has no sound", e);
            s.finish();
            f.withoutSound();
            RecorderSays.warn(context, R.string.mic_gives_nothing);
            return;
        }
        route = new SoundRoute(context, Microphone.bluetooth(chosen));
        route.take();
    }

    private void heard(byte[] pcm, int n, boolean inPause) {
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
        over = true;            // whoever waits for the drawing part to come up waits no longer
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

            FilmPainter p = painter;
            HandlerThread t = thread;
            stopDrawing(p, t);
            TakeFilm f = film;
            if (pictures != null) pictures.finish(p != null && lastAt >= 0);
            if (s != null) s.finish();
            if (route != null) route.giveBack();
            if (f != null) f.end();

            if (t != null && !gone(t, THREAD_LATE_MS)) FLog.w(TAG, "The drawing thread is still busy");
            painter = null;
            gl = null;
            if (p != null) p.release();
            if (pictures != null) pictures.release();
            camera = camera2 = page = null;
        }
    }

    /** The picture in hand is still drawn; after it nothing is. */
    private void stopDrawing(@Nullable FilmPainter p, @Nullable HandlerThread t) {
        if (t == null) return;
        Handler g = gl;
        if (p != null && g != null) {
            g.removeCallbacksAndMessages(null);
            g.post(() -> {
                try {
                    p.releasePreviewEGL();      // the page may be closing
                    p.letGoOfThread();
                } catch (RuntimeException e) {
                    FLog.w(TAG, "The drawing thread would not let go", e);
                }
            });
        }
        t.quitSafely();
        gone(t, THREAD_MS);
    }

    private static boolean gone(HandlerThread t, long ms) {
        try {
            t.join(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !t.isAlive();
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
        FilmPainter p = painter;
        if (p != null) p.releasePreviewEGL();
    }

    // ---- how it is drawn

    private void now(Consumer<FilmPainter> does) {
        FilmPainter p = painter;
        if (p != null) does.accept(p);
    }

    @Override public void setCameraSize(int w, int h) { now(p -> p.setCameraSize(w, h)); }

    @Override public void setSecondCameraSize(int w, int h) { now(p -> p.setSecondCameraSize(w, h)); }

    @Override public void setShowAll(boolean all) { now(p -> p.setShowAll(all)); }

    @Override public void setExposureCompensation(float stops) { now(p -> p.setExposureCompensation(stops)); }

    @Override public void setCamerasSwapped(boolean swapped) { now(p -> p.setCamerasSwapped(swapped)); }

    @Override public void setSecondaryInRecording(boolean in) { now(p -> p.setPipInRecording(in)); }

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
