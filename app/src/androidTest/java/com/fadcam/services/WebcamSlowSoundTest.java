package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.encoding.WebcamEncoderPipeline;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.media.MicReader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * CAP-screensound: the webcam's own film has a sound encoder of its own, and for some seconds that one takes nothing. The SCREEN's
 * film must not lose sound by it: a made microphone, which keeps one second as Android's does, counts what it had to throw away
 * because nobody came for it.
 */
@RunWith(AndroidJUnit4.class)
public class WebcamSlowSoundTest {
    private static final String TAG = "WebcamSlow";
    private TakeTrouble t;
    private int encodersWere = -1;
    private boolean webcamWas;
    private volatile boolean slow;
    private final Mic mic = new Mic();

    /** A hum that never stops. */
    private static final class Mic implements MicReader.Feed {
        private long began, read;
        private volatile long thrownMs;
        private double thrown;

        @Override public synchronized int give(byte[] out, int at, int room, int bytesPerSecond, int frame) {
            long now = System.nanoTime();
            if (began == 0) began = now;
            long there = (long) ((now - began) / 1e9 * bytesPerSecond) - read, over = there - bytesPerSecond;
            if (over > 0) {
                over -= over % frame;
                read += over;
                there -= over;
                thrown += over * 1000.0 / bytesPerSecond;
                thrownMs = Math.round(thrown);
            }
            int n = (int) Math.min(there, room);
            n -= n % frame;
            for (int i = 0; i + 1 < n; i += 2) {
                int v = (int) (6000 * Math.sin((read + i) / 2 * 0.05));
                out[at + i] = (byte) v;
                out[at + i + 1] = (byte) (v >> 8);
            }
            read += n;
            return n;
        }
    }

    @Before public void ready() {
        t = new TakeTrouble();
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
        MicReader.feedForTest = mic;
    }

    @After public void back() throws Exception {
        slow = false;
        WebcamEncoderPipeline.endlessForTest = false;
        if (t == null) return;
        MicReader.feedForTest = null;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    @Test public void besideOld() throws Exception { film(true); }

    @Test public void besideOurs() throws Exception { film(false); }

    /** CAP-webcamtail: the webcam's film is still waited for, and the next take is asked for. Ours begins it when the first is closed. */
    @Test public void askedAgainBesideOurs() throws Exception { again(false); }

    /** The old one does not hear Start until its take is over, as always; the one after that is a take like any other. */
    @Test public void askedAgainBesideOld() throws Exception { again(true); }

    private void again(boolean old) throws Exception {
        webcam();
        WebcamEncoderPipeline.endlessForTest = true;        // so that it is waited for, 3 s
        begin(old);
        t.go(false, false);
        SystemClock.sleep(700);
        // the old one keeps this to itself
        Object state = old ? TakeTrouble.field(TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work"), "recordingState")
                : t.rig.prefs.getScreenRecordingState();
        assertEquals("the first take is over already", "STOPPING", state.toString());
        List<File> films = new java.util.ArrayList<>(t.rig.fresh());    // by name the second take's may come first: "11.19 2 webcam"
        assertEquals("the first take, two films", 2, films.size());
        t.go(false, true);
        if (old) {
            assertTrue("the first take does not end", t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress()));
            SystemClock.sleep(3000);
            assertEquals("the first take, two films", 2, t.rig.fresh().size());
            t.go(false, true);
        }
        assertTrue("the second take was lost", t.until(40, () -> t.rig.fresh().size() == 4));
        java.util.Map<File, Long> first = new java.util.HashMap<>();
        for (File f : films) first.put(f, f.length());
        move();
        SystemClock.sleep(4000);
        for (File f : first.keySet()) assertEquals("the first take's " + f.getName() + " went on after the second began", (long) first.get(f), f.length());
        t.go(false, false);
        assertTrue("the second take does not end", t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(4000);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ", asked again while the webcam's film was waited for: " + all);
        assertEquals("two takes of two films: " + all, 4, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + p + " of " + all, p.pictures > 3 && p.soundTo > 2);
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

    private void begin(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        move();
        SystemClock.sleep(3000);
    }

    private void film(boolean old) throws Exception {
        webcam();
        begin(old);
        long before = mic.thrownMs;
        slowDown(old);
        slow = true;
        SystemClock.sleep(6000);
        slow = false;
        long lost = mic.thrownMs - before;
        SystemClock.sleep(3000);
        move();
        t.go(false, false);
        assertTrue("the take does not end", t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(4000);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ": the webcam's encoder took nothing for 6 s, the microphone threw " + lost + " ms away, and " + before + " ms before that; said: " + t.rig.heard() + "; " + all);
        assertEquals("two films: " + all, 2, all.size());
        boolean first = all.get(0).name.contains("webcam");
        TakeTrouble.Piece cam = all.get(first ? 0 : 1), screen = all.get(first ? 1 : 0);
        assertTrue("SOUND LOST: the microphone threw " + lost + " ms away, which are missing in the screen's film too", lost < 100);
        assertTrue("LOST, the screen's: " + screen, screen.pictures > 3 && screen.soundTo > 12 && screen.soundHole < 0.1);
        assertTrue("LOST, the webcam's: " + cam, cam.pictures > 20 && cam.soundTo > 12 && cam.soundHole < 0.1);
        assertEquals("nothing is lost, so there is nothing to say", "nothing", t.rig.heard());
    }

    /** From here on the way into the webcam's sound encoder can be shut. */
    private void slowDown(boolean old) throws Exception {
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        Object film = old ? TakeTrouble.field(work, "webcamPipeline") : TakeTrouble.field(TakeTrouble.field(work, "webcam"), "film");
        Object feed;
        try {
            feed = TakeTrouble.field(TakeTrouble.field(film, "sounds"), "feed");
        } catch (NoSuchFieldException e) {      // before the queue
            feed = TakeTrouble.field(film, "feed");
        }
        Field into = feed.getClass().getDeclaredField("into");
        into.setAccessible(true);
        Object real = into.get(feed);
        into.set(feed, Proxy.newProxyInstance(into.getType().getClassLoader(), new Class<?>[]{into.getType()}, (self, method, with) -> {
            if (slow && method.getName().equals("room")) {
                SystemClock.sleep(10);
                return null;
            }
            method.setAccessible(true);
            try {
                return method.invoke(real, with);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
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
