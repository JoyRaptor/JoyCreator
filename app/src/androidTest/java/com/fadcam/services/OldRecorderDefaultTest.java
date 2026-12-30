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
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.OldRecorder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Somebody who never touched the tick "The old recorder" films with the old recorder, until ours has filmed on real phones.
 * A choice that was saved is kept, whichever it is.
 */
@RunWith(AndroidJUnit4.class)
public class OldRecorderDefaultTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, DualCameraRecordingService.class));
        t.back();
    }

    @Test public void nothingSavedIsTheOld() {
        t.rig.recorder.nothingSaved();
        assertTrue("nothing saved: the tick shows off, so ours would film", OldRecorder.on(t.rig.app));
        OldRecorder.read(t.rig.app);
        assertTrue("camera", OldRecorder.camera());
        assertTrue("screen", OldRecorder.screen());
        assertTrue("painter", OldRecorder.painter());
    }

    @Test public void aSavedChoiceIsKept() {
        t.rig.recorder.want(false);
        assertFalse("saved off means ours", OldRecorder.on(t.rig.app));
        OldRecorder.read(t.rig.app);
        assertFalse("saved off means ours, camera", OldRecorder.camera());
        assertFalse("saved off means ours, screen", OldRecorder.screen());
        t.rig.recorder.want(true);
        assertTrue("saved on means the old", OldRecorder.on(t.rig.app));
        OldRecorder.read(t.rig.app);
        assertTrue("saved on means the old, camera", OldRecorder.camera());
        assertTrue("saved on means the old, screen", OldRecorder.screen());
    }

    @Test public void nothingSavedCamera() throws Exception {
        t.rig.recorder.nothingSaved();
        t.go(true, true);
        t.filming();
        Object film = TakeTrouble.film(true);
        t.go(true, false);
        SystemClock.sleep(8000);
        assertEquals("the camera's take is made by", "GLRecordingPipeline", film.getClass().getSimpleName());
    }

    @Test public void nothingSavedScreen() throws Exception {
        t.rig.recorder.nothingSaved();
        t.go(false, true);
        t.filming();
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        t.go(false, false);
        SystemClock.sleep(8000);
        assertEquals("the screen's take is made by", "OldScreenWork", work.getClass().getSimpleName());
    }

    @Test public void nothingSavedTwoCameras() throws Exception {
        t.rig.recorder.nothingSaved();
        ContextCompat.startForegroundService(t.rig.app, new Intent(t.rig.app, DualCameraRecordingService.class)
                .setAction(Constants.INTENT_ACTION_START_DUAL_RECORDING));
        assertTrue("the two-camera service never came", t.until(15, () -> {
            try {
                return TakeTrouble.field(TakeTrouble.service(DualCameraRecordingService.class), "take") != null;
            } catch (Exception | AssertionError notYet) {
                return false;
            }
        }));
        Object take = TakeTrouble.field(TakeTrouble.service(DualCameraRecordingService.class), "take");
        t.rig.app.startService(new Intent(t.rig.app, DualCameraRecordingService.class)
                .setAction(Constants.INTENT_ACTION_STOP_DUAL_RECORDING));
        SystemClock.sleep(8000);
        assertEquals("two cameras' take is made by", "OldTwoCameraTake", take.getClass().getSimpleName());
    }
}
