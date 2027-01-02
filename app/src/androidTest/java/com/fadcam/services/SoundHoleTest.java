package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.opengl.CameraFilm;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * CAP-soundhole: the thread that carries the sound stands still for eight seconds, as on a phone that is too busy, and the film
 * has a hole in its sound. Whoever filmed is told, once, by the end of the take at the latest.
 */
@RunWith(AndroidJUnit4.class)
public class SoundHoleTest {
    private static final String TAG = "SoundHole", WORDS = "sound_has_gaps";
    private static final long HELD_MS = 8000;
    private TakeTrouble t;
    private boolean webcamWas;
    private int encodersWere = -1;
    /** The thread has stood its eight seconds. */
    private final AtomicBoolean began = new AtomicBoolean(), stood = new AtomicBoolean();

    @Before public void ready() {
        t = new TakeTrouble();
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    @Test public void cameraOld() throws Exception { held(true, true, 1); }

    @Test public void cameraOurs() throws Exception { held(true, false, 1); }

    @Test public void screenOld() throws Exception { held(false, true, 1); }

    @Test public void screenOurs() throws Exception { held(false, false, 1); }

    /** The screen's film and the webcam's own: both have the hole, and it is one trouble. */
    @Test public void withWebcamOld() throws Exception { webcam(); held(false, true, 2); }

    @Test public void withWebcamOurs() throws Exception { webcam(); held(false, false, 2); }

    private void held(boolean camera, boolean old, int films) throws Exception {
        t.rig.recorder.want(old);
        t.go(camera, true);
        t.filming();
        assertTrue("not so many films", t.until(20, () -> t.rig.fresh().size() == films));
        SystemClock.sleep(3000);
        Object film = TakeTrouble.film(camera);
        if (camera) {
            CameraFilm.Ear was = (CameraFilm.Ear) TakeTrouble.field(film, film.getClass().getSimpleName().equals("CameraTake") ? "ear" : "soundListener");
            ((CameraFilm) film).setSoundListener((pcm, n) -> {
                if (was != null) was.onSound(pcm, n);
                hold();
            });
        } else {
            ScreenFilm.AudioTap was = (ScreenFilm.AudioTap) TakeTrouble.field(film, old ? "audioTap" : "tap");
            assertEquals("the webcam's film hears the screen's sound", films == 2, was != null);
            ((ScreenFilm) film).setAudioTap((pcm, n, at) -> {
                if (was != null) was.onPcm(pcm, n, at);
                hold();
            });
        }
        assertTrue("the sound's thread was never held", t.until(40, stood::get));
        SystemClock.sleep(5000);
        t.go(camera, false);
        assertTrue("the take does not end", t.until(40, () -> !(camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress())));
        SystemClock.sleep(4000);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (camera ? "camera, " : "screen, ") + (old ? "old: " : "ours: ") + all + ", said " + t.rig.heard());
        assertEquals("films: " + all, films, all.size());
        // The emulator's own sound encoders break now and then; then there is no sound to have a hole, and other words are said.
        for (TakeTrouble.Piece p : all) assertTrue("no hole in the sound, so this shows nothing: " + p + ", said " + t.rig.heard(), p.soundHole > 5);
        int told = 0;
        for (String w : t.rig.heard().split(" ")) if (w.equals(WORDS)) told++;
        assertEquals("told that sound is missing: " + t.rig.heard() + "; " + all, 1, told);
    }

    private void hold() {
        if (!began.compareAndSet(false, true)) return;
        SystemClock.sleep(HELD_MS);
        stood.set(true);
    }

    private void webcam() throws Exception {
        t.smallScreen();
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }
}
