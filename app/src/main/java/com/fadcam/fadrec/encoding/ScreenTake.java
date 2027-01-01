package com.fadcam.fadrec.encoding;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.Microphone;
import com.fadcam.media.PictureMaker;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.SoundRoute;
import com.fadcam.media.TakeFilm;
import com.fadcam.media.TakeSound;
import com.fadcam.opengl.DrawingThread;
import com.fadcam.opengl.FilmPainter;
import com.fadcam.ui.faditor.audio.AudioLatency;
import com.fadcam.vislab.audio.RecordingTap;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Joy Creator's own {@link ScreenFilm}. The screen draws into the painter, which lays it into the film with its stamp; when
 * the painter will not come up the screen draws into the film itself, plain but filmed.
 */
final class ScreenTake implements ScreenFilm {
    private static final String TAG = "ScreenTake";
    private static final int RATE = Constants.DEFAULT_AUDIO_SAMPLING_RATE;
    /** A still screen gives no pictures, and players take a piece of film without any for its end: it is drawn again. */
    private static final long STILL_MS = 1000, WORDS_MS = 1000;
    /** The phone's own sound is handed over before its way to the speaker, but every app times its picture by when it is heard there. */
    private static final long TO_THE_SPEAKER = 60_000_000L, TO_BLUETOOTH = 180_000_000L;

    private final Plan plan;
    private final Context context;
    private final RecordingClock clock = new RecordingClock();
    private final PictureMaker pictures;
    private final TakeFilm film;
    private final DrawingThread drawing = new DrawingThread("ScreenTake");
    private final ScreenShape shape;
    /** False: the painter did not come up. */
    private boolean painted;
    @Nullable private volatile TakeSound sound;
    @Nullable private SoundRoute route;
    @Nullable private VirtualDisplay display;
    @Nullable private Surface into;

    private volatile boolean recording, over;
    /** A test says that no picture reaches the film. */
    private volatile boolean filmless;
    private volatile boolean muted;
    @Nullable private volatile AudioTap tap;
    @Nullable private volatile LookTap look;
    @Nullable private volatile Runnable writeFailureListener;

    /** The file that is written now, and for the one before how it is to play. */
    @Nullable private volatile String path;
    @Nullable private volatile FileDescriptor fd;
    private volatile int turnBefore;
    private long wordsAt;

    ScreenTake(@NonNull Plan plan) throws IOException {
        this.plan = plan;
        context = plan.context;
        path = plan.path;
        fd = plan.fd;
        display = plan.display;
        PictureMaker made;
        try {
            made = PictureMaker.screen(context, plan.w, plan.h, plan.fps, plan.bits);
        } catch (IOException | RuntimeException e) {
            drawing.stop();
            throw e;
        }
        pictures = made;
        shape = new ScreenShape(context, pictures.width(), pictures.height(), plan.fill, this::turned);
        film = new TakeFilm(plan.sound != null, plan.files == null ? 0 : plan.most, 1, null, false, clock.zero(), this::next, new Tell());
        try {
            film.open(path, fd);
            film.onLost(this::lost);
            comeUp();
            if (plan.sound != null) sound = listener(plan.sound);
        } catch (IOException | RuntimeException e) {
            release();
            throw e;
        }
    }

    private void comeUp() {
        try {
            FilmPainter p = FilmPainter.make(context, pictures.surface(), "portrait", 0, pictures.width(), pictures.height(), true);
            p.setStamps(clock::stamp);
            p.setOnFrameAvailableListener(this::pictureCame);
            drawing.comeUp(p, x -> {
                shape.look();       // so that the very first picture is laid in right
                int[] cap = shape.captured();
                x.setScreenTurned(shape.sideways(), cap[0], cap[1]);
                words(x);
            });
            into = p.getCameraInputSurface();
            painted = into != null && into.isValid();
        } catch (RuntimeException e) {
            FLog.e(TAG, "The painter did not come up: the screen is filmed plain", e);
        }
    }

    // ---- the sound

    private TakeSound listener(String source) throws IOException {
        boolean phones = Constants.AUDIO_SOURCE_INTERNAL.equals(source) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        TakeSound s;
        if (phones) {
            boolean far = "Bluetooth".equals(AudioLatency.activeRouteName(context));
            s = new TakeSound(context, RATE, 1, Constants.DEFAULT_AUDIO_BITRATE, any -> phonesOwn(plan.screen), null, this::heard, clock.take())
                    .phones(TO_THE_SPEAKER + (far ? TO_BLUETOOTH : 0));
        } else {
            AudioDeviceInfo chosen = Microphone.chosen(context);
            route = new SoundRoute(context, Microphone.bluetooth(chosen), false);
            route.take();
            // Always as a microphone and never as a camera's: that one is turned towards what the camera sees.
            s = new TakeSound(context, RATE, 1, Constants.DEFAULT_AUDIO_BITRATE, any -> Microphone.open(context, RATE, 1, any ? null : chosen, true),
                    RecorderSays.microphone(context), this::heard, clock.take());
        }
        s.saidAfter().listenInPause(true);      // emptied, or what it heard in the pause would come after it
        s.open();
        return s;
    }

    @SuppressLint("MissingPermission")      // nobody films the screen with sound who was not asked for it
    @RequiresApi(Build.VERSION_CODES.Q)
    private static AudioRecord phonesOwn(MediaProjection screen) throws IOException {
        int least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r = new AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(new AudioPlaybackCaptureConfiguration.Builder(screen)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(Math.max(least * 2, RATE * 2)).build();       // a second
        if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
        r.release();
        throw new IOException("The phone does not hand over its own sound");
    }

    private void heard(byte[] pcm, int n, boolean inPause, long at) {
        if (inPause) return;
        AudioTap t = tap;
        if (t != null) t.onPcm(ByteBuffer.wrap(pcm, 0, n), n, at);
        LookTap l = look;
        if (l != null) l.onPcm(ByteBuffer.wrap(pcm, 0, n), n);
        RecordingTap.offer(ByteBuffer.wrap(pcm, 0, n), n, RATE);       // VisLab's floating visualiser
    }

    @Override public void setAudioMuted(boolean muted) {
        this.muted = muted;
        TakeSound s = sound;
        if (s != null) s.mute(muted);
    }

    @Override public void setAudioTap(@Nullable AudioTap tap) { this.tap = tap; }

    // ---- drawing

    private void pictureCame() {
        if (recording && !over) drawing.draw(p -> {
            words(p);
            p.renderFrame(false);
        });
    }

    /** The stamp's lines, once a second. On the drawing thread. */
    private void words(FilmPainter p) {
        long now = System.nanoTime() / 1_000_000L;
        if (plan.words == null || wordsAt != 0 && now - wordsAt < WORDS_MS) return;
        wordsAt = now;
        try {
            String text = plan.words.getWatermarkText();
            p.setWatermarkText(text == null ? "" : text);
        } catch (RuntimeException e) {
            FLog.w(TAG, "The stamp keeps its old words", e);
        }
    }

    private final Runnable still = new Runnable() {
        @Override public void run() {
            FilmPainter p = drawing.painter();
            if (over || !recording || p == null) return;
            long stands = clock.sinceDrawnMs();
            if (stands >= STILL_MS && !clock.isPaused()) {
                try {
                    words(p);
                    p.renderFrame(true);
                } catch (RuntimeException e) {
                    FLog.w(TAG, "The still screen could not be drawn again", e);
                }
                stands = 0;
            }
            drawing.handler().postDelayed(this, Math.max(100, STILL_MS - stands));
        }
    };

    @Override public boolean drawsStillScreens() { return painted; }

    /**
     * On the drawing thread. Up to Android 12 a running capture that gets another shape may go on drawing in the space both
     * shapes share; handed a new surface it begins afresh.
     */
    private void turned(boolean sideways, int w, int h) {
        FilmPainter p = drawing.painter();
        VirtualDisplay d = display;
        if (p == null || over) return;
        p.setScreenTurned(sideways, w, h);
        if (d == null) return;
        try {
            Surface fresh = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ? p.freshInput(w, h) : null;
            d.resize(w, h, plan.density);
            if (fresh == null) return;
            into = fresh;
            d.setSurface(fresh);
        } catch (RuntimeException e) {
            FLog.w(TAG, "The capture keeps its old shape", e);
        }
    }

    @Override public void setPreviewSurface(@Nullable Surface page, int w, int h) { drawing.with(p -> p.setPreviewSurface(page)); }

    @Override public void setLiveVisualizer(@Nullable FilmPainter.OverlayFrameSource source, @Nullable LookTap sound) {
        look = sound;
        drawing.with(p -> p.setVisualizerSource(source, source != null));
    }

    // ---- the take

    @Override public synchronized void startRecording() {
        if (recording || over) return;
        cc.joycreator.record.TakeTimes.begin("screen");
        filmless = FilmWatch.filmless();
        pictures.start(film, at -> filmless ? -1 : clock.videoPtsUs(at));
        capture();
        clock.start();
        TakeSound s = sound;
        if (s != null) {
            s.mute(muted);
            s.start(film);
        }
        cc.joycreator.record.TakeTimes.slowStart();
        recording = true;
        cc.joycreator.record.TakeTimes.mark("the take says it films");
        pictureCame();      // a picture of the screen that is already waiting: not left for the still-screen drawing a second later
        if (!painted) return;
        shape.follow(drawing.handler());
        drawing.handler().postDelayed(still, STILL_MS);
    }

    private void capture() {
        Surface to = painted ? into : pictures.surface();
        int[] cap = painted ? shape.captured() : new int[]{pictures.width(), pictures.height()};
        if (display != null) {
            display.resize(cap[0], cap[1], plan.density);
            display.setSurface(to);
            return;
        }
        display = plan.screen.createVirtualDisplay("ScreenRecording", cap[0], cap[1], plan.density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, to, null, null);
    }

    @Override public synchronized void pauseRecording() {
        if (!recording || clock.isPaused()) return;
        clock.pause();
        if (!painted) pictures.rest(true);      // what is drawn asks the clock itself
    }

    @Override public synchronized void resumeRecording() {
        if (!recording || !clock.isPaused()) return;
        clock.resume();
        if (painted) {
            drawing.with(p -> p.renderFrame(true));     // it may have changed in the pause and stand still now
        } else {
            pictures.rest(false);
            pictures.askWhole();
        }
    }

    // ---- the files

    private final class Tell implements TakeFilm.Tell {
        @Override public void cut(int number) { turnBefore = shape.endFile(); }

        @Override public void whole() { pictures.askWhole(); }

        @Override public void silent() { RecorderSays.warn(context, R.string.mic_gives_nothing); }
    }

    /** On the files' thread, when the one before is closed. */
    private FileOutputStream next(int number) throws IOException {
        ScreenShape.mark(turnBefore, path, fd);
        path = null;        // opened again it would be wiped
        fd = null;
        if (plan.files != null) plan.files.onSegmentRollover(number);
        FileDescriptor f = fd;
        String p = path;
        if (f != null) return new FileOutputStream(f);
        if (p == null) throw new IOException("There is no next file");
        File folder = new File(p).getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder for the next file");
        return new FileOutputStream(p);
    }

    @Override public void setNextOutputPath(@Nullable String path, @Nullable FileDescriptor fd) {
        this.path = path;
        this.fd = fd;
    }

    @Override public void setWriteFailureListener(@Nullable Runnable listener) { writeFailureListener = listener; }

    private void lost() {
        Runnable l = writeFailureListener;
        if (l != null) l.run();
    }

    @Override public long picturesWritten() { return film.pictures(); }

    @Override @NonNull public RecordingClock getRecordingClock() { return clock; }

    @Override @Nullable public com.fadcam.media.SoundTally soundTally() {
        TakeSound s = sound;
        return s == null ? null : s.tally();
    }

    // ---- the end

    @Override @Nullable public synchronized VirtualDisplay giveUpDisplay() {
        VirtualDisplay d = display;
        display = null;
        if (d != null) d.setSurface(null);
        return d;
    }

    @Override public void stopRecording() { release(); }

    /** While {@link #release} holds the lock on another thread. */
    @Override public void hurry() {
        TakeSound s = sound;
        if (s != null) s.hurry();
    }

    @Override public void release() {
        long now = System.nanoTime();
        synchronized (this) {
            if (over) return;
            boolean running = recording && !clock.isPaused();
            over = true;
            if (running) clock.pause();
            recording = false;
            TakeSound s = sound;
            if (s != null) s.stopAt(now, running);
            shape.stop();
            drawing.stop();
            if (display != null) display.setSurface(null);      // without the painter it draws into the film itself

            pictures.finish(film.pictures() > 0);
            if (s != null) s.finish();
            if (route != null) route.giveBack();
            film.end();
            ScreenShape.mark(shape.endFile(), path, fd);

            if (display != null) display.release();
            display = null;
            drawing.free(pictures);
        }
    }
}
