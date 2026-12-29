package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.media.OldRecorder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * The recorder that was there before ours stays one tick away (Settings, Playing videos, "The old recorder") until ours has
 * filmed on real phones. With the tick on, each of the three recorders films with the old parts and its film is whole; with
 * the tick off again, the next take is ours.
 */
@RunWith(AndroidJUnit4.class)
public class OldRecorderTakesTest {
    private TakeTrouble t;
    private boolean was;

    @Before public void ready() {
        t = new TakeTrouble();
        was = OldRecorder.on(t.rig.app);
        OldRecorder.set(t.rig.app, true);
    }

    @After public void back() {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, DualCameraRecordingService.class));
        t.back();
        OldRecorder.set(t.rig.app, was);
    }

    @Test public void camera() throws Exception {
        t.go(true, true);
        t.filming();
        assertEquals("GLRecordingPipeline", TakeTrouble.film(true).getClass().getSimpleName());
        SystemClock.sleep(12_000);
        t.go(true, false);
        SystemClock.sleep(8000);
        whole(t.kept());
    }

    @Test public void screen() throws Exception {
        t.go(false, true);
        t.filming();
        assertEquals("ScreenRecordingPipeline", TakeTrouble.film(false).getClass().getSimpleName());
        SystemClock.sleep(12_000);
        t.go(false, false);
        SystemClock.sleep(8000);
        whole(t.kept());
    }

    @Test public void twoCameras() throws Exception {
        two(true);
        t.filming();
        Object take = TakeTrouble.field(TakeTrouble.service(DualCameraRecordingService.class), "take");
        assertEquals("OldTwoCameraTake", take.getClass().getSimpleName());
        SystemClock.sleep(12_000);
        two(false);
        SystemClock.sleep(8000);
        whole(t.kept());
    }

    /** The tick is read when a recorder wakes: taken off, the next take is ours again. */
    @Test public void andOursAgain() throws Exception {
        OldRecorder.set(t.rig.app, false);
        t.go(true, true);
        t.filming();
        assertEquals("CameraTake", TakeTrouble.film(true).getClass().getSimpleName());
        SystemClock.sleep(6000);
        t.go(true, false);
        SystemClock.sleep(8000);
        assertEquals(1, t.kept().size());
    }

    private static void whole(List<TakeTrouble.Piece> all) {
        assertEquals("one take, one file: " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("LOST: " + p, p.pictureTo > 10 && p.soundTo > 10 && p.pictureHole < 2 && p.soundHole < 1);
    }

    private void two(boolean on) {
        Intent i = new Intent(t.rig.app, DualCameraRecordingService.class)
                .setAction(on ? Constants.INTENT_ACTION_START_DUAL_RECORDING : Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
        if (on) ContextCompat.startForegroundService(t.rig.app, i);
        else t.rig.app.startService(i);
    }
}
