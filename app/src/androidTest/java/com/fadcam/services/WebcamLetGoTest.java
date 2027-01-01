package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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
import java.util.concurrent.atomic.AtomicReference;

/**
 * CAP-screensound: when a take ends, the webcam's picture is built anew, once, without the film. Built twice at once, the first is
 * closed before Android says that it is ready, and the app closed by it.
 */
@RunWith(AndroidJUnit4.class)
public class WebcamLetGoTest {
    private static final String TAG = "WebcamLetGo";
    private TakeTrouble t;
    private final AtomicReference<String> closed = new AtomicReference<>();
    private Thread.UncaughtExceptionHandler was;
    private int encodersWere = -1;
    private boolean webcamWas;
    private volatile boolean watching;
    private volatile int built;

    @Before public void ready() throws Exception {
        t = new TakeTrouble();
        was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            Log.e(TAG, "THE APP WOULD HAVE CLOSED, thread " + thread.getName(), e);
            closed.compareAndSet(null, thread.getName() + ": " + e);
        });
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        watching = false;
        if (t == null) return;
        try {
            if (t.rig.prefs.isScreenRecordingInProgress()) {
                t.go(false, false);
                t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
            }
            t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
            SystemClock.sleep(1500);
            t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
            if (encodersWere != -1) encoders().setInt(null, encodersWere);
            t.back();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
    }

    /** No recorder in it: the webcam is let go twice at once, five times. */
    @Test public void twiceAtOnce() throws Exception {
        webcam();
        for (int i = 0; i < 5; i++) {
            FloatingWebcamService.detachRecordingSurface();
            FloatingWebcamService.detachRecordingSurface();
            SystemClock.sleep(1500);
            survived("time " + (i + 1));
        }
        assertNotNull("the webcam shows nothing any more", session());
    }

    @Test public void stopTwiceOld() throws Exception { stopTwice(true); }

    @Test public void stopTwiceOurs() throws Exception { stopTwice(false); }

    @Test public void stopAndStartOld() throws Exception { stopAndStart(true); }

    @Test public void stopAndStartOurs() throws Exception { stopAndStart(false); }

    private void stopTwice(boolean old) throws Exception {
        webcam();
        begin(old);
        watch();
        t.go(false, false);
        t.go(false, false);
        ended();
        SystemClock.sleep(5000);
        whole(old, "Stop twice", 2, 1);
    }

    /** The old recorder does not hear a Start until its take is over: there it is asked for once more in that moment. */
    private void stopAndStart(boolean old) throws Exception {
        webcam();
        begin(old);
        watch();
        t.go(false, false);
        t.go(false, true);
        long[] over = {0};
        boolean[] asked = {false};
        assertTrue("no second take; closed by " + closed, t.until(40, () -> {
            if (t.rig.fresh().size() == 4) return true;
            if (!t.rig.prefs.isScreenRecordingInProgress()) {
                if (over[0] == 0) over[0] = SystemClock.elapsedRealtime();
                if (!asked[0] && SystemClock.elapsedRealtime() - over[0] >= (old ? 0 : 2000)) {
                    asked[0] = true;
                    t.go(false, true);
                }
            } else over[0] = 0;
            return false;
        }));
        move();
        SystemClock.sleep(3000);
        int before = built;
        survived("Start after Stop");
        t.go(false, false);
        ended();
        SystemClock.sleep(5000);
        Log.i(TAG, (old ? "old" : "ours") + ": built " + before + " times from Stop to the second take, asked again " + asked[0]);
        whole(old, "Stop and Start", 4, 3);
    }

    /** {@code times}: as often as the webcam was let go or taken. */
    private void whole(boolean old, String what, int films, int times) throws Exception {
        watching = false;
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ", " + what + ": the webcam's picture was built " + built + " times; " + all);
        survived(what);
        assertNotNull("the webcam shows nothing any more", session());
        // one that is asked for while the one before is on its way may take its place
        assertTrue(what + ": the webcam's picture was built " + built + " times, not " + times, built >= 1 && built <= times);
        assertEquals("films: " + all, films, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + p + " of " + all, p.pictures > 1);      // a still screen on a slow machine
    }

    private void ended() throws Exception {
        assertTrue("the take does not end; closed by " + closed, t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress()));
    }

    private void survived(String when) { assertEquals("the app would have closed, " + when, null, closed.get()); }

    private static Object session() throws Exception {
        return TakeTrouble.field(TakeTrouble.service(FloatingWebcamService.class), "captureSession");
    }

    /** Counts the camera's sessions from here on. */
    private void watch() throws Exception {
        Object window = TakeTrouble.service(FloatingWebcamService.class);
        Object[] last = {session()};
        built = 0;
        watching = true;
        new Thread(() -> {
            try {
                while (watching) {
                    Object now = TakeTrouble.field(window, "captureSession");
                    if (now != null && now != last[0]) {
                        last[0] = now;
                        built++;
                    }
                    SystemClock.sleep(1);
                }
            } catch (Exception e) {
                Log.e(TAG, "the count stopped", e);
                built = -1;
            }
        }, "WebcamLetGoCount").start();
    }

    private void webcam() throws Exception {
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        assertTrue("no picture from it", t.until(20, () -> session() != null));
        SystemClock.sleep(3000);
    }

    private void begin(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        move();
        SystemClock.sleep(3000);
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }

    /** A still screen sends no pictures. */
    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
