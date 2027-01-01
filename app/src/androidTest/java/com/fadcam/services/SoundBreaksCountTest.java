package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Counts how often Android's sound encoders break by themselves in takes with the webcam, so that two states of the app can be laid
 * side by side. Nothing is broken on purpose, and a break does not fail it: the numbers are in the log, one COUNT line a take.
 */
@RunWith(AndroidJUnit4.class)
public class SoundBreaksCountTest {
    private static final String TAG = "SoundBreaks";
    private TakeTrouble t;
    private int encodersWere = -1;
    private boolean webcamWas;
    private volatile boolean looking;
    /** The longest this program did not get its turn, in milliseconds: how the machine stood still. */
    private volatile long stood;

    @Before public void ready() {
        t = new TakeTrouble();
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        looking = false;
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    @Test public void fullOld() throws Exception { twice(true, false); }

    @Test public void fullOurs() throws Exception { twice(false, false); }

    @Test public void quarterOld() throws Exception { twice(true, true); }

    @Test public void quarterOurs() throws Exception { twice(false, true); }

    private void twice(boolean old, boolean quarter) throws Exception {
        if (quarter) t.smallScreen();
        webcam();
        t.rig.recorder.want(old);
        for (int i = 1; i <= 2; i++) {
            int before = t.kept().size(), screens = times("sound_stopped"), webcams = times("webcam_sound_stopped");
            watch();
            t.go(false, true);
            assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isScreenRecordingInProgress() && t.rig.fresh().size() > before));
            for (int k = 0; k < 8; k++) move();
            t.go(false, false);
            assertTrue("the take does not end", t.until(40, () -> !t.rig.prefs.isScreenRecordingInProgress()));
            SystemClock.sleep(4000);
            looking = false;
            List<TakeTrouble.Piece> all = t.kept();
            Log.i(TAG, "COUNT " + (old ? "old" : "ours") + (quarter ? " quarter" : " full") + " take " + i
                    + ": the screen's sound broke " + (times("sound_stopped") - screens)
                    + ", the webcam's " + (times("webcam_sound_stopped") - webcams)
                    + ", the machine stood still " + stood + " ms at most; " + all.subList(Math.min(before, all.size()), all.size()));
            SystemClock.sleep(2000);
        }
    }

    private void watch() {
        stood = 0;
        looking = true;
        new Thread(() -> {
            long last = SystemClock.elapsedRealtime();
            while (looking) {
                SystemClock.sleep(20);
                long now = SystemClock.elapsedRealtime();
                stood = Math.max(stood, now - last - 20);
                last = now;
            }
        }).start();
    }

    private void webcam() throws Exception {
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
