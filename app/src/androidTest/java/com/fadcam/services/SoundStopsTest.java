package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.MediaCodec;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * CAP-sounddies: Android's encoder for the sound breaks in the middle of a take. It is stopped behind the recorder's back, so
 * whoever gives it sound or takes some from it gets Android's own error, as when it breaks by itself. The app stays, the film is
 * whole up to Stop, the sound before the break is in it, and the person is told at once.
 */
@RunWith(AndroidJUnit4.class)
public class SoundStopsTest {
    private static final String TAG = "SoundStops";
    private TakeTrouble t;
    /** What would have closed the app; the test holds it back to go on and look at the film. */
    private final AtomicReference<String> closed = new AtomicReference<>();
    private Thread.UncaughtExceptionHandler was;
    private int encodersWere = -1;
    private boolean webcamWas;

    @Before public void ready() throws Exception {
        t = new TakeTrouble();
        was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            Log.e(TAG, "THE APP WOULD HAVE CLOSED, thread " + thread.getName(), e);
            closed.compareAndSet(null, thread.getName() + ": " + e + " at " + (e.getStackTrace().length > 0 ? last(e) : "?"));
        });
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    /** The app's own line it came from. */
    private static String last(Throwable e) {
        for (StackTraceElement s : e.getStackTrace()) if (s.getClassName().startsWith("com.fadcam.fadrec")) return s.toString();
        return e.getStackTrace()[0].toString();
    }

    @After public void back() throws Exception {
        if (t == null) return;
        try {
            t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
            t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
            if (encodersWere != -1) encoders().setInt(null, encodersWere);
            t.back();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
    }

    /** The old screen recorder, broken after three seconds. */
    @Test public void oldScreen() throws Exception {
        begin(true);
        SystemClock.sleep(3000);
        breakIt(screen());
        told("sound_stopped");
        move();
        move();
        end();
        film(t.kept(), 1, 2, 7);
        assertEquals("told once", 1, times("sound_stopped"));
    }

    /** Broken, and stopped in the same moment: the end of the take asks the dead encoder for its last sound. */
    @Test public void oldScreenAsItStops() throws Exception {
        begin(true);
        SystemClock.sleep(3000);
        move();
        breakIt(screen());
        end();
        List<TakeTrouble.Piece> all = t.kept();
        film(all, 1, 2, 4);
        assertTrue("the pictures do not go to the end: " + all, all.get(0).pictureTo > all.get(0).soundTo - 2);
    }

    /** The take goes on in a second file after the break. */
    @Test public void oldScreenNextFile() throws Exception {
        t.pieces(50);       // it may be split; how full the file is, the test says itself
        begin(true);
        SystemClock.sleep(3000);
        Object film = screen();
        breakIt(film);
        SystemClock.sleep(1500);
        Field most = film.getClass().getDeclaredField("maxFileSizeBytes");
        most.setAccessible(true);
        long had = most.getLong(film);
        most.setLong(film, 1);
        assertTrue("no second file", t.until(20, () -> {
            move();
            return t.rig.fresh().size() > 1;
        }));
        most.setLong(film, had);
        move();
        move();
        end();
        List<TakeTrouble.Piece> all = t.kept();
        survived();
        all.sort(java.util.Comparator.comparingInt(x -> x.name.contains(" part ") ? Integer.parseInt(x.name.replaceAll(".* part (\\d+).*", "$1")) : 1));
        assertTrue("two files at least: " + all, all.size() >= 2);
        assertTrue("LOST, the first: " + all, all.get(0).soundTo > 2 && all.get(0).pictures > 3);
        assertTrue("LOST, the last: " + all, all.get(all.size() - 1).pictures > 3 && all.get(all.size() - 1).pictureTo > 1);
    }

    /** Muted there is nothing to miss; unmuted there is, and then it is said. */
    @Test public void oldScreenMuted() throws Exception {
        begin(true);
        SystemClock.sleep(3000);
        com.fadcam.fadrec.encoding.ScreenFilm film = (com.fadcam.fadrec.encoding.ScreenFilm) screen();
        film.setAudioMuted(true);
        SystemClock.sleep(500);
        breakIt(film);
        SystemClock.sleep(3000);
        assertFalse("told although it is muted: " + t.rig.heard(), t.heard("sound_stopped"));
        film.setAudioMuted(false);
        told("sound_stopped");
        end();
        film(t.kept(), 1, 2, 4);
    }

    /** Ours: the picture goes on, and the cause it says is the right one. */
    @Test public void oursScreen() throws Exception {
        begin(false);
        SystemClock.sleep(3000);
        ((MediaCodec) TakeTrouble.field(TakeTrouble.field(screen(), "sound"), "encoder")).stop();
        told("sound_stopped");
        move();
        move();
        end();
        film(t.kept(), 1, 2, 7);
        assertFalse("the wrong cause: " + t.rig.heard(), t.heard("mic_gave_nothing"));
        assertEquals("told once", 1, times("sound_stopped"));
    }

    /** The webcam's own film beside the old recorder's loses its sound; the screen's does not. */
    @Test public void webcamBesideOld() throws Exception { webcam(true); }

    /** The same beside ours. */
    @Test public void webcamBesideOurs() throws Exception { webcam(false); }

    private void webcam(boolean old) throws Exception {
        t.smallScreen();
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
        begin(old);
        SystemClock.sleep(4000);
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        Object film = old ? TakeTrouble.field(work, "webcamPipeline") : TakeTrouble.field(TakeTrouble.field(work, "webcam"), "film");
        breakIt(film);
        told("webcam_sound_stopped");
        assertFalse("the screen's sound goes on: " + t.rig.heard(), t.heard("sound_stopped"));
        for (int i = 0; i < 4; i++) move();     // a slow machine has the last pictures still in the encoder as the film ends
        end();
        survived();
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("two films: " + all, 2, all.size());
        boolean first = all.get(0).name.contains("webcam");
        TakeTrouble.Piece cam = all.get(first ? 0 : 1), screen = all.get(first ? 1 : 0);
        assertTrue("LOST, the webcam's: " + cam, cam.pictures > 20 && cam.pictureTo > 8 && cam.soundTo > 2 && cam.soundTo < cam.pictureTo - 3);
        assertTrue("LOST, the screen's: " + screen, screen.pictures > 3 && screen.soundTo > 8 && screen.soundHole < 1);
        assertEquals("told once", 1, times("webcam_sound_stopped"));
        // the screen's own sentence goes first, when a slow machine lost some of its sound too
        assertTrue("Saved does not say it: " + t.rig.heard(), t.heard("webcam_sound_partway") || t.heard("sound_missing_seconds") || t.heard("sound_almost_none"));
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }

    private void begin(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        move();
    }

    private static Object screen() throws Exception { return TakeTrouble.film(false); }

    private void breakIt(Object film) throws Exception {
        assertFalse("it had sound that broke before", closed.get() != null);
        MediaCodec encoder = (MediaCodec) TakeTrouble.field(film, "audioEncoder");
        try {
            encoder.stop();
        } catch (IllegalStateException e) {     // the app's own threads were in it: it is broken all the same
            Log.i(TAG, "the encoder broke as it was stopped", e);
        }
        Log.i(TAG, "the sound's encoder is broken: " + film.getClass().getSimpleName());
    }

    private void end() throws Exception {
        t.go(false, false);
        boolean ended = t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
        SystemClock.sleep(4000);
        assertTrue("the take does not end; closed by " + closed, ended);
    }

    private void told(String words) throws Exception {
        boolean yes = t.until(2, () -> t.heard(words));
        assertTrue("nobody was told at once: " + t.rig.heard() + ", closed by " + closed, yes);
    }

    private void survived() { assertEquals("the app would have closed", null, closed.get()); }

    private void film(List<TakeTrouble.Piece> all, int files, double sound, double picture) {
        survived();
        assertEquals("one take: " + all, files, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("LOST: " + p, p.pictures > 3 && p.soundTo > sound && p.pictureTo > picture);
    }

    private int times(String words) {
        int n = 0;
        for (String w : t.rig.heard().split(" ")) if (w.equals(words)) n++;
        return n;
    }

    /** A still screen sends no pictures. */
    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
