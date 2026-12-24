package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.hardware.camera2.CameraDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** The camera or the microphone is taken in the middle of a take and given back: the take goes on, and the person hears what is missing. */
@RunWith(AndroidJUnit4.class)
public class TakenAwayTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() { if (t != null) t.back(); }

    @Test public void cameraTakenAndGivenBack() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(6000);
        t.allow("CAMERA", false);
        boolean told = t.until(12, () -> t.heard("camera_taken_goes_on"));
        SystemClock.sleep(8000);
        t.allow("CAMERA", true);
        boolean back = t.until(20, () -> t.heard("camera_is_back"));
        SystemClock.sleep(12_000);
        t.go(true, false);
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one take, one file: " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("LOST: the sound goes on: " + p, p.soundTo > 26 && p.soundHole < 0.5);
        assertTrue("LOST: the picture did not come back: " + p, p.pictureTo > 26);
        assertTrue("black stands in for the picture: " + p, p.pictureHole < 4);
        assertTrue("nobody was told: " + t.rig.heard(), told);
        assertTrue("nor that it is back: " + t.rig.heard(), back);
    }

    /** Stopped while the camera is still away: what was filmed and heard is kept, to the end. */
    @Test public void stoppedWithTheCameraAway() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(6000);
        t.allow("CAMERA", false);
        SystemClock.sleep(14_000);
        t.go(true, false);
        SystemClock.sleep(14_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one file: " + all, 1, all.size());
        assertTrue("LOST: the sound to the end: " + all, all.get(0).soundTo > 17);
        assertTrue("with its pictures: " + all, all.get(0).pictures > 20);
        assertFalse("it still says it is recording", t.rig.prefs.isRecordingInProgress());
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("camera_taken_goes_on"));
    }

    /** The camera itself breaks (what an unplugged or crashed camera says): it is opened again. */
    @Test public void cameraBreaks() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(8000);
        RecordingService s = TakeTrouble.service(RecordingService.class);
        CameraDevice camera = (CameraDevice) TakeTrouble.field(s, "cameraDevice");
        CameraDevice.StateCallback hears = (CameraDevice.StateCallback) TakeTrouble.field(s, "cameraStateCallback");
        new Handler(Looper.getMainLooper()).post(() -> hears.onError(camera, CameraDevice.StateCallback.ERROR_CAMERA_DEVICE));
        SystemClock.sleep(25_000);
        boolean on = t.rig.prefs.isRecordingInProgress();
        t.go(true, false);
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("LOST: the take ended when the camera broke: " + all, on);
        assertTrue("LOST: " + all, TakeTrouble.seconds(all) > 28);
        assertTrue("the picture came back: " + all, all.get(all.size() - 1).pictureTo > 25);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("camera_taken_goes_on"));
    }

    @Test public void cameraMicrophoneTakenAndGivenBack() throws Exception { microphone(true); }

    @Test public void screenMicrophoneTakenAndGivenBack() throws Exception { microphone(false); }

    private void microphone(boolean camera) throws Exception {
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(6000);
        t.allow("RECORD_AUDIO", false);
        boolean told = t.until(15, () -> t.heard("mic_switched_off") || t.heard("mic_gives_nothing"));
        SystemClock.sleep(3000);
        t.allow("RECORD_AUDIO", true);
        boolean back = t.until(20, () -> t.heard("mic_is_back"));
        SystemClock.sleep(6000);
        t.go(camera, false);
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one file: " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("the film goes on: " + p, p.pictureTo > 12);
        assertTrue("the sound's time goes on: " + p, p.soundTo > 14 && p.soundHole < 0.5);
        assertTrue("nobody was told: " + t.rig.heard(), told);
        assertTrue("nor that it is back: " + t.rig.heard(), back);
        assertFalse("it came back, so the end is not silent: " + t.rig.heard(), t.heard("mic_gave_nothing"));
    }
}
