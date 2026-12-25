package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.dualcam.service.DualCameraRecordingService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** Filming with both cameras when one of them goes, or when no picture comes. */
@RunWith(AndroidJUnit4.class)
public class TwoCamerasInTroubleTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, DualCameraRecordingService.class));
        t.back();
    }

    /** Android takes both cameras away: what was filmed is kept, and the person is told. */
    @Test public void theCamerasAreTaken() throws Exception {
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        t.allow("CAMERA", false);
        boolean over = t.until(15, () -> !t.rig.prefs.isRecordingInProgress());
        SystemClock.sleep(5000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("it runs on without a camera", over);
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 6 && all.get(0).soundTo > 6);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("dual_camera_lost"));
    }

    /** Only the second one goes: the take goes on with the first. */
    @Test public void theSecondGoes() throws Exception {
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        TakeTrouble.call(TakeTrouble.service(DualCameraRecordingService.class), "cameraLost", new Class<?>[]{boolean.class}, false);
        SystemClock.sleep(8000);
        assertTrue("it goes on", t.rig.prefs.isRecordingInProgress());
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 14 && all.get(0).soundTo > 14);
        assertEquals("told once", "dual_second_camera_lost", t.rig.heard());
    }

    /** The big picture's camera goes: the other one takes its place and the take goes on. */
    @Test public void theFirstGoes() throws Exception {
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        TakeTrouble.call(TakeTrouble.service(DualCameraRecordingService.class), "cameraLost", new Class<?>[]{boolean.class}, true);
        SystemClock.sleep(8000);
        assertTrue("it goes on", t.rig.prefs.isRecordingInProgress());
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 14 && all.get(0).soundTo > 14 && all.get(0).pictureHole < 3);
        assertEquals("told once", "dual_first_camera_lost", t.rig.heard());
    }

    /** Stop, and Record again before the first file is done: two films, both whole. */
    @Test public void againAtOnce() throws Exception {
        go(true);
        t.filming();
        SystemClock.sleep(6000);
        go(false);
        go(true);
        assertTrue("the second never began", t.until(40, () -> t.rig.fresh().size() == 2 && t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(8000);
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("" + all, 2, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + all, p.pictureTo > 4 && p.soundTo > 4);
    }

    /** No picture ever comes: it stops, says so and leaves no empty file. */
    @Test public void noPicture() throws Exception {
        com.fadcam.media.FilmWatch.filmlessForTest.set(1);
        go(true);
        assertTrue("it did not begin", t.until(25, () -> t.rig.prefs.isRecordingInProgress()));
        assertTrue("it runs on with nothing", t.until(35, () -> !t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(4000);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_did_not_start"));
        assertTrue("an empty file is left: " + t.rig.fresh(), t.rig.fresh().isEmpty());
    }

    private void go(boolean on) {
        Intent i = new Intent(t.rig.app, DualCameraRecordingService.class)
                .setAction(on ? Constants.INTENT_ACTION_START_DUAL_RECORDING : Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
        if (on) ContextCompat.startForegroundService(t.rig.app, i);
        else t.rig.app.startService(i);
    }
}
