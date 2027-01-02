package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.opengl.CameraFilm;

import org.junit.After;
import org.junit.Before;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** A take whose sound stands still for a while, for {@link SoundHoleTest} and {@link SoundFillTest}. */
abstract class SoundHoleTake {
    static final String TAG = "SoundHole", WORDS = "sound_has_gaps";
    TakeTrouble t;
    private boolean webcamWas;
    private int encodersWere = -1;
    /** The thread has stood its time. */
    final AtomicBoolean began = new AtomicBoolean(), stood = new AtomicBoolean();

    @Before public void ready() {
        t = new TakeTrouble();
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        if (t == null) return;
        // The thread must be free and the film closed first: a service that is ended over its own film fails, and takes the other cases with it.
        if (began.get()) t.until(30, stood::get);
        if (t.rig.prefs.isRecordingInProgress()) t.go(true, false);
        t.until(40, () -> !films() && com.fadcam.media.FileLine.allWritten());
        com.fadcam.media.MicReader.feedForTest = null;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    /** Android's own reader loses count at a hole between two pieces, so the files are read by their boxes. */
    List<SoundInFile> inThem() throws Exception {
        List<SoundInFile> out = new java.util.ArrayList<>();
        for (java.io.File f : t.rig.fresh()) {
            SoundInFile s = SoundInFile.read(f);
            Log.i(TAG, f.getName() + ": " + s);
            out.add(s);
        }
        return out;
    }

    /** The camera's service is still there; it ends when its film is closed. */
    @SuppressWarnings("deprecation")
    boolean films() {
        android.app.ActivityManager m = (android.app.ActivityManager) t.rig.app.getSystemService(android.content.Context.ACTIVITY_SERVICE);
        for (android.app.ActivityManager.RunningServiceInfo s : m.getRunningServices(100)) {
            if (s.service.getClassName().equals(RecordingService.class.getName())) return true;
        }
        return false;
    }

    int told() {
        int n = 0;
        for (String w : t.rig.heard().split(" ")) if (w.equals(WORDS)) n++;
        return n;
    }

    void ended(boolean camera) throws Exception {
        assertTrue("the take does not end", t.until(40, () -> !(camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress())));
        SystemClock.sleep(4000);
    }

    /** A still screen sends no pictures. */
    void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }

    /** Whoever listens along holds the thread up, once. Gives what listened along before. */
    ScreenFilm.AudioTap listensAlong(boolean camera, boolean old) throws Exception {
        Object film = TakeTrouble.film(camera);
        if (camera) {
            CameraFilm.Ear was = (CameraFilm.Ear) TakeTrouble.field(film, old ? "soundListener" : "ear");
            ((CameraFilm) film).setSoundListener((pcm, n) -> {
                if (was != null) was.onSound(pcm, n);
                hold();
            });
            return null;
        }
        ScreenFilm.AudioTap was = (ScreenFilm.AudioTap) TakeTrouble.field(film, old ? "audioTap" : "tap");
        ((ScreenFilm) film).setAudioTap((pcm, n, at) -> {
            if (was != null) was.onPcm(pcm, n, at);
            hold();
        });
        return was;
    }

    volatile long holdMs = 14_000;

    void hold() {
        if (!began.compareAndSet(false, true)) return;
        SystemClock.sleep(holdMs);
        stood.set(true);
    }

    void webcam() throws Exception {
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

    static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }
}
