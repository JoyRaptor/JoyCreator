package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.MediaProjectionHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/** What a take of the screen promises besides its film: nothing pressed is lost, muted stays muted, the time goes on. */
@RunWith(AndroidJUnit4.class)
public class ScreenTakesTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() { if (t != null) t.back(); }

    /** Record pressed while the last take still finishes its file: it begins as soon as that one is whole. */
    @Test public void againAtOnce() throws Exception {
        t.go(false, true);
        t.filming();
        move();
        t.go(false, false);
        t.go(false, true);
        SystemClock.sleep(14_000);
        move();
        t.go(false, false);
        SystemClock.sleep(9000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("the second take was lost: " + all, 2, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("it films: " + p, p.pictures > 3);
        assertFalse(t.rig.prefs.isScreenRecordingInProgress());
    }

    /** The take must go on in another file: it is still muted, and its clock does not begin again. */
    @Test public void aNewFileIsTheSameTake() throws Exception {
        t.go(false, true);
        t.filming();
        long began = clock();
        new MediaProjectionHelper(t.rig.app).setScreenRecordingMuted(true);
        Object film = TakeTrouble.film(false);
        assertTrue("it films", t.until(60, () -> {
            t.rig.ins.getUiAutomation().performGlobalAction(SystemClock.elapsedRealtime() / 1000 % 2 == 0
                    ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
            return TakeTrouble.pictures(film) >= 60;
        }));
        ((Runnable) TakeTrouble.field(film, "writeFailureListener")).run();
        // On a slow machine the first file alone may take ten seconds to close.
        assertTrue("no picture in the second file", t.until(120, () -> {
            t.rig.ins.getUiAutomation().performGlobalAction(SystemClock.elapsedRealtime() / 1000 % 2 == 0
                    ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
            Object now = TakeTrouble.film(false);
            return now != null && now != film && TakeTrouble.pictures(now) > 3;
        }));
        assertTrue("it speaks again after the person muted it", t.rig.prefs.isScreenRecordingMuted());
        assertEquals("its clock began again", began, clock());
        t.go(false, false);
        SystemClock.sleep(10_000);
        assertEquals("before and after: " + t.kept(), 2, t.kept().size());
    }

    /** Pause, a while, go on: the film has no hole, and the time that is shown is the film's. */
    @Test public void pauseIsNotFilmed() throws Exception {
        t.go(false, true);
        t.filming();
        SystemClock.sleep(6000);
        long began = clock();
        MediaProjectionHelper ask = new MediaProjectionHelper(t.rig.app);
        ask.pauseScreenRecording();
        SystemClock.sleep(8000);
        ask.resumeScreenRecording();
        SystemClock.sleep(1000);
        assertTrue("the pause counts as film: " + (clock() - began), Math.abs(clock() - began - 8000) < 800);
        move();
        SystemClock.sleep(3000);
        double shown = (SystemClock.elapsedRealtime() - clock()) / 1000.0;
        t.go(false, false);
        SystemClock.sleep(9000);
        File f = t.rig.take();
        assertEquals("one film", 1, t.rig.fresh().size());
        assertEquals("the film is as long as was shown", shown, TakeRig.track(f, "audio/")[1], 1.0);
    }

    private long clock() { return t.rig.prefs.sharedPreferences.getLong("screen_recording_start_time", 0); }

    /** A still screen sends no pictures. */
    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
