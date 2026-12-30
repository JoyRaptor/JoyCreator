package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.dualcam.service.TwoCameras;
import com.fadcam.media.CameraSizes;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.record.CameraSession;

/**
 * The camera service's own work ({@link CameraSession}) in the place of the body that was there before: a take is whole,
 * goes on over several files, rests and goes on, and is not lost when the camera is taken away or breaks.
 */
@RunWith(AndroidJUnit4.class)
public class OurCameraWorkTest {
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        CameraSession.choose(t.rig.app, true);
    }

    @After public void back() {
        if (t == null) return;
        t.back();
        CameraSession.choose(t.rig.app, false);
    }

    private void begin() throws Exception {
        t.go(true, true);
        t.filming();
        assertEquals("CameraSession", TakeTrouble.camera().getClass().getSimpleName());
    }

    @Test public void aTakeIsWhole() throws Exception {
        begin();
        assertTrue("it does not say it is recording", t.rig.prefs.isRecordingInProgress());
        SystemClock.sleep(12_000);
        t.go(true, false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one take, one file: " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("LOST: " + p, p.pictureTo > 10 && p.soundTo > 10 && p.pictureHole < 2 && p.soundHole < 1);
        assertFalse("it still says it is recording", t.rig.prefs.isRecordingInProgress());
        assertTrue("the service stays though its take is over",
                t.until(10, () -> {
                    try {
                        TakeTrouble.service(RecordingService.class);
                        return false;
                    } catch (AssertionError gone) {
                        return true;
                    }
                }));
    }

    @Test public void itGoesOnInTheNextFile() throws Exception {
        t.pieces(1);
        begin();
        SystemClock.sleep(30_000);
        t.go(true, false);
        SystemClock.sleep(10_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("it never went on in another file: " + all, all.size() > 1);
        assertTrue("LOST: " + all, TakeTrouble.seconds(all) > 26);
        for (TakeTrouble.Piece p : all) assertTrue("a file without film: " + all, p.pictures > 0);
    }

    @Test public void itRestsAndGoesOn() throws Exception {
        begin();
        SystemClock.sleep(6000);
        ask(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(6000);
        ask(Constants.INTENT_ACTION_RESUME_RECORDING);
        SystemClock.sleep(6000);
        t.go(true, false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one take, one file: " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("the rest is not in the film: " + p, p.pictureTo > 10 && p.pictureTo < 16);
        assertTrue("LOST after the rest: " + p, p.soundTo > 10 && p.pictureHole < 2);
    }

    @Test public void cameraTakenAndGivenBack() throws Exception {
        begin();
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
        begin();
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
        begin();
        SystemClock.sleep(8000);
        Object take = TakeTrouble.field(TakeTrouble.camera(), "take");
        TwoCameras camera = (TwoCameras) TakeTrouble.field(take, "cameras");
        ((Handler) TakeTrouble.field(take, "h")).post(() -> camera.lose(true));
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

    /** The page shows what the camera sees before anything is filmed; the take that follows gets the camera, and is whole. */
    @Test public void thePictureBeforeATake() throws Exception {
        AtomicInteger drawn = new AtomicInteger();
        HandlerThread looks = new HandlerThread("page");
        looks.start();
        ImageReader page = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 3);
        page.setOnImageAvailableListener(r -> {
            Image seen = r.acquireLatestImage();
            if (seen != null) seen.close();
            drawn.incrementAndGet();
        }, new Handler(looks.getLooper()));
        try {
            t.rig.app.startService(new Intent(t.rig.app, RecordingService.class)
                    .setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY).putExtra("SURFACE", page.getSurface()));
            assertTrue("the page shows nothing", t.until(25, () -> drawn.get() > 10));
            assertEquals("CameraSession", TakeTrouble.camera().getClass().getSimpleName());
            assertFalse("it says it is recording", t.rig.prefs.isRecordingInProgress());
            assertEquals("nothing is kept of it: " + t.rig.fresh(), 0, t.rig.fresh().size());
            int before = drawn.get();
            SystemClock.sleep(3000);
            assertTrue("the picture stands still", drawn.get() > before + 10);

            begin();        // the take asks for the camera the picture has
            SystemClock.sleep(10_000);
            t.go(true, false);
            SystemClock.sleep(8000);
            List<TakeTrouble.Piece> all = t.kept();
            assertEquals("one take, one file: " + all, 1, all.size());
            assertTrue("LOST: " + all, all.get(0).pictureTo > 8 && all.get(0).soundTo > 8);

            // Asked for again and then sent away: the camera is let go of, and the service with it.
            t.rig.app.startService(new Intent(t.rig.app, RecordingService.class)
                    .setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY).putExtra("SURFACE", page.getSurface()));
            int then = drawn.get();
            assertTrue("the page shows nothing after the take", t.until(25, () -> drawn.get() > then + 10));
            ask(Constants.INTENT_ACTION_STOP_PREVIEW_ONLY);
            assertTrue("the service stays though nobody looks", t.until(10, () -> {
                try {
                    TakeTrouble.service(RecordingService.class);
                    return false;
                } catch (AssertionError gone) {
                    return true;
                }
            }));
        } finally {
            t.rig.app.stopService(new Intent(t.rig.app, RecordingService.class));
            SystemClock.sleep(1500);
            page.close();
            looks.quitSafely();
        }
    }

    /** The other camera is asked for in the middle of a take: the same film goes on with it. */
    @Test public void theOtherCameraInTheSameTake() throws Exception {
        CameraType was = t.rig.prefs.getCameraSelection();
        Assume.assumeTrue("SKIPPED: this phone has not both a front and a back camera", CameraSizes.id(t.rig.app, t.rig.prefs, CameraType.FRONT) != null
                && CameraSizes.id(t.rig.app, t.rig.prefs, CameraType.BACK) != null);
        t.rig.prefs.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, CameraType.BACK.toString()).commit();
        try {
            begin();
            SystemClock.sleep(6000);
            t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_SWITCH_CAMERA)
                    .putExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH, CameraType.FRONT.toString()));
            SystemClock.sleep(10_000);
            assertEquals("the app does not know which camera films", CameraType.FRONT, t.rig.prefs.getCameraSelection());
            assertTrue("LOST: the take ended when the other camera was asked for", t.rig.prefs.isRecordingInProgress());
            t.go(true, false);
            SystemClock.sleep(8000);
            List<TakeTrouble.Piece> all = t.kept();
            assertEquals("one take, one file: " + all, 1, all.size());
            TakeTrouble.Piece p = all.get(0);
            assertTrue("LOST after the change: " + p, p.pictureTo > 14 && p.soundTo > 14 && p.soundHole < 0.5);
            assertTrue("the picture stood still for long: " + p, p.pictureHole < 3);
            assertFalse("the person was told it failed: " + t.rig.heard(), t.heard("flip_failed_goes_on"));
        } finally {
            t.rig.prefs.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, was.toString()).commit();
        }
    }

    private void ask(String what) {
        t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(what));
    }
}
