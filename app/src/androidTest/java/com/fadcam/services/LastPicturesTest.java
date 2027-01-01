package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.RecordingClock;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.encoding.WebcamEncoderPipeline;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CAP-webcamtail: the last pictures before Stop. What an encoder was given last is held against what came into the film last, both
 * on the take's own clock. The webcam's film first by itself, with pictures this test draws and counts (no camera that could be
 * slow), then in a real take; the screen's and the camera's films, by both recorders.
 */
@RunWith(AndroidJUnit4.class)
public class LastPicturesTest {
    private static final String TAG = "LastPictures";
    /** Less than two pictures at 30 a second. */
    private static final double MOST_GONE = 0.06;
    private TakeTrouble t;
    private File own;
    private boolean webcamWas;
    private int encodersWere = -1;

    @Before public void ready() {
        t = new TakeTrouble();
        own = new File(t.rig.app.getCacheDir(), "TEST_last_pictures.mp4");
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        own.delete();
        WebcamEncoderPipeline.endlessForTest = false;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    /** An encoder that keeps up. */
    @Test public void webcamFilmSmall() throws Exception { drawn(320, 240, (film, clock) -> { }); }

    /** One that does not. */
    @Test public void webcamFilmLarge() throws Exception { drawn(1280, 960, (film, clock) -> { }); }

    /** Its end mark never comes: the film is closed after 3 s with what it has, which is all of it. */
    @Test public void webcamWithoutAnEndMark() throws Exception {
        WebcamEncoderPipeline.endlessForTest = true;
        long took = drawn(320, 240, (film, clock) -> { });
        assertTrue("it waits 3 s and no longer: " + took, took > 2500 && took < 5000);
    }

    /** Android ends the recorder, and the screen's film has left a second of the time there is. */
    @Test public void webcamWithASecondLeft() throws Exception {
        WebcamEncoderPipeline.endlessForTest = true;
        long took = drawn(320, 240, (film, clock) -> film.endBy(SystemClock.elapsedRealtime() + 1000));
        assertTrue("it takes more than what is left: " + took, took < 2500);
    }

    /** Told to end, and only then the clock stops, as our screen recorder stops it: nobody lets the encoder rest before it is done. */
    @Test public void webcamToldBeforeTheScreen() throws Exception {
        long took = drawn(1280, 960, (film, clock) -> {
            film.askToEnd();
            clock.pause();
            SystemClock.sleep(500);
        });
        assertTrue("its end mark did not come: " + took, took < 2900);
    }

    /** Stopped in a pause: the encoder rests, and still comes to its end. */
    @Test public void webcamStoppedInAPause() throws Exception {
        long took = drawn(320, 240, (film, clock) -> {
            clock.pause();
            SystemClock.sleep(1500);
        });
        assertTrue("its end mark did not come: " + took, took < 4400);
    }

    private interface HowItStops { void stop(WebcamEncoderPipeline film, RecordingClock clock); }

    @Test public void webcamInATake() throws Exception {
        t.smallScreen();
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
        ScreenFilm screen = screen(false);
        Object webcam = TakeTrouble.field(TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work"), "webcam");
        Object film = TakeTrouble.field(webcam, "film"), stream = TakeTrouble.field(film, "stream");
        Field it = FloatingWebcamService.class.getDeclaredField("instance");
        it.setAccessible(true);
        TextureView page = (TextureView) TakeTrouble.field(it.get(null), "previewView");
        RecordingClock clock = screen.getRecordingClock();

        // The camera gives the page and the film the same pictures: the last one the page has, the encoder was given too.
        long seen = page.getSurfaceTexture().getTimestamp(), now = System.nanoTime();
        double given = clock.newStream().videoPtsUs(seen / 1000) / 1e6, stop = clock.take().at(now) / 1e6;
        TakeTrouble.call(webcam, "finish", new Class<?>[0]);
        double written = (long) TakeTrouble.field(stream, "last") / 1e6;
        long took = (System.nanoTime() - now) / 1_000_000;
        end(false);
        Log.i(TAG, "both films: " + t.kept());
        says("webcam in a take", given, written, took, String.format(Locale.US, "stopped at %.3f s", stop));
    }

    @Test public void oldScreen() throws Exception { screenFilm(true); }

    @Test public void oursScreen() throws Exception { screenFilm(false); }

    @Test public void oldCamera() throws Exception { cameraFilm(true); }

    @Test public void oursCamera() throws Exception { cameraFilm(false); }

    /** Numbered pictures, 30 a second or as fast as they are taken, straight into the webcam's film. */
    private long drawn(int w, int h, HowItStops before) throws Exception {
        RecordingClock clock = new RecordingClock();
        WebcamEncoderPipeline film = new WebcamEncoderPipeline.Builder().setSize(w, h).setVideoConfig(30, 4_000_000)
                .setRecordingClock(clock).setOutputFile(own.getAbsolutePath()).build();
        Object stream = TakeTrouble.field(film, "stream");
        Surface into = film.getInputSurface();
        clock.start();
        film.startRecording();
        // Dots of 8 x 8: finer ones in the small film are more than the emulator's encoder has room for in one picture, and it breaks.
        int across = w / 8, down = h / 8;
        Bitmap noise = Bitmap.createBitmap(across, down, Bitmap.Config.ARGB_8888);
        int[] dots = new int[across * down];
        Random any = new Random(1);
        Paint ink = new Paint();
        ink.setColor(Color.WHITE);
        ink.setTextSize(h / 4f);
        List<Long> given = new ArrayList<>();
        long began = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() < began + 6000) {
            for (int i = 0; i < dots.length; i++) dots[i] = any.nextInt() | 0xff000000;
            noise.setPixels(dots, 0, across, 0, 0, across, down);
            long at = clock.take().at(System.nanoTime());       // before it is given: no later than the time the encoder gets
            Canvas c = into.lockHardwareCanvas();
            c.drawBitmap(noise, null, new Rect(0, 0, w, h), null);
            c.drawText(String.valueOf(given.size() + 1), w / 4f, h / 2f, ink);
            into.unlockCanvasAndPost(c);
            given.add(at);
            long rest = began + given.size() * 1000L / 30 - SystemClock.elapsedRealtime();
            if (rest > 0) SystemClock.sleep(rest);
        }
        long now = System.nanoTime();
        before.stop(film, clock);
        film.stopRecording();
        long took = (System.nanoTime() - now) / 1_000_000;
        long last = (long) TakeTrouble.field(stream, "last");
        SystemClock.sleep(1000);
        TakeTrouble.Piece p = TakeTrouble.read(own.getName(), own.length(), x -> x.setDataSource(own.getAbsolutePath()));
        int gone = 0;
        for (long at : given) if (at > last) gone++;
        String what = String.format(Locale.US, "webcam's film %d x %d: %d pictures given, %d written; missing at the end %d (%.3f s), elsewhere %d; Stop took %d ms; %s",
                w, h, given.size(), p.pictures, gone, (given.get(given.size() - 1) - last) / 1e6, given.size() - p.pictures - gone, took, p);
        Log.i(TAG, what);
        assertEquals("LOST at the end: " + what, 0, gone);
        return took;
    }

    private ScreenFilm screen(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        move();
        SystemClock.sleep(3000);
        move();
        return (ScreenFilm) TakeTrouble.film(false);
    }

    private void screenFilm(boolean old) throws Exception {
        ScreenFilm film = screen(old);
        RecordingClock clock = film.getRecordingClock();
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(400);     // it is still moving
        long drawn = (long) TakeTrouble.field(clock, "lastDrawn"), now = System.nanoTime();
        double given = clock.newStream().videoPtsUs(drawn / 1000) / 1e6, stop = clock.take().at(now) / 1e6;
        film.stopRecording();       // as the service does; what was drawn since then is not counted
        long took = (System.nanoTime() - now) / 1_000_000;
        double written = (long) TakeTrouble.field(TakeTrouble.field(clock, "primary"), "last") / 1e6;
        end(false);
        says((old ? "old" : "ours") + ", the screen", given, written, took, String.format(Locale.US, "stopped at %.3f s", stop));
    }

    private void cameraFilm(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(true, true);
        t.filming();
        SystemClock.sleep(5000);
        Object film = TakeTrouble.film(true), file = old ? film : TakeTrouble.field(film, "film");
        long now = System.nanoTime();
        end(true);
        long took = (System.nanoTime() - now) / 1_000_000;
        double given = (long) TakeTrouble.field(film, old ? "lastPictureUs" : "lastAt") / 1e6;
        double written = (long) TakeTrouble.field(file, old ? "lastVideoPts" : "lastPicture") / 1e6;
        says((old ? "old" : "ours") + ", the camera", given, written, took, "with the service's own end");
    }

    private void says(String who, double given, double written, long took, String more) {
        String what = String.format(Locale.US, "%s: the last picture given is at %.3f s, the last one written at %.3f s, %.3f s are gone; %s, which took %d ms",
                who, given, written, Math.max(0, given - written), more, took);
        Log.i(TAG, what);
        assertTrue("nothing was given: " + what, given > 3);
        assertTrue("LOST at the end: " + what, given - written < MOST_GONE);
    }

    private void end(boolean camera) throws Exception {
        t.go(camera, false);
        assertTrue("the take does not end", t.until(40, () -> !(camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress())));
        SystemClock.sleep(5000);
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }

    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
